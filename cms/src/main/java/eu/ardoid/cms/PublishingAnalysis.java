package eu.ardoid.cms;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.swing.text.MutableAttributeSet;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.parser.ParserDelegator;
import org.w3c.dom.Element;

/** Read-only, conservative dependency report over completed generated output. */
public final class PublishingAnalysis {
    private static final Pattern CSS_REF = Pattern.compile("(?is)url\\(\\s*(?:\"([^\"]*)\"|'([^']*)'|([^)]*?))\\s*\\)|@import\\s+(?:\"([^\"]*)\"|'([^']*)'|url\\(\\s*(?:\"([^\"]*)\"|'([^']*)'|([^)]*?))\\s*\\))");
    private static final Pattern HTML_TAG = Pattern.compile("(?is)<[a-z][\\w:-]*\\b([^>]*)>");
    private static final Pattern HTML_ATTR = Pattern.compile("(?is)(srcset|src|href|poster|data|action|xlink:href|data-[\\w:-]+-url)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");
    private static final Pattern JS_CALL_REF = Pattern.compile("(?s)(?:\\bfetch\\s*\\(|\\bimport\\s*\\(|\\bnew\\s+(?:Worker|SharedWorker)\\s*\\()\\s*(['\"])([^'\"]+)\\1");
    private static final Pattern JS_IMPORT_REF = Pattern.compile("(?s)\\bimport\\s+[^;]*?\\bfrom\\s*(['\"])([^'\"]+)\\1");
    private static final Pattern JS_SIDE_EFFECT_IMPORT_REF = Pattern.compile("(?s)\\bimport\\s*(['\"])([^'\"]+)\\1\\s*;?");
    private static final Set<String> GENERATED = Set.of("index.json", "keywords-data.js", "keywords.json", "sitemap.xml", "timestamps.xml", "image-dimensions.xml", "temp.xml", "sitemap/index.html");

    /** Optional deployment mode; uncertainty requires an explicit configuration acknowledgement. */
    public record Options(boolean selective, boolean reviewUncertain) {}
    public record AnalysisResult(Path manifestPath, List<String> requiredFiles, List<String> destinationFiles,
            List<String> missingReferences, List<String> uncertainDependencies, List<String> invalidIncludes,
            List<String> explicitFiles) {
        public AnalysisResult {
            requiredFiles=List.copyOf(requiredFiles); destinationFiles=List.copyOf(destinationFiles);
            missingReferences=List.copyOf(missingReferences); uncertainDependencies=List.copyOf(uncertainDependencies);
            invalidIncludes=List.copyOf(invalidIncludes); explicitFiles=List.copyOf(explicitFiles);
        }
    }
    private final Path root;
    private final Path output;
    private final Path source;
    private final Path shared;
    private final Map<String, Entry> entries = new TreeMap<>();
    private final Set<String> roots = new LinkedHashSet<>();
    private final Set<String> visited = new LinkedHashSet<>();
    private final Set<String> explicitFiles = new LinkedHashSet<>();
    private final Set<String> datasetUrlProperties = new LinkedHashSet<>();
    private final ArrayDeque<String> pending = new ArrayDeque<>();
    private final List<Map<String, String>> missing = new ArrayList<>(), uncertain = new ArrayList<>(), collisions = new ArrayList<>();
    private final Map<String, IncludeResult> publishingIncludes = new TreeMap<>();
    private int references;

    private static final class Entry {
        final String path; String classification; String producer; boolean root;
        final Set<String> includeOrigins = new java.util.TreeSet<>();
        Entry(String path, String classification, String producer) { this.path=path; this.classification=classification; this.producer=producer; }
    }
    private static final class IncludeResult {
        final String path, status, detail;
        IncludeResult(String path, String status, String detail) { this.path=path; this.status=status; this.detail=detail; }
    }
    private PublishingAnalysis(Path source, Path output, Path shared) {
        this.output=output.toAbsolutePath().normalize(); this.root=this.output; this.source=source.toAbsolutePath().normalize(); this.shared=shared.toAbsolutePath().normalize();
    }

    /** Analyze completed output and write a deterministic JSON manifest beside dest/. */
    public static Path report(Path indexXml, Path outputDir, Path sharedPageDir) throws IOException {
        return reportWithResult(indexXml,outputDir,sharedPageDir).manifestPath();
    }
    public static AnalysisResult reportWithResult(Path indexXml,Path outputDir,Path sharedPageDir) throws IOException {
        PublishingAnalysis analysis = new PublishingAnalysis(indexXml.toAbsolutePath().normalize().getParent(), outputDir, sharedPageDir);
        analysis.run(indexXml);
        Path report = buildDirectory(indexXml,outputDir).resolve("publishing-manifest.json");
        Files.writeString(report, analysis.json(), StandardCharsets.UTF_8);
        analysis.print(report);
        return analysis.result(report);
    }
    /** Resolve reports beside the actual output while refusing any path inside source content. */
    static Path buildDirectory(Path indexXml,Path outputDir) throws IOException {
        Path sourceRoot=indexXml.toAbsolutePath().normalize().getParent().toRealPath();
        Path outputParent=outputDir.toAbsolutePath().normalize().getParent();
        if(outputParent==null) throw new IOException("Destination directory has no parent: "+outputDir);
        Path realOutputParent=outputParent.toRealPath();
        Path build=realOutputParent.resolve("build");
        if(build.startsWith(sourceRoot)) throw new IOException("Publishing report directory would be inside source content: "+build);
        if(Files.isSymbolicLink(build)) {
            Path realBuild=build.toRealPath();
            if(realBuild.startsWith(sourceRoot)) throw new IOException("Publishing report directory resolves inside source content: "+build);
            throw new IOException("Publishing report directory must not be a symbolic link: "+build);
        }
        Files.createDirectories(build);
        return build;
    }
    /** Analyze a staged candidate without writing a second manifest or printing a second report. */
    public static AnalysisResult inspect(Path indexXml,Path outputDir,Path sharedPageDir) throws IOException {
        PublishingAnalysis analysis = new PublishingAnalysis(indexXml.toAbsolutePath().normalize().getParent(), outputDir, sharedPageDir);
        analysis.run(indexXml);
        return analysis.result(null);
    }
    public static Options options(Path indexXml) throws IOException {
        try {
            var document=secureFactory().newDocumentBuilder().parse(indexXml.toFile());
            List<Element> publishElements=directPublishElements(document.getDocumentElement());
            if(publishElements.size()>1) throw new IOException("index.xml may contain only one direct <publish> element");
            if(publishElements.isEmpty()) return new Options(false,false);
            Element publish=publishElements.get(0);
            String mode=publish.getAttribute("mode").trim().toLowerCase(Locale.ROOT);
            if(mode.isEmpty() || mode.equals("full")) mode="full";
            else if(!mode.equals("selective")) throw new IOException("Unsupported <publish mode=\""+mode+"\">; use 'full' or 'selective'");
            String review=publish.getAttribute("reviewUncertain").trim().toLowerCase(Locale.ROOT);
            if(!review.isEmpty() && !review.equals("true") && !review.equals("false"))
                throw new IOException("<publish reviewUncertain> must be 'true' or 'false'");
            return new Options(mode.equals("selective"),review.equals("true"));
        } catch(IOException e) { throw e; }
        catch(Exception e) { throw new IOException("Could not read publishing mode from index.xml",e); }
    }
    private static List<Element> directPublishElements(Element root) {
        List<Element> result=new ArrayList<>();
        var children=root.getChildNodes();
        for(int i=0;i<children.getLength();i++) {
            var child=children.item(i);
            if(child.getNodeType()==org.w3c.dom.Node.ELEMENT_NODE && child.getNodeName().equals("publish")) result.add((Element)child);
        }
        return result;
    }
    private AnalysisResult result(Path manifest) {
        List<String> required=entries.values().stream().filter(e->e.classification.startsWith("required")).map(e->e.path).toList();
        List<String> files=entries.values().stream().filter(e->Files.isRegularFile(root.resolve(e.path))).map(e->e.path).toList();
        List<String> missingFindings=missing.stream().map(m->m.get("from")+": "+m.get("detail")).toList();
        List<String> uncertainFindings=uncertain.stream().map(m->m.get("from")+": "+m.get("detail")).toList();
        List<String> badIncludes=publishingIncludes.values().stream().filter(e->!e.status.equals("included"))
                .map(e->e.path+": "+e.status+(e.detail==null?"":" — "+e.detail)).toList();
        return new AnalysisResult(manifest,required,files,missingFindings,uncertainFindings,badIncludes,new ArrayList<>(explicitFiles));
    }

    private void run(Path indexXml) throws IOException {
        for (String path : parsePages(indexXml)) addRoot(path, "required-generated-page", "index.xml page link");
        for (String path : GENERATED) addRoot(path, "required-cms-artifact", "CMS generated artifact");
        // Shared page resources are an explicit known CMS runtime set, preserving all existing shared behavior.
        if (Files.isDirectory(shared)) try (var paths=Files.walk(shared)) {
            paths.filter(Files::isRegularFile).sorted().forEach(p -> addRoot(shared.relativize(p).toString().replace('\\','/'), "required-cms-resource", "CMS page/ resource"));
        }
        addPublishingIncludes(indexXml);
        // sitemap/index.html is scanned as an ordinary generated root. Its actual output
        // references include the correct base path; source index.xml image fields do not.
        while(!pending.isEmpty()) scan(pending.removeFirst());
        detectCollisions(indexXml);
        try(var paths=Files.walk(root)) { for(Path p:paths.filter(Files::isRegularFile).sorted().toList()) {
            String rel=rel(p); entries.computeIfAbsent(rel, k -> new Entry(k,"unreferenced-candidate",producer(k)));
        }}
        for(Entry e:entries.values()) if(e.classification.equals("unreferenced-candidate") && dynamicRisk()) e.classification="unreferenced-candidate-review-required";
        sortAndDeduplicate(missing, "detail");
        sortAndDeduplicate(uncertain, "detail");
        collisions.sort(Comparator.comparing(m->m.get("path")));
    }

    private boolean dynamicRisk() { return !uncertain.isEmpty(); }
    /** Parse only direct pages/publish configuration; includes never become XSLT page entries. */
    private void addPublishingIncludes(Path indexXml) throws IOException {
        final org.w3c.dom.Document doc;
        try { doc=secureFactory().newDocumentBuilder().parse(indexXml.toFile()); }
        catch(Exception e) { throw new IOException("Could not read publishing includes from index.xml",e); }
        var publishNodes=doc.getDocumentElement().getChildNodes();
        for(int i=0;i<publishNodes.getLength();i++) {
            var publish=publishNodes.item(i);
            if(publish.getNodeType()!=org.w3c.dom.Node.ELEMENT_NODE || !publish.getNodeName().equals("publish")) continue;
            var children=publish.getChildNodes();
            for(int j=0;j<children.getLength();j++) {
                var include=children.item(j);
                if(include.getNodeType()!=org.w3c.dom.Node.ELEMENT_NODE || !include.getNodeName().equals("include")) continue;
                registerInclude(include.getTextContent().trim());
            }
        }
    }
    private void registerInclude(String configuredPath) throws IOException {
        if(configuredPath.isEmpty()) { recordInclude("", "invalid", "Include path is empty"); return; }
        if(configuredPath.startsWith("/") || configuredPath.startsWith("\\\\") || configuredPath.matches("^[A-Za-z]:.*") || configuredPath.contains("\\")) {
            recordInclude(configuredPath, "invalid", "Include path must be relative and use '/' separators"); return;
        }
        boolean directory=configuredPath.endsWith("/");
        String pathText=directory?configuredPath.substring(0,configuredPath.length()-1):configuredPath;
        if(pathText.isEmpty()) { recordInclude(configuredPath, "invalid", "Including the source root itself is not supported"); return; }
        final Path relative;
        try { relative=Path.of(pathText).normalize(); }
        catch(Exception e) { recordInclude(configuredPath, "invalid", "Invalid include path: "+e.getMessage()); return; }
        if(relative.isAbsolute() || relative.startsWith("..")) { recordInclude(configuredPath, "invalid", "Include path escapes the website source root"); return; }
        String clean=relative.toString().replace('\\','/');
        String display=(clean.isEmpty()?".":clean)+(directory?"/":"");
        if(publishingIncludes.containsKey(display)) return;
        Path candidate=source.resolve(relative).normalize();
        String escape=sourceEscape(candidate);
        if(escape!=null) { recordInclude(display,"invalid",escape); return; }
        if(!Files.exists(candidate,LinkOption.NOFOLLOW_LINKS)) { recordInclude(display,"missing","Path does not exist in the website source root"); return; }
        if(directory && !Files.isDirectory(candidate)) { recordInclude(display,"invalid","Directory include does not name a directory"); return; }
        if(!directory && !Files.isRegularFile(candidate)) { recordInclude(display,"invalid","File include does not name a regular file; append '/' for a directory"); return; }

        recordInclude(display,"included",null);
        if(directory) {
            try(var paths=Files.walk(candidate)) {
                for(Path file:paths.sorted().toList()) {
                    if(Files.isSymbolicLink(file)) {
                        String problem=sourceEscape(file);
                        if(problem!=null) { recordInclude(display,"invalid","Symlink escape in included directory at "+source.relativize(file).toString().replace('\\','/')); }
                        else if(Files.isRegularFile(file)) addExplicitFile(source.relativize(file),display);
                        else recordInclude(display,"invalid","Directory symlink is not traversed by the current full-copy operation at "+source.relativize(file).toString().replace('\\','/'));
                        continue;
                    }
                    if(Files.isRegularFile(file)) addExplicitFile(source.relativize(file),display);
                }
            } catch(IOException e) { recordInclude(display,"invalid","Could not scan included directory: "+e.getMessage()); }
        } else addExplicitFile(relative,display);
    }
    private String sourceEscape(Path candidate) throws IOException {
        Path normalized=candidate.toAbsolutePath().normalize();
        if(!normalized.startsWith(source)) return "Include path escapes the website source root";
        Path realSource=source.toRealPath(), current=source;
        for(Path part:source.relativize(normalized)) {
            current=current.resolve(part);
            if(Files.exists(current,LinkOption.NOFOLLOW_LINKS)) {
                try { if(!current.toRealPath().startsWith(realSource)) return "Symlink escapes the website source root"; }
                catch(IOException e) { return "Could not resolve include path safely: "+e.getMessage(); }
            }
        }
        return null;
    }
    private void addExplicitFile(Path relative,String origin) throws IOException {
        String path=relative.toString().replace('\\','/');
        explicitFiles.add(path);
        Entry e=entries.computeIfAbsent(path,k->new Entry(k,"required-explicit-include","website source"));
        if(!e.classification.equals("required-generated-page") && !e.classification.equals("required-cms-artifact") && !e.classification.equals("required-cms-resource")) {
            e.classification="required-explicit-include";
            e.producer="website source";
        }
        e.root=true; e.includeOrigins.add(origin); roots.add(path);
        Path outputFile=root.resolve(path);
        Path safeOutput=safePath(outputFile);
        if(safeOutput==null) {
            String detail="Included output path escapes dest/ through a symlink: "+path;
            missing.add(record("index.xml <publish>",detail)); recordInclude(origin,"invalid",detail);
        }
        else if(Files.isRegularFile(safeOutput)) { /* Explicit content is opaque to dependency analysis. */ }
        else {
            String detail="Included source file is absent from dest/: "+path;
            missing.add(record("index.xml <publish>",detail)); recordInclude(origin,"missing",detail);
        }
    }
    private void recordInclude(String path,String status,String detail) {
        String key=path.isEmpty()?"(empty)":path;
        IncludeResult old=publishingIncludes.get(key);
        if(old==null || (!old.status.equals("invalid") && status.equals("invalid"))) publishingIncludes.put(key,new IncludeResult(key,status,detail));
    }
    private void addRoot(String path,String type,String producer) {
        String clean=normalizeManifestPath(path); if(clean==null) { uncertain.add(record("index.xml","Unsafe publication root: "+path)); return; }
        roots.add(clean); Entry e=entries.computeIfAbsent(clean,k->new Entry(k,type,producer)); e.classification=type; e.producer=producer; e.root=true;
        if(Files.isRegularFile(root.resolve(clean))) pending.add(clean); else missing.add(record("index.xml",clean));
    }
    private boolean isExplicit(String path) {
        if(explicitFiles.contains(path)) return true;
        for(String included:explicitFiles) if(path.startsWith(included+"/")) return true;
        return false;
    }
    private void scan(String rel) throws IOException {
        if(isExplicit(rel)) return;
        if(!visited.add(rel)) return;
        Path file=root.resolve(rel); if(!Files.isRegularFile(file)) return;
        String lower=rel.toLowerCase(Locale.ROOT);
        if(lower.endsWith(".html")||lower.endsWith(".htm")||lower.endsWith(".svg")) scanHtml(rel,Files.readString(file));
        else if(lower.endsWith(".css")) scanCss(rel,Files.readString(file));
        else if(lower.endsWith(".js")||lower.endsWith(".mjs")) scanJs(rel,Files.readString(file));
    }
    private void scanHtml(String from,String text) throws IOException {
        // The supplemental tag scan must ignore comments, just as the HTML parser does.
        // Otherwise disabled script tags keep obsolete source files in selective output.
        text=Pattern.compile("(?s)<!--.*?(?:-->|$)").matcher(text).replaceAll("");
        new ParserDelegator().parse(new StringReader(text),new HTMLEditorKit.ParserCallback(){
            private void attrs(MutableAttributeSet a) { for(String key:List.of("src","href","poster","data","action","xlink:href")) { Object v=a.getAttribute(HTML.getAttributeKey(key)); if(v!=null) discover(from,v.toString(),"HTML "+key); }
                Object ss=a.getAttribute(HTML.getAttributeKey("srcset")); if(ss!=null) for(String v:ss.toString().split(",")) { String u=v.trim().split("\\s+",2)[0]; discover(from,u,"HTML srcset"); }
            }
            @Override public void handleStartTag(HTML.Tag t,MutableAttributeSet a,int pos){attrs(a);}
            @Override public void handleSimpleTag(HTML.Tag t,MutableAttributeSet a,int pos){attrs(a);}
        },true);
        // The JDK HTML parser omits some newer or unknown attributes, so supplement it with a bounded tag scan.
        Matcher tags=HTML_TAG.matcher(text);
        while(tags.find()) { Matcher attrs=HTML_ATTR.matcher(tags.group(1)); while(attrs.find()) {
            String value=attrs.group(2)!=null?attrs.group(2):attrs.group(3)!=null?attrs.group(3):attrs.group(4);
            String name=attrs.group(1).toLowerCase(Locale.ROOT);
            if(name.startsWith("data-") && name.endsWith("-url")) {
                datasetUrlProperties.add(datasetProperty(name.substring(5)));
                discover(from,value,"HTML "+name);
            } else if(name.equals("srcset")) for(String item:value.split(",")) discover(from,item.trim().split("\\s+",2)[0],"HTML srcset");
            else discover(from,value,"HTML "+name);
        }}
        // SVG syntax is XML and ParserDelegator does not consistently expose namespaced hrefs.
        if(from.toLowerCase(Locale.ROOT).endsWith(".svg")) {
            Matcher m=Pattern.compile("(?i)(?:href|xlink:href)\\s*=\\s*['\\\"]([^'\\\"]+)['\\\"]").matcher(text);
            while(m.find()) discover(from,m.group(1),"SVG href");
        }
    }
    private void scanCss(String from,String text) {
        Matcher m=CSS_REF.matcher(text); while(m.find()) { String u=first(m,1,2,3,4,5,6,7,8); if(u!=null) discover(from,u.trim(),"CSS url/@import"); }
    }
    private void scanJs(String from,String text) {
        for(Pattern pattern:List.of(JS_CALL_REF,JS_IMPORT_REF,JS_SIDE_EFFECT_IMPORT_REF)) { Matcher m=pattern.matcher(text); while(m.find()) discover(from,m.group(2),"JavaScript literal reference"); }
        Matcher literalUrl=Pattern.compile("(?:\\.src|\\.href|\\.action)\\s*=\\s*(['\"])([^'\"]+)\\1").matcher(text);
        while(literalUrl.find()) discover(from,literalUrl.group(2),"JavaScript literal resource URL assignment");
        // Element typing distinguishes resource loads from anchor navigation and plain objects.
        Map<String,String> elementTypes=elementTypes(text);
        List<Map.Entry<String,Pattern>> dynamicLoads=List.of(
                Map.entry("import()",Pattern.compile("\\bimport\\s*+\\(\\s*+(?!['\"`])[^)]*\\)")),
                Map.entry("fetch()",Pattern.compile("\\bfetch\\s*+\\(\\s*+(?!['\"`])[^)]*\\)")),
                Map.entry("new Worker()",Pattern.compile("\\bnew\\s++(?:Worker|SharedWorker)\\s*+\\(\\s*+(?!['\"`])[^)]*\\)")),
                Map.entry("XMLHttpRequest.open()",Pattern.compile("\\.open\\s*+\\(\\s*+[^,]+,\\s*+(?!['\"`])[^,)]+")));
        for(var operation:dynamicLoads) {
            Matcher match=operation.getValue().matcher(text);
            while(match.find()) {
                if(operation.getKey().equals("fetch()") && datasetBackedFetch(text,match.start())) continue;
                uncertain.add(record(from,"Unresolved JavaScript "+operation.getKey()+" resource URL"));
                break;
            }
        }
        Matcher assignment=Pattern.compile("\\b([\\w$]+)\\.(src|href|action)\\s*=\\s*+(?!['\"`])[^;\\n]+",Pattern.CASE_INSENSITIVE).matcher(text);
        while(assignment.find()) {
            String type=elementTypes.get(assignment.group(1));
            String property=assignment.group(2).toLowerCase(Locale.ROOT);
            if(!loadsResource(type,property) || insideStaticallyDisabledBlock(text,assignment.start())) continue;
            uncertain.add(record(from,"Unresolved JavaScript "+type+"."+property+" resource URL assignment"));
        }
    }
    private boolean datasetBackedFetch(String text,int offset) {
        Matcher call=Pattern.compile("\\bfetch\\s*+\\(\\s*+([\\w$]+)\\s*+\\)").matcher(text);
        call.region(offset,text.length());
        if(!call.lookingAt()) return false;
        String variable=call.group(1);
        Matcher binding=Pattern.compile("\\b(?:const|let|var)\\s+"+Pattern.quote(variable)+"\\s*=\\s*[^;\\n]*?\\.dataset\\.([\\w$]+)").matcher(text);
        return binding.find() && datasetUrlProperties.contains(binding.group(1));
    }
    private static String datasetProperty(String name) {
        StringBuilder result=new StringBuilder(); boolean uppercase=false;
        for(char c:name.toCharArray()) { if(c=='-') uppercase=true; else { result.append(uppercase?Character.toUpperCase(c):c); uppercase=false; } }
        return result.toString();
    }
    private static Map<String,String> elementTypes(String text) {
        Map<String,String> result=new java.util.HashMap<>();
        Matcher created=Pattern.compile("(?:\\b(?:const|let|var)\\s+|[,;]\\s*)([\\w$]+)\\s*=\\s*document\\.createElement\\(\\s*(['\"])([a-z][\\w-]*)\\2\\s*\\)",Pattern.CASE_INSENSITIVE).matcher(text);
        while(created.find()) result.put(created.group(1),created.group(3).toLowerCase(Locale.ROOT));
        Matcher queried=Pattern.compile("\\b(?:const|let|var)\\s+([\\w$]+)\\s*=\\s*document\\.(?:querySelector|querySelectorAll)\\(\\s*(['\"])([a-z][\\w-]*)(?:[.#\\[][^'\"]*)?\\2",Pattern.CASE_INSENSITIVE).matcher(text);
        while(queried.find()) result.put(queried.group(1),queried.group(3).toLowerCase(Locale.ROOT));
        return result;
    }
    private static boolean loadsResource(String element,String property) {
        if(element==null) return false;
        return switch(property) {
            case "src" -> Set.of("img","script","iframe","audio","video","source","track","embed","input").contains(element);
            case "href" -> Set.of("link","use","image").contains(element);
            case "action" -> element.equals("form");
            default -> false;
        };
    }
    private static boolean insideStaticallyDisabledBlock(String text,int offset) {
        Matcher disabled=Pattern.compile("\\b(?:const|let|var)\\s+([\\w$]+)\\s*=\\s*false\\b").matcher(text);
        while(disabled.find()) {
            Matcher branch=Pattern.compile("\\bif\\s*\\(\\s*"+Pattern.quote(disabled.group(1))+"\\s*\\)\\s*\\{").matcher(text);
            while(branch.find() && branch.start()<offset) {
                int depth=1;
                for(int i=branch.end();i<text.length();i++) {
                    if(text.charAt(i)=='{') depth++;
                    else if(text.charAt(i)=='}' && --depth==0) { if(offset<i) return true; break; }
                }
            }
        }
        return false;
    }
    private static String first(Matcher m,int... groups){ for(int g:groups){String s=m.group(g);if(s!=null)return s;}return null; }
    private void discover(String from,String raw,String kind) {
        if(raw==null||raw.isBlank()) return; String value=raw.trim();
        try {
            // Browsers accept literal spaces in URL attributes and encode them before
            // requesting; URI requires those spaces to be escaped explicitly.
            URI uri=new URI(value.replace(" ", "%20"));
            if(uri.isAbsolute()||uri.getRawAuthority()!=null||value.startsWith("//")||value.startsWith("data:")) return;
            String decoded=uri.getPath(); if(decoded==null||decoded.isEmpty())return;
            String relative=resolveUrlPath(from,decoded);
            if(relative==null) { missing.add(record(from,"PATH_TRAVERSAL: "+value)); return; }
            Path resolved=root.resolve(relative).normalize();
            if(!resolved.startsWith(root)) { missing.add(record(from,"PATH_TRAVERSAL: "+value)); return; }
            Path safe=safePath(resolved);
            if(safe==null) { missing.add(record(from,"SYMLINK_ESCAPE: "+value)); return; }
            resolved=safe;
            if(decoded.endsWith("/") || Files.isDirectory(resolved)) {
                resolved=resolved.resolve("index.html").normalize();
                if(!resolved.startsWith(root) || safePath(resolved)==null) { missing.add(record(from,"SYMLINK_ESCAPE: "+value)); return; }
            } else if(!Files.isRegularFile(resolved) && extensionless(decoded)) {
                // Resolve only to an existing output file. This supports conventional
                // extensionless page routes without relying on site-specific rewrite rules.
                Path html=root.resolve(relative+".html").normalize();
                Path php=root.resolve(relative+".php").normalize();
                if(safePath(html)!=null && Files.isRegularFile(html)) resolved=html;
                else if(safePath(php)!=null && Files.isRegularFile(php)) resolved=php;
            }
            String rel=rel(resolved);
            references++;
            Entry e=entries.computeIfAbsent(rel,k->new Entry(k,producer(k).equals("website source")?"required-copied-asset":"required-copied-asset",producer(k)));
            if(e.classification.startsWith("unreferenced")) e.classification="required-copied-asset";
            if(!Files.isRegularFile(resolved)) { missing.add(record(from,value)); return; }
            if(!isExplicit(rel) && (rel.toLowerCase(Locale.ROOT).endsWith(".html")||rel.toLowerCase(Locale.ROOT).endsWith(".css")||rel.toLowerCase(Locale.ROOT).endsWith(".js")||rel.toLowerCase(Locale.ROOT).endsWith(".mjs")||rel.toLowerCase(Locale.ROOT).endsWith(".svg"))) pending.add(rel);
        } catch(Exception ex) { uncertain.add(record(from,"Unresolved "+kind+" reference: "+value)); }
    }
    private String resolveUrlPath(String from,String decoded) {
        ArrayDeque<String> parts=new ArrayDeque<>();
        if(!decoded.startsWith("/")) {
            Path parent=Path.of(from).getParent();
            if(parent!=null) for(Path p:parent) if(!p.toString().isEmpty()) parts.addLast(p.toString());
        }
        for(String part:decoded.split("/",-1)) {
            if(part.isEmpty()||part.equals(".")) continue;
            if(part.equals("..")) { if(!parts.isEmpty()) parts.removeLast(); }
            else parts.addLast(part);
        }
        return String.join("/",parts);
    }
    private Path safePath(Path candidate) throws IOException {
        Path normalized=candidate.toAbsolutePath().normalize();
        if(!normalized.startsWith(root)) return null;
        Path realRoot=root.toRealPath();
        Path current=root;
        for(Path part:root.relativize(normalized)) {
            current=current.resolve(part);
            if(Files.exists(current,LinkOption.NOFOLLOW_LINKS)) {
                Path real=current.toRealPath();
                if(!real.startsWith(realRoot)) return null;
            }
        }
        return normalized;
    }
    private static boolean extensionless(String path) {
        int slash=path.lastIndexOf('/'), dot=path.lastIndexOf('.');
        return dot<=slash;
    }
    private static void sortAndDeduplicate(List<Map<String,String>> list,String key) {
        list.sort(Comparator.comparing(m->m.get("from")+"\0"+m.get(key)));
        for(int i=list.size()-1;i>0;i--) if(list.get(i).equals(list.get(i-1))) list.remove(i);
    }
    private String producer(String rel) {
        Path p=root.resolve(rel); if(GENERATED.contains(rel)) return "CMS generated artifact";
        if(Files.exists(shared.resolve(rel))) return "CMS page/ resource";
        if(Files.exists(source.resolve(rel))) return "website source";
        return "unknown or generated during build";
    }
    private void detectCollisions(Path indexXml) throws IOException {
        Set<String> indexedPages=new LinkedHashSet<>(parsePages(indexXml));
        Set<String> paths=new LinkedHashSet<>(GENERATED);
        paths.addAll(indexedPages);
        if(Files.isDirectory(shared)) try(var sharedPaths=Files.walk(shared)) { sharedPaths.filter(Files::isRegularFile).forEach(p->paths.add(shared.relativize(p).toString().replace('\\','/'))); }
        for(String s:paths) if(Files.exists(source.resolve(s)) && (GENERATED.contains(s)||indexedPages.contains(s)||Files.exists(shared.resolve(s)))) {
            String fact;
            if(indexedPages.contains(s)) fact="expected generated-page overwrite";
            else if(Files.isRegularFile(shared.resolve(s))) fact=Files.mismatch(source.resolve(s),shared.resolve(s))==-1
                    ? "source and CMS resource are byte-identical"
                    : "source differs from CMS resource; CMS resource overwrites website source";
            else fact="expected CMS-generated artifact overwrite";
            collisions.add(Map.of("path",s,"source","website source","output","CMS generated output","fact",fact));
        }
    }
    private static List<String> parsePages(Path index) throws IOException {
        try { var doc=secureFactory().newDocumentBuilder().parse(index.toFile()); var nodes=doc.getElementsByTagName("page"); List<String> out=new ArrayList<>(); for(int i=0;i<nodes.getLength();i++){Element e=(Element)nodes.item(i);if(e.hasAttribute("link"))out.add(e.getAttribute("link"));} return out; }
        catch(Exception e){throw new IOException("Could not read publication roots from index.xml",e);}
    }
    private static DocumentBuilderFactory secureFactory() throws Exception { var f=DocumentBuilderFactory.newInstance(); f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true); f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true); return f; }
    private static String normalizeManifestPath(String p){ try{Path x=Path.of(p).normalize();if(x.isAbsolute()||x.startsWith(".."))return null;return x.toString().replace('\\','/');}catch(Exception e){return null;} }
    private String rel(Path p){return root.relativize(p.toAbsolutePath().normalize()).toString().replace('\\','/');}
    private static Map<String,String> record(String from,String detail){return Map.of("from",from,"detail",detail);}
    private String json(){
        StringBuilder b=new StringBuilder("{\n  \"schemaVersion\": 2,\n  \"semantics\": {\"required\": \"Reachable from a declared publication root; not a selective-copy instruction\", \"unreferenced-candidate\": \"Not discovered by supported analysis; never automatically safe to remove\", \"uncertain\": \"Heuristic could not resolve a possible dependency\"},\n  \"publishingIncludes\": ").append(includeArray()).append(",\n  \"files\": [\n");
        List<Entry> list=new ArrayList<>(entries.values()); for(int i=0;i<list.size();i++){
            Entry e=list.get(i); b.append("    {\"path\":\"").append(esc(e.path)).append("\",\"classification\":\"").append(esc(e.classification)).append("\",\"producer\":\"").append(esc(e.producer)).append("\",\"root\":").append(e.root);
            if(!e.includeOrigins.isEmpty()) b.append(",\"includeOrigins\":").append(stringArray(e.includeOrigins));
            b.append("}").append(i+1<list.size()?",":"").append('\n');
        }
        b.append("  ],\n  \"missingReferences\": ").append(array(missing)).append(",\n  \"uncertainDependencies\": ").append(array(uncertain)).append(",\n  \"collisions\": ").append(array(collisions)).append("\n}\n"); return b.toString();
    }
    private String includeArray() {
        List<Map<String,String>> records=new ArrayList<>();
        for(IncludeResult include:publishingIncludes.values()) {
            Map<String,String> record=new TreeMap<>(); record.put("path",include.path); record.put("status",include.status);
            if(include.detail!=null) record.put("detail",include.detail);
            records.add(record);
        }
        return array(records);
    }
    private static String array(List<Map<String,String>> items){StringBuilder b=new StringBuilder("[");for(int i=0;i<items.size();i++){if(i>0)b.append(',');b.append('{');int n=0;for(var entry:new TreeMap<>(items.get(i)).entrySet()){if(n++>0)b.append(',');b.append('\"').append(esc(entry.getKey())).append("\":\"").append(esc(entry.getValue())).append('\"');}b.append('}');}return b.append(']').toString();}
    private static String stringArray(Set<String> strings){StringBuilder b=new StringBuilder("[");int i=0;for(String s:strings){if(i++>0)b.append(',');b.append('\"').append(esc(s)).append('\"');}return b.append(']').toString();}
    private static String esc(String s){return s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r").replace("\t","\\t");}
    private void print(Path report){
        long required=entries.values().stream().filter(e->e.classification.startsWith("required")).count();
        long candidates=entries.values().stream().filter(e->e.classification.startsWith("unreferenced")).count();
        System.out.println();
        System.out.println("=== PublishingAnalysis ===");
        System.out.println("Required files: "+required+" (roots: "+roots.size()+", discovered references: "+references+")");
        long explicit=entries.values().stream().filter(e->!e.includeOrigins.isEmpty()).count();
        System.out.println("Publishing includes: "+publishingIncludes.size()+" (explicit files: "+explicit+")");
        System.out.println("Unreferenced candidates: "+candidates);
        findingCount("Missing references",missing.size());
        findingCount("Uncertain dependencies",uncertain.size());
        findingCount("Source/destination collisions",collisions.size());
        for(IncludeResult include:publishingIncludes.values()) if(!include.status.equals("included"))
            System.out.println("WARNING: Publishing include "+includeConsoleName(include.path)+": "+include.detail);
        System.out.println("NOTICE: Unreferenced candidates are not automatically safe to remove.");
        System.out.println("PublishingAnalysis => build/publishing-manifest.json");
    }
    private static void findingCount(String label,int count){
        System.out.println((count>0?"WARNING: ":"")+label+": "+count);
    }
    private static String includeConsoleName(String path) {
        if(path.isEmpty() || path.equals("(empty)")) return "(empty)";
        if(path.startsWith("/") || path.startsWith("\\\\") || path.matches("^[A-Za-z]:.*")) return "(absolute path)";
        return path;
    }
}
