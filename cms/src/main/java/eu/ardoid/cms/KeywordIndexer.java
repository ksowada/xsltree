package eu.ardoid.cms;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Indexes keyword spans across all pages and precomputes related topics,
 * calculator directories, and definitive describing pages for popups.
 */
public class KeywordIndexer {

    public static class PageMeta {
        public String link = "";
        public String title = "";
        public String description = "";
        public String img = "";
        public String imgsmall = "";
        public String breadcrumbs = "";
        public String topCategory = "";
        public Set<String> keywords = new LinkedHashSet<>();
        public Map<String, String> keywordAnchors = new LinkedHashMap<>();
    }

    public static class DescribingPage {
        public String pageLink;
        public String anchorId;
        public String title;
        public String breadcrumbs;
        public String description;
        public String topCategory;

        public DescribingPage(String pageLink, String anchorId, String title, String breadcrumbs, String description, String topCategory) {
            this.pageLink = pageLink;
            this.anchorId = anchorId;
            this.title = title;
            this.breadcrumbs = breadcrumbs;
            this.description = description;
            this.topCategory = topCategory;
        }
    }

    public static class KeywordEntry {
        public String keyword;
        public String category; // topic, function, object
        public String toolType = null; // "rechner", "diagramm", or null
        public int mentionsCount = 0;
        public List<DescribingPage> describingPages = new ArrayList<>();

        public KeywordEntry(String keyword, String category) {
            this.keyword = keyword;
            this.category = category;
        }
    }

    public static class RelatedPage {
        public String link;
        public String title;
        public String img;
        public String description;
        public List<String> sharedKeywords = new ArrayList<>();
        public double score;
    }

    /** A site-defined page group: pages whose link starts with {@code prefix} are listed under {@code name}. */
    private record PageCategory(String prefix, String name, String color) {}

    /**
     * Keyword rules of one site, read from {@code <all><keywords>} in index.xml. They belong to the site because the
     * CMS is shared: topics and paths of one site have no meaning on another. Without the element all rules are
     * empty, and describing pages are found only through definitions, page titles and links.
     */
    private record KeywordRules(Set<String> stopwords, Map<String, List<String>> topicPages, List<PageCategory> categories) {}

    private static KeywordRules readRules(Document indexXml) throws Exception {
        Set<String> stopwords = new HashSet<>();
        for (Element e : elements(indexXml, "/pages/all/keywords/stopword")) {
            stopwords.add(e.getTextContent().trim().toLowerCase());
        }

        List<PageCategory> categories = new ArrayList<>();
        for (Element e : elements(indexXml, "/pages/all/keywords/category")) {
            String prefix = e.getAttribute("prefix").trim();
            String name = e.getAttribute("name").trim();
            // A blank prefix would silently match every page of the site.
            if (prefix.isEmpty() || name.isEmpty()) {
                System.err.println("WARNING: index.xml: ignored keyword category without prefix or name.");
                continue;
            }
            categories.add(new PageCategory(prefix, name, e.getAttribute("color").trim()));
        }

        Map<String, List<String>> topicPages = new HashMap<>();
        for (Element e : elements(indexXml, "/pages/all/keywords/topic")) {
            String keyword = e.getAttribute("keyword").trim();
            if (keyword.isEmpty()) {
                System.err.println("WARNING: index.xml: ignored keyword topic without keyword.");
                continue;
            }
            // The child is not named <page>, because other stages collect every <page> element of the index.
            List<String> links = topicPages.computeIfAbsent(keyword, k -> new ArrayList<>());
            NodeList pages = e.getElementsByTagName("describedBy");
            for (int i = 0; i < pages.getLength(); i++) {
                links.add(pages.item(i).getTextContent().trim());
            }
        }
        return new KeywordRules(stopwords, topicPages, categories);
    }

    private static List<Element> elements(Document doc, String path) throws Exception {
        NodeList nodes = (NodeList) XPathFactory.newInstance().newXPath().evaluate(path, doc, XPathConstants.NODESET);
        List<Element> result = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            result.add((Element) nodes.item(i));
        }
        return result;
    }

    /** Report describing pages missing from the index, for example after a page was moved; they are skipped. */
    private static void warnAboutUnknownPages(KeywordRules rules, Map<String, PageMeta> pagesMap) {
        for (Map.Entry<String, List<String>> topic : new TreeMap<>(rules.topicPages()).entrySet()) {
            for (String link : topic.getValue()) {
                if (!pagesMap.containsKey(link)) {
                    System.err.println("WARNING: index.xml: keyword topic \"" + topic.getKey() + "\" names a page that is not indexed: " + link);
                }
            }
        }
    }

    /**
     * Run indexing process.
     *
     * @param indexXmlFile The content/index.xml file
     * @param outputDir The dest directory containing generated HTML pages
     */
    public static void index(File indexXmlFile, File outputDir) throws IOException {
        System.out.println();
        System.out.println("=== KeywordIndexer ===");
        try {
            Document indexXml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(indexXmlFile);
            boolean english = isEnglish(indexXml);
            KeywordRules rules = readRules(indexXml);
            Map<String, PageMeta> pagesMap = parseIndexXml(indexXml, rules.categories());
            System.out.println("Pages: " + pagesMap.size());
            warnAboutUnknownPages(rules, pagesMap);

            Map<String, KeywordEntry> keywordIndex = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

            // 1. Scan all HTML files in outputDir for keywords (including calculator & diagram spans)
            scanHtmlFiles(outputDir, pagesMap, keywordIndex, rules.stopwords());

            // 2. Resolve describing pages for each topic/object keyword
            resolveDescribingPages(pagesMap, keywordIndex, rules.topicPages());

            System.out.println("Keywords: " + keywordIndex.size());

            // 4. Compute related topics for each page
            Map<String, List<RelatedPage>> relatedMap = computeRelatedPages(pagesMap);

            // 5. Export to JS and JSON
            String jsContent = generateKeywordsDataJs(keywordIndex, relatedMap, rules.categories(), english);
            File jsOut = new File(outputDir, "keywords-data.js");
            Files.writeString(jsOut.toPath(), jsContent, StandardCharsets.UTF_8);
            System.out.println("KeywordIndexer => dest/keywords-data.js");

            String jsonContent = generateKeywordsJson(keywordIndex, relatedMap, rules.categories(), english);
            File jsonOut = new File(outputDir, "keywords.json");
            Files.writeString(jsonOut.toPath(), jsonContent, StandardCharsets.UTF_8);
            System.out.println("KeywordIndexer => dest/keywords.json");
        } catch (Exception e) {
            throw new IOException("Failed to generate keyword index: " + e.getMessage(), e);
        }
    }

    /** Same rule as $englishLabels in util.xsl: labels are German unless the site's locale is English. */
    private static boolean isEnglish(Document indexXml) throws Exception {
        String locale = XPathFactory.newInstance().newXPath().evaluate("normalize-space(/pages/all/locale)", indexXml);
        return locale.matches("(?i)en([_-].*)?");
    }

    /** Translate the generic groups only on output; the related-topics logic compares the German names. */
    private static String topCategoryLabel(String topCategory, boolean english) {
        if (!english) return topCategory;
        return switch (topCategory) {
            case "Rechtliches" -> "Legal";
            case "Allgemein" -> "General";
            default -> topCategory;
        };
    }

    private static Map<String, PageMeta> parseIndexXml(Document doc, List<PageCategory> categories) {
        Map<String, PageMeta> map = new LinkedHashMap<>();
        doc.getDocumentElement().normalize();

        Element root = doc.getDocumentElement();
        NodeList childNodes = root.getChildNodes();
        for (int i = 0; i < childNodes.getLength(); i++) {
            Node n = childNodes.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && "page".equals(n.getNodeName())) {
                traversePages((Element) n, "", map, categories);
            }
        }
        return map;
    }

    private static void traversePages(Element pageElem, String parentBreadcrumb, Map<String, PageMeta> map, List<PageCategory> categories) {
        String link = pageElem.getAttribute("link").trim();
        String title = pageElem.getAttribute("title").trim();
        String desc = pageElem.getAttribute("description").trim();
        String img = pageElem.getAttribute("img").trim();
        String imgsmall = pageElem.getAttribute("imgsmall").trim();

        if (link.isEmpty()) {
            return;
        }

        if (link.startsWith("/")) {
            link = link.substring(1);
        }

        String breadcrumb = parentBreadcrumb.isEmpty() ? title : parentBreadcrumb + " > " + title;
        String topCategory = determineTopCategory(link, categories);

        PageMeta meta = new PageMeta();
        meta.link = link;
        meta.title = title;
        meta.description = desc;
        meta.img = img;
        meta.imgsmall = imgsmall;
        meta.breadcrumbs = breadcrumb;
        meta.topCategory = topCategory;

        map.put(link, meta);

        NodeList children = pageElem.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node n = children.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && "page".equals(n.getNodeName())) {
                traversePages((Element) n, breadcrumb, map, categories);
            }
        }
    }

    /** The first matching site category wins; the legal group is a CMS default because it controls related topics. */
    private static String determineTopCategory(String link, List<PageCategory> categories) {
        for (PageCategory category : categories) {
            if (link.startsWith(category.prefix())) {
                return category.name();
            }
        }
        if (link.startsWith("impressum/") || link.startsWith("datenschutz/") || link.startsWith("contact/")) {
            return "Rechtliches";
        }
        return "Allgemein";
    }

    private static void scanHtmlFiles(File outputDir, Map<String, PageMeta> pagesMap, Map<String, KeywordEntry> keywordIndex, Set<String> stopwords) {
        Pattern spanPattern = Pattern.compile("<span\\b([^>]*?)>(.*?)</span>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        Pattern attrKeyword = Pattern.compile("keyword=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
        Pattern attrCategory = Pattern.compile("category=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
        Pattern attrType = Pattern.compile("type=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
        Pattern attrId = Pattern.compile("id=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
        Pattern attrDef = Pattern.compile("\\bdef=[\"']true[\"']", Pattern.CASE_INSENSITIVE);
        Pattern anyKwIdPattern = Pattern.compile("id=[\"'](kw-([a-z0-9_-]+))[\"']", Pattern.CASE_INSENSITIVE);

        for (Map.Entry<String, PageMeta> entry : pagesMap.entrySet()) {
            String relLink = entry.getKey();
            PageMeta meta = entry.getValue();

            File htmlFile = new File(outputDir, relLink);
            if (!htmlFile.exists() || !htmlFile.isFile()) {
                continue;
            }

            try {
                String html = Files.readString(htmlFile.toPath(), StandardCharsets.UTF_8);

                // Scan all elements with id="kw-..." for anchor mapping
                Matcher mKwIds = anyKwIdPattern.matcher(html);
                while (mKwIds.find()) {
                    String fullId = mKwIds.group(1);
                    String slugKey = mKwIds.group(2).replaceAll("-\\d+$", "").replace("-", "").toLowerCase();
                    meta.keywordAnchors.putIfAbsent(slugKey, fullId);
                }

                // Scan for keyword spans
                Matcher m = spanPattern.matcher(html);
                while (m.find()) {
                    String attrs = m.group(1);
                    Matcher mKw = attrKeyword.matcher(attrs);
                    if (!mKw.find()) {
                        continue;
                    }
                    String kw = mKw.group(1).trim();
                    if (kw.isEmpty() || stopwords.contains(kw.toLowerCase())) {
                        continue;
                    }

                    Matcher mId = attrId.matcher(attrs);
                    String spanId = mId.find() ? mId.group(1) : "";
                    if (!spanId.isEmpty()) {
                        meta.keywordAnchors.putIfAbsent(kw.toLowerCase(), spanId);
                        meta.keywordAnchors.putIfAbsent(sanitizeSlug(kw).replace("-", "").toLowerCase(), spanId);
                    }

                    Matcher mCat = attrCategory.matcher(attrs);
                    String cat = mCat.find() ? mCat.group(1).trim().toLowerCase() : "topic";
                    if (!cat.equals("function") && !cat.equals("object")) {
                        cat = "topic";
                    }

                    Matcher mType = attrType.matcher(attrs);
                    String typeVal = mType.find() ? mType.group(1).trim().toLowerCase() : null;

                    meta.keywords.add(kw);

                    KeywordEntry kwEntry = keywordIndex.get(kw);
                    if (kwEntry == null) {
                        kwEntry = new KeywordEntry(kw, cat);
                        keywordIndex.put(kw, kwEntry);
                    } else if ("function".equals(cat)) {
                        kwEntry.category = "function";
                    }
                    kwEntry.mentionsCount++;

                    if ("function".equals(cat)) {
                        if (typeVal != null && !typeVal.isEmpty()) {
                            kwEntry.toolType = typeVal;
                        } else if (kw.toLowerCase().contains("rechner")) {
                            kwEntry.toolType = "rechner";
                        } else if (kw.toLowerCase().contains("diagramm")) {
                            kwEntry.toolType = "diagramm";
                        }
                        // Function spans define the calculator/diagram on this page
                        boolean already = kwEntry.describingPages.stream().anyMatch(dp -> dp.pageLink.equals(relLink));
                        if (!already) {
                            kwEntry.describingPages.add(new DescribingPage(relLink, spanId, meta.title, meta.breadcrumbs, meta.description, meta.topCategory));
                        } else {
                            for (DescribingPage dp : kwEntry.describingPages) {
                                if (dp.pageLink.equals(relLink) && (dp.anchorId == null || dp.anchorId.isEmpty())) {
                                    dp.anchorId = spanId;
                                }
                            }
                        }
                    } else if (attrDef.matcher(attrs).find()) {
                        boolean already = kwEntry.describingPages.stream().anyMatch(dp -> dp.pageLink.equals(relLink));
                        if (!already) {
                            kwEntry.describingPages.add(new DescribingPage(relLink, spanId, meta.title, meta.breadcrumbs, meta.description, meta.topCategory));
                        }
                    }
                }
            } catch (IOException e) {
                String relativeFile = "dest/" + outputDir.toPath().relativize(htmlFile.toPath()).toString().replace('\\', '/');
                System.err.println("WARNING: Failed reading keyword source " + relativeFile + "; keyword coverage may be incomplete: " + e.getMessage());
            }
        }
    }

    private static void resolveDescribingPages(Map<String, PageMeta> pagesMap, Map<String, KeywordEntry> keywordIndex, Map<String, List<String>> topicPages) {
        for (Map.Entry<String, KeywordEntry> e : keywordIndex.entrySet()) {
            String kw = e.getKey();
            KeywordEntry entry = e.getValue();

            // Describing pages named by the site take part before the title and link fallback below.
            List<String> targetPages = topicPages.get(kw);
            if (targetPages != null) {
                for (String pageLink : targetPages) {
                    PageMeta pm = pagesMap.get(pageLink);
                    if (pm != null) {
                        String anchor = findAnchor(pm, kw, entry);
                        boolean exists = entry.describingPages.stream().anyMatch(dp -> dp.pageLink.equals(pageLink));
                        if (!exists) {
                            entry.describingPages.add(new DescribingPage(pageLink, anchor, pm.title, pm.breadcrumbs, pm.description, pm.topCategory));
                        } else {
                            for (DescribingPage dp : entry.describingPages) {
                                if (dp.pageLink.equals(pageLink) && (dp.anchorId == null || dp.anchorId.isEmpty())) {
                                    dp.anchorId = anchor;
                                }
                            }
                        }
                    }
                }
            }

            // Fallback: If no describing page was found, match page titles or links
            if (entry.describingPages.isEmpty()) {
                String kwClean = sanitizeSlug(kw);
                for (PageMeta pm : pagesMap.values()) {
                    String titleSlug = sanitizeSlug(pm.title);
                    String linkSlug = sanitizeSlug(pm.link);
                    if (titleSlug.contains(kwClean) || linkSlug.contains(kwClean)) {
                        String anchor = findAnchor(pm, kw, entry);
                        entry.describingPages.add(new DescribingPage(pm.link, anchor, pm.title, pm.breadcrumbs, pm.description, pm.topCategory));
                        break;
                    }
                }
            }
        }
    }

    private static String findAnchor(PageMeta pm, String kw, KeywordEntry entry) {
        if (pm.keywordAnchors == null || pm.keywordAnchors.isEmpty()) {
            return "";
        }
        String cleanKw = sanitizeSlug(kw).replace("-", "").toLowerCase();
        String direct = pm.keywordAnchors.get(cleanKw);
        if (direct != null && !direct.isEmpty()) {
            return direct;
        }
        String lowerKw = kw.toLowerCase();
        direct = pm.keywordAnchors.get(lowerKw);
        if (direct != null && !direct.isEmpty()) {
            return direct;
        }
        for (Map.Entry<String, String> e : pm.keywordAnchors.entrySet()) {
            if (e.getKey().contains(cleanKw) || cleanKw.contains(e.getKey())) {
                return e.getValue();
            }
        }
        return "";
    }

    private static Map<String, List<RelatedPage>> computeRelatedPages(Map<String, PageMeta> pagesMap) {
        Map<String, List<RelatedPage>> result = new LinkedHashMap<>();
        List<PageMeta> allPages = new ArrayList<>(pagesMap.values());

        for (PageMeta page : allPages) {
            if (page.keywords.isEmpty() || page.link.equals("404.html") || page.topCategory.equals("Rechtliches")) {
                result.put(page.link, Collections.emptyList());
                continue;
            }

            List<RelatedPage> candidates = new ArrayList<>();

            for (PageMeta other : allPages) {
                if (other.link.equals(page.link) || other.keywords.isEmpty() || other.topCategory.equals("Rechtliches")) {
                    continue;
                }

                Set<String> intersection = new LinkedHashSet<>(page.keywords);
                intersection.retainAll(other.keywords);

                if (intersection.isEmpty()) {
                    continue;
                }

                Set<String> union = new HashSet<>(page.keywords);
                union.addAll(other.keywords);
                double jaccard = (double) intersection.size() / (double) union.size();
                double score = (intersection.size() * 1.5) + jaccard;

                RelatedPage rp = new RelatedPage();
                rp.link = other.link;
                rp.title = other.title;
                rp.img = !other.imgsmall.isEmpty() ? other.imgsmall : other.img;
                rp.description = other.description;
                rp.sharedKeywords = new ArrayList<>(intersection);
                rp.score = score;
                candidates.add(rp);
            }

            candidates.sort((a, b) -> Double.compare(b.score, a.score));
            int limit = Math.min(candidates.size(), 4);
            result.put(page.link, candidates.subList(0, limit));
        }

        return result;
    }

    private static String generateKeywordsDataJs(Map<String, KeywordEntry> keywordIndex, Map<String, List<RelatedPage>> relatedMap, List<PageCategory> pageCategories, boolean english) {
        StringBuilder sb = new StringBuilder();
        sb.append("// Auto-generated by KeywordIndexer. Do not edit directly.\n");
        sb.append("const KEYWORDS_DATA = {\n");

        sb.append("  categories: {\n");
        sb.append("    topic: { label: '" + (english ? "Topic" : "Thema") + "', color: '#0284c7', bg: '#f0f9ff', border: '#bae6fd' },\n");
        sb.append("    function: { label: '" + (english ? "Calculators & Tools" : "Rechner & Tools") + "', color: '#7c3aed', bg: '#faf5ff', border: '#e9d5ff' },\n");
        sb.append("    object: { label: '" + (english ? "Component & Physics" : "Bauteil & Physik") + "', color: '#059669', bg: '#f0fdf4', border: '#a7f3d0' }\n");
        sb.append("  },\n");
        appendPageCategories(sb, "pageCategories", "name", "color", pageCategories);

        sb.append("  keywords: {\n");
        int kwCount = 0;
        int totalKw = keywordIndex.size();
        for (Map.Entry<String, KeywordEntry> e : keywordIndex.entrySet()) {
            kwCount++;
            KeywordEntry entry = e.getValue();
            sb.append("    ").append(escapeJsString(entry.keyword)).append(": {\n");
            sb.append("      category: ").append(escapeJsString(entry.category)).append(",\n");
            sb.append("      toolType: ").append(entry.toolType != null ? escapeJsString(entry.toolType) : "null").append(",\n");
            sb.append("      mentionsCount: ").append(entry.mentionsCount).append(",\n");
            sb.append("      describingPages: [\n");
            for (int i = 0; i < entry.describingPages.size(); i++) {
                DescribingPage dp = entry.describingPages.get(i);
                sb.append("        { page: ").append(escapeJsString(dp.pageLink))
                  .append(", anchor: ").append(escapeJsString(dp.anchorId))
                  .append(", title: ").append(escapeJsString(dp.title))
                  .append(", breadcrumbs: ").append(escapeJsString(dp.breadcrumbs))
                  .append(", description: ").append(escapeJsString(dp.description))
                  .append(", topCategory: ").append(escapeJsString(topCategoryLabel(dp.topCategory, english)))
                  .append(" }").append(i < entry.describingPages.size() - 1 ? "," : "").append("\n");
            }
            sb.append("      ]\n");
            sb.append("    }").append(kwCount < totalKw ? "," : "").append("\n");
        }
        sb.append("  },\n");

        sb.append("  related: {\n");
        int relCount = 0;
        int totalRel = relatedMap.size();
        for (Map.Entry<String, List<RelatedPage>> e : relatedMap.entrySet()) {
            relCount++;
            String pageLink = e.getKey();
            List<RelatedPage> list = e.getValue();
            sb.append("    ").append(escapeJsString(pageLink)).append(": [\n");
            for (int i = 0; i < list.size(); i++) {
                RelatedPage rp = list.get(i);
                sb.append("      { link: ").append(escapeJsString(rp.link))
                  .append(", title: ").append(escapeJsString(rp.title))
                  .append(", img: ").append(escapeJsString(rp.img))
                  .append(", description: ").append(escapeJsString(rp.description))
                  .append(", shared: [");
                for (int j = 0; j < rp.sharedKeywords.size(); j++) {
                    sb.append(escapeJsString(rp.sharedKeywords.get(j)));
                    if (j < rp.sharedKeywords.size() - 1) sb.append(", ");
                }
                sb.append("] }").append(i < list.size() - 1 ? "," : "").append("\n");
            }
            sb.append("    ]").append(relCount < totalRel ? "," : "").append("\n");
        }
        sb.append("  }\n");
        sb.append("};\n");

        return sb.toString();
    }

    private static String generateKeywordsJson(Map<String, KeywordEntry> keywordIndex, Map<String, List<RelatedPage>> relatedMap, List<PageCategory> pageCategories, boolean english) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"categories\": {\n");
        sb.append("    \"topic\": { \"label\": \"" + (english ? "Topic" : "Thema") + "\", \"color\": \"#0284c7\", \"bg\": \"#f0f9ff\", \"border\": \"#bae6fd\" },\n");
        sb.append("    \"function\": { \"label\": \"" + (english ? "Calculators & Tools" : "Rechner & Tools") + "\", \"color\": \"#7c3aed\", \"bg\": \"#faf5ff\", \"border\": \"#e9d5ff\" },\n");
        sb.append("    \"object\": { \"label\": \"" + (english ? "Component & Physics" : "Bauteil & Physik") + "\", \"color\": \"#059669\", \"bg\": \"#f0fdf4\", \"border\": \"#a7f3d0\" }\n");
        sb.append("  },\n");
        appendPageCategories(sb, "\"pageCategories\"", "\"name\"", "\"color\"", pageCategories);

        sb.append("  \"keywords\": {\n");
        int kwCount = 0;
        int totalKw = keywordIndex.size();
        for (Map.Entry<String, KeywordEntry> e : keywordIndex.entrySet()) {
            kwCount++;
            KeywordEntry entry = e.getValue();
            sb.append("    ").append(escapeJsString(entry.keyword)).append(": {\n");
            sb.append("      \"category\": ").append(escapeJsString(entry.category)).append(",\n");
            sb.append("      \"toolType\": ").append(entry.toolType != null ? escapeJsString(entry.toolType) : "null").append(",\n");
            sb.append("      \"mentionsCount\": ").append(entry.mentionsCount).append(",\n");
            sb.append("      \"describingPages\": [\n");
            for (int i = 0; i < entry.describingPages.size(); i++) {
                DescribingPage dp = entry.describingPages.get(i);
                sb.append("        {\n");
                sb.append("          \"page\": ").append(escapeJsString(dp.pageLink)).append(",\n");
                sb.append("          \"anchor\": ").append(escapeJsString(dp.anchorId)).append(",\n");
                sb.append("          \"title\": ").append(escapeJsString(dp.title)).append(",\n");
                sb.append("          \"breadcrumbs\": ").append(escapeJsString(dp.breadcrumbs)).append(",\n");
                sb.append("          \"description\": ").append(escapeJsString(dp.description)).append(",\n");
                sb.append("          \"topCategory\": ").append(escapeJsString(topCategoryLabel(dp.topCategory, english))).append("\n");
                sb.append("        }").append(i < entry.describingPages.size() - 1 ? "," : "").append("\n");
            }
            sb.append("      ]\n");
            sb.append("    }").append(kwCount < totalKw ? "," : "").append("\n");
        }
        sb.append("  },\n");

        sb.append("  \"related\": {\n");
        int relCount = 0;
        int totalRel = relatedMap.size();
        for (Map.Entry<String, List<RelatedPage>> e : relatedMap.entrySet()) {
            relCount++;
            String pageLink = e.getKey();
            List<RelatedPage> list = e.getValue();
            sb.append("    ").append(escapeJsString(pageLink)).append(": [\n");
            for (int i = 0; i < list.size(); i++) {
                RelatedPage rp = list.get(i);
                sb.append("      {\n");
                sb.append("        \"link\": ").append(escapeJsString(rp.link)).append(",\n");
                sb.append("        \"title\": ").append(escapeJsString(rp.title)).append(",\n");
                sb.append("        \"img\": ").append(escapeJsString(rp.img)).append(",\n");
                sb.append("        \"description\": ").append(escapeJsString(rp.description)).append(",\n");
                sb.append("        \"shared\": [");
                for (int j = 0; j < rp.sharedKeywords.size(); j++) {
                    sb.append(escapeJsString(rp.sharedKeywords.get(j)));
                    if (j < rp.sharedKeywords.size() - 1) sb.append(", ");
                }
                sb.append("]\n");
                sb.append("      }").append(i < list.size() - 1 ? "," : "").append("\n");
            }
            sb.append("    ]").append(relCount < totalRel ? "," : "").append("\n");
        }
        sb.append("  }\n");
        sb.append("}\n");

        return sb.toString();
    }

    /**
     * Write the site's page groups in configured order; keywords.js uses them to sort and color popup groups.
     * Nothing is written without categories, so other sites keep their previous output.
     */
    private static void appendPageCategories(StringBuilder sb, String key, String nameKey, String colorKey, List<PageCategory> categories) {
        if (categories.isEmpty()) return;
        sb.append("  ").append(key).append(": [\n");
        for (int i = 0; i < categories.size(); i++) {
            PageCategory category = categories.get(i);
            sb.append("    { ").append(nameKey).append(": ").append(escapeJsString(category.name()))
              .append(", ").append(colorKey).append(": ").append(escapeJsString(category.color()))
              .append(" }").append(i < categories.size() - 1 ? "," : "").append("\n");
        }
        sb.append("  ],\n");
    }

    private static String escapeJsString(String s) {
        if (s == null) {
            return "\"\"";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < ' ') {
                        String hex = "000" + Integer.toHexString(c);
                        sb.append("\\u").append(hex.substring(hex.length() - 4));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static String sanitizeSlug(String s) {
        if (s == null) return "";
        return s.toLowerCase()
                .replace("ä", "ae")
                .replace("ö", "oe")
                .replace("ü", "ue")
                .replace("ß", "ss")
                .replaceAll("[^a-z0-9_-]", "-")
                .replaceAll("-+", "-")
                .replaceAll("^-|-$", "");
    }
}
