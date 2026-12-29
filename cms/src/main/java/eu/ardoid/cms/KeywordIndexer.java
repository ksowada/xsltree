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

    // Ubiquitous stop-words to exclude from keyword indexing
    private static final Set<String> STOP_KEYWORDS = Set.of(
        "kraftstoff",
        "kraftstoffverbrauch",
        "spritverbrauch",
        "benzinverbrauch",
        "treibstoff"
    );

    // Explicit mapping of canonical keywords to their primary/describing pages
    private static final Map<String, List<String>> TOPIC_DESCRIBING_PAGES = new HashMap<>();
    static {
        // Topics
        TOPIC_DESCRIBING_PAGES.put("Luftwiderstand", List.of("technik/luftwiderstand/index.html", "technik/verluste/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Rollwiderstand", List.of("technik/reifen/index.html", "technik/verluste/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Fahrwiderstand", List.of("technik/verluste/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Schubabschaltung", List.of("fahrweise/gleiten/motorbremse/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Leerlauf", List.of("fahrweise/gleiten/leerlaufgang/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Beschleunigung", List.of("fahrweise/beschleunigen/index.html", "fahrweise/beschleunigen/beschleunigung-diagramm/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Geschwindigkeit", List.of("fahrweise/geschwindigkeit/index.html", "fahrweise/geschwindigkeit/durchschnittstempo/index.html", "fahrweise/geschwindigkeit/weltmit100/index.html", "fahrweise/geschwindigkeit/autobahn/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Vorausschauendes Fahren", List.of("fahrweise/vorausschauend/index.html", "fahrweise/vorausschauend/tempoweitnutzen/index.html", "fahrweise/vorausschauend/ampel/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Verkehrsfluss", List.of("fahrweise/situationen/stau/index.html", "fahrweise/situationen/mitmenschen/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Kaltstart", List.of("fahrweise/situationen/kaltermotor/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Kurzstrecke", List.of("fahrweise/situationen/kurzstrecke/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Rekuperation", List.of("technik/elektroauto/index.html", "technik/bremsen/index.html"));

        // Objects & Physical Variables
        TOPIC_DESCRIBING_PAGES.put("Reifen", List.of("technik/reifen/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Reifendruck", List.of("technik/reifen/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Motor", List.of("technik/motor/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Getriebe", List.of("technik/antrieb/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Klimaanlage", List.of("technik/klimaanlage/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Bremse", List.of("technik/bremsen/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Elektroauto", List.of("technik/elektroauto/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Batterie", List.of("technik/elektroauto/index.html", "technik/kraftstoffe/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Fahrzeuggewicht", List.of("technik/gewicht/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Stromverbraucher", List.of("technik/elektrik/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Verbrauchsanzeige", List.of("fahrweise/verbrauch/verbrauchsanzeige/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Wirkungsgrad", List.of("technik/motor/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Drehmoment", List.of("fahrweise/beschleunigen/beschleunigung-diagramm/index.html"));
        TOPIC_DESCRIBING_PAGES.put("Drehzahl", List.of("fahrweise/beschleunigen/index.html", "technik/motor/index.html"));
        TOPIC_DESCRIBING_PAGES.put("CO2-Ausstoß", List.of("fahrweise/verbrauch/index.html", "technik/elektroauto/index.html"));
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
            Map<String, PageMeta> pagesMap = parseIndexXml(indexXml);
            System.out.println("Pages: " + pagesMap.size());

            Map<String, KeywordEntry> keywordIndex = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

            // 1. Scan all HTML files in outputDir for keywords (including calculator & diagram spans)
            scanHtmlFiles(outputDir, pagesMap, keywordIndex);

            // 2. Resolve describing pages for each topic/object keyword
            resolveDescribingPages(pagesMap, keywordIndex);

            System.out.println("Keywords: " + keywordIndex.size());

            // 4. Compute related topics for each page
            Map<String, List<RelatedPage>> relatedMap = computeRelatedPages(pagesMap);

            // 5. Export to JS and JSON
            String jsContent = generateKeywordsDataJs(keywordIndex, relatedMap, english);
            File jsOut = new File(outputDir, "keywords-data.js");
            Files.writeString(jsOut.toPath(), jsContent, StandardCharsets.UTF_8);
            System.out.println("KeywordIndexer => dest/keywords-data.js");

            String jsonContent = generateKeywordsJson(keywordIndex, relatedMap, english);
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

    private static Map<String, PageMeta> parseIndexXml(Document doc) {
        Map<String, PageMeta> map = new LinkedHashMap<>();
        doc.getDocumentElement().normalize();

        Element root = doc.getDocumentElement();
        NodeList childNodes = root.getChildNodes();
        for (int i = 0; i < childNodes.getLength(); i++) {
            Node n = childNodes.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && "page".equals(n.getNodeName())) {
                traversePages((Element) n, "", map);
            }
        }
        return map;
    }

    private static void traversePages(Element pageElem, String parentBreadcrumb, Map<String, PageMeta> map) {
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
        String topCategory = determineTopCategory(link);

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
                traversePages((Element) n, breadcrumb, map);
            }
        }
    }

    private static String determineTopCategory(String link) {
        if (link.startsWith("fahrweise/")) {
            return "Fahrweise";
        } else if (link.startsWith("technik/")) {
            return "Fahrphysik";
        } else if (link.startsWith("fahrten/")) {
            return "Fahrten";
        } else if (link.startsWith("impressum/") || link.startsWith("datenschutz/") || link.startsWith("contact/")) {
            return "Rechtliches";
        }
        return "Allgemein";
    }

    private static void scanHtmlFiles(File outputDir, Map<String, PageMeta> pagesMap, Map<String, KeywordEntry> keywordIndex) {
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
                    if (kw.isEmpty() || STOP_KEYWORDS.contains(kw.toLowerCase())) {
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

    private static void resolveDescribingPages(Map<String, PageMeta> pagesMap, Map<String, KeywordEntry> keywordIndex) {
        for (Map.Entry<String, KeywordEntry> e : keywordIndex.entrySet()) {
            String kw = e.getKey();
            KeywordEntry entry = e.getValue();

            // Check predefined describing pages map
            List<String> targetPages = TOPIC_DESCRIBING_PAGES.get(kw);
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

    private static String generateKeywordsDataJs(Map<String, KeywordEntry> keywordIndex, Map<String, List<RelatedPage>> relatedMap, boolean english) {
        StringBuilder sb = new StringBuilder();
        sb.append("// Auto-generated by KeywordIndexer. Do not edit directly.\n");
        sb.append("const KEYWORDS_DATA = {\n");

        sb.append("  categories: {\n");
        sb.append("    topic: { label: '" + (english ? "Topic" : "Thema") + "', color: '#0284c7', bg: '#f0f9ff', border: '#bae6fd' },\n");
        sb.append("    function: { label: '" + (english ? "Calculators & Tools" : "Rechner & Tools") + "', color: '#7c3aed', bg: '#faf5ff', border: '#e9d5ff' },\n");
        sb.append("    object: { label: '" + (english ? "Component & Physics" : "Bauteil & Physik") + "', color: '#059669', bg: '#f0fdf4', border: '#a7f3d0' }\n");
        sb.append("  },\n");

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

    private static String generateKeywordsJson(Map<String, KeywordEntry> keywordIndex, Map<String, List<RelatedPage>> relatedMap, boolean english) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"categories\": {\n");
        sb.append("    \"topic\": { \"label\": \"" + (english ? "Topic" : "Thema") + "\", \"color\": \"#0284c7\", \"bg\": \"#f0f9ff\", \"border\": \"#bae6fd\" },\n");
        sb.append("    \"function\": { \"label\": \"" + (english ? "Calculators & Tools" : "Rechner & Tools") + "\", \"color\": \"#7c3aed\", \"bg\": \"#faf5ff\", \"border\": \"#e9d5ff\" },\n");
        sb.append("    \"object\": { \"label\": \"" + (english ? "Component & Physics" : "Bauteil & Physik") + "\", \"color\": \"#059669\", \"bg\": \"#f0fdf4\", \"border\": \"#a7f3d0\" }\n");
        sb.append("  },\n");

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
