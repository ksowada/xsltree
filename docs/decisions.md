# Architectural decisions

This record summarizes implementation decisions visible in recent Git history and the current source. Verification below refers to regression coverage present in the repository; it does not imply the tests were run as part of this documentation change.

## Fail the build when keyword output generation fails

**Changed:** `KeywordIndexer.index` now propagates index parsing and required output write failures to `Cms`; the CMS reports the cause and exits nonzero. Individual page read failures remain warnings, with potentially incomplete keyword coverage.

**Why:** Required keyword and related-topic artifacts are part of successful site output, so logging an artifact generation failure as success can publish an incomplete build. An isolated page read failure has historically been tolerated, so this change preserves that behavior while making its impact explicit.

**Verified:** `keywordArtifactWriteFailureFailsCmsWithCause` injects a deterministic output-path conflict and checks the process status and cause message. `mvn test` passed all six regression tests.

## Validate input before clearing output

**Changed:** `Cms.main` now rejects anything other than one non-empty argument, resolves the input relative to the site's working directory, and requires it to be a regular file before deleting `dest/` (commit `1d0c32f`).

**Why:** Generation removes the previous output tree. Checking arguments and input first prevents a typo or missing index from erasing existing generated output.

**Verified:** `invalidArgumentsAndMissingInputDoNotDeleteExistingDest` keeps a sentinel in `dest/` and checks it survives both missing input and invalid argument count.

## Optional per-site Matomo configuration

**Changed:** The XSLT now emits tracking only when the site's `<all>` metadata contains both a non-empty Matomo URL and site ID; the previous fixed tracker values were removed (commit `5e6e8f5`).

**Why:** The CMS is shared by sites with different tracking configuration, including sites that do not enable Matomo.

**Verified:** `emitsMatomoOnlyWhenBothSettingsArePresent` checks output with both values and output with no Matomo block. The condition is in `xslt/html/page-transform.xsl`.

## No Matomo tracking on local previews

**Changed:** The Matomo snippet returns before loading `matomo.js` unless the hostname is the host of the site's `<address>`, with or without `www.`. This applies to every site that configures Matomo.

**Why:** Local previews serve the same generated pages as production, so test visits were sent to the live statistics. The check runs in the browser because the build does not know where its output will be opened. An earlier version blocked only `localhost`, `127.0.0.1` and `[::1]`, which still counted previews through a LAN address or machine name; allowing only the site's own host needs no such list.

**Verified:** `emitsMatomoOnlyWhenBothSettingsArePresent` checks that the guard is emitted before the tracker is loaded.

**Limitations:** A site served from a host other than its `<address>`, such as another subdomain, is not tracked. Standalone pages with their own Matomo snippet are not covered.

## Serialize JSON-LD from XSLT maps

**Changed:** Hand-assembled JSON text was replaced by XSLT maps and arrays serialized with the JSON output method (commit `9ff5648`).

**Why:** Constructing JSON through interpolated text can produce invalid JSON when source strings contain quotes or other characters requiring escaping. The serializer handles JSON escaping and value types.

**Verified:** `generatesPagesNavigationSitemapsAndValidEscapedJsonLd` extracts the generated JSON-LD, parses it with Gson, and checks a title containing ampersand and quotes retains its value.

## Preserve sitemap source and use a temporary snapshot

**Changed:** HTML sitemap generation moved to `dest/`, after source content is copied. Before the page transform rewrites the sitemap, Java makes a temporary copy and passes separate snapshot input and final output URIs; it deletes the temporary file in cleanup (commit `7861012`).

**Why:** The sitemap should be generated output rather than a source-tree edit. Saxon cannot read and write the same URI during a single transformation, so the transform reads a distinct snapshot and writes the public destination.

**Verified:** The regression suite checks the generated HTML sitemap and byte-for-byte source preservation. `Cms.java` supplies the two URIs and cleans up in a `finally` block; the XSLT selects the snapshot for reading and the destination for writing.

## Isolate regression tests from websites

**Changed:** A JUnit regression suite and minimal fixture site were added under Maven test resources (commit `fbe5000`). The harness stages classes and shared resources in a temporary directory and starts the CMS subprocess from a separate temporary fixture site.

**Why:** The suite can exercise generation, including the destructive `dest/` lifecycle, without using or changing a production website tree.

**Verified:** The five tests assert generated output and behavior in temporary paths. The source-preservation test compares fixture source bytes before and after generation, and the output test asserts its location is under the JUnit temporary root.

## Keep the reduced POM in build output

**Changed:** Maven Shade's `dependencyReducedPomLocation` is `${project.build.directory}/dependency-reduced-pom.xml` (commit `062673c`).

**Why:** Shade generates this file during packaging; placing it under `target/` keeps generated build metadata with other build artifacts rather than in the Maven project root.

**Verified:** The configured location is explicit in `cms/pom.xml`; commit `062673c` records the configuration change. The regression tests do not exercise Shade packaging.

## Package an executable shaded JAR

**Changed:** Maven Shade runs in the `package` phase and sets `eu.ardoid.cms.Cms` as the manifest main class. The test suite was added separately and runs in `test` (commits `fbe5000`, with packaging configuration in the existing POM).

**Why:** Website scripts can invoke one artifact containing the CMS and its runtime dependencies with `java -jar`.

**Verified:** The README documents the artifact path and invocation, and `cms/pom.xml` declares the Shade execution and manifest transformer. The regression harness starts `Cms` with a classpath subprocess, so it does not verify the shaded JAR itself.

## Optional full-text site search

**Changed:** `<all><siteSearch>true</siteSearch>` enables a header search button and full-text results in the sidebar. `search-index.xsl` writes `dest/search-index.json`; `page-search/` holds the browser script and stylesheet.

**Why:** The sidebar field only matched menu titles, so words found only in the page text gave no result.

**Design:**

- The search runs in the browser on a static JSON file. The sites are small enough that a server-side search or a search library is not justified. The file is fetched when the search field is first used.
- XSLT builds the index from the source pages. Reading `dest/` instead would index the generated menus, cards and related topics, which repeat on many pages.
- The search files are kept outside `page/` because every file in `page/` is copied to, and published by, every site.
- Characters above U+FFFF (emoji) are dropped from the index. Saxon 13.0 fails with an `ArrayIndexOutOfBoundsException` when normalizing or JSON-escaping some texts containing them, for example a dash followed by an emoji.

**Verified:** Regression tests cover the default (no search output), index content, selective publishing and the emoji case. Builds of ardoid.eu and football-better.com with the previous and the new CMS were byte-identical.

**Limitations:** Matching is by substring without word stemming, and search result messages exist only in German and English. Searches are not reported to Matomo.

## Optional table of contents

**Changed:** `<all><tableOfContents>true</tableOfContents>` makes `page-transform.xsl` write a contents list before the first `<h2>` and give every `<h2>` an anchor.

**Why:** Most visitors of spare-benzin.de use phones, where long pages are hard to survey, and its headings had no anchors to link to.

**Design:**

- The list is generated at build time as `<details open>`, so it works without JavaScript and its links are in the HTML. It is expanded on load by choice of the site owner; visitors can collapse it.
- It follows the intro instead of the `<h1>`, so the answer at the top of a page stays visible first.
- Wide screens show a second copy, `.toc-side`, floated beside title and intro. A float only affects content that follows it, so it must precede the `<h1>`, while on phones the title and intro must come first. A grid around the intro was rejected: most intros are much shorter than the list, which would leave large gaps. Only one copy is displayed, so assistive technology also sees one.
- `keywords.js` centers jump targets because keywords sit inside running text. It skips section headings on pages with a contents list, where the browser's own jump already places the heading below the header.
- Only `<h2>` is listed. Pages with many `<h3>` would otherwise fill several phone screens.
- Anchors come from the heading text rather than a counter, so adding a section does not redirect existing links to another section.
- The styles belong to the site, like its header styles, because every file in `page/` is published by every site.

**Verified:** `tableOfContentsIsOptInAndLinksUniqueAnchors` covers the default, positions, anchors and exclusions.

**Limitations:** Rewording a heading without an explicit `id` changes its anchor. Ids created by scripts in the browser are unknown to the build and are not checked for collisions.

## Interface language follows the site locale

**Changed:** Generated labels and the JSON-LD `inLanguage` follow `<all><locale>` instead of being hard-coded German and `de-DE`. The JSON-LD `description` now uses the same `index.xml` fallback as the meta description; it was empty for pages without their own meta description.

**Why:** The templates were written for a German site, so English sites received German headings, accessibility labels and language data.

**Design:**

- German and English texts stand side by side at the place of use. Two languages do not justify translation files.
- German stays the default for a missing locale, because football-better.com is German and has none. Locales other than `en` also get German labels, while `inLanguage` follows the locale.
- The page script variable `uiLanguage` is emitted only for English, so the HTML of German sites stays unchanged.
- The German ItemList name `Spartipps nach Kategorien` is kept to leave spare-benzin.de unchanged. It also appears on football-better.com, where it does not fit.

**Verified:** Regression tests cover English, German and missing locales. Copies of all three sites were built with the previous and the new CMS: football-better.com HTML was byte-identical, and spare-benzin.de HTML differed only in the `?v=` hashes of the changed scripts.

**Limitations:** The sitemap's calculator/diagram badges and category icons are still chosen from German words in page titles.

## Keyword rules belong to the site

**Changed:** `KeywordIndexer` reads stopwords, page categories and the pages describing a topic from `<all><keywords>` in the site's `index.xml`. The rules of spare-benzin.de, previously constants in the Java class and fixed names in `keywords.js` and `keywords.css`, moved to that site.

**Why:** The CMS is shared. Another site could not define its own rules, and its pages under paths such as `technik/` would have been grouped under spare-benzin.de's names.

**Design:**

- The rules are in `index.xml` rather than a separate file, because all other site settings are there and the paths refer to the same page tree.
- Describing pages use `<describedBy>` instead of `<page>`, because several stages collect every `<page>` element of the index.
- Categories without a color use the default marker color. `pageCategories` is written only when categories exist, so sites without rules keep their output.
- The legal group (`impressum/`, `datenschutz/`, `contact/`) stays in the CMS. It is not specific to one site and excludes pages from related topics.
- Topic pages missing from the index now cause a warning; they were skipped silently.

**Verified:** `keywordRulesComeFromSiteConfiguration` and `keywordRulesAreEmptyWithoutConfiguration` cover both cases. Copies of all three sites were built with the previous and the new CMS: HTML was identical except for the `?v=` hashes of the changed scripts, and spare-benzin.de's keyword data gained only `pageCategories`.

**Limitations:** The icons in the HTML sitemap are still chosen from words in page titles, including `fahrweise` and `fahrten`. A site must be built with a CMS JAR that matches its configuration; an older JAR ignores `<keywords>`.

## Example site and license

**Changed:** `example/` contains a small English site, the README has a quick start, and the CMS is under the MIT License.

**Why:** The repository is meant to be usable by others. The only example was a test fixture without styles or images.

**Design:**

- The example has its own short stylesheet, because the CMS generates the header, breadcrumbs, cards and page links without styling them. Adding default styles to `page/` was rejected: every site publishes those files, and they could change the look of existing sites.
- Its images are simple drawings made for it, so no third-party rights apply.
- It is separate from the test fixture, whose content is chosen for edge cases.

**Verified:** `exampleSiteBuildsWithoutFindings` builds it and rejects missing files, incomplete image dimensions and SEO findings.

## Java 21 as the minimum version

**Changed:** The Maven build targets Java release 21 instead of 26. No source code changed.

**Why:** Nothing in the CMS needs a newer version, and requiring the latest one excluded most potential users. Java 21 is a long-term support release available in common Linux distributions.

**Design:** Java 17 also compiles and is the minimum for Saxon-HE 13.0, but the README quick start uses `jwebserver`, which exists since Java 18.

**Verified:** All tests passed on a Java 21 runtime. Copies of the three sites and the example were built on Java 21 and 26 with identical output.

**Limitations:** The Java 21 checks used classes compiled by a newer JDK with `--release 21`; a build with a Java 21 JDK itself has not been run.

## Public name xsltree

**Changed:** The public name is `xsltree`. The Java package, JAR name, `cms/` directory and console output keep "CMS".

**Why:** "CMS" cannot be found in a search and suggests an editor with a login. The new name combines XSLT with the page tree in `index.xml`.

**Design:** Renaming the internals was rejected, because the build scripts of existing sites refer to the JAR by its path.
