package eu.ardoid.cms;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reports local generated-image references that lack complete HTML dimensions. */
public final class ImageDiagnostics {
    private static final Pattern IMG = Pattern.compile("<img\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTRIBUTE = Pattern.compile("([\\w:-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");

    private record Warning(String category, String page, String src) {}

    private ImageDiagnostics() {}

    /** Scans generated HTML only; diagnostics are best-effort and never change build status. */
    public static void report(Path websiteRoot) {
        report(websiteRoot,Set.of());
    }
    /** Explicitly included files are copied as supplied and are outside generated-image diagnostics. */
    public static void report(Path websiteRoot,Set<String> explicitFiles) {
        Path root = websiteRoot.toAbsolutePath().normalize();
        System.out.println();
        System.out.println("=== ImageDiagnostics ===");
        int pages = 0;
        int images = 0;
        List<Warning> missing = new ArrayList<>();
        List<Warning> unavailable = new ArrayList<>();
        try (var paths = Files.walk(root)) {
            for (Path page : paths.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".html"))
                    .filter(p -> !explicitFiles.contains(root.relativize(p).toString().replace('\\','/'))).toList()) {
                pages++;
                String html = Files.readString(page);
                Matcher tags = IMG.matcher(html);
                while (tags.find()) {
                    images++;
                    var attrs = attributes(tags.group());
                    if (positive(attrs.get("width")) && positive(attrs.get("height"))) continue;
                    String src = attrs.get("src");
                    Path image = localImage(root, page, src);
                    if (image == null) continue;
                    Warning warning = new Warning(Files.isRegularFile(image) ? "dimensions unavailable" : "missing reference",
                            root.relativize(page).toString().replace('\\', '/'), src);
                    (warning.category().equals("missing reference") ? missing : unavailable).add(warning);
                }
            }
        } catch (IOException | RuntimeException e) {
            // Diagnostics must not make otherwise successful site generation fail.
            System.err.println("WARNING: Image diagnostics could not complete: " + e.getMessage());
        }
        System.out.println("Scanned: " + pages + " HTML pages, " + images + " img elements");
        printWarnings("Missing image references", missing);
        printWarnings("Images without complete dimensions", unavailable);
    }

    private static java.util.Map<String, String> attributes(String tag) {
        java.util.Map<String, String> attrs = new java.util.HashMap<>();
        Matcher matcher = ATTRIBUTE.matcher(tag);
        while (matcher.find()) {
            String value = matcher.group(2) != null ? matcher.group(2)
                    : matcher.group(3) != null ? matcher.group(3) : matcher.group(4);
            attrs.put(matcher.group(1).toLowerCase(Locale.ROOT), value);
        }
        return attrs;
    }

    private static boolean positive(String value) {
        if (value == null) return false;
        try { return Integer.parseInt(value) > 0; }
        catch (NumberFormatException e) { return false; }
    }

    /** Returns a contained local path; URI query and fragment components are intentionally discarded. */
    private static Path localImage(Path root, Path page, String src) {
        if (src == null || src.isBlank()) return null;
        if (src.trim().startsWith("#")) return null;
        try {
            URI uri = URI.create(src.trim());
            if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getPath() == null) return null;
            Path resolved = page.getParent().resolve(uri.getPath()).normalize();
            if (!resolved.startsWith(root)) return null;
            // Lexical containment alone is insufficient when a site contains symlinks.
            if (Files.exists(resolved) || Files.isSymbolicLink(resolved)) {
                Path realRoot = root.toRealPath();
                Path realImage = resolved.toRealPath();
                return realImage.startsWith(realRoot) ? realImage : null;
            }
            return resolved;
        } catch (IllegalArgumentException | IOException e) {
            return null;
        }
    }

    private static void printWarnings(String heading, List<Warning> warnings) {
        System.out.println(heading + ": " + warnings.size());
        for (Warning warning : warnings) {
            System.out.println("WARNING: " + warning.page() + " -> " + warning.src() + " (" + warning.category() + ")");
        }
    }
}
