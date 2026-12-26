package eu.ardoid.cms;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PublishingAnalysisTest {
    @TempDir Path temp;

    @Test void ignoresCommentedOutHtmlReferencesButKeepsLiveAssets() throws Exception {
        Path content=temp.resolve("site/content"), dest=temp.resolve("site/dest"), shared=temp.resolve("shared");
        Files.createDirectories(content);
        Files.createDirectories(dest.resolve("scripts/src"));
        Files.createDirectories(shared);
        Files.writeString(content.resolve("index.xml"),"<pages><page link='index.html'/></pages>");
        Files.writeString(dest.resolve("index.html"),"""
                <html><body>
                <!-- <script src="scripts/src/old.js"></script>
                     <img src="missing.png"> -->
                <script src="scripts/live.js"></script>
                </body></html>
                """);
        Files.writeString(dest.resolve("scripts/src/old.js"),"");
        Files.writeString(dest.resolve("scripts/live.js"),"");
        var result=PublishingAnalysis.inspect(content.resolve("index.xml"),dest,shared);
        assertFalse(result.requiredFiles().contains("scripts/src/old.js"));
        assertTrue(result.requiredFiles().contains("scripts/live.js"));
        assertTrue(result.missingReferences().stream().noneMatch(s->s.contains("missing.png")));
    }

    @Test void reportsRootsDependenciesUncertaintyAndCandidatesDeterministically() throws Exception {
        Path site=temp.resolve("site"), content=site.resolve("content"), dest=site.resolve("dest"), shared=temp.resolve("cms-page");
        Files.createDirectories(content.resolve("nested")); Files.createDirectories(dest.resolve("nested")); Files.createDirectories(dest.resolve("css")); Files.createDirectories(dest.resolve("assets")); Files.createDirectories(dest.resolve("downloads")); Files.createDirectories(shared);
        Path index=content.resolve("index.xml");
        Files.writeString(index,"<pages><page link=\"nested/index.html\"/></pages>");
        Files.writeString(content.resolve("nested/index.html"),"<html><body>source page</body></html>");
        Files.writeString(content.resolve("index.json"),"source collision");
        Files.writeString(dest.resolve("nested/index.html"),"<html><head><link rel='stylesheet' href='../css/main.css?v=2#top'/><link rel='icon' href='/assets/icon%20mark.svg'/></head><body><img src='../assets/photo.png?size=2#x'/><img src='../assets/not-there.png'/><img srcset='../assets/a.png 1x, ../assets/b.png 2x'/><a href='../downloads/guide.pdf#page=2'>download</a><a href='../old.html'>old</a><a href='../media/'>media</a><a href='../../outside.txt'>bad</a><script src='../assets/app.js'></script></body></html>");
        Files.writeString(dest.resolve("css/main.css"),"@import './theme.css'; .x{background:url('../assets/bg.png?v=1')} ");
        Files.writeString(dest.resolve("css/theme.css"),"@import url('./nested.css'); @font-face{src:url('../assets/font.woff2')}");
        Files.writeString(dest.resolve("css/nested.css"),"body{background:url('/assets/root.png')}");
        Files.writeString(dest.resolve("assets/app.js"),"fetch('api/data.json?v=1'); const p=base + '/private.bin'; fetch(p);");
        Files.writeString(dest.resolve("assets/icon mark.svg"),"<svg xmlns='http://www.w3.org/2000/svg'><image href='svg-image.png'/></svg>");
        for(String f:new String[]{"assets/photo.png","assets/a.png","assets/b.png","assets/bg.png","assets/font.woff2","assets/root.png","assets/svg-image.png","downloads/guide.pdf","old.html","assets/api/data.json","media/index.html","sitemap/index.html","index.json","keywords-data.js","keywords.json","sitemap.xml","timestamps.xml","image-dimensions.xml","temp.xml","unused.jpg"}) { Path p=dest.resolve(f); Files.createDirectories(p.getParent()); if(!Files.exists(p))Files.writeString(p,"fixture"); }
        Files.writeString(shared.resolve("header.js"),"// shared runtime"); Files.copy(shared.resolve("header.js"),dest.resolve("header.js"));
        Path manifest=PublishingAnalysis.report(index,dest,shared); String json=Files.readString(manifest);
        assertTrue(manifest.equals(site.resolve("build/publishing-manifest.json")));
        assertTrue(Files.isDirectory(site.resolve("build")));
        assertFalse(Files.exists(content.resolve("publishing-manifest.json")));
        assertTrue(json.contains("required-generated-page") && json.contains("nested/index.html"));
        assertTrue(json.contains("required-cms-artifact") && json.contains("keywords-data.js"));
        assertTrue(JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("publishingIncludes").isEmpty());
        assertTrue(json.contains("required-cms-resource") && json.contains("header.js"));
        for(String path:new String[]{"css/main.css","css/theme.css","css/nested.css","assets/photo.png","assets/icon mark.svg","assets/svg-image.png","downloads/guide.pdf","old.html","assets/api/data.json"}) {
            assertEquals("required-copied-asset", classification(json,path),path);
        }
        assertTrue(json.contains("../../outside.txt"));
        assertTrue(json.contains("not-there.png"));
        assertEquals("required-copied-asset",classification(json,"media/index.html"));
        assertTrue(json.contains("Unresolved JavaScript fetch() resource URL"));
        assertTrue(json.contains("unreferenced-candidate-review-required") && json.contains("unused.jpg"));
        assertTrue(json.contains("expected generated-page overwrite") && json.contains("nested/index.html"));
        assertTrue(json.contains("expected CMS-generated artifact overwrite") && json.contains("index.json"));
        assertFalse(Files.exists(site.resolve("outside.txt")));
        assertEquals(json,Files.readString(PublishingAnalysis.report(index,dest,shared)));
    }

    @Test void refusesToPlaceReportsInsideSourceContent() throws Exception {
        Path content=temp.resolve("site/content"), dest=content.resolve("dest"), shared=temp.resolve("cms-page");
        Files.createDirectories(dest);
        Files.createDirectories(shared);
        Path index=content.resolve("index.xml");
        Files.writeString(index,"<pages><page link='index.html'/></pages>");
        Files.writeString(dest.resolve("index.html"),"<html/>");

        assertThrows(java.io.IOException.class,()->PublishingAnalysis.report(index,dest,shared));
        assertFalse(Files.exists(content.resolve("build")));
        assertEquals("<pages><page link='index.html'/></pages>",Files.readString(index));
    }

    @Test void distinguishesDynamicResourceLoadsFromOrdinaryJavaScriptExpressions() throws Exception {
        Path site=temp.resolve("site"), content=site.resolve("content"), dest=site.resolve("dest"), shared=temp.resolve("cms-page");
        Files.createDirectories(content); Files.createDirectories(dest); Files.createDirectories(shared);
        Files.writeString(content.resolve("index.xml"),"<pages><page link='index.html'/></pages>");
        Files.writeString(content.resolve("index.html"),"<html/>");
        Files.writeString(dest.resolve("index.html"),"<script src='app.js'></script>");
        Files.writeString(dest.resolve("app.js"),"const menu = document.querySelector('script[data-menu-url]')?.dataset.menuUrl; const text = base + '/asset'; const el = document.querySelector('img'); el.src = '/fixed.png'; fetch(path); import(moduleName); xhr.open('GET', endpoint); new Worker(workerUrl);");
        Files.writeString(dest.resolve("fixed.png"),"image");
        var result=PublishingAnalysis.inspect(content.resolve("index.xml"),dest,shared);
        assertEquals(4,result.uncertainDependencies().size());
        assertTrue(result.uncertainDependencies().containsAll(List.of("app.js: Unresolved JavaScript import() resource URL", "app.js: Unresolved JavaScript fetch() resource URL", "app.js: Unresolved JavaScript new Worker() resource URL", "app.js: Unresolved JavaScript XMLHttpRequest.open() resource URL")));
        assertTrue(result.requiredFiles().contains("fixed.png"));
    }

    @Test void resolvesFetchUrlDeclaredOnGeneratedScriptElement() throws Exception {
        Path site=temp.resolve("site"), content=site.resolve("content"), dest=site.resolve("dest"), shared=temp.resolve("cms-page");
        Files.createDirectories(content); Files.createDirectories(dest); Files.createDirectories(shared);
        Files.writeString(content.resolve("index.xml"),"<pages><page link='index.html'/></pages>");
        Files.writeString(content.resolve("index.html"),"<html/>");
        Files.writeString(dest.resolve("index.html"),"<script src='header.js' data-menu-url='index.json'></script>");
        Files.writeString(dest.resolve("header.js"),"async function loadMenuData(){ const menuUrl = document.querySelector('script[data-menu-url]')?.dataset.menuUrl; return fetch(menuUrl); }");
        Files.writeString(dest.resolve("index.json"),"[]");
        Files.writeString(shared.resolve("header.js"),Files.readString(dest.resolve("header.js")));

        var result=PublishingAnalysis.inspect(content.resolve("index.xml"),dest,shared);
        assertTrue(result.uncertainDependencies().isEmpty(),result.uncertainDependencies().toString());
        assertTrue(result.requiredFiles().contains("index.json"));
    }

    @Test void onlyResourceLoadingDomAssignmentsAreUncertain() throws Exception {
        Path site=temp.resolve("site"), content=site.resolve("content"), dest=site.resolve("dest"), shared=temp.resolve("cms-page");
        Files.createDirectories(content); Files.createDirectories(dest); Files.createDirectories(shared);
        Files.writeString(content.resolve("index.xml"),"<pages><page link='index.html'/></pages>");
        Files.writeString(content.resolve("index.html"),"<html/>");
        Files.writeString(dest.resolve("index.html"),"<script src='app.js'></script>");
        Files.writeString(dest.resolve("app.js"),"const options = {}; options.src = runtimePath; const image = document.createElement('img'); image.src = runtimePath; const link = document.createElement('a'); link.href = runtimePath;");
        Files.writeString(shared.resolve("app.js"),Files.readString(dest.resolve("app.js")));

        var result=PublishingAnalysis.inspect(content.resolve("index.xml"),dest,shared);
        assertEquals(List.of("app.js: Unresolved JavaScript img.src resource URL assignment"),result.uncertainDependencies());
    }

    @Test void resolvesGeneratedSitemapRoutesAndFormActions() throws Exception {
        Path site=temp.resolve("site"), content=site.resolve("content"), dest=site.resolve("dest"), shared=temp.resolve("cms-page");
        Files.createDirectories(content); Files.createDirectories(dest.resolve("sitemap")); Files.createDirectories(dest.resolve("assets"));
        Files.createDirectories(dest.resolve("section")); Files.createDirectories(dest.resolve("forms"));
        Path index=content.resolve("index.xml");
        Files.writeString(index,"<pages><logo>missing-logo.png</logo><page link='home.html' img='missing-source-image.png'/><page link='index.html'/></pages>");
        Files.writeString(content.resolve("home.html"),"<html/>");
        Files.writeString(content.resolve("index.html"),"<html/>");
        Files.writeString(dest.resolve("home.html"),"<html><body><img src='/assets/root.png'/></body></html>");
        Files.writeString(dest.resolve("sitemap/index.html"),"<html><body><img src='../assets/map.png'/></body></html>");
        Files.writeString(dest.resolve("forms/form.html"),"<html><form action='send.php'></form><form action='missing.php'></form></html>");
        Files.writeString(dest.resolve("forms/send.php"),"<?php echo 'ok'; ?>");
        Files.writeString(dest.resolve("section/index.html"),"<html/>");
        Files.writeString(dest.resolve("404.html"),"<html/>");
        Files.writeString(dest.resolve("assets/root.png"),"root"); Files.writeString(dest.resolve("assets/map.png"),"map");
        Files.writeString(dest.resolve("assets/literal space.png"),"space"); Files.writeString(dest.resolve("assets/encoded name.png"),"encoded");
        Files.writeString(dest.resolve("assets/excess.png"),"excess");
        Files.writeString(dest.resolve("index.html"),"<html><a href='/404?from=link#top'>404</a><a href='/section'>dir</a><a href='/forms/form.html'>form</a><img src='assets/literal space.png'/><img src='assets/encoded%20name.png'/><img src='../../../assets/excess.png'/></html>");
        Path manifest=PublishingAnalysis.report(index,dest,shared); String json=Files.readString(manifest);
        for(String path:new String[]{"assets/root.png","assets/map.png","assets/literal space.png","assets/encoded name.png","assets/excess.png","section/index.html","404.html"})
            assertEquals("required-copied-asset",classification(json,path),path);
        assertEquals("required-copied-asset",classification(json,"forms/send.php"));
        assertTrue(json.contains("missing.php"));
        assertFalse(json.contains("PHP/server-side route or runtime dependency requires review"));
        assertFalse(json.contains("missing-logo.png"));
        assertFalse(json.contains("missing-source-image.png"));
    }

    private static String classification(String json,String path) {
        for(var file:JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("files")) {
            var object=file.getAsJsonObject(); if(object.get("path").getAsString().equals(path)) return object.get("classification").getAsString();
        }
        return "missing";
    }

    @Test void reportsSymlinkEscapeWhenSupported() throws Exception {
        Path site=temp.resolve("site"), content=site.resolve("content"), dest=site.resolve("dest"), outside=temp.resolve("outside.txt");
        Files.createDirectories(content); Files.createDirectories(dest); Files.writeString(outside,"outside"); Files.writeString(content.resolve("index.xml"),"<pages><page link='index.html'/></pages>");
        Files.writeString(dest.resolve("index.html"),"<img src='escape/outside.txt'/>");
        try { Files.createSymbolicLink(dest.resolve("escape"),outside.getParent()); } catch (UnsupportedOperationException|SecurityException|java.io.IOException e) { return; }
        Path manifest=PublishingAnalysis.report(content.resolve("index.xml"),dest,temp.resolve("empty-page"));
        assertTrue(Files.readString(manifest).contains("SYMLINK_ESCAPE"));
    }

    @Test void reportsExplicitFileAndRecursiveDirectoryIncludesDeterministically() throws Exception {
        Path site=temp.resolve("site"), content=site.resolve("content"), dest=site.resolve("dest"), shared=temp.resolve("cms-page");
        Files.createDirectories(content.resolve("scripts/runtime/nested")); Files.createDirectories(dest.resolve("scripts/runtime/nested")); Files.createDirectories(shared);
        Files.writeString(content.resolve("index.xml"),"<pages><all/><publish><include>robots.txt</include><include>robots.txt</include><include>scripts/runtime/</include><include>scripts/runtime/</include><include>missing.txt</include><include>../outside.txt</include><include>/absolute.txt</include></publish><page link='index.html'/></pages>");
        Files.writeString(content.resolve("robots.txt"),"User-agent: *"); Files.writeString(dest.resolve("robots.txt"),"User-agent: *");
        Files.writeString(content.resolve("scripts/runtime/app.js"),"const ready = true;"); Files.writeString(dest.resolve("scripts/runtime/app.js"),"const ready = true;");
        Files.writeString(content.resolve("scripts/runtime/nested/data.json"),"{}"); Files.writeString(dest.resolve("scripts/runtime/nested/data.json"),"{}");
        Files.writeString(dest.resolve("index.xml"),"<pages/>"); Files.writeString(dest.resolve("index.html"),"<html/>"); Files.writeString(content.resolve("index.html"),"<html/>");

        Path manifest=PublishingAnalysis.report(content.resolve("index.xml"),dest,shared); String json=Files.readString(manifest);
        var parsed=JsonParser.parseString(json).getAsJsonObject();
        assertEquals(5,parsed.getAsJsonArray("publishingIncludes").size());
        assertEquals("required-explicit-include",classification(json,"robots.txt"));
        assertEquals("required-explicit-include",classification(json,"scripts/runtime/app.js"));
        assertEquals("required-explicit-include",classification(json,"scripts/runtime/nested/data.json"));
        assertTrue(parsed.getAsJsonArray("files").toString().contains("scripts/runtime/"));
        assertEquals("unreferenced-candidate",classification(json,"index.xml"),"Configuration alone must not make the copied index a publication root");
        assertTrue(json.contains("missing.txt") && json.contains("Path does not exist"));
        assertTrue(json.contains("../outside.txt") && json.contains("escapes the website source root"));
        assertTrue(json.contains("/absolute.txt") && json.contains("must be relative"));
        assertEquals(json,Files.readString(PublishingAnalysis.report(content.resolve("index.xml"),dest,shared)));
    }

    @Test void reportsSourceSymlinkEscapeInAnIncludedDirectoryWhenSupported() throws Exception {
        Path site=temp.resolve("site"), content=site.resolve("content"), dest=site.resolve("dest"), outside=temp.resolve("secret.txt"), shared=temp.resolve("cms-page");
        Files.createDirectories(content.resolve("runtime")); Files.createDirectories(dest.resolve("runtime")); Files.createDirectories(shared);
        Files.writeString(content.resolve("index.xml"),"<pages><publish><include>runtime/</include><include>runtime/escape.txt</include></publish><page link='index.html'/></pages>");
        Files.writeString(content.resolve("index.html"),"<html/>"); Files.writeString(dest.resolve("index.html"),"<html/>");
        Files.writeString(content.resolve("runtime/safe.txt"),"safe"); Files.writeString(dest.resolve("runtime/safe.txt"),"safe"); Files.writeString(outside,"secret");
        try { Files.createSymbolicLink(content.resolve("runtime/escape.txt"),outside); }
        catch(UnsupportedOperationException|SecurityException|java.io.IOException e) { return; }
        Path manifest=PublishingAnalysis.report(content.resolve("index.xml"),dest,shared); String json=Files.readString(manifest);
        assertEquals("required-explicit-include",classification(json,"runtime/safe.txt"));
        assertFalse(json.contains("runtime/escape.txt\",\"classification"));
        assertTrue(json.contains("Symlink escape in included directory"));
        assertTrue(json.contains("runtime/escape.txt") && json.contains("Symlink escapes the website source root"));
    }
}
