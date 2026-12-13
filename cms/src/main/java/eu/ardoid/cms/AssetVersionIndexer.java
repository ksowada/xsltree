package eu.ardoid.cms;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Writes a short content hash for every CSS and JS file in dest so the page transform can
 * append "?v=hash" to local stylesheet and script URLs (cache busting). The hash only changes
 * when a file's bytes change, so unchanged builds produce identical HTML.
 */
public final class AssetVersionIndexer {
    private AssetVersionIndexer() {}

    public static Path write(Path outputDir, Path outputFile) throws IOException {
        Path root = outputDir.toAbsolutePath().normalize();
        List<Path> assets;
        try (var stream = Files.walk(root)) {
            assets = stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return name.endsWith(".css") || name.endsWith(".js");
                    })
                    .sorted()
                    .toList();
        }
        Files.createDirectories(outputFile.getParent());
        try (var writer = Files.newBufferedWriter(outputFile, StandardCharsets.UTF_8)) {
            writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<assets>\n");
            for (Path asset : assets) {
                String rel = root.relativize(asset).toString().replace('\\', '/');
                writer.write("  <asset path=\"" + escape(rel) + "\" v=\"" + hash(asset) + "\"/>\n");
            }
            writer.write("</assets>\n");
        }
        return outputFile;
    }

    private static String hash(Path file) throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
            return HexFormat.of().formatHex(digest, 0, 5);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 not available", e);
        }
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;");
    }
}
