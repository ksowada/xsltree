package eu.ardoid.cms;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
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
    private static final Pattern HTML_ATTR = Pattern.compile("(?is)(srcset|src|href|poster|data|xlink:href)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");
    private static final Pattern JS_CALL_REF = Pattern.compile("(?s)(?:\\bfetch\\s*\\(|\\bimport\\s*\\(|\\bnew\\s+(?:Worker|SharedWorker)\\s*\\()\\s*(['\"])([^'\"]+)\\1");
    private static final Pattern JS_IMPORT_REF = Pattern.compile("(?s)\\bimport\\s+[^;]*?\\bfrom\\s*(['\"])([^'\"]+)\\1");
    private static final Set<String> GENERATED = Set.of("index.json", "keywords-data.js", "keywords.json", "sitemap.xml", "timestamps.xml", "image-dimensions.xml", "temp.xml", "sitemap/index.html");
    private final Path root;
    private final Path output;
    private final Path source;
    private final Path shared;
    private final Map<String, Entry> entries = new TreeMap<>();
    private final Set<String> roots = new LinkedHashSet<>();
    private final Set<String> visited = new LinkedHashSet<>();
    private final ArrayDeque<String> pending = new ArrayDeque<>();
    private final List<Map<String, String>> missing = new ArrayList<>(), uncertain = new ArrayList<>(), collisions = new ArrayList<>();
    private int references;

    private static final class Entry {
        final String path; String classification; String producer; boolean root;
        Entry(String path, String classification, String producer) { this.path=path; this.classification=classification; this.producer=producer; }
    }
    private PublishingAnalysis(Path source, Path output, Path shared) {
        this.output=output.toAbsolutePath().normalize(); this.root=this.output; this.source=source.toAbsolutePath().normalize(); this.shared=shared.toAbsolutePath().normalize();
    }

    /** Analyze completed output and write a deterministic JSON manifest beside dest/. */
    public static Path report(Path indexXml, Path outputDir, Path sharedPageDir) throws IOException {
        PublishingAnalysis analysis = new PublishingAnalysis(indexXml.toAbsolutePath().normalize().getParent(), outputDir, sharedPageDir);
        analysis.run(indexXml);
        Path report = outputDir.toAbsolutePath().normalize().getParent().resolve("dest-publishing-manifest.json");
        Files.writeString(report, analysis.json(), StandardCharsets.UTF_8);
        analysis.print(report);
        return report;
    }

    private void run(Path indexXml) throws IOException {
        for (String path : parsePages(indexXml)) addRoot(path, "required-generated-page", "index.xml page link");
        for (String path : GENERATED) addRoot(path, "required-cms-artifact", "CMS generated artifact");
        // Shared page resources are an explicit known CMS runtime set, preserving all existing shared behavior.
        if (Files.isDirectory(shared)) try (var paths=Files.walk(shared)) {
            paths.filter(Files::isRegularFile).sorted().forEach(p -> addRoot(shared.relativize(p).toString().replace('\\','/'), "required-cms-resource", "CMS page/ resource"));
        }
        // Generated sitemap markup uses the site logo even where no indexed page body mentions it.
        try {
            var doc=secureFactory().newDocumentBuilder().parse(indexXml.toFile());
            var logos=doc.getElementsByTagName("logo");
            if(logos.getLength()>0 && !logos.item(0).getTextContent().isBlank()) discover("sitemap/index.html", logos.item(0).getTextContent().trim(), "index.xml all/logo");
            var pages=doc.getElementsByTagName("page");
            for(int i=0;i<pages.getLength();i++) {
                Element e=(Element)pages.item(i);
                for(String attr:List.of("img","imgsmall")) if(e.hasAttribute(attr)&&!e.getAttribute(attr).isBlank()) discover("sitemap/index.html",e.getAttribute(attr),"index.xml page/@"+attr);
            }
        } catch(Exception e) { uncertain.add(record("index.xml","Could not parse generated sitemap image metadata: "+e.getMessage())); }
        while(!pending.isEmpty()) scan(pending.removeFirst());
        detectCollisions(indexXml);
        try(var paths=Files.walk(root)) { for(Path p:paths.filter(Files::isRegularFile).sorted().toList()) {
            String rel=rel(p); entries.computeIfAbsent(rel, k -> new Entry(k,"unreferenced-candidate",producer(k)));
        }}
        for(Entry e:entries.values()) if(e.path.toLowerCase(Locale.ROOT).endsWith(".php")) uncertain.add(record(e.path,"PHP/server-side route or runtime dependency requires review"));
        for(Entry e:entries.values()) if(e.classification.equals("unreferenced-candidate") && dynamicRisk()) e.classification="unreferenced-candidate-review-required";
        missing.sort(Comparator.comparing(m->m.get("from")+"\0"+m.get("url")));
        uncertain.sort(Comparator.comparing(m->m.get("from")+"\0"+m.get("reason")));
        collisions.sort(Comparator.comparing(m->m.get("path")));
    }

    private boolean dynamicRisk() { return !uncertain.isEmpty(); }
    private void addRoot(String path,String type,String producer) {
        String clean=normalizeManifestPath(path); if(clean==null) { uncertain.add(record("index.xml","Unsafe publication root: "+path)); return; }
        roots.add(clean); Entry e=entries.computeIfAbsent(clean,k->new Entry(k,type,producer)); e.classification=type; e.producer=producer; e.root=true;
        if(Files.isRegularFile(root.resolve(clean))) pending.add(clean); else missing.add(record("index.xml",clean));
    }
    private void scan(String rel) throws IOException {
        if(!visited.add(rel)) return;
        Path file=root.resolve(rel); if(!Files.isRegularFile(file)) return;
        String lower=rel.toLowerCase(Locale.ROOT);
        if(lower.endsWith(".html")||lower.endsWith(".htm")||lower.endsWith(".svg")) scanHtml(rel,Files.readString(file));
        else if(lower.endsWith(".css")) scanCss(rel,Files.readString(file));
        else if(lower.endsWith(".js")||lower.endsWith(".mjs")) scanJs(rel,Files.readString(file));
    }
    private void scanHtml(String from,String text) throws IOException {
        new ParserDelegator().parse(new StringReader(text),new HTMLEditorKit.ParserCallback(){
            private void attrs(MutableAttributeSet a) { for(String key:List.of("src","href","poster","data","xlink:href")) { Object v=a.getAttribute(HTML.getAttributeKey(key)); if(v!=null) discover(from,v.toString(),"HTML "+key); }
                Object ss=a.getAttribute(HTML.getAttributeKey("srcset")); if(ss!=null) for(String v:ss.toString().split(",")) { String u=v.trim().split("\\s+",2)[0]; discover(from,u,"HTML srcset"); }
            }
            @Override public void handleStartTag(HTML.Tag t,MutableAttributeSet a,int pos){attrs(a);}
            @Override public void handleSimpleTag(HTML.Tag t,MutableAttributeSet a,int pos){attrs(a);}
        },true);
        // The JDK HTML parser omits some newer or unknown attributes, so supplement it with a bounded tag scan.
        Matcher tags=HTML_TAG.matcher(text);
        while(tags.find()) { Matcher attrs=HTML_ATTR.matcher(tags.group(1)); while(attrs.find()) {
            String value=attrs.group(2)!=null?attrs.group(2):attrs.group(3)!=null?attrs.group(3):attrs.group(4);
            if(attrs.group(1).equalsIgnoreCase("srcset")) for(String item:value.split(",")) discover(from,item.trim().split("\\s+",2)[0],"HTML srcset");
            else discover(from,value,"HTML "+attrs.group(1));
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
        for(Pattern pattern:List.of(JS_CALL_REF,JS_IMPORT_REF)) { Matcher m=pattern.matcher(text); while(m.find()) discover(from,m.group(2),"JavaScript literal reference"); }
        if(Pattern.compile("(?s)(?:fetch|import|Worker|SharedWorker|setAttribute|\\.src|\\.href)\\s*(?:\\(|=)[^;\\n]*(?:\\+|\\$\\{|[A-Za-z_$][\\w$]*\\s*\\))").matcher(text).find()) uncertain.add(record(from,"Computed or dynamic JavaScript resource path"));
    }
    private static String first(Matcher m,int... groups){ for(int g:groups){String s=m.group(g);if(s!=null)return s;}return null; }
    private void discover(String from,String raw,String kind) {
        if(raw==null||raw.isBlank()) return; String value=raw.trim();
        try {
            URI uri=URI.create(value);
            if(uri.isAbsolute()||uri.getRawAuthority()!=null||value.startsWith("//")||value.startsWith("data:")) return;
            String p=uri.getPath(); if(p==null||p.isEmpty())return;
            String decoded=p; // URI.getPath decodes percent-encoded octets without treating plus as space.
            Path base=Path.of(from).getParent(); if(base==null)base=Path.of("");
            Path resolved=(decoded.startsWith("/")?root.resolve(decoded.substring(1)):root.resolve(base).resolve(decoded)).normalize();
            if(!resolved.startsWith(root)) { missing.add(record(from,"PATH_TRAVERSAL: "+value)); return; }
            if(decoded.endsWith("/")) resolved=resolved.resolve("index.html").normalize();
            String rel=rel(resolved);
            if(Files.exists(resolved)||Files.isSymbolicLink(resolved)) {
                Path real=resolved.toRealPath(); if(!real.startsWith(root.toRealPath())) { missing.add(record(from,"SYMLINK_ESCAPE: "+value)); return; }
            }
            references++;
            Entry e=entries.computeIfAbsent(rel,k->new Entry(k,producer(k).equals("website source")?"required-copied-asset":"required-copied-asset",producer(k)));
            if(e.classification.startsWith("unreferenced")) e.classification="required-copied-asset";
            if(!Files.isRegularFile(resolved)) { missing.add(record(from,value)); return; }
            if(rel.toLowerCase(Locale.ROOT).endsWith(".html")||rel.toLowerCase(Locale.ROOT).endsWith(".css")||rel.toLowerCase(Locale.ROOT).endsWith(".js")||rel.toLowerCase(Locale.ROOT).endsWith(".mjs")||rel.toLowerCase(Locale.ROOT).endsWith(".svg")) pending.add(rel);
        } catch(Exception ex) { uncertain.add(record(from,"Unresolved "+kind+" reference: "+value)); }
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
        for(String s:paths) if(Files.exists(source.resolve(s)) && (GENERATED.contains(s)||indexedPages.contains(s)||Files.exists(shared.resolve(s)))) collisions.add(Map.of("path",s,"source","website source","output","CMS generated output","fact","destination path was overwritten during generation"));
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
        StringBuilder b=new StringBuilder("{\n  \"schemaVersion\": 1,\n  \"semantics\": {\"required\": \"Reachable from a declared publication root; not a selective-copy instruction\", \"unreferenced-candidate\": \"Not discovered by supported analysis; never automatically safe to remove\", \"uncertain\": \"Heuristic could not resolve a possible dependency\"},\n  \"files\": [\n");
        List<Entry> list=new ArrayList<>(entries.values()); for(int i=0;i<list.size();i++){Entry e=list.get(i);b.append("    {\"path\":\"").append(esc(e.path)).append("\",\"classification\":\"").append(esc(e.classification)).append("\",\"producer\":\"").append(esc(e.producer)).append("\",\"root\":").append(e.root).append("}").append(i+1<list.size()?",":"").append('\n');}
        b.append("  ],\n  \"missingReferences\": ").append(array(missing)).append(",\n  \"uncertainDependencies\": ").append(array(uncertain)).append(",\n  \"collisions\": ").append(array(collisions)).append("\n}\n"); return b.toString();
    }
    private static String array(List<Map<String,String>> items){StringBuilder b=new StringBuilder("[");for(int i=0;i<items.size();i++){if(i>0)b.append(',');b.append('{');int n=0;for(var entry:new TreeMap<>(items.get(i)).entrySet()){if(n++>0)b.append(',');b.append('\"').append(esc(entry.getKey())).append("\":\"").append(esc(entry.getValue())).append('\"');}b.append('}');}return b.append(']').toString();}
    private static String esc(String s){return s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r").replace("\t","\\t");}
    private void print(Path report){
        long required=entries.values().stream().filter(e->e.classification.startsWith("required")).count();
        long candidates=entries.values().stream().filter(e->e.classification.startsWith("unreferenced")).count();
        System.out.println();
        System.out.println("=== PublishingAnalysis ===");
        System.out.println("Required files: "+required+" (roots: "+roots.size()+", discovered references: "+references+")");
        System.out.println("Unreferenced candidates: "+candidates);
        findingCount("Missing references",missing.size());
        findingCount("Uncertain dependencies",uncertain.size());
        findingCount("Source/destination collisions",collisions.size());
        System.out.println("NOTICE: Unreferenced candidates are not automatically safe to remove.");
        System.out.println("PublishingAnalysis => "+report.getFileName());
        System.out.println();
    }
    private static void findingCount(String label,int count){
        System.out.println((count>0?"WARNING: ":"")+label+": "+count);
    }
}
