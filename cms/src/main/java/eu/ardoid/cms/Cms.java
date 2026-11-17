package eu.ardoid.cms;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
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
        
        // Validate input before any source-side or output-side files are changed.
        if (args.length != 1 || args[0] == null || args[0].isBlank()) {
            System.err.println("Expected exactly one non-empty input XML path.");
            System.exit(1);
        }
        
        // handle paths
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
        
        // Pfad zur JAR-Datei inkl. Dateiname ermitteln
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
        // Ordnerpfad (Ordner, in dem die JAR liegt)
        File jarDirectory = jarFile.getParentFile();
        File webtoolDir = jarDirectory.getParentFile().getParentFile();
        
        System.out.println("jarDirectory:"+jarDirectory);
        
        // declare XSLT files
        File xslInputFile = null;
        File xslOutputFile = null;
        File xsltFile = null;
           
        // remove old outputDir
        try {
            System.out.println("deleteDirectory:"+outputDir.toString());
            FileUtil.deleteDirectory(outputDir.toPath());
        } catch (IOException ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }

        // Generate sitemap HTML before copyDirectory and index-pages-add-js
        File sitemapContentDir = new File(sourceDir, "sitemap");
        if (!sitemapContentDir.exists()) {
            sitemapContentDir.mkdirs();
        }
        File sitemapHtmlFile = new File(sitemapContentDir, "index.html");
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

        // copy source to outputDir
        try {
            System.out.println("copyDirectory:"+sourceDir.toString());
            FileUtil.copyDirectory(sourceDir.toPath(),outputDir.toPath());
        } catch (IOException ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }

        // index-to-js.xsl
        xslInputFile = inputFile;
        xslOutputFile = new File(outputDir, "index.js");
        xsltFile = new File(webtoolDir,"xslt/js/index-to-js.xsl");
        System.out.println(xslInputFile.getName()+" => "+xsltFile.getName()+" => "+xslOutputFile.getName());
        try {
            XsltRunner.transform(xslInputFile, xsltFile, xslOutputFile);
        } catch (Exception ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }
        
        // copy page/ to outputDir
        File copySource = new File(webtoolDir,"page");
        System.out.println("copyDirectory: page/ to outputDir:"+outputDir.toPath());
        try {
            FileUtil.copyDirectory(copySource.toPath(),outputDir.toPath());
        } catch (IOException ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }

        // Index image dimensions for CLS optimization and lazy loading in XSLT
        File imageDimensionsFile = new File(outputDir, "image-dimensions.xml");
        try {
            System.out.println("ImageDimensionIndexer => " + imageDimensionsFile.getName());
            ImageDimensionIndexer.indexImages(sourceDir, imageDimensionsFile);
        } catch (IOException ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, "Failed to index image dimensions", ex);
        }

        // index-pages-add-js.xsl
        xslInputFile = inputFile;
        xslOutputFile = new File(outputDir, "temp.xml");
        xsltFile = new File(webtoolDir,"xslt/html/index-pages-add-js.xsl");
        System.out.println(xslInputFile.getName()+" => "+xsltFile.getName()+" => "+xslOutputFile.getName());
        try {
            Map<String, Object> params = new HashMap<>();
            params.put("imageDimensionsFile", imageDimensionsFile.toURI().toString());
            XsltRunner.transform(xslInputFile, xsltFile, xslOutputFile, params);
        } catch (Exception ex) {
            System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            System.exit(1);
        }        
        
        // sitemap.xsl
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

        // Keyword Indexing & Related Topics
        KeywordIndexer.index(inputFile, outputDir);
                
//            // DITA-OT execute
//            System.out.println("DITA-OT execute");
//            boolean ditaSuccess = runDitaOT(inputDita, outputDir, "xhtml");
//            if (ditaSuccess) {
//                System.out.println("DITA-OT succesful");
//            } else {
//                System.err.println("DITA-OT had errors");
//                System.exit(0);
//            } 
        // pipe dir develop
        
//            System.out.println("pipe dir develop");
//            System.out.println("================");
//            System.out.println("dirlist create => dirs.xmp");
//            // dirlist create
//            File outputDirFile = new File(outputDir, "dirs.xmp");
//            try {
//                DirToXml.createDirListing(outputDir, outputDirFile);
//            } catch (ParserConfigurationException ex) {
//                System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
//            } catch (TransformerException ex) {
//                System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
//            } catch (IOException ex) {
//                System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
//            }
//
//            File inputFile = outputDirFile;
//            File outputFile = new File(outputDir, "dirs.01.xmp");
//            File xsltFile = new File(webtoolDir,"steps/dir/all.dirs/all.dirs.xslt");
//            System.out.println(inputFile.getName()+" => "+xsltFile.getName()+" => "+outputFile.getName());
//            try {
//                XsltRunner.transform(inputFile, xsltFile, outputFile);
//            } catch (Exception ex) {
//                System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
//                System.exit(0);
//            }
//            
//            inputFile = outputFile;
//            outputFile = new File(outputDir, "dirs.02.xmp");
//            xsltFile = new File(webtoolDir,"steps/dir/prepare/prepare.xslt");
//            
//            String configUri = configFile.toPath().toUri().toString();
//            Map<String, Object> params = new HashMap<>();
//            params.put("configUri", configUri);
//            
//            System.out.println(inputFile.getName()+" => "+xsltFile.getName()+" => "+outputFile.getName());
//            try {
//                XsltRunner.transform(inputFile, xsltFile, outputFile, params);
//            } catch (Exception ex) {
//                System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
//                System.exit(0);
//            }
//            
//            inputFile = outputFile;
//            outputFile = new File(outputDir, "xhtml-encode-ix.log");
//            xsltFile = new File(webtoolDir,"steps/xhtml/encodeIx/encodeIx.xslt");
//            
//            params = new HashMap<>();
//            params.put("dir.dest", outputDirUri);
//            
//            System.out.println(inputFile.getName()+" => "+xsltFile.getName()+" => "+outputFile.getName());
//            try {
//                XsltRunner.transform(inputFile, xsltFile, outputFile, params);
//            } catch (Exception ex) {
//                System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
//                System.exit(0);
//            }
//            
//            outputFile = new File(outputDir, "dirs.03.xmp");
//            xsltFile = new File(webtoolDir,"steps/dir/equipe/equipe.xslt");
//            params = new HashMap<>();
//            params.put("dir.dest", outputDirUri);
//            
//            System.out.println(inputFile.getName()+" => "+xsltFile.getName()+" => "+outputFile.getName());
//            try {
//                XsltRunner.transform(inputFile, xsltFile, outputFile, params);
//            } catch (Exception ex) {
//                System.getLogger(Cms.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
//                System.exit(0);
//            }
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
