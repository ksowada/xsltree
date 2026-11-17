package eu.ardoid.cms;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.TransformerException;

public class Cms {

    // Prüfen, ob das System Windows ist
    private static final boolean IS_WINDOWS = System.getProperty("os.name").toLowerCase().contains("win");

    /**
     * 
     * @param args[0] ditamapFile
     */
    public static void main(String[] args) {
        System.out.println("=== CMS Orchestrator started ===");
        
        // Reject invalid arguments before the build clears dest or changes any site files.
        if (args.length != 1 || args[0] == null || args[0].isBlank()) {
            System.err.println("Expected exactly one non-empty input XML path.");
            System.exit(1);
        }
        
        // Resolve the input relative to the site's working directory and verify it before touching dest.
        String workingDir = System.getProperty("user.dir");
        
        System.out.println("workingDir:"+workingDir);

        String inputFileStr = args[0];
        System.out.println("inputFile:"+inputFileStr);
        
        File inputFile = new File(workingDir, inputFileStr).getAbsoluteFile();
        if (!inputFile.isFile()) {
            System.err.println("Input XML file does not exist or is not a regular file: " + inputFile);
            System.exit(1);
        }
        File sourceDir = inputFile.getParentFile();
        System.out.println("sourceDir:"+sourceDir.getPath());
        File outputDir = new File(workingDir, "dest");
        String outputDirUri = outputDir.toPath().toUri().toString();
        
        // Locate the running CMS artifact so its shared XSLT and page resources can be resolved.
        File jarFile = null;
        try {
            jarFile = new File(
                    Cms.class.getProtectionDomain()
                            .getCodeSource()
                            .getLocation()
                            .toURI()
            );
        } catch (URISyntaxException ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }
        // Derive the shared CMS resource directory from the artifact location above.
        File jarDirectory = jarFile.getParentFile();
        File webtoolDir = jarDirectory.getParentFile().getParentFile();
        
        System.out.println("jarDirectory:"+jarDirectory);
        
        // declare XSLT files
        File xslInputFile = null;
        File xslOutputFile = null;
        File xsltFile = null;
           
        // dest is generated output; clear it only after validating the input and locating CMS resources.
        try {
            System.out.println("deleteDirectory:"+outputDir.toString());
            FileUtil.deleteDirectory(outputDir.toPath());
        } catch (IOException ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }

        // Copy source assets into dest without writing to source; this must precede sitemap generation.
        try {
            System.out.println("copyDirectory:"+sourceDir.toString());
            FileUtil.copyDirectory(sourceDir.toPath(),outputDir.toPath());
        } catch (IOException ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }

        // Remove the legacy generated navigation script if a prior build or copied source asset left it in dest.
        try {
            Files.deleteIfExists(outputDir.toPath().resolve("index.js"));
        } catch (IOException ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }

        // Generate after copying so the new dest sitemap replaces any copied version without changing source files.
        File sitemapOutputDir = new File(outputDir, "sitemap");
        if (!sitemapOutputDir.exists() && !sitemapOutputDir.mkdirs()) {
            System.err.println("Could not create sitemap output directory: " + sitemapOutputDir);
            System.exit(1);
        }
        File sitemapHtmlFile = new File(sitemapOutputDir, "index.html");
        File sitemapXsltFile = new File(webtoolDir, "xslt/html/sitemap-html.xsl");
        if (sitemapXsltFile.exists()) {
            System.out.println(inputFile.getName() + " => " + sitemapXsltFile.getName() + " => " + sitemapHtmlFile.getName());
            try {
                XsltRunner.transform(inputFile, sitemapXsltFile, sitemapHtmlFile);
            } catch (Exception ex) {
                System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
                System.exit(1);
            }
        }

        // Build the standalone browser-side navigation JSON from the source XML.
        xslInputFile = inputFile;
        xslOutputFile = new File(outputDir, "index.json");
        xsltFile = new File(webtoolDir,"xslt/json/index-to-json.xsl");
        System.out.println(xslInputFile.getName()+" => "+xsltFile.getName()+" => "+xslOutputFile.getName());
        try {
            XsltRunner.transform(xslInputFile, xsltFile, xslOutputFile);
        } catch (Exception ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }
        
        // Copy shared page templates and assets before the page transformation adds references to them.
        File copySource = new File(webtoolDir,"page");
        System.out.println("copyDirectory: page/ to outputDir:"+outputDir.toPath());
        try {
            FileUtil.copyDirectory(copySource.toPath(),outputDir.toPath());
        } catch (IOException ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }

        // Index source image dimensions before XSLT so pages can gain layout data without changing source assets.
        File imageDimensionsFile = new File(outputDir, "image-dimensions.xml");
        try {
            System.out.println("ImageDimensionIndexer => " + imageDimensionsFile.getName());
            ImageDimensionIndexer.indexImages(sourceDir, imageDimensionsFile);
        } catch (IOException ex) {
            System.err.println("CMS failed while generating required image-dimension index: " + ex.getMessage());
            ex.printStackTrace();
            System.exit(1);
        }

        // Enhance site pages with shared metadata and scripts after their resources and image index are ready.
        xslInputFile = inputFile;
        xslOutputFile = new File(outputDir, "temp.xml");
        xsltFile = new File(webtoolDir,"xslt/html/index-pages-add-js.xsl");
        System.out.println(xslInputFile.getName()+" => "+xsltFile.getName()+" => "+xslOutputFile.getName());
        // Saxon cannot read and write the same URI in one transform; snapshot the sitemap at a unique dest URI.
        Path sitemapTransformInput = null;
        Exception transformationException = null;
        try {
            sitemapTransformInput = Files.createTempFile(outputDir.toPath(), ".sitemap-index-", ".html");
            Files.copy(sitemapHtmlFile.toPath(), sitemapTransformInput, StandardCopyOption.REPLACE_EXISTING);
            Map<String, Object> params = new HashMap<>();
            params.put("imageDimensionsFile", imageDimensionsFile.toURI().toString());
            params.put("sitemapHtmlFile", sitemapTransformInput.toUri().toString());
            params.put("sitemapOutputFile", sitemapHtmlFile.toURI().toString());
            XsltRunner.transform(xslInputFile, xsltFile, xslOutputFile, params);
        } catch (Exception ex) {
            transformationException = ex;
        } finally {
            // Remove the snapshot on both success and failure; retain cleanup errors alongside transform errors.
            if (sitemapTransformInput != null) {
                try {
                    Files.deleteIfExists(sitemapTransformInput);
                } catch (IOException ex) {
                    if (transformationException == null) {
                        transformationException = ex;
                    } else {
                        transformationException.addSuppressed(ex);
                    }
                }
            }
        }
        // Report failure only after cleanup has run so a transform error cannot leave the temporary file behind.
        if (transformationException != null) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, transformationException);
            System.exit(1);
        }
        
        // Generate the search-engine XML sitemap from the source index, independently of the HTML sitemap.
        xslInputFile = inputFile;
        xslOutputFile = new File(outputDir, "sitemap.xml");
        xsltFile = new File(webtoolDir,"xslt/xml/sitemap.xsl");
        System.out.println(xslInputFile.getName()+" => "+xsltFile.getName()+" => "+xslOutputFile.getName());
        try {
            XsltRunner.transform(xslInputFile, xsltFile, xslOutputFile);
        } catch (Exception ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }        

        // Generate keyword and related-topic indexes in dest for the site's pages.
        try {
            KeywordIndexer.index(inputFile, outputDir);
        } catch (IOException ex) {
            System.err.println("CMS failed while generating required keyword-index output: " + ex.getMessage());
            ex.printStackTrace();
            System.exit(1);
        }
     
    }

    /**
     * Führt den DITA-OT Befehl aus.
     */
    private static boolean runDitaOT(File inputFile, File outputDir, String format) {
        // Unter Windows ist der Befehl 'dita.bat', unter Linux/macOS 'dita'
        String ditaExecutable = IS_WINDOWS ? "dita.bat" : "dita";

        // Befehl als Array aufbauen
        ProcessBuilder processBuilder = new ProcessBuilder(
            ditaExecutable,
            "--input=" + inputFile.toString(),
            "--format=" + format,
            "--output=" + outputDir.toString()
        );

        // Standard-Fehlerstream mit Standard-Ausgabe zusammenführen
        processBuilder.redirectErrorStream(true);

        return executeProcess(processBuilder);
    }

    /**
     * Hilfsmethode zum Ausführen beliebiger Systembefehle
     */
    private static boolean executeProcess(ProcessBuilder pb) {
        try {
            Process process = pb.start();

            // Konsolenausgabe des aufgerufenen Prozesses in Echtzeit mitlesen
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    System.out.println("[CLI] " + line);
                }
            }

            int exitCode = process.waitFor();
            if (exitCode == 0) {
                return true;
            } else {
                System.err.println("Prozess beendet mit Fehlercode: " + exitCode);
                return false;
            }

        } catch (IOException | InterruptedException e) {
            System.err.println("Fehler beim Ausführen des Prozesses: " + e.getMessage());
            return false;
        }
    }
}
