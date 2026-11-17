package eu.ardoid.cms;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises the executable shaded artifact with the repository's external resources. */
class CmsJarIT {
    private static final Duration PROCESS_TIMEOUT = Duration.ofSeconds(60);
    private static final Path MODULE_DIRECTORY = moduleDirectory();

    @TempDir Path temporaryDirectory;

    @Test
    void packagedJarGeneratesCompleteSiteUsingExternalResources() throws Exception {
        Path site = temporaryDirectory.resolve("site");
        copyTree(MODULE_DIRECTORY.resolve("src/test/resources/fixture"), site.resolve("content"));

        ProcessResult result = runJar(site, "content/index.xml");

        assertEquals(0, result.exitCode, "Packaged CMS failed.\n" + result.output);
        assertTrue(site.startsWith(temporaryDirectory), "The fixture must stay isolated from website repositories.");
        assertTrue(Files.isRegularFile(site.resolve("dest/index.html")), result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/index.json")), result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/keywords-data.js")), result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/keywords.json")), result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/sitemap/index.html")), result.output);
        assertTrue(Files.isRegularFile(site.resolve("dest/header.js")), result.output);

        var navigation = JsonParser.parseString(Files.readString(site.resolve("dest/index.json"))).getAsJsonArray();
        assertEquals("Home & \"Start\"", navigation.get(0).getAsJsonObject().get("title").getAsString());
        assertEquals("guide/index.html", navigation.get(0).getAsJsonObject()
                .getAsJsonArray("children").get(0).getAsJsonObject().get("link").getAsString());

        String home = Files.readString(site.resolve("dest/index.html"));
        assertTrue(home.contains("Regression Site"), "External page stylesheet did not transform the page.\n" + result.output);
        assertTrue(home.contains("data-menu-url=\"index.json\""), "Shared navigation integration is missing.\n" + result.output);
        assertTrue(Files.readString(site.resolve("dest/sitemap/index.html")).contains("<title>Sitemap | Regression Site</title>"),
                "External sitemap stylesheet did not run.\n" + result.output);
    }

    @Test
    void packagedJarReturnsNonzeroForMissingInput() throws Exception {
        Path site = temporaryDirectory.resolve("failure-site");
        Files.createDirectories(site);

        ProcessResult result = runJar(site, "content/missing.xml");

        assertNotEquals(0, result.exitCode, "A missing index must fail.\n" + result.output);
        assertTrue(result.output.contains("does not exist"), "Failure should identify the missing input.\n" + result.output);
        assertFalse(Files.exists(site.resolve("dest")), "Invalid input must not create or clear output.\n" + result.output);
    }

    private ProcessResult runJar(Path workingDirectory, String... arguments) throws Exception {
        Path jar = MODULE_DIRECTORY.resolve("target/cms-1.0-SNAPSHOT.jar");
        assertTrue(Files.isRegularFile(jar), "Shaded JAR must have been built in package phase: " + jar);
        var command = new java.util.ArrayList<String>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-jar");
        command.add(jar.toString());
        command.addAll(java.util.List.of(arguments));
        Process process = new ProcessBuilder(command).directory(workingDirectory.toFile()).redirectErrorStream(true).start();
        boolean completed = process.waitFor(PROCESS_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        if (!completed) {
            process.destroyForcibly();
            process.waitFor();
            fail("Packaged CMS exceeded " + PROCESS_TIMEOUT + "; output:\n" + new String(process.getInputStream().readAllBytes()));
        }
        return new ProcessResult(process.exitValue(), new String(process.getInputStream().readAllBytes()));
    }

    private static Path moduleDirectory() {
        try {
            return Path.of(CmsJarIT.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                    .getParent().getParent();
        } catch (java.net.URISyntaxException e) {
            throw new IllegalStateException("Cannot locate Maven module from test classes.", e);
        }
    }

    // The packaged artifact locates shared resources beside the repository's cms/ module.
    private static void copyTree(Path source, Path target) throws IOException {
        try (Stream<Path> paths = Files.walk(source)) {
            for (Path path : paths.toList()) {
                Path destination = target.resolve(source.relativize(path));
                if (Files.isDirectory(path)) Files.createDirectories(destination);
                else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(path, destination);
                }
            }
        }
    }

    private record ProcessResult(int exitCode, String output) { }
}
