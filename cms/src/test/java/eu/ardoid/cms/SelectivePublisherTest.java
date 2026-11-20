package eu.ardoid.cms;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SelectivePublisherTest {
    @TempDir Path temp;

    @Test void selectivelyPromotesValidatedGeneratedCssRuntimeAndExplicitRoots() throws Exception {
        Fixture f=fixture("selective","");
        f.writeSourceAndOutput("index.html","<html><head><link rel='stylesheet' href='css/site.css'/><script src='scripts/main.js'></script></head><body><img src='images/logo.svg'/></body></html>");
        f.writeSourceAndOutput("css/site.css","@import './theme.css'; body{background:url('../images/background.png')}");
        f.writeSourceAndOutput("css/theme.css","@font-face{src:url('../fonts/site.woff2')}");
        f.writeSourceAndOutput("scripts/main.js","import './runtime.js';");
        f.writeSourceAndOutput("scripts/runtime.js","window.ready = true;");
        f.writeSourceAndOutput("images/logo.svg","<svg/>");
        f.writeSourceAndOutput("images/background.png","background");
        f.writeSourceAndOutput("fonts/site.woff2","font");
        f.writeSourceAndOutput("config/robots.txt","User-agent: *");
        f.writeSourceAndOutput("runtime/data.json","{}");
        f.writeSourceAndOutput("unused/original.jpg","private source image");
        f.writeSourceAndOutput("sitemap/index.html","<html/>");
        f.writeSourceAndOutput("index.json","{}");
        f.writeSourceAndOutput("header.js","// shared header runtime");
        Files.writeString(f.content.resolve("index.html"),"<html>source version</html>");

        PublishingAnalysis.AnalysisResult analysis=PublishingAnalysis.reportWithResult(f.index,f.dest,f.shared);
        SelectivePublisher.Result result=SelectivePublisher.execute(f.index,f.dest,f.shared,analysis,PublishingAnalysis.options(f.index));
        assertTrue(result.promoted(),result.blockers().toString());
        for(String path:List.of("index.html","sitemap/index.html","index.json","keywords.json","css/site.css","css/theme.css","images/logo.svg","images/background.png","fonts/site.woff2","scripts/main.js","scripts/runtime.js","config/robots.txt","runtime/data.json","header.js"))
            assertTrue(Files.isRegularFile(f.dest.resolve(path)),path);
        assertFalse(Files.exists(f.dest.resolve("unused/original.jpg")));
        assertTrue(Files.isRegularFile(f.content.resolve("unused/original.jpg")));
        assertEquals("<html>source version</html>",Files.readString(f.content.resolve("index.html")));
        assertEquals("<html><head><link rel='stylesheet' href='css/site.css'/><script src='scripts/main.js'></script></head><body><img src='images/logo.svg'/></body></html>",
                Files.readString(f.dest.resolve("index.html")));
        assertTrue(result.omittedFiles()>0);
        var report=JsonParser.parseString(Files.readString(result.reportPath())).getAsJsonObject();
        assertEquals("validated",report.get("status").getAsString());
        assertTrue(report.getAsJsonObject("omitted").getAsJsonArray("categories").toString().contains(".jpg"));
        assertTrue(Files.readString(f.site.resolve("build/publishing-manifest.json")).contains("expected generated-page overwrite"));
        assertFalse(Files.exists(f.content.resolve("build")),"Publishing reports must not be created inside source content.");
    }

    @Test void reachablePhpHandlerAloneDoesNotBlockSelectivePublishing() throws Exception {
        Fixture f=fixture("selective","");
        f.writeSourceAndOutput("index.html","<html><form action='contact/send.php'></form></html>");
        f.writeSourceAndOutput("contact/send.php","<?php echo 'sent'; ?>");
        f.writeSourceAndOutput("unused.txt","omit after validated selection");
        PublishingAnalysis.AnalysisResult analysis=PublishingAnalysis.reportWithResult(f.index,f.dest,f.shared);
        assertTrue(analysis.uncertainDependencies().isEmpty());
        SelectivePublisher.Result result=SelectivePublisher.execute(f.index,f.dest,f.shared,analysis,PublishingAnalysis.options(f.index));
        assertTrue(result.promoted(),result.blockers().toString());
        assertTrue(Files.isRegularFile(f.dest.resolve("contact/send.php")));
        assertFalse(Files.exists(f.dest.resolve("unused.txt")));
    }

    @Test void stagedAnalysisChecksIncludedUrlTargetWithoutInspectingAppContents() throws Exception {
        Fixture f=fixture("selective","");
        Files.writeString(f.index,Files.readString(f.index).replace("</publish>","<include>apps/sample/</include></publish>"));
        f.writeSourceAndOutput("index.html","<html><a href='/apps/sample/'>App</a></html>");
        f.writeSourceAndOutput("apps/sample/index.html","<html><script src='missing-app-runtime.js'></script></html>");
        f.writeSourceAndOutput("apps/sample/unused.txt","keep me");
        PublishingAnalysis.AnalysisResult analysis=PublishingAnalysis.reportWithResult(f.index,f.dest,f.shared);
        assertTrue(analysis.missingReferences().isEmpty(),analysis.missingReferences().toString());
        SelectivePublisher.Result result=SelectivePublisher.execute(f.index,f.dest,f.shared,analysis,PublishingAnalysis.options(f.index));
        assertTrue(result.promoted(),result.blockers().toString());
        assertTrue(Files.isRegularFile(f.dest.resolve("apps/sample/index.html")));
        assertTrue(Files.isRegularFile(f.dest.resolve("apps/sample/unused.txt")));
        var staged=PublishingAnalysis.inspect(f.index,f.dest,f.shared);
        assertTrue(staged.missingReferences().isEmpty(),staged.missingReferences().toString());
    }

    @Test void computedJavaScriptResourceStillBlocksSelectivePublishing() throws Exception {
        Fixture f=fixture("selective","");
        f.writeSourceAndOutput("index.html","<html><script src='app.js'></script></html>");
        f.writeSourceAndOutput("app.js","fetch(runtimeEndpoint);");
        f.writeSourceAndOutput("unused.txt","retain full copy while blocked");
        PublishingAnalysis.AnalysisResult analysis=PublishingAnalysis.reportWithResult(f.index,f.dest,f.shared);
        ByteArrayOutputStream captured=new ByteArrayOutputStream();
        PrintStream original=System.out;
        SelectivePublisher.Result result;
        try {
            System.setOut(new PrintStream(captured,true,StandardCharsets.UTF_8));
            result=SelectivePublisher.execute(f.index,f.dest,f.shared,analysis,PublishingAnalysis.options(f.index));
        } finally { System.setOut(original); }
        assertFalse(result.promoted());
        assertTrue(result.blockers().stream().anyMatch(s->s.contains("fetch()")));
        assertTrue(Files.isRegularFile(f.dest.resolve("unused.txt")),"Blocked selection must leave full-copy dest intact");
        assertTrue(Files.readString(result.reportPath()).contains("\"status\": \"blocked\""));
        String console=captured.toString(StandardCharsets.UTF_8);
        assertEquals(1,console.split("app.js: Unresolved JavaScript fetch\\(\\) resource URL",-1).length-1,console);
        assertTrue(Files.readString(result.reportPath()).contains("Candidate has unreviewed uncertainty"),"JSON retains candidate analysis details");
    }

    @Test void promotedDirectoriesRemainTraversableAndPreserveFileModes() throws Exception {
        Fixture f=fixture("selective","");
        f.writeSourceAndOutput("index.html","<html/>");
        f.writeSourceAndOutput("runtime/nested/site.dat","public data");
        try { Files.getPosixFilePermissions(f.dest); }
        catch(UnsupportedOperationException e) { return; }

        var directoryMode=PosixFilePermissions.fromString("rwxr-xr-x");
        Files.setPosixFilePermissions(f.dest,directoryMode);
        Files.setPosixFilePermissions(f.dest.resolve("runtime"),directoryMode);
        Files.setPosixFilePermissions(f.dest.resolve("runtime/nested"),directoryMode);
        var fileMode=PosixFilePermissions.fromString("rw-r-----");
        Files.setPosixFilePermissions(f.dest.resolve("runtime/nested/site.dat"),fileMode);
        var privateSourceMode=PosixFilePermissions.fromString("rwx------");
        Files.setPosixFilePermissions(f.content.resolve("runtime"),privateSourceMode);
        Files.setPosixFilePermissions(f.content.resolve("runtime/nested"),privateSourceMode);

        PublishingAnalysis.AnalysisResult analysis=PublishingAnalysis.reportWithResult(f.index,f.dest,f.shared);
        SelectivePublisher.Result result=SelectivePublisher.execute(f.index,f.dest,f.shared,analysis,PublishingAnalysis.options(f.index));
        assertTrue(result.promoted(),result.blockers().toString());
        for(String directory:List.of(".","runtime","runtime/nested"))
            assertTrue(Files.getPosixFilePermissions(f.dest.resolve(directory)).contains(PosixFilePermission.OTHERS_EXECUTE),directory+" must be traversable by another user");
        assertEquals(fileMode,Files.getPosixFilePermissions(f.dest.resolve("runtime/nested/site.dat")));
        assertEquals(privateSourceMode,Files.getPosixFilePermissions(f.content.resolve("runtime")));
        assertEquals(privateSourceMode,Files.getPosixFilePermissions(f.content.resolve("runtime/nested")));
    }

    @Test void missingAndUnsafeIncludesBlockWithoutReplacingFullCopy() throws Exception {
        Fixture f=fixture("selective","");
        Files.writeString(f.index,Files.readString(f.index).replace("</publish>","<include>missing.dat</include><include>../outside.txt</include></publish>"));
        f.writeSourceAndOutput("index.html","<html/>");
        f.writeSourceAndOutput("unused.txt","full output");
        PublishingAnalysis.AnalysisResult analysis=PublishingAnalysis.reportWithResult(f.index,f.dest,f.shared);
        SelectivePublisher.Result result=SelectivePublisher.execute(f.index,f.dest,f.shared,analysis,PublishingAnalysis.options(f.index));
        assertFalse(result.promoted());
        assertTrue(Files.isRegularFile(f.dest.resolve("unused.txt")));
        assertTrue(result.blockers().stream().anyMatch(s->s.contains("missing.dat")));
        assertTrue(result.blockers().stream().anyMatch(s->s.contains("outside.txt")));
    }

    @Test void publishingModeDefaultsToFullCopyAndRejectsUnknownModes() throws Exception {
        Path content=temp.resolve("mode/content"); Files.createDirectories(content);
        Path index=content.resolve("index.xml");
        Files.writeString(index,"<pages><page link='index.html'/></pages>");
        assertFalse(PublishingAnalysis.options(index).selective());
        Files.writeString(index,"<pages><publish><include>runtime/</include></publish><page link='index.html'/></pages>");
        assertFalse(PublishingAnalysis.options(index).selective());
        Files.writeString(index,"<pages><publish mode='unexpected'/></pages>");
        assertThrows(java.io.IOException.class,()->PublishingAnalysis.options(index));
    }

    private Fixture fixture(String mode,String extraAttributes) throws Exception {
        Path site=temp.resolve("site-"+System.nanoTime()), content=site.resolve("content"), dest=site.resolve("dest"), shared=temp.resolve("cms-page");
        Files.createDirectories(content); Files.createDirectories(dest); Files.createDirectories(shared);
        Path index=content.resolve("index.xml");
        Files.writeString(index,"<pages><publish mode='"+mode+"'"+extraAttributes+"><include>config/robots.txt</include><include>runtime/</include></publish><page link='index.html'/></pages>");
        for(String generated:List.of("index.json","keywords-data.js","keywords.json","sitemap.xml","timestamps.xml","image-dimensions.xml","temp.xml","sitemap/index.html"))
            Files.createDirectories(dest.resolve(generated).getParent());
        for(String generated:List.of("index.json","keywords-data.js","keywords.json","sitemap.xml","timestamps.xml","image-dimensions.xml","temp.xml","sitemap/index.html"))
            Files.writeString(dest.resolve(generated),"generated "+generated);
        Files.writeString(content.resolve("index.html"),"<html>source home</html>");
        Files.writeString(dest.resolve("index.html"),"<html>full output placeholder</html>");
        Files.createDirectories(content.resolve("config")); Files.createDirectories(dest.resolve("config"));
        Files.createDirectories(content.resolve("runtime")); Files.createDirectories(dest.resolve("runtime"));
        Files.writeString(content.resolve("config/robots.txt"),"User-agent: *"); Files.writeString(dest.resolve("config/robots.txt"),"User-agent: *");
        Files.writeString(content.resolve("runtime/base.json"),"{}"); Files.writeString(dest.resolve("runtime/base.json"),"{}");
        Files.writeString(shared.resolve("header.js"),"// shared");
        Files.copy(shared.resolve("header.js"),dest.resolve("header.js"));
        return new Fixture(site,content,dest,shared,index);
    }

    private record Fixture(Path site,Path content,Path dest,Path shared,Path index) {
        void writeSourceAndOutput(String relative,String value) throws Exception {
            Path source=content.resolve(relative), output=dest.resolve(relative);
            Files.createDirectories(source.getParent()); Files.createDirectories(output.getParent());
            Files.writeString(source,value); Files.writeString(output,value);
        }
    }
}
