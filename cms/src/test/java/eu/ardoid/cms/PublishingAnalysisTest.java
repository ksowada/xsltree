package eu.ardoid.cms;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PublishingAnalysisTest {
    @TempDir Path temp;

    @Test void reportsRootsDependenciesUncertaintyAndCandidatesDeterministically() throws Exception {
        Path site=temp.resolve("site"), content=site.resolve("content"), dest=site.resolve("dest"), shared=temp.resolve("cms-page");
        Files.createDirectories(content.resolve("nested")); Files.createDirectories(dest.resolve("nested")); Files.createDirectories(dest.resolve("css")); Files.createDirectories(dest.resolve("assets")); Files.createDirectories(dest.resolve("downloads")); Files.createDirectories(shared);
        Path index=content.resolve("index.xml");
        Files.writeString(index,"<pages><page link=\"nested/index.html\"/></pages>");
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
        assertTrue(manifest.equals(site.resolve("dest-publishing-manifest.json")));
        assertTrue(json.contains("required-generated-page") && json.contains("nested/index.html"));
        assertTrue(json.contains("required-cms-artifact") && json.contains("keywords-data.js"));
        assertTrue(json.contains("required-cms-resource") && json.contains("header.js"));
        for(String path:new String[]{"css/main.css","css/theme.css","css/nested.css","assets/photo.png","assets/icon mark.svg","assets/svg-image.png","downloads/guide.pdf","old.html","assets/api/data.json"}) {
            assertEquals("required-copied-asset", classification(json,path),path);
        }
        assertTrue(json.contains("PATH_TRAVERSAL"));
        assertTrue(json.contains("not-there.png"));
        assertEquals("required-copied-asset",classification(json,"media/index.html"));
        assertTrue(json.contains("Computed or dynamic JavaScript resource path"));
        assertTrue(json.contains("unreferenced-candidate-review-required") && json.contains("unused.jpg"));
        assertTrue(json.contains("destination path was overwritten during generation") && json.contains("index.json"));
        assertFalse(Files.exists(site.resolve("outside.txt")));
        assertEquals(json,Files.readString(PublishingAnalysis.report(index,dest,shared)));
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
}
