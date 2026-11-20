package eu.ardoid.cms;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Best-effort SEO checks over the final generated HTML; findings never fail generation. */
public final class SeoDiagnostics {
    private static final Pattern TAG = Pattern.compile("<([a-zA-Z][\\w:-]*)\\b([^>]*)>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ATTRIBUTE = Pattern.compile("([\\w:-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");
    private record Page(String path, String title, String description) {}
    private record Finding(String severity, String message, String page, String detail) {}

    private SeoDiagnostics() {}

    /** Scans every generated .html file in stable path order without changing it. */
    public static void report(Path websiteRoot) {
        report(websiteRoot,Set.of());
    }
    /** Explicitly included files retain their supplied content and are excluded from generated-page checks. */
    public static void report(Path websiteRoot,Set<String> explicitFiles) {
        Path root = websiteRoot.toAbsolutePath().normalize();
        System.out.println();
        System.out.println("=== SeoDiagnostics ===");
        List<Finding> findings = new ArrayList<>();
        List<Page> pages = new ArrayList<>();
        try (var paths = Files.walk(root)) {
            for (Path file : paths.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".html"))
                    .filter(p -> !explicitFiles.contains(root.relativize(p).toString().replace('\\','/')))
                    .sorted(Comparator.comparing(p -> root.relativize(p).toString().replace('\\', '/'))).toList()) {
                String relative = root.relativize(file).toString().replace('\\', '/');
                inspect(relative, Files.readString(file), pages, findings);
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("WARNING: SEO diagnostics could not complete: " + e.getMessage());
        }
        duplicates(pages, true, findings);
        duplicates(pages, false, findings);
        findings.sort(Comparator.comparing(Finding::severity).thenComparing(Finding::message)
                .thenComparing(Finding::page).thenComparing(Finding::detail));
        System.out.println("HTML pages: " + pages.size());
        int errors = 0, warnings = 0, notices = 0;
        for (Finding finding : findings) {
            System.out.println(finding.severity() + ": " + finding.message());
            System.out.println("  " + finding.page());
            if (!finding.detail().isEmpty()) System.out.println("  " + finding.detail());
            switch (finding.severity()) { case "ERROR" -> errors++; case "WARNING" -> warnings++; default -> notices++; }
        }
        System.out.println("Errors: " + errors);
        System.out.println("Warnings: " + warnings);
        System.out.println("Notices: " + notices);
    }

    private static void inspect(String path, String html, List<Page> pages, List<Finding> out) {
        List<String> titles = new ArrayList<>(), descriptions = new ArrayList<>(), canonicals = new ArrayList<>();
        int h1 = 0;
        Matcher tags = TAG.matcher(html);
        while (tags.find()) {
            String name = tags.group(1).toLowerCase(Locale.ROOT);
            Map<String, String> attrs = attrs(tags.group(2));
            String tag = tags.group().toLowerCase(Locale.ROOT);
            if (name.equals("title")) {
                int end = html.toLowerCase(Locale.ROOT).indexOf("</title", tags.end());
                String value = end < 0 ? "" : html.substring(tags.end(), end).replaceAll("<[^>]*>", "").trim();
                titles.add(value);
            } else if (name.equals("meta") && "description".equalsIgnoreCase(attrs.get("name"))) {
                descriptions.add(attrs.getOrDefault("content", "").trim());
            } else if (name.equals("link") && containsToken(attrs.get("rel"), "canonical")) {
                canonicals.add(attrs.getOrDefault("href", "").trim());
            } else if (name.equals("h1")) h1++;
            else if (name.equals("img") && !attrs.containsKey("alt")) {
                out.add(new Finding("WARNING", "Missing image alt", path, "src: " + attrs.getOrDefault("src", "(missing src)")));
            }
        }
        String title = titles.isEmpty() ? "" : titles.get(0);
        String description = descriptions.isEmpty() ? "" : descriptions.get(0);
        pages.add(new Page(path, title, description));
        if (titles.isEmpty() || title.isBlank()) out.add(new Finding("ERROR", "Missing or empty title", path, ""));
        else if (title.length() < 15 || title.length() > 70) out.add(new Finding("NOTICE", "Suspicious title length (" + title.length() + " characters; heuristic 15–70)", path, ""));
        if (descriptions.isEmpty() || description.isBlank()) out.add(new Finding("ERROR", "Missing or empty meta description", path, ""));
        else if (description.length() < 70 || description.length() > 180) out.add(new Finding("NOTICE", "Suspicious description length (" + description.length() + " characters; heuristic 70–180)", path, ""));
        if (h1 == 0) out.add(new Finding("WARNING", "Missing H1 heading", path, ""));
        else if (h1 > 1) out.add(new Finding("WARNING", "Multiple H1 headings (" + h1 + ")", path, ""));
        if (canonicals.isEmpty()) out.add(new Finding("WARNING", "Missing canonical declaration", path, ""));
        else if (canonicals.size() > 1) out.add(new Finding("WARNING", "Multiple canonical declarations (" + canonicals.size() + ")", path, ""));
    }

    private static void duplicates(List<Page> pages, boolean title, List<Finding> out) {
        Map<String, List<String>> grouped = new HashMap<>();
        for (Page page : pages) {
            String value = title ? page.title() : page.description();
            if (!value.isBlank()) grouped.computeIfAbsent(value.toLowerCase(Locale.ROOT), ignored -> new ArrayList<>()).add(page.path());
        }
        for (List<String> paths : grouped.values()) if (paths.size() > 1) {
            paths.sort(String::compareTo);
            String label = title ? "Duplicate title" : "Duplicate meta description";
            out.add(new Finding("WARNING", label, paths.get(0), String.join("\n  ", paths.subList(1, paths.size()))));
        }
    }

    private static Map<String, String> attrs(String raw) {
        Map<String, String> values = new HashMap<>();
        Matcher matcher = ATTRIBUTE.matcher(raw);
        while (matcher.find()) values.put(matcher.group(1).toLowerCase(Locale.ROOT), matcher.group(2) != null ? matcher.group(2) : matcher.group(3) != null ? matcher.group(3) : matcher.group(4));
        return values;
    }

    private static boolean containsToken(String value, String token) {
        if (value == null) return false;
        for (String part : value.toLowerCase(Locale.ROOT).split("\\s+")) if (part.equals(token)) return true;
        return false;
    }
}
