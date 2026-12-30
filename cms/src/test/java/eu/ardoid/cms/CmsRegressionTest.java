package eu.ardoid.cms;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class CmsRegressionTest {
    private static final Duration PROCESS_TIMEOUT = Duration.ofSeconds(45);
    private static final Path CMS_REPOSITORY = Path.of("..").toAbsolutePath().normalize();

    @TempDir Path temporaryDirectory;
    private Path site;

    @BeforeEach
    void prepareFixture() throws IOException {
        site = temporaryDirectory.resolve("site");
        copyTree(Path.of("src/test/resources/fixture"), site.resolve("content"));
    }

    @Test
    // Checks the generated documents, site navigation, both sitemaps, and escaped JSON-LD values.
    void generatesPagesNavigationSitemapsAndValidEscapedJsonLd() throws Exception {
        ProcessResult result = runCms(site, "content/index.xml");
        assertSuccess(result);
        assertTrue(result.output.contains("PublishingAnalysis => build/publishing-manifest.json"), result.output);
        assertTrue(result.output.contains("=== ImageDiagnostics ==="),result.output);
        assertTrue(result.output.contains("\n=== CMS completed successfully ==="),result.output);
        assertFalse(result.output.contains("Manifest: /"), result.output);
        assertTrue(result.output.contains("NOTICE: Unreferenced candidates are not automatically safe to remove."), result.output);
        assertTrue(result.output.contains("Unreferenced candidates: "), result.output);
        assertTrue(result.output.contains("Pages: "), result.output);
        assertTrue(result.output.contains("Keywords: "), result.output);
        assertTrue(result.output.contains("KeywordIndexer => dest/keywords-data.js"), result.output);
        assertTrue(result.output.contains("KeywordIndexer => dest/keywords.json"), result.output);
        assertTrue(result.output.contains("=== Page Generation ===\nindex.xml => page-transform.xsl => dest/temp.xml\nGenerated 3 HTML pages.\n\nindex.xml => sitemap.xsl => dest/sitemap.xml"), result.output);
        assertFalse(result.output.contains("https://example.test/"), "Successful page generation should not print per-page URLs.\n" + result.output);

        Path home = site.resolve("dest/index.html");
        Path guide = site.resolve("dest/guide/index.html");
        assertTrue(Files.isRegularFile(home), "Generated home page is missing.\n" + result.output);
        assertTrue(Files.isRegularFile(guide), "Generated subpage is missing.\n" + result.output);
        String homeHtml = Files.readString(home);
        String guideHtml = Files.readString(guide);
        assertTrue(homeHtml.contains("guide/"), "Home navigation should link to the guide.\n" + result.output);
        assertTrue(guideHtml.contains("Regression Site") && (guideHtml.contains("href=\"/\"") || guideHtml.contains("href=\"../\"")),
                "Subpage brand navigation should link back to the site root.\n" + guideHtml + "\n" + result.output);

        String htmlSitemap = Files.readString(site.resolve("dest/sitemap/index.html"));
        assertTrue(htmlSitemap.contains("Guide"), "HTML sitemap should list the guide.\n" + result.output);
        assertTrue(htmlSitemap.contains("<title>Sitemap | Regression Site</title>"), "HTML sitemap title should use site metadata.\n" + htmlSitemap);
        assertTrue(htmlSitemap.contains("Complete overview of the pages and topics on Regression Site (https://example.test/)") ,
                "HTML sitemap description should use site metadata.\n" + htmlSitemap);
        assertFalse(htmlSitemap.contains("spare-benzin.de"), "Shared sitemap must not contain another site's domain.\n" + htmlSitemap);
        assertTrue(htmlSitemap.contains("href=\"../guide/\"") && htmlSitemap.contains("id=\"sec-home\""),
                "HTML sitemap hierarchy and links should remain intact.\n" + htmlSitemap);
        String xmlSitemap = Files.readString(site.resolve("dest/sitemap.xml"));
        assertTrue(xmlSitemap.contains("https://example.test/guide/"), "XML sitemap should list the guide URL.\n" + result.output);

        String ldJson = jsonLd(homeHtml, result.output);
        var json = JsonParser.parseString(ldJson).getAsJsonObject();
        assertEquals("Home & \"Start\"", json.getAsJsonArray("@graph").get(0).getAsJsonObject().get("name").getAsString(),
                "JSON-LD must preserve escaped title characters.");
    }

    @Test
    void sourceModificationDatesAreStableAndPageSpecific() throws Exception {
        Path homeSource = site.resolve("content/index.html");
        Path guideSource = site.resolve("content/guide/index.html");
        Instant homeDate = Instant.parse("2024-02-03T04:05:06Z");
        Instant guideDate = Instant.parse("2024-05-06T07:08:09Z");
        Files.setLastModifiedTime(homeSource, FileTime.from(homeDate));
        Files.setLastModifiedTime(guideSource, FileTime.from(guideDate));

        ProcessResult first = runCms(site, "content/index.xml");
        assertSuccess(first);
        assertTrue(first.output.contains("SourceTimestampIndexer => dest/timestamps.xml"), first.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/timestamps.xml")));
        String homeJson = jsonLd(Files.readString(site.resolve("dest/index.html")), first.output);
        String guideJson = jsonLd(Files.readString(site.resolve("dest/guide/index.html")), first.output);
        assertJsonDate(homeJson, "dateModified", "2024-02-03T04:05:06Z");
        assertJsonDate(guideJson, "dateModified", "2024-05-06T07:08:09Z");
        assertFalse(homeJson.contains("datePublished"));
        assertFalse(guideJson.contains("datePublished"));
        String sitemap = Files.readString(site.resolve("dest/sitemap.xml"));
        assertTrue(sitemap.contains("<lastmod>2024-02-03T04:05:06Z</lastmod>"), sitemap);
        assertTrue(sitemap.contains("<lastmod>2024-05-06T07:08:09Z</lastmod>"), sitemap);
        assertEquals(2, occurrences(sitemap, "<lastmod>"), "Only original HTML sources have sitemap dates.\n" + sitemap);
        String htmlSitemap = Files.readString(site.resolve("dest/sitemap/index.html"));
        String htmlSitemapJson = jsonLd(htmlSitemap, first.output);
        assertFalse(htmlSitemapJson.contains("dateModified"), "Generated HTML sitemap has no source modification date.");

        // Rebuild and unrelated index metadata edits must not advance source-based dates.
        Files.writeString(site.resolve("content/index.xml"), Files.readString(site.resolve("content/index.xml"))
                .replace("<name>Regression Site</name>", "<name>Renamed Regression Site</name>"));
        ProcessResult second = runCms(site, "content/index.xml");
        assertSuccess(second);
        assertTrue(jsonLd(Files.readString(site.resolve("dest/index.html")), second.output).contains("2024-02-03T04:05:06Z"));

        Files.setLastModifiedTime(guideSource, FileTime.from(Instant.parse("2025-06-07T08:09:10Z")));
        ProcessResult third = runCms(site, "content/index.xml");
        assertSuccess(third);
        String finalHome = jsonLd(Files.readString(site.resolve("dest/index.html")), third.output);
        String finalGuide = jsonLd(Files.readString(site.resolve("dest/guide/index.html")), third.output);
        assertTrue(finalHome.contains("2024-02-03T04:05:06Z"), finalHome);
        assertTrue(finalGuide.contains("2025-06-07T08:09:10Z"), finalGuide);
        String finalSitemap = Files.readString(site.resolve("dest/sitemap.xml"));
        assertTrue(finalSitemap.contains("<lastmod>2025-06-07T08:09:10Z</lastmod>"), finalSitemap);
        assertTrue(finalSitemap.contains("<lastmod>2024-02-03T04:05:06Z</lastmod>"), finalSitemap);
    }

    @Test
    void optionalPublishingIncludesDoNotChangeFullCopyOrPageGeneration() throws Exception {
        Path privateAsset=site.resolve("content/runtime/private-data.txt");
        Files.createDirectories(privateAsset.getParent());
        Files.writeString(privateAsset,"still copied by the existing full-copy pipeline");
        Path configurationPage=site.resolve("content/configuration-only.html");
        String configurationPageContent="<html><body><h1>Configuration node</h1></body></html>";
        Files.writeString(configurationPage,configurationPageContent);
        Path index=site.resolve("content/index.xml");
        Files.writeString(index,Files.readString(index).replace("</all>","</all>\n    <publish><include>runtime/private-data.txt</include><page link='configuration-only.html'/></publish>"));

        ProcessResult result=runCms(site,"content/index.xml");
        assertSuccess(result);
        assertTrue(Files.isRegularFile(site.resolve("dest/guide/index.html")),result.output);
        assertEquals("still copied by the existing full-copy pipeline",Files.readString(site.resolve("dest/runtime/private-data.txt")));
        assertEquals(configurationPageContent,Files.readString(site.resolve("dest/configuration-only.html")),"A page-shaped child of <publish> is configuration content, not a generation target.");
        assertFalse(result.output.contains("configuration-only.html =>"),result.output);
        var manifest=JsonParser.parseString(Files.readString(site.resolve("build/publishing-manifest.json"))).getAsJsonObject();
        assertFalse(Files.exists(site.resolve("content/build")),"Publishing analysis must not create reports below source content.");
        assertEquals("required-explicit-include",publicationClassification(manifest,"runtime/private-data.txt"));
        assertFalse(publicationRoot(manifest,"index.xml"),"The publishing configuration must not make index.xml a publication root.");
    }

    @Test
    void explicitApplicationIncludeIsCopiedOpaqueWhileOrdinaryPageDependenciesAreChecked() throws Exception {
        Path app=site.resolve("content/apps/sample");
        Files.createDirectories(app.resolve("node_modules/vendor"));
        Files.createDirectories(app.resolve("empty-directory"));
        Files.writeString(app.resolve("index.html"),"<html><body><script src=\"missing-app-runtime.js\"></script></body></html>");
        Files.writeString(app.resolve("unused.txt"),"unused but supplied");
        Files.writeString(app.resolve(".hidden"),"hidden but supplied");
        Files.writeString(app.resolve("bundle.zip"),"bundle but supplied");
        Files.writeString(app.resolve("node_modules/vendor/package.json"),"{}\n");
        Path ordinary=site.resolve("content/guide/index.html");
        Files.writeString(ordinary,Files.readString(ordinary).replace("</body>","<script src=\"missing-ordinary-runtime.js\"></script></body>"));
        Path index=site.resolve("content/index.xml");
        Files.writeString(index,Files.readString(index).replace("</all>","</all>\n    <publish><include>apps/sample/</include></publish>"));

        ProcessResult result=runCms(site,"content/index.xml");
        assertSuccess(result);
        for(String path:List.of("index.html","unused.txt",".hidden","bundle.zip","node_modules/vendor/package.json"))
            assertEquals(Files.readString(app.resolve(path)),Files.readString(site.resolve("dest/apps/sample").resolve(path)),path);
        assertTrue(Files.isDirectory(site.resolve("dest/apps/sample/empty-directory")));
        var manifest=JsonParser.parseString(Files.readString(site.resolve("build/publishing-manifest.json"))).getAsJsonObject();
        String json=manifest.toString();
        assertFalse(json.contains("missing-app-runtime.js"),json);
        assertTrue(json.contains("missing-ordinary-runtime.js"),json);
        assertFalse(result.output.contains("apps/sample"),result.output);
        assertTrue(json.contains("missing-ordinary-runtime.js"),json);
    }

    @Test
    void selectiveModePromotesValidatedCandidateAndReportsOmissions() throws Exception {
        Path unused=site.resolve("content/private/original-photo.bin");
        Files.createDirectories(unused.getParent());
        Files.writeString(unused,"source-only material");
        for(String dependency:List.of("apple-touch-icon.png","favicon.ico","style.css","runtime/private-data.txt")) {
            Path file=site.resolve("content").resolve(dependency);
            Files.createDirectories(file.getParent());
            Files.writeString(file,"fixture dependency: "+dependency);
        }
        Path index=site.resolve("content/index.xml");
        Files.writeString(index,Files.readString(index).replace("</all>","</all>\n    <publish mode=\"selective\" reviewUncertain=\"true\"><include>runtime/private-data.txt</include></publish>"));

        ProcessResult result=runCms(site,"content/index.xml");
        assertSuccess(result);
        assertTrue(Files.isRegularFile(site.resolve("dest/index.html")),result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/guide/index.html")),result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/runtime/private-data.txt")),result.output);
        assertFalse(Files.exists(site.resolve("dest/private/original-photo.bin")),"Selective output should omit an unreferenced source-only file.");
        assertTrue(Files.isRegularFile(unused),"Selective generation must preserve source material.");
        assertTrue(result.output.contains("=== SelectivePublishing ==="),result.output);
        assertTrue(result.output.contains("SelectivePublishing => build/selective-report.json"),result.output);
        assertTrue(result.output.contains("=== CMS completed successfully ==="),result.output);
        var report=JsonParser.parseString(Files.readString(site.resolve("build/selective-report.json"))).getAsJsonObject();
        assertFalse(Files.exists(site.resolve("content/build")),"Selective report must stay outside source content.");
        assertEquals("validated",report.get("status").getAsString());
        assertTrue(report.get("promoted").getAsBoolean());
        assertTrue(report.getAsJsonObject("omitted").get("fileCount").getAsInt()>0);
    }

    @Test
    void selectiveDiagnosticsScanPromotedOutputOnlyOnce() throws Exception {
        addSelectiveFixtureDependencies();
        Path obsolete=site.resolve("content/obsolete.html");
        Files.writeString(obsolete,"<html><head><title>obsolete</title></head><body><img src=\"missing-obsolete.png\"/></body></html>");
        Path index=site.resolve("content/index.xml");
        Files.writeString(index,Files.readString(index).replace("</all>","</all>\n    <publish mode=\"selective\" reviewUncertain=\"true\"/>"));

        ProcessResult result=runCms(site,"content/index.xml");
        assertSuccess(result);
        assertFalse(Files.exists(site.resolve("dest/obsolete.html")),result.output);
        assertTrue(result.output.contains("Scanned: 3 HTML pages"),result.output);
        assertTrue(result.output.contains("HTML pages: 3"),result.output);
        assertFalse(result.output.contains("obsolete.html"),result.output);
        assertEquals(1,occurrences(result.output,"=== ImageDiagnostics ==="),result.output);
        assertEquals(1,occurrences(result.output,"=== SeoDiagnostics ==="),result.output);
        assertTrue(result.output.indexOf("=== SelectivePublishing ===")<result.output.indexOf("=== ImageDiagnostics ==="),result.output);
    }

    @Test
    void fullCopyDiagnosticsRetainUnindexedHtmlInScope() throws Exception {
        Files.writeString(site.resolve("content/obsolete.html"),"<html><head><title>obsolete</title></head><body></body></html>");
        ProcessResult result=runCms(site,"content/index.xml");
        assertSuccess(result);
        assertTrue(result.output.contains("Scanned: 4 HTML pages"),result.output);
        assertTrue(result.output.contains("HTML pages: 4"),result.output);
    }

    @Test
    void blockedSelectivePromotionDoesNotReportDiagnosticsAsSelectiveValidation() throws Exception {
        Path index=site.resolve("content/index.xml");
        Files.writeString(index,Files.readString(index).replace("</all>","</all>\n    <publish mode=\"selective\"><include>does-not-exist.txt</include></publish>"));
        ProcessResult result=runCms(site,"content/index.xml");
        assertNotEquals(0,result.exitCode,result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/index.html")),result.output);
        assertFalse(result.output.contains("=== ImageDiagnostics ==="),result.output);
        assertFalse(result.output.contains("=== SeoDiagnostics ==="),result.output);
        assertFalse(result.output.contains("CMS completed successfully"),result.output);
        assertTrue(result.output.contains("ERROR:") || result.output.contains("blocker"),result.output);
    }

    @Test
    void selectiveDiagnosticsIncludeMissingReferencedImages() throws Exception {
        addSelectiveFixtureDependencies();
        Path home=site.resolve("content/index.html");
        Files.writeString(home,Files.readString(home).replace("</body>","<img src=\"missing-selective.png\" alt=\"missing\"/></body>"));
        Path index=site.resolve("content/index.xml");
        Files.writeString(index,Files.readString(index).replace("</all>","</all>\n    <publish mode=\"selective\" reviewUncertain=\"true\"/>"));
        ProcessResult result=runCms(site,"content/index.xml");
        assertNotEquals(0,result.exitCode,result.output);
        assertTrue(result.output.contains("missing-selective.png"),result.output);
        assertFalse(result.output.contains("=== ImageDiagnostics ==="),result.output);
    }

    private void addSelectiveFixtureDependencies() throws IOException {
        for(String dependency:List.of("apple-touch-icon.png","favicon.ico","style.css")) {
            Path file=site.resolve("content").resolve(dependency);
            if(!Files.exists(file)) Files.writeString(file,"fixture dependency: "+dependency);
        }
    }

    @Test
    void missingSourceTimestampIsOmittedFromTimestampIndex() throws Exception {
        Path missingPage = site.resolve("content/guide/index.html");
        Files.delete(missingPage);
        Path timestamps = temporaryDirectory.resolve("timestamps.xml");
        SourceTimestampIndexer.write(site.resolve("content/index.xml"), timestamps);
        String values = Files.readString(timestamps);
        assertTrue(values.contains("index.html"), values);
        assertFalse(values.contains("guide/index.html"), values);
        assertFalse(values.contains("dateModified") || values.contains("lastmod"), values);
    }

    private static void assertJsonDate(String jsonText, String field, String expected) {
        var graph = JsonParser.parseString(jsonText).getAsJsonObject().getAsJsonArray("@graph");
        assertEquals(expected, graph.get(0).getAsJsonObject().get(field).getAsString());
    }

    private static int occurrences(String value, String token) {
        int count = 0;
        for (int offset = 0; (offset = value.indexOf(token, offset)) >= 0; offset += token.length()) count++;
        return count;
    }

    @Test
    // Optional site name and address metadata must not prevent HTML sitemap generation.
    void htmlSitemapUsesFallbackWhenOptionalSiteMetadataIsMissing() throws Exception {
        Path index = site.resolve("content/index.xml");
        Files.writeString(index, Files.readString(index)
                .replace("<name>Regression Site</name>", "")
                .replace("<address>https://example.test/</address>", ""));

        ProcessResult result = runCms(site, "content/index.xml");
        assertSuccess(result);
        String htmlSitemap = Files.readString(site.resolve("dest/sitemap/index.html"));
        assertTrue(htmlSitemap.contains("<title>Sitemap | this website</title>"), htmlSitemap);
        assertTrue(htmlSitemap.contains("<strong>this website</strong> in a clear hierarchy"), htmlSitemap);
    }

    @Test
    // Confirms tracking appears only when both Matomo settings are supplied.
    void emitsMatomoOnlyWhenBothSettingsArePresent() throws Exception {
        Path index = site.resolve("content/index.xml");
        String base = Files.readString(index);
        Files.writeString(index, base.replace("</all>", "<matomo><url>https://stats.example.test/</url><siteId>42</siteId></matomo></all>"));
        ProcessResult configured = runCms(site, "content/index.xml");
        assertSuccess(configured);
        String configuredHtml = Files.readString(site.resolve("dest/index.html"));
        assertTrue(configuredHtml.contains("stats.example.test") && configuredHtml.contains("setSiteId"),
                "Configured Matomo tracking should be emitted.\n" + configuredHtml + "\n" + configured.output);
        // The guard only works if it runs before the tracker script is requested.
        int localGuard = configuredHtml.indexOf("location.hostname.replace(/^www\\./, '') !== 'example.test') return;");
        assertTrue(localGuard >= 0 && localGuard < configuredHtml.indexOf("matomo.js"),
                "Hosts other than the site address must return before loading Matomo.\n" + configuredHtml);

        // Rebuild from the fixture so the disabled case cannot inherit generated edits.
        deleteTree(site);
        copyTree(Path.of("src/test/resources/fixture"), site.resolve("content"));
        ProcessResult absent = runCms(site, "content/index.xml");
        assertSuccess(absent);
        assertFalse(Files.readString(site.resolve("dest/index.html")).contains("matomo.php"),
                "Matomo code must be absent when settings are not configured.\n" + absent.output);
    }

    @Test
    // Generated labels and structured data follow <locale>; sites without a locale keep the German default.
    void generatedLabelsAndLanguageFollowSiteLocale() throws Exception {
        Path index = site.resolve("content/index.xml");
        String base = Files.readString(index).replace("</all>", "<siteSearch>true</siteSearch></all>")
                .replace("description=\"A guide &amp; details\"/>", "description=\"A guide &amp; details\"><page title=\"Child\" link=\"guide/child.html\" description=\"Child page\"/></page>");
        Files.copy(site.resolve("content/guide/index.html"), site.resolve("content/guide/child.html"));

        Files.writeString(index, base);
        assertSuccess(runCms(site, "content/index.xml"));
        String guide = Files.readString(site.resolve("dest/guide/index.html"));
        assertTrue(guide.contains("<h2>Subpages</h2>") && guide.contains("alt=\"Preview image for Child\""), guide);
        assertTrue(guide.contains("aria-label=\"Main navigation\"") && guide.contains("const uiLanguage = 'en';"), guide);
        assertLanguage(guide, "en-US", "Subpages");
        assertLanguage(Files.readString(site.resolve("dest/guide/child.html")), "en-US", null);
        for (String file : List.of("index.html", "guide/index.html", "guide/child.html", "sitemap/index.html", "keywords-data.js", "keywords.json")) {
            String output = Files.readString(site.resolve("dest").resolve(file));
            assertFalse(output.matches("(?s).*([äöüÄÖÜß]|Thema|Rechner|Seite|Startseite|lang=\"de\").*"), file + " contains German text.\n" + output);
        }

        for (String locale : List.of("<locale>de_DE</locale>", "")) {
            Files.writeString(index, base.replace("<locale>en_US</locale>", locale));
            assertSuccess(runCms(site, "content/index.xml"));
            guide = Files.readString(site.resolve("dest/guide/index.html"));
            assertTrue(guide.contains("<h2>Unterkategorien</h2>") && guide.contains("aria-label=\"Hauptnavigation\""), guide);
            assertFalse(guide.contains("uiLanguage"), guide);
            assertLanguage(guide, "de-DE", "Spartipps nach Kategorien");
            assertTrue(Files.readString(site.resolve("dest/sitemap/index.html")).contains("in übersichtlicher Hierarchie."));
        }
    }

    private static void assertLanguage(String html, String language, String itemListName) {
        var graph = JsonParser.parseString(jsonLd(html, "")).getAsJsonObject().getAsJsonArray("@graph");
        assertEquals(language, graph.get(0).getAsJsonObject().get("inLanguage").getAsString());
        if (itemListName != null) assertEquals(itemListName, graph.get(1).getAsJsonObject().get("name").getAsString());
    }

    @Test
    // JSON-LD uses the index description when the source page has no meta description, like the meta tag.
    void jsonLdDescriptionFallsBackToIndexDescription() throws Exception {
        Path guideSource = site.resolve("content/guide/index.html");
        Files.writeString(guideSource, Files.readString(guideSource).replaceAll("<meta name=\"description\"[^>]*>", ""));
        assertSuccess(runCms(site, "content/index.xml"));
        String guide = Files.readString(site.resolve("dest/guide/index.html"));
        assertTrue(guide.contains("<meta name=\"description\" content=\"A guide &amp; details\">"), guide);
        var page = JsonParser.parseString(jsonLd(guide, "")).getAsJsonObject().getAsJsonArray("@graph").get(0).getAsJsonObject();
        assertEquals("A guide & details", page.get("description").getAsString());
        assertTrue(Files.readString(site.resolve("dest/index.html")).contains("\"description\":\"Home page\""), "Source meta descriptions keep precedence.");
    }

    @Test
    // Sites sharing the CMS must not receive any search output unless they opt in.
    void siteSearchIsAbsentByDefault() throws Exception {
        ProcessResult result = runCms(site, "content/index.xml");
        assertSuccess(result);
        String home = Files.readString(site.resolve("dest/index.html"));
        assertFalse(home.contains("site-search") || home.contains("search-toggle"), home);
        assertTrue(home.contains("placeholder=\"Search menu...\""), home);
        for (String file : List.of("search-index.json", "site-search.js", "site-search.css"))
            assertFalse(Files.exists(site.resolve("dest").resolve(file)), file + " must not be generated by default.");
    }

    @Test
    // Checks the opted-in index content and that selective publishing keeps every search file.
    void siteSearchIndexesSourceTextAndSurvivesSelectivePublishing() throws Exception {
        Path index = site.resolve("content/index.xml");
        Files.writeString(index, Files.readString(index)
                .replace("</all>", "<siteSearch>true</siteSearch></all><publish mode=\"selective\"/>"));
        addSelectiveFixtureDependencies();
        Path guideSource = site.resolve("content/guide/index.html");
        Files.writeString(guideSource, Files.readString(guideSource).replace("</body>",
                "<h2>Tyre &amp; pressure</h2><ul><li>First</li><li>Se<b>co</b>nd</li></ul><p>soft\u00ADhyphen no\u00A0break</p>"
                // A dash before an emoji crashes the string handling of Saxon 13.0 unless emoji are dropped.
                + "<h3>\u2013\uD83D\uDE97a  aa</h3>"
                + "<script>var hiddenScript;</script><!-- hiddenComment --></body>"));

        ProcessResult result = runCms(site, "content/index.xml");

        assertSuccess(result);
        assertTrue(result.output.contains("index.xml => search-index.xsl => dest/search-index.json"), result.output);
        assertFalse(result.output.contains("Unresolved JavaScript fetch() resource URL"), result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/site-search.js")), result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/site-search.css")), result.output);
        assertTrue(Files.readString(site.resolve("dest/guide/index.html")).contains("data-search-url=\"../search-index.json\""));

        var entries = JsonParser.parseString(Files.readString(site.resolve("dest/search-index.json"))).getAsJsonArray();
        assertEquals(2, entries.size(), "Home and guide are indexed, the generated sitemap is not.");
        var guide = entries.get(1).getAsJsonObject();
        assertEquals("guide/index.html", guide.get("link").getAsString());
        assertEquals("Guide & \"Quotes\"", guide.get("title").getAsString());
        assertEquals("Guide page", guide.get("description").getAsString());
        assertEquals("Tyre & pressure", guide.getAsJsonArray("headings").get(1).getAsString());
        assertEquals("\u2013a aa", guide.getAsJsonArray("headings").get(2).getAsString());
        String text = guide.get("text").getAsString();
        assertTrue(text.contains("First Second softhyphen no break"), text);
        assertFalse(text.contains("hidden"), "Scripts and comments must not be searchable: " + text);
    }

    @Test
    // The contents list is opt-in, needs enough sections, and every entry must point to exactly one anchor.
    void tableOfContentsIsOptInAndLinksUniqueAnchors() throws Exception {
        Path index = site.resolve("content/index.xml");
        String base = Files.readString(index);
        Path guideSource = site.resolve("content/guide/index.html");
        Files.writeString(guideSource, Files.readString(guideSource).replace("</body>",
                "<h2>Gr\u00F6\u00DFe &amp; CO\u2082</h2><p id=\"twice\">x</p>"
                + "<div><h2 id=\"fixed\" class=\"c\">Kept id</h2></div>"
                + "<h2>Twice</h2><h2 data-toc=\"Short\">Twice</h2><h2>\u2013\uD83D\uDE97</h2></body>"));

        assertSuccess(runCms(site, "content/index.xml"));
        String guide = Files.readString(site.resolve("dest/guide/index.html"));
        assertFalse(guide.contains("class=\"toc"), guide);
        assertTrue(guide.contains("<h2>Twice</h2>") && guide.contains("data-toc=\"Short\""), "Headings stay unchanged by default.\n" + guide);

        // The guide gets a child page: the generated subpage heading must not become an entry.
        Files.copy(site.resolve("content/index.html"), site.resolve("content/guide/child.html"));
        Files.writeString(index, base.replace("</all>", "<tableOfContents>true</tableOfContents></all>")
                .replace("description=\"A guide &amp; details\"/>", "description=\"A guide &amp; details\"><page title=\"Child\" link=\"guide/child.html\" description=\"Child page\"/></page>"));
        assertSuccess(runCms(site, "content/index.xml"));
        guide = Files.readString(site.resolve("dest/guide/index.html"));
        assertTrue(guide.contains("<details open>") && guide.contains("5 sections"), guide);
        assertTrue(guide.contains("<h2>Subpages</h2>") && !guide.contains(">Subpages</a>"), guide);
        assertTrue(guide.indexOf("Guide fixture content") < guide.indexOf("class=\"toc\"")
                && guide.indexOf("class=\"toc\"") < guide.indexOf("<h2"), "The list belongs between intro and first section.\n" + guide);
        assertTrue(guide.matches("(?s).*<nav class=\"toc-side\"[^>]*>.*?</nav>\\s*<h1>.*"), "The box for wide screens belongs directly before the title.\n" + guide);
        for (String id : List.of("groesse-co2", "fixed", "twice-2", "twice-3", "abschnitt")) {
            assertTrue(guide.contains("href=\"#" + id + "\""), id + " is not linked.\n" + guide);
            assertEquals(2, guide.split("\\sid=\"" + id + "\"", -1).length, id + " must exist once.\n" + guide);
        }
        assertTrue(guide.contains(">Short</a>") && !guide.contains("data-toc"), guide);
        for (String page : List.of("index.html", "sitemap/index.html"))
            assertFalse(Files.readString(site.resolve("dest").resolve(page)).contains("class=\"toc\""), page);

        // Too few sections or toc="false" removes the list, but the anchors stay linkable.
        for (String config : List.of(
                base.replace("</all>", "<tableOfContents minSections=\"6\">true</tableOfContents></all>"),
                base.replace("</all>", "<tableOfContents>true</tableOfContents></all>").replace("link=\"guide/index.html\"", "link=\"guide/index.html\" toc=\"false\""))) {
            Files.writeString(index, config);
            assertSuccess(runCms(site, "content/index.xml"));
            guide = Files.readString(site.resolve("dest/guide/index.html"));
            assertFalse(guide.contains("class=\"toc"), guide);
            assertTrue(guide.contains("id=\"twice-2\""), guide);
        }
    }

    @Test
    // Ensures a normal build leaves every fixture source byte-for-byte unchanged.
    void preservesSourceFilesDuringGeneration() throws Exception {
        List<Path> sourceFiles;
        try (Stream<Path> paths = Files.walk(site)) {
            sourceFiles = paths.filter(Files::isRegularFile).toList();
        }
        var original = sourceFiles.stream().collect(java.util.stream.Collectors.toMap(site::relativize, p -> readBytes(p)));
        ProcessResult result = runCms(site, "content/index.xml");
        assertSuccess(result);
        original.forEach((relative, bytes) -> assertArrayEquals(bytes, readBytes(site.resolve(relative)), "CMS changed fixture source " + relative + ".\n" + result.output));
    }

    @Test
    // Protects existing output when argument validation rejects a CMS invocation.
    void invalidArgumentsAndMissingInputDoNotDeleteExistingDest() throws Exception {
        Path sentinel = site.resolve("dest/keep.txt");
        Files.createDirectories(sentinel.getParent());
        Files.writeString(sentinel, "preserve me");

        ProcessResult missing = runCms(site, "missing.xml");
        assertNotEquals(0, missing.exitCode, "Missing input must fail.\n" + missing.output);
        assertFalse(missing.output.contains("=== CMS completed successfully ==="), missing.output);
        assertEquals("preserve me", Files.readString(sentinel), "Missing input must not clear dest.\n" + missing.output);

        ProcessResult badArguments = runCms(site);
        assertNotEquals(0, badArguments.exitCode, "Invalid argument count must fail.\n" + badArguments.output);
        assertFalse(badArguments.output.contains("=== CMS completed successfully ==="), badArguments.output);
        assertEquals("preserve me", Files.readString(sentinel), "Invalid arguments must not clear dest.\n" + badArguments.output);
    }

    @Test
    // Exercises the complete successful pipeline and checks shared assets are copied.
    void successfulBuildCreatesExpectedSharedResourcesInTemporaryOutput() throws Exception {
        Files.writeString(site.resolve("content/index.js"), "obsolete menu script");
        ProcessResult result = runCms(site, "content/index.xml");
        assertSuccess(result);
        assertTrue(Files.isRegularFile(site.resolve("dest/index.json")), "Standalone navigation JSON is missing.\n" + result.output);
        assertFalse(Files.exists(site.resolve("dest/index.js")), "Obsolete navigation JavaScript must not be copied to dest.\n" + result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/keywords-data.js")), "Keyword index is missing.\n" + result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/header.js")), "Shared page resource is missing.\n" + result.output);
        String homeHtml = Files.readString(site.resolve("dest/index.html"));
        String guideHtml = Files.readString(site.resolve("dest/guide/index.html"));
        assertTrue(homeHtml.contains("data-menu-url=\"index.json\""), "Home page should use the JSON URL relative to its root page.\n" + homeHtml);
        assertTrue(guideHtml.contains("data-menu-url=\"../index.json\""), "Nested page should resolve JSON from its parent path.\n" + guideHtml);
        assertEquals("https://example.test/index.json", java.net.URI.create("https://example.test/").resolve("index.json").toString());
        assertEquals("https://example.test/index.json", java.net.URI.create("https://example.test/guide/").resolve("../index.json").toString());
        assertFalse(homeHtml.contains("src=\"index.js\""), "Generated HTML must not reference the old navigation script.");
        assertTrue(homeHtml.contains("keywords-data.js") && homeHtml.contains("keywords.js"),
                "Keyword scripts should remain independently included.");
        assertTrue(site.startsWith(temporaryDirectory), "Fixture output must stay in the temporary test root.");
    }

    @Test
    // Parses standalone JSON and verifies XML attribute values survive serialization unchanged.
    void generatesStandaloneJsonWithArbitraryAttributeValues() throws Exception {
        Path index = site.resolve("content/index.xml");
        String source = Files.readString(index);
        String title = "double \" single ' slash \\\\ line\nfeed\rreturn Unicode 雪 😀 </script>";
        String link = "index.html";
        source = source.replace("title=\"Home &amp; &quot;Start&quot;\" link=\"index.html\"",
                "title=\"" + xmlAttribute(title) + "\" link=\"" + xmlAttribute(link) + "\"");
        source = source.replace("title=\"Guide &amp; &quot;Quotes&quot;\"", "title=\"" + xmlAttribute("") + "\"");
        Files.writeString(index, source);

        ProcessResult result = runCms(site, "content/index.xml");
        assertSuccess(result);
        String jsonText = Files.readString(site.resolve("dest/index.json"));
        assertFalse(jsonText.contains("const menuData"), "Standalone JSON must not contain a JavaScript assignment.");
        var menu = JsonParser.parseString(jsonText).getAsJsonArray();
        var home = menu.get(0).getAsJsonObject();
        assertEquals(title, home.get("title").getAsString());
        assertEquals(link, home.get("link").getAsString());
        assertTrue(home.has("children"), "Existing nested menu structure should remain.");
        var guide = home.getAsJsonArray("children").get(0).getAsJsonObject();
        assertEquals("", guide.get("title").getAsString());
        assertEquals("guide/index.html", guide.get("link").getAsString());
        assertFalse(guide.has("children"), "Leaf menu items should keep their existing structure.");
        assertFalse(Files.exists(site.resolve("dest/index.js")), "Clean output must not contain the obsolete artifact.");
    }

    @Test
    // Covers explicit, absent, and blank navigation titles across nested JSON and HTML navigation.
    void usesNavigationTitlesWithTitleFallbackAcrossNavigationContexts() throws Exception {
        Path index = site.resolve("content/index.xml");
        String source = Files.readString(index)
                .replace("title=\"Home &amp; &quot;Start&quot;\"", "title=\"Home &amp; &quot;Start&quot;\" navtitle=\"  Zuhause  \"")
                .replace("title=\"Sitemap\"", "title=\"Sitemap\" navtitle=\"   \"")
                .replace("description=\"A guide &amp; details\"/>", "description=\"A guide &amp; details\"><page title=\"Next descriptive title\" navtitle=\"Weiter &amp; los\" link=\"guide/next.html\" description=\"Next page\"/></page>");
        Files.writeString(index, source);
        Files.writeString(site.resolve("content/guide/next.html"), "<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>Next descriptive title</title></head><body><h1>Next body heading</h1></body></html>");

        ProcessResult result = runCms(site, "content/index.xml");
        assertSuccess(result);
        var menu = JsonParser.parseString(Files.readString(site.resolve("dest/index.json"))).getAsJsonArray();
        var home = menu.get(0).getAsJsonObject();
        var guide = home.getAsJsonArray("children").get(0).getAsJsonObject();
        var next = guide.getAsJsonArray("children").get(0).getAsJsonObject();
        assertEquals("Home & \"Start\"", home.get("title").getAsString());
        assertEquals("Zuhause", home.get("navtitle").getAsString());
        assertEquals("Guide & \"Quotes\"", guide.get("navtitle").getAsString(), "Missing navtitle must fall back to title.");
        assertEquals("Sitemap", home.getAsJsonArray("children").get(1).getAsJsonObject().get("navtitle").getAsString(), "Whitespace-only navtitle must fall back to title.");
        assertEquals("Weiter & los", next.get("navtitle").getAsString(), "JSON serializer must escape ampersands and preserve the label.");

        String homeHtml = Files.readString(site.resolve("dest/index.html"));
        String guideHtml = Files.readString(site.resolve("dest/guide/index.html"));
        String nextHtml = Files.readString(site.resolve("dest/guide/next.html"));
        assertTrue(homeHtml.contains(">Guide &amp; \"Quotes\"</a>"), "Missing navtitle must fall back in the main navigation.");
        assertTrue(homeHtml.contains(">Sitemap</a>"), "Whitespace-only navtitle must fall back in the main navigation.");
        assertTrue(nextHtml.contains("<span itemprop=\"name\">Guide &amp; \"Quotes\"</span>"), "Missing navtitle must fall back in breadcrumbs.");
        assertTrue(nextHtml.contains("<span itemprop=\"name\">Weiter &amp; los</span>"), "Current breadcrumb must use explicit navtitle.");
        assertTrue(homeHtml.contains("<title>Home &amp; \"Start\" | Regression Site</title>"), "SEO title remains descriptive.");
        assertTrue(nextHtml.contains("<h1>Next body heading</h1>"), "Article heading must remain untouched.");
        String headerJs = Files.readString(site.resolve("dest/header.js"));
        assertTrue(headerJs.contains("navigationTitle(item)"), "Sidebar and previous/next labels must resolve navtitle.");
        assertTrue(headerJs.contains("item.navtitle.trim() !== ''"), "JavaScript fallback must trim blank navtitle values.");
        assertTrue(headerJs.contains("title: navigationTitle(item), link: item.link"), "Flattened previous/next entries must use the effective navigation title.");
    }

    @Test
    // The README quick start builds this site, so it must stay free of missing files and SEO findings.
    void exampleSiteBuildsWithoutFindings() throws Exception {
        Path example = temporaryDirectory.resolve("example");
        copyTree(CMS_REPOSITORY.resolve("example/content"), example.resolve("content"));

        ProcessResult result = runCms(example, "content/index.xml");

        assertSuccess(result);
        assertTrue(result.output.contains("Generated 5 HTML pages."), result.output);
        assertTrue(result.output.contains("\nMissing references: 0"), result.output);
        assertTrue(result.output.contains("Missing image references: 0\nImages without complete dimensions: 0"), result.output);
        assertTrue(result.output.contains("HTML pages: 5\nErrors: 0\nWarnings: 0\nNotices: 0"), result.output);
    }

    @Test
    // Topics, page categories and stopwords come from the site's index.xml and reach both keyword artifacts.
    void keywordRulesComeFromSiteConfiguration() throws Exception {
        writeKeywordSpans();
        Path index = site.resolve("content/index.xml");
        Files.writeString(index, Files.readString(index).replace("</all>", """
                <keywords>
                  <stopword>Filler</stopword>
                  <category prefix="guide/" name="Manuals" color="#059669"/>
                  <category prefix="" name="Everything"/>
                  <topic keyword="Widget"><describedBy>guide/index.html</describedBy><describedBy>gone.html</describedBy></topic>
                </keywords></all>"""));

        ProcessResult result = runCms(site, "content/index.xml");

        assertSuccess(result);
        var data = JsonParser.parseString(Files.readString(site.resolve("dest/keywords.json"))).getAsJsonObject();
        assertEquals(java.util.Set.of("Widget"), data.getAsJsonObject("keywords").keySet(), "Stopwords must be left out regardless of case.");
        var pages = data.getAsJsonObject("keywords").getAsJsonObject("Widget").getAsJsonArray("describingPages");
        assertEquals(1, pages.size(), "Only indexed describing pages are used.\n" + pages);
        assertEquals("guide/index.html", pages.get(0).getAsJsonObject().get("page").getAsString());
        assertEquals("Manuals", pages.get(0).getAsJsonObject().get("topCategory").getAsString());
        assertEquals("[{\"name\":\"Manuals\",\"color\":\"#059669\"}]", data.getAsJsonArray("pageCategories").toString());
        assertTrue(Files.readString(site.resolve("dest/keywords-data.js"))
                .contains("pageCategories: [\n    { name: \"Manuals\", color: \"#059669\" }\n  ],"));
        assertTrue(result.output.contains("WARNING: index.xml: keyword topic \"Widget\" names a page that is not indexed: gone.html"), result.output);
        assertTrue(result.output.contains("WARNING: index.xml: ignored keyword category without prefix or name."), result.output);
        assertTrue(result.output.contains("Generated 3 HTML pages."), "Rules must not be taken for pages.\n" + result.output);
    }

    @Test
    // Rules of one site must not apply to another: without configuration nothing is filtered or grouped.
    void keywordRulesAreEmptyWithoutConfiguration() throws Exception {
        writeKeywordSpans();

        ProcessResult result = runCms(site, "content/index.xml");

        assertSuccess(result);
        var data = JsonParser.parseString(Files.readString(site.resolve("dest/keywords.json"))).getAsJsonObject();
        assertEquals(java.util.Set.of("filler", "Widget"), data.getAsJsonObject("keywords").keySet());
        assertTrue(data.getAsJsonObject("keywords").getAsJsonObject("Widget").getAsJsonArray("describingPages").isEmpty());
        assertFalse(data.has("pageCategories"));
        assertFalse(Files.readString(site.resolve("dest/keywords-data.js")).contains("pageCategories"));
    }

    private void writeKeywordSpans() throws IOException {
        Path home = site.resolve("content/index.html");
        Files.writeString(home, Files.readString(home).replace("</body>",
                "<p><span keyword=\"Widget\">widgets</span> <span keyword=\"filler\">filler</span></p></body>"));
    }

    @Test
    // Required keyword artifacts must make the CMS subprocess fail when an artifact cannot be written.
    void keywordArtifactWriteFailureFailsCmsWithCause() throws Exception {
        Files.createDirectory(site.resolve("content/keywords-data.js"));

        ProcessResult result = runCms(site, "content/index.xml");

        assertNotEquals(0, result.exitCode, "Keyword output failure must fail the CMS build.\n" + result.output);
        assertTrue(result.output.contains("Failed to generate keyword index"), "Failure should identify keyword generation.\n" + result.output);
        assertTrue(result.output.contains("Is a directory"), "Failure output should retain the underlying write cause.\n" + result.output);
    }

    @Test
    // A copied directory at the required index path deterministically makes index output fail without permission tricks.
    void imageDimensionArtifactWriteFailureFailsCmsWithCause() throws Exception {
        Files.createDirectory(site.resolve("content/image-dimensions.xml"));

        ProcessResult result = runCms(site, "content/index.xml");

        assertNotEquals(0, result.exitCode, "Image-dimension output failure must fail the CMS build.\n" + result.output);
        assertTrue(result.output.contains("ERROR: Could not generate required image-dimension index."), result.output);
        assertTrue(result.output.contains("Is a directory"), "Failure output should retain the underlying write cause.\n" + result.output);
    }

    @Test
    // A malformed individual SVG is warned about and skipped while the required index and pages are still generated.
    void malformedIndividualImageWarnsAndDoesNotFailGeneration() throws Exception {
        Files.writeString(site.resolve("content/malformed.svg"), "<svg viewBox=\"0 0 invalid 20\"></svg>");

        ProcessResult result = runCms(site, "content/index.xml");

        assertSuccess(result);
        assertTrue(result.output.contains("WARNING: Could not determine image dimensions for malformed.svg:"), "Malformed image should produce a relative-path warning.\n" + result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/image-dimensions.xml")));
        assertTrue(Files.isRegularFile(site.resolve("dest/index.html")));
    }

    @Test
    // Diagnostics inspect final HTML, including URI cleanup and page-relative resolution, without failing generation.
    void reportsUnresolvedLocalImagesAfterGeneration() throws Exception {
        byte[] onePixelPng = java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/" +
                "l8sAAAAASUVORK5CYII=");
        Files.write(site.resolve("content/ok.png"), onePixelPng);
        Files.write(site.resolve("content/guide/nested.png"), onePixelPng);
        Files.writeString(site.resolve("content/guide/bad.svg"), "<svg viewBox=\"0 0 invalid 20\"></svg>");

        Path index = site.resolve("content/index.xml");
        String indexXml = Files.readString(index)
                .replace("<locale>en_US</locale>", "<locale>en_US</locale><logo>ok.png</logo>")
                .replace("link=\"guide/index.html\"", "link=\"guide/index.html\" imgsmall=\"guide/nested.png\"");
        Files.writeString(index, indexXml);

        Path home = site.resolve("content/index.html");
        Files.writeString(home, Files.readString(home).replace("</body>", """
                <img src="ok.png?version=1#preview" alt="sized" />
                <img src="ok.png" alt="generated dimensions" />
                <img src="missing.png" alt="missing" />
                <img src="ok.png" width="15" alt="partial dimensions" />
                <img src="https://images.example.test/external.png" alt="external" />
                <img src="data:image/png;base64,AAAA" alt="data" />
                <img src="#local-fragment" alt="fragment" />
                <img src="../../outside.png" alt="outside website root" />
                <style>.background { background-image: url('missing-background.png'); }</style>
                </body>"""));
        Path guide = site.resolve("content/guide/index.html");
        Files.writeString(guide, Files.readString(guide).replace("</body>", """
                <img src="nested.png?cache=2#mark" alt="nested sized" />
                <img src="bad.svg#icon" width="12" alt="unavailable with one dimension" />
                </body>"""));

        ProcessResult result = runCms(site, "content/index.xml");

        assertSuccess(result);
        assertTrue(result.output.contains("=== ImageDiagnostics ==="), result.output);
        assertTrue(result.output.contains("Scanned: "), result.output);
        assertTrue(result.output.contains("Missing image references: 1"), result.output);
        assertTrue(result.output.contains("Images without complete dimensions: 3"), result.output);
        assertTrue(result.output.contains("WARNING: index.html -> missing.png"), result.output);
        assertTrue(result.output.contains("WARNING: guide/index.html -> bad.svg#icon"), result.output);
        assertTrue(result.output.contains("WARNING: index.html -> ok.png"), result.output);
        assertFalse(result.output.contains("external.png"), result.output);
        assertFalse(result.output.contains("data:image"), result.output);
        assertFalse(result.output.contains("local-fragment"), result.output);
        assertFalse(result.output.contains("outside.png"), result.output);
        assertFalse(result.output.contains("missing-background.png"), result.output);
        assertTrue(Files.readString(site.resolve("dest/index.html")).contains("width=\"1\" height=\"1\""));
    }

    @Test
    // SEO diagnostics inspect generated output, tolerate findings, and ignore explicitly decorative images.
    void reportsSeoMetadataHeadingImageAndCanonicalFindings() throws Exception {
        Path home = site.resolve("content/index.html");
        Path guide = site.resolve("content/guide/index.html");
        String homeHtml = Files.readString(home).replace("Home &amp; \"Start\"", "Repeated page title")
                .replace("content=\"Home page\"", "content=\"A shared description long enough to trigger duplicate metadata across these pages.\"")
                .replace("<h1>Repeated page title</h1>", "<h1>One</h1><h1>Two</h1>")
                .replace("</body>", "<img src=\"decorative.png\" alt=\"\"/><img src=\"missing-alt.png\"/></body>");
        String guideHtml = Files.readString(guide).replace("Guide &amp; \"Quotes\"", "Repeated page title")
                .replace("content=\"Guide page\"", "content=\"A shared description long enough to trigger duplicate metadata across these pages.\"")
                .replace("<h1>Guide &amp; \"Quotes\"</h1>", "<p>No heading</p>");
        Files.writeString(home, homeHtml);
        Files.writeString(guide, guideHtml);

        ProcessResult result = runCms(site, "content/index.xml");

        assertSuccess(result);
        assertTrue(result.output.contains("=== SeoDiagnostics ==="), result.output);
        assertTrue(result.output.contains("WARNING: Duplicate title"), result.output);
        assertTrue(result.output.contains("WARNING: Duplicate meta description"), result.output);
        assertTrue(result.output.contains("WARNING: Missing image alt"), result.output);
        assertTrue(result.output.contains("WARNING: Multiple H1 headings (2)"), result.output);
        assertTrue(result.output.contains("WARNING: Missing canonical declaration") == false, result.output);
        assertFalse(result.output.substring(result.output.indexOf("=== SeoDiagnostics ===")).contains("decorative.png"), "alt=\"\" is explicitly decorative.\n" + result.output);
        assertTrue(result.output.contains("Errors: ") && result.output.contains("Warnings: ") && result.output.contains("Notices: "), result.output);
    }

    @Test
    // Covers empty metadata and absent or repeated canonical links without relying on XSLT defaults.
    void diagnosesMissingMetadataAndCanonicalDeclarationCounts() throws Exception {
        Path root = temporaryDirectory.resolve("seo-output");
        Files.createDirectories(root);
        Files.writeString(root.resolve("missing.html"), "<html><head><title> </title></head><body></body></html>");
        Files.writeString(root.resolve("multiple.html"), "<html><head><title>A sufficiently long page title</title>"
                + "<meta name='description' content='This description is comfortably within the recommended advisory length range.'/>"
                + "<link rel='canonical' href='https://example.test/a'/><link href='https://example.test/b' rel='canonical'/></head>"
                + "<body><h1>Heading</h1></body></html>");
        Files.writeString(root.resolve("length.html"), "<html><head><title>Short</title><meta name='description' content='tiny'/></head><body><h1>Heading</h1></body></html>");
        var original = System.out;
        var captured = new java.io.ByteArrayOutputStream();
        try {
            System.setOut(new java.io.PrintStream(captured, true, StandardCharsets.UTF_8));
            SeoDiagnostics.report(root);
        } finally {
            System.setOut(original);
        }
        String report = captured.toString(StandardCharsets.UTF_8);
        assertTrue(report.contains("ERROR: Missing or empty title"), report);
        assertTrue(report.contains("ERROR: Missing or empty meta description"), report);
        assertTrue(report.contains("WARNING: Missing H1 heading"), report);
        assertTrue(report.contains("WARNING: Missing canonical declaration"), report);
        assertTrue(report.contains("WARNING: Multiple canonical declarations (2)"), report);
        assertTrue(report.contains("NOTICE: Suspicious title length"), report);
        assertTrue(report.contains("NOTICE: Suspicious description length"), report);
    }

    private ProcessResult runCms(Path workingDirectory, String... arguments) throws Exception {
        Path stagedClasses = temporaryDirectory.resolve("cms/cms/target/classes");
        Files.createDirectories(stagedClasses);
        // Cms derives the shared resource root from its code source; staging only compiled classes reproduces
        // the packaged JAR's directory relationship while the runtime dependencies remain on Surefire's classpath.
        copyTree(Path.of("target/classes"), stagedClasses);
        // Compiled classes resolve two parents above target/classes, matching the repository resource root.
        Path resourceRoot = temporaryDirectory.resolve("cms");
        copyTree(CMS_REPOSITORY.resolve("xslt"), resourceRoot.resolve("xslt"));
        copyTree(CMS_REPOSITORY.resolve("page"), resourceRoot.resolve("page"));
        copyTree(CMS_REPOSITORY.resolve("page-search"), resourceRoot.resolve("page-search"));

        String surefireClasspath = System.getProperty("surefire.test.class.path");
        assertNotNull(surefireClasspath, "Surefire must expose the test runtime classpath for the CMS subprocess.");
        String classpath = stagedClasses + System.getProperty("path.separator") + surefireClasspath;
        var command = new java.util.ArrayList<String>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-cp");
        command.add(classpath);
        command.add(Cms.class.getName());
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command).directory(workingDirectory.toFile()).redirectErrorStream(true).start();
        boolean completed = process.waitFor(PROCESS_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        if (!completed) {
            process.destroyForcibly();
            process.waitFor();
            fail("CMS subprocess exceeded " + PROCESS_TIMEOUT + "; output:\n" + new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        }
        return new ProcessResult(process.exitValue(), new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    private static String jsonLd(String html, String output) {
        String marker = "<script type=\"application/ld+json\">";
        int start = html.indexOf(marker);
        assertTrue(start >= 0, "JSON-LD script is missing.\n" + output);
        start += marker.length();
        int end = html.indexOf("</script>", start);
        assertTrue(end >= 0, "JSON-LD script is not closed.\n" + output);
        return html.substring(start, end).trim();
    }

    private static String publicationClassification(com.google.gson.JsonObject manifest,String path) {
        for(var item:manifest.getAsJsonArray("files")) {
            var file=item.getAsJsonObject();
            if(file.get("path").getAsString().equals(path)) return file.get("classification").getAsString();
        }
        return "missing";
    }
    private static boolean publicationRoot(com.google.gson.JsonObject manifest,String path) {
        for(var item:manifest.getAsJsonArray("files")) {
            var file=item.getAsJsonObject();
            if(file.get("path").getAsString().equals(path)) return file.get("root").getAsBoolean();
        }
        return false;
    }

    private static void assertSuccess(ProcessResult result) {
        assertEquals(0, result.exitCode, "CMS subprocess failed.\n" + result.output);
    }

    private static byte[] readBytes(Path path) {
        try { return Files.readAllBytes(path); } catch (IOException e) { throw new RuntimeException(e); }
    }

    private static String xmlAttribute(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;").replace("'", "&apos;")
                .replace("\r", "&#13;").replace("\n", "&#10;");
    }

    private static void copyTree(Path source, Path target) throws IOException {
        if (!Files.exists(source)) return;
        try (Stream<Path> paths = Files.walk(source)) {
            for (Path path : paths.toList()) {
                Path destination = target.resolve(source.relativize(path));
                if (Files.isDirectory(path)) Files.createDirectories(destination);
                else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(path, destination, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (Stream<Path> paths = Files.walk(path)) {
            for (Path item : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(item);
        }
    }

    private record ProcessResult(int exitCode, String output) { }
}
