package eu.ardoid.cms;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.IIOException;
import javax.imageio.stream.ImageInputStream;

/**
 * Scans directories for image files and generates an XML file containing their
 * intrinsic width and height dimensions for XSLT-based CLS optimization.
 */
public class ImageDimensionIndexer {

    public record Dimension(int width, int height) {}
    public record ImageEntry(String path, int width, int height) {}

    /**
     * Recursively indexes all images in sourceDir and writes an XML file to outputXmlFile.
     *
     * @param sourceDir the root directory containing source images (e.g. content/)
     * @param outputXmlFile target XML file (e.g. dest/image-dimensions.xml)
     * @return the written File
     * @throws IOException on I/O error
     */
    public static File indexImages(File sourceDir, File outputXmlFile) throws IOException {
        Path root = sourceDir.toPath().toAbsolutePath().normalize();
        List<ImageEntry> entries = new ArrayList<>();

        try (var stream = Files.walk(root)) {
            for (Path path : (Iterable<Path>) stream.filter(Files::isRegularFile)::iterator) {
                String name = path.getFileName().toString().toLowerCase();
                if (isImageExtension(name)) {
                    Dimension dim = getImageDimension(path, root.relativize(path).toString().replace('\\', '/'));
                    if (dim != null && dim.width() > 0 && dim.height() > 0) {
                        String relPath = root.relativize(path.toAbsolutePath().normalize())
                                             .toString()
                                             .replace('\\', '/');
                        entries.add(new ImageEntry(relPath, dim.width(), dim.height()));
                    }
                }
            }
        }

        entries.sort(Comparator.comparing(ImageEntry::path));

        if (outputXmlFile.getParentFile() != null && !outputXmlFile.getParentFile().exists()) {
            outputXmlFile.getParentFile().mkdirs();
        }

        try (BufferedWriter writer = Files.newBufferedWriter(outputXmlFile.toPath(), StandardCharsets.UTF_8)) {
            writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
            writer.write("<images>\n");
            for (ImageEntry entry : entries) {
                writer.write("    <image path=\"" + escapeXml(entry.path())
                        + "\" width=\"" + entry.width()
                        + "\" height=\"" + entry.height() + "\"/>\n");
            }
            writer.write("</images>\n");
        }

        return outputXmlFile;
    }

    public static boolean isImageExtension(String name) {
        return name.endsWith(".jpg") || name.endsWith(".jpeg")
                || name.endsWith(".png") || name.endsWith(".gif")
                || name.endsWith(".webp") || name.endsWith(".avif")
                || name.endsWith(".svg") || name.endsWith(".bmp");
    }

    public static Dimension getImageDimension(Path path) throws IOException {
        return getImageDimension(path, path.getFileName().toString());
    }

    private static Dimension getImageDimension(Path path, String displayPath) throws IOException {
        String name = path.getFileName().toString().toLowerCase();
        try {
            if (name.endsWith(".svg")) {
                return getSvgDimension(path);
            } else if (name.endsWith(".webp")) {
                return getWebpDimension(path);
            } else if (name.endsWith(".avif")) {
                return getAvifDimension(path);
            } else {
                return getRasterDimension(path);
            }
        } catch (IIOException | RuntimeException e) {
            System.err.println("WARNING: Could not determine image dimensions for " + displayPath + ": " + e.getMessage());
            return null;
        }
    }

    private static Dimension getRasterDimension(Path path) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(path.toFile())) {
            if (in == null) return null;
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (readers.hasNext()) {
                ImageReader reader = readers.next();
                try {
                    reader.setInput(in);
                    int w = reader.getWidth(0);
                    int h = reader.getHeight(0);
                    if (w > 0 && h > 0) {
                        return new Dimension(w, h);
                    }
                } finally {
                    reader.dispose();
                }
            }
        }
        return null;
    }

    private static Dimension getWebpDimension(Path path) throws IOException {
        byte[] b = Files.readAllBytes(path);
        if (b.length < 30) return null;
        if (b[0] != 'R' || b[1] != 'I' || b[2] != 'F' || b[3] != 'F'
                || b[8] != 'W' || b[9] != 'E' || b[10] != 'B' || b[11] != 'P') {
            return null;
        }
        String chunk = new String(b, 12, 4, StandardCharsets.US_ASCII);
        if ("VP8 ".equals(chunk)) {
            if (b.length < 30) return null;
            int w = ((b[26] & 0xFF) | ((b[27] & 0xFF) << 8)) & 0x3FFF;
            int h = ((b[28] & 0xFF) | ((b[29] & 0xFF) << 8)) & 0x3FFF;
            return new Dimension(w, h);
        } else if ("VP8L".equals(chunk)) {
            if (b.length < 25) return null;
            int b0 = b[21] & 0xFF;
            int b1 = b[22] & 0xFF;
            int b2 = b[23] & 0xFF;
            int b3 = b[24] & 0xFF;
            int w = 1 + (((b1 & 0x3F) << 8) | b0);
            int h = 1 + (((b3 & 0x0F) << 10) | (b2 << 2) | ((b1 & 0xC0) >> 6));
            return new Dimension(w, h);
        } else if ("VP8X".equals(chunk)) {
            if (b.length < 30) return null;
            int w = 1 + ((b[24] & 0xFF) | ((b[25] & 0xFF) << 8) | ((b[26] & 0xFF) << 16));
            int h = 1 + ((b[27] & 0xFF) | ((b[28] & 0xFF) << 8) | ((b[29] & 0xFF) << 16));
            return new Dimension(w, h);
        }
        return null;
    }

    private static Dimension getAvifDimension(Path path) throws IOException {
        byte[] b = Files.readAllBytes(path);
        byte[] ispe = new byte[]{'i', 's', 'p', 'e'};
        for (int i = 0; i <= b.length - 16; i++) {
            if (b[i] == ispe[0] && b[i+1] == ispe[1] && b[i+2] == ispe[2] && b[i+3] == ispe[3]) {
                int w = ((b[i+8] & 0xFF) << 24) | ((b[i+9] & 0xFF) << 16) | ((b[i+10] & 0xFF) << 8) | (b[i+11] & 0xFF);
                int h = ((b[i+12] & 0xFF) << 24) | ((b[i+13] & 0xFF) << 16) | ((b[i+14] & 0xFF) << 8) | (b[i+15] & 0xFF);
                if (w > 0 && h > 0) {
                    return new Dimension(w, h);
                }
            }
        }
        return null;
    }

    private static Dimension getSvgDimension(Path path) throws IOException {
        String content = Files.readString(path, StandardCharsets.UTF_8);
        Matcher tagMatcher = Pattern.compile("<svg\\b([^>]*)>", Pattern.CASE_INSENSITIVE).matcher(content);
        if (tagMatcher.find()) {
            String attrs = tagMatcher.group(1);
            Matcher wMatcher = Pattern.compile("\\bwidth=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(attrs);
            Matcher hMatcher = Pattern.compile("\\bheight=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(attrs);
            if (wMatcher.find() && hMatcher.find()) {
                double w = parseSvgLength(wMatcher.group(1));
                double h = parseSvgLength(hMatcher.group(1));
                if (w > 0 && h > 0) {
                    return new Dimension((int) Math.round(w), (int) Math.round(h));
                }
            }
            Matcher vbMatcher = Pattern.compile("\\bviewBox=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(attrs);
            if (vbMatcher.find()) {
                String[] parts = vbMatcher.group(1).trim().split("[,\\s]+");
                if (parts.length >= 4) {
                    double w = Double.parseDouble(parts[2]);
                    double h = Double.parseDouble(parts[3]);
                    if (w > 0 && h > 0) {
                        return new Dimension((int) Math.round(w), (int) Math.round(h));
                    }
                }
            }
        }
        return null;
    }

    private static double parseSvgLength(String val) {
        String clean = val.replaceAll("[^0-9.]", "").trim();
        if (clean.isEmpty()) return 0;
        try {
            return Double.parseDouble(clean);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String escapeXml(String str) {
        return str.replace("&", "&amp;")
                  .replace("<", "&lt;")
                  .replace(">", "&gt;")
                  .replace("\"", "&quot;")
                  .replace("'", "&apos;");
    }
}
