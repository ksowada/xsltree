package eu.ardoid.cms;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

/** Writes source-page filesystem modification times for the XSLT transforms. */
public final class SourceTimestampIndexer {
    private SourceTimestampIndexer() {}

    public static Path write(Path indexFile, Path outputFile)
            throws IOException, ParserConfigurationException, SAXException {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var document = factory.newDocumentBuilder().parse(indexFile.toFile());
        var pages = document.getElementsByTagName("page");
        Files.createDirectories(outputFile.getParent());
        try (var writer = Files.newBufferedWriter(outputFile, java.nio.charset.StandardCharsets.UTF_8)) {
            writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<timestamps>\n");
            for (int i = 0; i < pages.getLength(); i++) {
                Element page = (Element) pages.item(i);
                String link = page.getAttribute("link");
                if (link.isBlank() || link.equals("sitemap/index.html") || !link.toLowerCase(java.util.Locale.ROOT).endsWith(".html")) continue;
                Path source = indexFile.getParent().resolve(link).normalize();
                if (!source.startsWith(indexFile.getParent().normalize()) || !Files.isRegularFile(source)) continue;
                Instant modified;
                try {
                    modified = Files.getLastModifiedTime(source).toInstant().truncatedTo(ChronoUnit.SECONDS);
                } catch (IOException unavailableTimestamp) {
                    // A timestamp is optional metadata; never replace an unreadable value with build time.
                    continue;
                }
                writer.write("  <page link=\"" + escape(link) + "\" modified=\"" + modified.toString() + "\"/>\n");
            }
            writer.write("</timestamps>\n");
        }
        return outputFile;
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;");
    }
}
