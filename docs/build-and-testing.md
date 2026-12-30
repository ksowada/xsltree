# Build and testing

The Maven project is `cms/` within this repository. Everyday build commands and JAR invocation are in the top-level README.

## Maven lifecycle and package

The project targets Java release 21, so any newer JDK can build it too, and uses Saxon-HE 13.0. Surefire runs JUnit 5 tests in Maven's `test` phase. The Maven Shade plugin runs at `package`, creates the executable `target/cms-1.0-SNAPSHOT.jar`, and writes its dependency-reduced POM to `target/dependency-reduced-pom.xml` so the generated file stays with build output.

An additional Surefire execution runs `CmsJarIT` in `integration-test`, after Shade has produced the JAR. The exact lifecycle commands are:

```sh
mvn test       # Classpath-based regression tests; no shaded JAR required.
mvn package    # Regression tests plus the executable shaded JAR; skips packaged-JAR integration checks.
mvn verify     # Regression tests, package, then two packaged-JAR integration checks.
```

`mvn test` remains suitable for the quick regression suite. `mvn package` verifies packaging completes but does not prove the artifact can run. `mvn verify` launches the actual `java -jar` artifact from temporary site directories, checks successful generation and external `xslt/` and `page/` resource resolution, parses generated navigation JSON and checks keyword outputs, then confirms a missing index exits nonzero. The existing fixture under `src/test/resources/fixture/` supplies the source site. Every integration working directory is created under JUnit's temporary directory, so the test cannot reach a website `dest/` directory or invoke `/var/www/html/` deployment. This uses the already configured Surefire plugin and adds no build plugin dependency.

An incremental Shade invocation can encounter the already shaded artifact and shade dependency classes again, resulting in duplicate-class warnings. A clean package/verification starts without that prior artifact. The `sun.misc.Unsafe` warning sometimes observed during Maven execution comes from Guava bundled with the system Maven installation; it is separate from Shade warnings.

## Regression suite

`CmsRegressionTest` exercises the classpath launch path. Each test stages CMS classes and shared `xslt/` and `page/` resources under a JUnit temporary directory, copies the fixture site into a temporary site directory, and runs the CMS as a Java subprocess with that site as its working directory. No production website is used by this harness.

The tests cover:

1. Generated home and subpages, navigation, both sitemaps, and parseable escaped JSON-LD.
2. Matomo tracking when both URL and site ID are configured, and its absence when settings are omitted.
3. Byte-for-byte preservation of fixture source files during generation.
4. Preservation of an existing `dest/` sentinel when the CMS receives missing input or an invalid argument count.
5. Standalone navigation JSON generation, removal of a copied legacy `index.js`, root and nested `data-menu-url` values, and continued inclusion of keyword scripts.
6. JSON parsing and exact preservation of menu attribute strings containing quotes, backslashes, line breaks, Unicode and empty values.
7. Deterministic keyword and image-dimension artifact write failures, including nonzero CMS exits and retained cause text.
8. A malformed individual SVG warning while generation succeeds and its dimension entry is skipped.
9. Post-generation image diagnostics for missing files, incomplete dimensions, nested relative URLs, query strings/fragments, external and fragment-only URLs, and CSS background exclusion.
10. Controlled source timestamps for JSON-LD and sitemap dates, repeat-build stability, page-specific updates, independence from index-only edits, omission of site-wide publication dates, safe omission when a source timestamp is unavailable, and the `SourceTimestampIndexer => dest/timestamps.xml` progress line.
11. An optional `<publish>` include during a full CMS run, confirming that explicit files appear in the manifest while the existing full copy and indexed-page generation remain intact.
12. Page generation uses `xslt/html/page-transform.xsl`; a page-shaped element nested under `<publish>` remains copied source content and is not traversed as a generation target.
13. `SelectivePublisherTest` validates candidate staging and promotion with generated roots, CSS recursion, static JavaScript imports, runtime files, explicit file and directory includes, omitted source-only files, unchanged source content, report categories, and generated-page collisions. It also checks that PHP/runtime uncertainty blocks by default, an explicit `reviewUncertain="true"` acknowledgement is recorded, and missing or unsafe includes block without replacing the full copy.
14. CMS subprocess integration exercises selective activation, final candidate generation, comparison reporting and successful lifecycle output in an isolated fixture site. Existing default-mode integration coverage continues to assert full-copy behavior.
15. Explicitly included application trees retain hidden files and files omitted by ordinary copy filters; unresolved references inside them are ignored, while the same unresolved reference from an ordinary CMS page remains reported. Staged selective analysis uses the same opaque include rule.
16. Site search: no search files or markup by default; when enabled, index content, exclusion of the sitemap, scripts and comments, emoji handling, and survival of selective publishing.
17. Generated labels, JSON-LD `inLanguage` and the ItemList name for an `en_US` locale, a `de_DE` locale and a missing locale, plus the JSON-LD description fallback to `index.xml`.
18. Table of contents: no list or anchors by default; when enabled, its position, unique anchors, `data-toc`, `minSections`, `toc="false"`, and exclusion of the home page and sitemap.
19. Keyword rules: stopwords, page categories, describing pages and warnings from `<all><keywords>`, and no filtering or grouping without it.
20. The site in `example/`, which the README quick start uses, builds without missing files, incomplete image dimensions or SEO findings.

Keyword scanning warns and continues when an individual page cannot be read; keyword coverage may then be incomplete. Failure to parse the index or write `keywords-data.js` or `keywords.json` fails the CMS process. Likewise, failure to scan image sources or write the required image-dimension XML fails the CMS process; malformed or unsupported individual images are warned about and skipped.

The test fixture is in `cms/src/test/resources/fixture/`. The regression tests exercise the classpath launch path and generation stages; they do not test creation or execution of the shaded JAR. `CmsJarIT` contains two packaged-JAR integration tests: complete generation through the JAR and a nonzero exit on missing input. They run after the package phase and use the fixture and isolated temporary directories.

`PublishingAnalysisTest` covers indexed roots, generated sitemap references, HTML attributes, form actions, and `srcset`, nested/root-relative references, directory and supported extensionless routes, CSS imports and `url()` recursion, query/fragment stripping, percent-encoded and literal-space paths, browser-normalized excess parent segments, missing dependencies, symlink escapes where supported, dynamic JavaScript and PHP uncertainty, candidates, generated outputs, expected collisions, explicit file/directory includes, include validation and deduplication, and deterministic JSON. Publishing analysis runs last during CMS integration tests; the manifest is written beside each isolated temporary `dest/`.
