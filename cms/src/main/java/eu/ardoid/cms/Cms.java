package eu.ardoid.cms;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;
import org.w3c.dom.Element;

public class Cms {

    /**
     * 
     * @param args[0] input XML file
     */
    public static void main(String[] args) {
        System.out.println("=== CMS Orchestrator ===");
        
        // Reject invalid arguments before the build clears dest or changes any site files.
        if (args.length != 1 || args[0] == null || args[0].isBlank()) {
            error("Expected exactly one non-empty input XML path.", null);
            System.exit(1);
        }
        
        // Resolve the input relative to the site's working directory and verify it before touching dest.
        String workingDir = System.getProperty("user.dir");
        
        String inputFileStr = args[0];
        
        File inputFile = new File(workingDir, inputFileStr).getAbsoluteFile();
        if (!inputFile.isFile()) {
            error("Input XML file does not exist or is not a regular file: " + inputFile, null);
            System.exit(1);
        }
        boolean siteSearch;
        try {
            siteSearch = siteSearchEnabled(inputFile);
        } catch (Exception ex) {
            error("Could not read site search configuration in index.xml.", ex);
            System.exit(1);
            return;
        }
        PublishingAnalysis.Options publishingOptions;
        try {
            publishingOptions=PublishingAnalysis.options(inputFile.toPath());
        } catch(IOException ex) {
            error("Could not validate publishing configuration in index.xml.",ex);
            System.exit(1);
            return;
        }
        File sourceDir = inputFile.getParentFile();
        File outputDir = new File(workingDir, "dest");
        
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
            error("Could not locate CMS resources.", ex);
            System.exit(1);
        }
        // Derive the shared CMS resource directory from the artifact location above.
        File jarDirectory = jarFile.getParentFile();
        File webtoolDir = jarDirectory.getParentFile().getParentFile();
        
        
        // declare XSLT files
        File xslInputFile = null;
        File xslOutputFile = null;
        File xsltFile = null;
           
        // dest is generated output; clear it only after validating the input and locating CMS resources.
        try {
            FileUtil.deleteDirectory(outputDir.toPath());
        } catch (IOException ex) {
            error("Could not clear generated output at " + outputDir + ".", ex);
            System.exit(1);
        }

        // Copy source assets into dest without writing to source; this must precede sitemap generation.
        try {
            FileUtil.copyDirectory(sourceDir.toPath(),outputDir.toPath());
        } catch (IOException ex) {
            error("Could not copy source content from " + sourceDir + ".", ex);
            System.exit(1);
        }

        // Remove the legacy generated navigation script if a prior build or copied source asset left it in dest.
        try {
            Files.deleteIfExists(outputDir.toPath().resolve("index.js"));
        } catch (IOException ex) {
            error("Could not remove legacy generated navigation script.", ex);
            System.exit(1);
        }

        // Generate after copying so the new dest sitemap replaces any copied version without changing source files.
        File sitemapOutputDir = new File(outputDir, "sitemap");
        if (!sitemapOutputDir.exists() && !sitemapOutputDir.mkdirs()) {
            error("Could not create sitemap output directory: " + sitemapOutputDir, null);
            System.exit(1);
        }
        File sitemapHtmlFile = new File(sitemapOutputDir, "index.html");
        File sitemapXsltFile = new File(webtoolDir, "xslt/html/sitemap-html.xsl");
        if (sitemapXsltFile.exists()) {
            transformation(inputFile, sitemapXsltFile, sitemapHtmlFile);
            try {
                XsltRunner.transform(inputFile, sitemapXsltFile, sitemapHtmlFile);
            } catch (Exception ex) {
                error("HTML sitemap transformation failed.", ex);
                System.exit(1);
            }
        }

        // Build the standalone browser-side navigation JSON from the source XML.
        xslInputFile = inputFile;
        xslOutputFile = new File(outputDir, "index.json");
        xsltFile = new File(webtoolDir,"xslt/json/index-to-json.xsl");
        transformation(xslInputFile, xsltFile, xslOutputFile);
        try {
            XsltRunner.transform(xslInputFile, xsltFile, xslOutputFile);
        } catch (Exception ex) {
            error("Navigation index transformation failed.", ex);
            System.exit(1);
        }
        
        // Copy shared page templates and assets before the page transformation adds references to them.
        File copySource = new File(webtoolDir,"page");
        try {
            FileUtil.copyDirectory(copySource.toPath(),outputDir.toPath());
        } catch (IOException ex) {
            error("Could not copy shared page resources.", ex);
            System.exit(1);
        }

        // Optional full-text search. Its files live outside page/ so that sites without the flag do not receive
        // them. Copy before asset hashing below, which versions the script and stylesheet URLs.
        if (siteSearch) {
            try {
                FileUtil.copyDirectory(webtoolDir.toPath().resolve("page-search"), outputDir.toPath());
            } catch (IOException ex) {
                error("Could not copy site search resources.", ex);
                System.exit(1);
            }
            xslOutputFile = new File(outputDir, "search-index.json");
            xsltFile = new File(webtoolDir, "xslt/json/search-index.xsl");
            transformation(inputFile, xsltFile, xslOutputFile);
            try {
                XsltRunner.transform(inputFile, xsltFile, xslOutputFile);
            } catch (Exception ex) {
                error("Search index transformation failed.", ex);
                System.exit(1);
            }
        }

        // Index source image dimensions before XSLT so pages can gain layout data without changing source assets.
        File imageDimensionsFile = new File(outputDir, "image-dimensions.xml");
        try {
            ImageDimensionIndexer.indexImages(sourceDir, imageDimensionsFile);
        } catch (IOException ex) {
            error("Could not generate required image-dimension index.", ex);
            System.exit(1);
        }
        artifact("ImageDimensionIndexer", imageDimensionsFile);

        // Read indexed source page timestamps once; generated output timestamps are not content dates.
        File timestampsFile = new File(outputDir, "timestamps.xml");
        try {
            SourceTimestampIndexer.write(inputFile.toPath(), timestampsFile.toPath());
        } catch (Exception ex) {
            error("Could not generate source timestamp index.", ex);
            System.exit(1);
        }
        artifact("SourceTimestampIndexer", timestampsFile);

        // Hash CSS/JS after source and shared resources are in dest; pages opt in to "?v=" URLs via <all><assetVersioning>.
        File assetVersionsFile = new File(outputDir, "asset-versions.xml");
        try {
            AssetVersionIndexer.write(outputDir.toPath(), assetVersionsFile.toPath());
        } catch (IOException ex) {
            error("Could not generate asset version index.", ex);
            System.exit(1);
        }
        artifact("AssetVersionIndexer", assetVersionsFile);

        // Enhance site pages with shared metadata and scripts after their resources and image index are ready.
        xslInputFile = inputFile;
        xslOutputFile = new File(outputDir, "temp.xml");
        xsltFile = new File(webtoolDir,"xslt/html/page-transform.xsl");
        System.out.println();
        System.out.println("=== Page Generation ===");
        transformationLine(xslInputFile, xsltFile, xslOutputFile);
        // Saxon cannot read and write the same URI in one transform; snapshot the sitemap at a unique dest URI.
        Path sitemapTransformInput = null;
        Exception transformationException = null;
        try {
            sitemapTransformInput = Files.createTempFile(outputDir.toPath(), ".sitemap-index-", ".html");
            Files.copy(sitemapHtmlFile.toPath(), sitemapTransformInput, StandardCopyOption.REPLACE_EXISTING);
            Map<String, Object> params = new HashMap<>();
            params.put("imageDimensionsFile", imageDimensionsFile.toURI().toString());
            params.put("timestampsFile", timestampsFile.toURI().toString());
            params.put("assetVersionsFile", assetVersionsFile.toURI().toString());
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
            error("Page transformation failed.", transformationException);
            System.exit(1);
        }
        try {
            System.out.println("Generated " + countGeneratedHtmlPages(inputFile.toPath(), outputDir.toPath()) + " HTML pages.");
        } catch (Exception ex) {
            error("Could not count generated HTML pages.", ex);
            System.exit(1);
        }
        
        // Generate the search-engine XML sitemap from the source index, independently of the HTML sitemap.
        xslInputFile = inputFile;
        xslOutputFile = new File(outputDir, "sitemap.xml");
        xsltFile = new File(webtoolDir,"xslt/xml/sitemap.xsl");
        transformation(xslInputFile, xsltFile, xslOutputFile);
        try {
            XsltRunner.transform(xslInputFile, xsltFile, xslOutputFile,
                    Map.of("timestampsFile", timestampsFile.toURI().toString()));
        } catch (Exception ex) {
            error("XML sitemap transformation failed.", ex);
            System.exit(1);
        }        

        // Generate keyword and related-topic indexes in dest for the site's pages.
        try {
            KeywordIndexer.index(inputFile, outputDir);
        } catch (IOException ex) {
            error("Could not generate required keyword-index output.", ex);
            System.exit(1);
        }

        // Reapply includes after generation so CMS transforms cannot replace explicitly supplied bytes.
        try {
            FileUtil.copyPublishingIncludes(inputFile.toPath(),sourceDir.toPath(),outputDir.toPath());
        } catch(IOException ex) {
            error("Could not copy explicit publishing includes.",ex);
            System.exit(1);
        }

        // Analyze the full-copy output before selective staging; this analysis defines candidate roots.
        PublishingAnalysis.AnalysisResult publishingResult=null;
        try {
            publishingResult=PublishingAnalysis.reportWithResult(inputFile.toPath(), outputDir.toPath(), copySource.toPath());
        } catch (IOException ex) {
            if(publishingOptions.selective()) {
                error("Selective publishing requires a complete dependency analysis.",ex);
                System.exit(1);
                return;
            }
            System.err.println("WARNING: Publishing analysis could not complete: " + ex.getMessage());
        }
        if(publishingOptions.selective()) {
            if(publishingResult==null) {
                error("Selective publishing could not obtain a dependency manifest.",null);
                System.exit(1);
                return;
            }
            try {
                SelectivePublisher.Result selective=SelectivePublisher.execute(inputFile.toPath(),outputDir.toPath(),copySource.toPath(),publishingResult,publishingOptions);
                if(!selective.promoted()) {
                    System.exit(1);
                    return;
                }
            } catch(IOException ex) {
                error("Selective publishing failed; the full-copy output remains available.",ex);
                System.exit(1);
                return;
            }
        }
        // Diagnostics describe the active published tree: full dest/ in full mode, promoted dest/ in selective mode.
        Set<String> explicitFiles=publishingResult==null?Set.of():Set.copyOf(publishingResult.explicitFiles());
        ImageDiagnostics.report(outputDir.toPath(),explicitFiles);
        SeoDiagnostics.report(outputDir.toPath(),explicitFiles);
        System.out.println("=== CMS completed successfully ===");
    }

    private static void transformation(File input, File stylesheet, File output) {
        System.out.println();
        transformationLine(input, stylesheet, output);
    }

    private static void transformationLine(File input, File stylesheet, File output) {
        System.out.println(input.getName() + " => " + stylesheet.getName() + " => " + relative(output));
    }

    /** Read the opt-in {@code <all><siteSearch>true</siteSearch>}; absent or any other value means disabled. */
    private static boolean siteSearchEnabled(File indexFile) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var document = factory.newDocumentBuilder().parse(indexFile);
        // Same path as in page-transform.xsl, so Java and XSLT cannot disagree about the flag.
        String value = XPathFactory.newInstance().newXPath().evaluate("normalize-space(/pages/all/siteSearch)", document);
        return value.equals("true");
    }

    /** Count distinct indexed HTML output files that exist after the result-document transform succeeds. */
    private static int countGeneratedHtmlPages(Path indexFile, Path outputDir) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var document = factory.newDocumentBuilder().parse(indexFile.toFile());
        var pageNodes = document.getElementsByTagName("page");
        Path root = outputDir.toAbsolutePath().normalize();
        Set<Path> generatedPages = new HashSet<>();
        for (int i = 0; i < pageNodes.getLength(); i++) {
            Element page = (Element) pageNodes.item(i);
            String link = page.getAttribute("link");
            if (!link.toLowerCase(Locale.ROOT).endsWith(".html")) continue;
            Path output = root.resolve(link).normalize();
            if (output.startsWith(root) && Files.isRegularFile(output)) generatedPages.add(output);
        }
        return generatedPages.size();
    }

    private static void artifact(String component, File output) {
        System.out.println();
        System.out.println(component + " => " + relative(output));
    }

    private static String relative(File file) {
        return Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize()
                .relativize(file.toPath().toAbsolutePath().normalize()).toString().replace('\\', '/');
    }

    private static void error(String message, Throwable cause) {
        System.err.println("ERROR: " + message);
        if (cause != null) cause.printStackTrace(System.err);
    }

}
