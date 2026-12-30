# xsltree

xsltree is a static site generator built with Java and XSLT 3.0. It copies a website's source content into a deployable `dest/` directory, transforms indexed XHTML pages, and generates shared navigation and search resources.

It suits small, hierarchical content sites and people who like XML and XSLT: pages are hand-written XHTML, one `index.xml` describes the page tree, and no Node.js is needed. It does not support Markdown or exchangeable themes, and its interface texts exist in English and German only.

This is a personal project that generates the author's own websites. It is published as it is, without promised support or stable interfaces.

The code, console output and documentation call the generator "the CMS", its original name.

## Quick start

You need a Java 21 or newer JDK and Maven. From the root of this repository, build the CMS and then the site in `example/`:

```sh
./build.sh
cd example
java -jar ../cms/target/cms-1.0-SNAPSHOT.jar content/index.xml
```

View the result with the web server included in Java, then open <http://127.0.0.1:8000/>:

```sh
jwebserver -d "$PWD/dest"
```

To start your own site, copy `example/content/` into a new directory, change `index.xml` and the pages, and run the same `java -jar` command there with the full path to the JAR. Keep the JAR inside this repository, because it reads the neighboring `xslt/`, `page/` and `page-search/` directories. Each build deletes and recreates `dest/` in the current directory, so never keep your own files there.

## 1. Overview and features

The CMS uses Java for orchestration and helper tasks, and Saxon-HE 13.0 for XSLT 3.0 transformations. It provides:

- A site header, navigation sidebar, breadcrumbs, and related-page cards based on `content/index.xml`.
- Common page metadata, canonical URLs, Open Graph and Twitter metadata, and JSON-LD.
- Source-based JSON-LD `dateModified` and XML sitemap `<lastmod>` timestamps for indexed XHTML pages; dates are omitted when a source timestamp is unavailable.
- Optional full-text site search in the sidebar, enabled per site with `<siteSearch>`.
- Optional table of contents with section anchors, enabled per site with `<tableOfContents>`.
- Optional Matomo tracking when both its URL and site ID are configured.
- HTML and XML sitemaps, a browser page index, keyword/related-topic indexes, and shared CSS and JavaScript.
- Image width and height attributes for indexed images where dimensions can be read.
- Post-generation diagnostics for local HTML images missing a file or complete positive dimensions, and SEO metadata, heading, image-alt, duplicate, and canonical issues.
- A publishing dependency report that records generated roots, discovered local references, missing or uncertain dependencies, collisions, and unreferenced candidates; selective output is separately opt-in.

The CMS is shared infrastructure. Each website keeps its own source content and runs the same CMS artifact from its own working directory.

## 2. CMS architecture and processing stages

`eu.ardoid.cms.Cms` coordinates the build. Given one index XML path, it resolves that path relative to the current working directory and validates that it is a regular file before changing output. It then performs these stages:

1. Deletes and recreates `dest/` and copies the index file's parent directory there. Copying excludes `node_modules/` directories and `.zip` files.
2. Generates `dest/sitemap/index.html` and standalone navigation data at `dest/index.json` from the index XML.
3. Copies shared resources from this repository's `page/` directory into `dest/`. If the site enables `<siteSearch>`, it also copies `page-search/` and generates the full-text index `dest/search-index.json`.
4. Indexes source image dimensions, then transforms each page listed in the XML. The HTML transform adds shared page structure and metadata, inserts image dimensions when available, and generates page output at each indexed `link` path.
5. Generates `dest/sitemap.xml` and keyword/related-topic data (`keywords-data.js` and `keywords.json`), then prints non-failing image and SEO diagnostics for the completed HTML output, followed by publishing analysis. Reports are written under `build/` beside `dest/`, outside both source content and deployed output.

The order matters: source assets and shared resources must be present before generated pages refer to them, and image dimensions and source timestamps are indexed before the page transform. The timestamp index is written to `dest/timestamps.xml`. The sitemap is read from a temporary snapshot while being rewritten, because Saxon cannot read and write the same URI in one transformation.

Image diagnostics inspect final HTML, including generated cards and logos. They skip external/nonlocal URLs and images with positive width and height attributes, and report remaining references as missing files or existing images without complete HTML dimensions. They do not inspect CSS backgrounds or identify why a present file lacks dimensions.

SEO diagnostics inspect every generated `.html` file, including the HTML sitemap. They report missing/empty titles and descriptions, duplicate titles/descriptions across pages, advisory title and description length ranges (15–70 and 70–180 characters), missing or multiple H1 headings, image tags without `alt` attributes (an explicit `alt=""` is decorative), and missing or repeated canonical links. Length ranges are local heuristics, not Google requirements. Findings do not fail generation and do not modify generated HTML.

## 3. Directory structure

```text
xsltree/
├── cms/                         Maven Java project
│   ├── pom.xml                  Dependencies, tests, executable shaded JAR
│   └── src/
│       ├── main/java/           CMS orchestration and Java indexers
│       └── test/                Regression test and isolated fixture site
├── page/                        Shared page JavaScript and CSS
├── page-search/                 Site search JavaScript and CSS, copied only for sites that enable it
├── xslt/
│   ├── html/                    Page enhancement and HTML sitemap transforms
│   ├── json/                    Browser-side navigation JSON and full-text search index
│   ├── xml/                     XML sitemap transform
│   ├── util/                    Shared XSLT functions
│   └── redirect/                Supporting redirect transform
├── example/                     Small example site for the quick start
├── docs/                        Architecture, testing and design decisions
└── build.sh                     Convenience script for clean Maven package
```

Each website repository supplies its own `content/` tree and `content/index.xml`. Website-specific `cms.sh` scripts may wrap generation and deployment.

## 4. `index.xml` configuration

The input is an XML document rooted at `<pages>`. Its `<all>` element holds site-wide metadata. Nested `<page>` elements describe the page tree; their `link` values identify both the source XHTML file and the generated output path, relative to the directory containing `index.xml`.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<pages>
  <all>
    <logo>logo.svg</logo>
    <name>Tea Notes</name>
    <address>https://example.org/</address>
    <author>Example Author</author>
    <copyright>2026</copyright>
    <locale>en_US</locale>
    <twitter_creator>@example</twitter_creator>
    <social>
      <LinkedIn>https://www.linkedin.com/in/example/</LinkedIn>
      <Instagram>https://www.instagram.com/example/</Instagram>
    </social>
    <!-- Optional: adds a content hash to stylesheet and script URLs; off unless "true". -->
    <assetVersioning>true</assetVersioning>
    <!-- Optional: full-text site search in the sidebar; off unless "true". -->
    <siteSearch>true</siteSearch>
    <!-- Optional: contents list on pages with at least minSections sections (default 4); off unless "true". -->
    <tableOfContents minSections="4">true</tableOfContents>
    <!-- Optional: rules for keyword popups. -->
    <keywords>
      <stopword>tea</stopword>
      <category prefix="brewing/" name="Brewing" color="#4d7c0f"/>
      <topic keyword="Water temperature">
        <describedBy>brewing/index.html</describedBy>
      </topic>
    </keywords>
    <!-- Optional: both values are required to emit Matomo tracking, which runs only on the host of <address>. -->
    <matomo>
      <url>https://stats.example.org/</url>
      <siteId>42</siteId>
    </matomo>
  </all>
  <page title="Tea Notes" navtitle="Home" link="index.html" img="pics/tea.svg" imgsmall="pics/tea.svg"
        description="How to brew green and black tea.">
    <page title="How to brew tea" navtitle="Brewing" link="brewing/index.html" img="pics/tea.svg" imgsmall="pics/tea.svg"
          description="Water temperature and steeping time decide how tea tastes.">
      <page title="Green tea" link="brewing/green-tea/index.html" img="pics/green-tea.svg" imgsmall="pics/green-tea.svg"
            description="Green tea needs cooler water and a short steeping time."/>
    </page>
  </page>
  <page title="Sitemap" link="sitemap/index.html" description="Overview of all pages."/>
</pages>
```

Every `<page>` needs a `link` matching an existing source file. `title` is the descriptive page title used by generated metadata and content cards. The optional `navtitle` supplies a compact navigation label; its trimmed non-empty value is used in navigation, otherwise `title` is used. `description` feeds generated metadata; `img` and `imgsmall` provide page and card imagery. Use paths relative to the content directory, without a leading slash. Nest pages to express their hierarchy. A page with `sitemap="no"` is omitted from the XML sitemap. The transform uses the source page's `<meta name="description">` when present, falling back to the index description.

An optional `<publish>` sibling of `<all>` and `<page>` can identify additional deployment roots for the read-only publishing manifest:

```xml
<publish>
  <include>.htaccess</include>
  <include>robots.txt</include>
  <include>contact/send.php</include>
  <include>scripts/runtime/</include>
</publish>
```

Each include is relative to the content directory. A path without a trailing slash names one file; a path ending in `/` names a directory whose files are included recursively. Every explicit include is copied as supplied to the same relative path under `dest/`, including hidden files and files excluded by the ordinary asset copy. Included files are retained even when no page links to them, and their contents are skipped by dependency analysis, selective candidate analysis, ImageDiagnostics and SeoDiagnostics. A CMS page link to an included URL is still checked for an existing target, without inspecting the included content. Duplicate paths are collapsed. Absolute paths, paths escaping the content directory, missing paths, copy failures, and symlink escapes are reported. Explicit roots are labeled `required-explicit-include` and record their `publish/include` origin. Selective publishing stages every included file and applies the same analysis exclusions to the candidate. It first completes the ordinary full build, compares selected bytes with the full output, and replaces `dest/` only after validation succeeds; otherwise the full-copy output remains. `build/selective-report.json` records file counts, bytes, omitted file categories, uncertainty acknowledgement and blockers. Missing dependencies and invalid includes always block promotion. Uncertain runtime dependencies also block unless a reviewer explicitly sets `reviewUncertain="true"` after reviewing them. This acknowledgement does not resolve the uncertainty; the report retains it. `index.xml` is not a publication root merely by containing `<publish>`.

To opt in, set attributes on the existing element:

```xml
<publish mode="selective" reviewUncertain="true">
  <include>robots.txt</include>
</publish>
```

Omit `mode` (or use `mode="full"`) to keep full-copy output. `reviewUncertain="true"` is a deliberate acknowledgement for cases where static analysis cannot establish runtime dependencies; review the report before enabling it.

JSON-LD `dateModified` and XML sitemap `<lastmod>` use the source page file's last-modified timestamp, formatted as UTC ISO 8601. The generated HTML sitemap has no source page timestamp and receives no date. The CMS does not infer `datePublished` from site-wide metadata.

`<assetVersioning>true</assetVersioning>` in `<all>` appends a short content hash to the URLs of local stylesheets and scripts, for example `style.css?v=4ba17c2078`. Browsers then load a changed file at once, even if the web server lets them cache it for long. The generated `keywords-data.js` has no hash.

`<siteSearch>true</siteSearch>` in `<all>` adds a search button to the header and full-text results below the sidebar menu. The index covers the body text of all indexed source pages except the sitemap and 404 pages. Browsers download it only when a visitor uses the search field. Without the element, the generated site is unchanged: the sidebar field filters menu titles only, and no search files are published.

`<tableOfContents>true</tableOfContents>` in `<all>` adds a collapsible contents list, expanded on load, before the first `<h2>` of each page. It links every `<h2>` of the source page, but not the generated subpage heading. Pages with fewer than `minSections` sections (default 4), the home page and the sitemap get none; `toc="false"` on a `<page>` excludes a page. Each `<h2>` without an `id` receives one made from its text, for example `#groesse-co2`. This anchor changes when the heading is reworded, so set an explicit `id` on sections that are linked from elsewhere. `data-toc="Short title"` on an `<h2>` shortens its entry. The CMS writes only the markup; the site's own stylesheet styles it. Pages contain the list twice: `.toc` after the intro for small screens, and `.toc-side` directly before the `<h1>`, which can float beside title and intro on wide screens. The stylesheet must hide one of them at every width. Pages without an `<h1>` before the first section get only `.toc`. Without the element, headings and pages are unchanged.

`<locale>` in `<all>` (for example `en_US`) sets `og:locale`, the JSON-LD `inLanguage` (`en-US`) and the language of all generated interface texts: header, sidebar, breadcrumbs, cards, HTML sitemap, keyword dialogs and site search. English is used for `en` locales and German for all others. Without `<locale>`, texts are German and `inLanguage` is `de-DE`.

`<keywords>` in `<all>` holds the site's rules for keywords, which pages mark with `<span keyword="...">`. All parts are optional:

- `<stopword>` leaves a keyword out of the index, ignoring case.
- `<category prefix="..." name="..." color="...">` groups pages whose `link` starts with `prefix` in the keyword popups. The first match wins, and groups appear in the configured order. `color` is any CSS color for the group's marker. Other pages are grouped as general, and those under `impressum/`, `datenschutz/` or `contact/` as legal; legal pages get no related topics.
- `<topic keyword="...">` names the pages that explain a keyword, one `<describedBy>` per page `link`. The keyword must match the marked spelling exactly. Pages missing from the index cause a warning and are skipped. Without a topic, a page is found through `def="true"` on the keyword span or a matching page title or path.

The Matomo block is optional. Tracking is included only when both `<matomo><url>` and `<matomo><siteId>` are non-empty. The URL should be the Matomo installation base URL, normally ending in `/`. Pages load the tracker only on the host of `<address>` (with or without `www.`), so previews on `localhost`, a LAN address, a machine name or `file://` are not counted. Without `<address>`, no tracking is emitted.

## 5. XHTML source file requirements

The CMS reads source pages as XHTML: use the XHTML namespace on the root `<html>` element. Keep each file well-formed XML, including closed/empty elements and escaped ampersands. The filename and relative path must match the corresponding `link` in `index.xml`. The CMS transforms only indexed pages; other files are copied as assets.

```html
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" lang="en">
<head>
  <meta charset="utf-8" />
  <title>Green tea: brew it without bitterness</title>
  <meta name="description" content="Green tea needs cooler water and a short steeping time, otherwise it turns bitter." />
  <link rel="stylesheet" href="../../style.css" />
</head>
<body>
  <h1>Green tea</h1>
  <p>Use a <span keyword="Water temperature">water temperature</span> of 70 to 80 °C.</p>
  <h2>Leaves</h2>
  <p>Good leaves can be brewed two or three times.</p>
</body>
</html>
```

Escape XML-sensitive characters in text and attributes (`&amp;`, `&lt;`, `&quot;` where needed). For a non-breaking space, use `&#160;` (or the literal Unicode character); the named HTML entity `&nbsp;` is not predefined in XML. Use self-closing syntax for empty elements such as `<meta />` and `<img />`.

The CMS styles the side menu, search, keyword popups and HTML sitemap. The header, breadcrumbs, subpage cards and previous/next links are generated as markup only; the site's own stylesheet gives them their look. `example/content/style.css` is a small starting point. Pages also refer to `favicon.ico` and `apple-touch-icon.png` in the content root, which each site supplies.

## 6. Building and running the CMS

From the CMS repository root:

```sh
cd cms
mvn test
mvn package
mvn verify
```

`mvn test` runs the JUnit regression suite against isolated fixture sites; it does not build or exercise the packaged JAR. `mvn package` runs those tests and builds the executable shaded JAR at `target/cms-1.0-SNAPSHOT.jar`, but does not run the packaged-JAR integration checks. `mvn verify` runs the regression tests, packages the JAR, then runs two integration tests against the actual shaded artifact. They check successful generation, generated HTML and JSON, keyword files, external XSLT resolution, and a controlled missing-input failure. Both use temporary site directories and never call deployment scripts.

`mvn clean verify` is also available for a clean full run. `clean` is recommended before full verification because an incremental Shade run can consume an already shaded JAR and shade its dependency classes again, producing duplicate-class warnings.

A JDK of version 21 or newer and Maven must be installed. Once built, invoke the CMS with the website as the current working directory:

```sh
java -jar /path/to/xsltree/cms/target/cms-1.0-SNAPSHOT.jar content/index.xml
```

The argument is resolved from the website's working directory, so run the command from the website repository root (the directory containing `content/`). Generated files go to that website's `dest/` directory.

The repository's `build.sh` runs `mvn clean package`. It builds the JAR; it does not generate a website. Website-specific scripts such as a `cms.sh` can run the JAR and then deploy `dest/` to a local server. Review each site's script before using it because deployment targets and behavior are site-specific.

## 7. Automated testing

Run the tests without invoking a website build:

```sh
cd cms
mvn test
```

The regression tests stage the compiled CMS classes and shared XSLT/page resources in a temporary directory, then run the generator in a temporary fixture website. They do not depend on or modify a production website's `dest/` tree. `mvn verify` additionally runs the two packaged-JAR checks against the packaged JAR in temporary directories; they do not invoke website-specific `cms.sh` scripts or deployment.

## 8. Generated output and deployment

On a successful invocation, the CMS deletes and recreates `dest/` after validating the argument and confirming the input XML is a regular file. It copies the input XML's parent directory into `dest/`, then writes transformed pages and generated resources there. Thus `dest/` is disposable build output: preserve any files that are not reproducible from the site's sources before running the generator.

Typical generated files include `index.json`, `image-dimensions.xml`, `timestamps.xml`, `keywords-data.js`, `keywords.json`, `sitemap.xml`, `sitemap/index.html`, `search-index.json` (only with `<siteSearch>`), shared files such as `header.js` and CSS, and transformed HTML pages at their indexed paths. The shared `header.js` fetches and validates `index.json` before initializing navigation; keyword scripts initialize independently. Deploy the contents of `dest/` to the web root using the website's established process. A local website script may combine generation and deployment; the CMS JAR itself only generates output.

Console progress uses `input => stylesheet => output` for XSLT transformations, `ComponentName => output-file` for Java-generated artifacts, and labeled component groups for multi-step operations and diagnostics. Failure messages use `ERROR`, `WARNING` or `NOTICE`; successful generation ends with `=== CMS completed successfully ===`.

## 9. Publishing analysis

After the existing diagnostics, the CMS analyzes completed `dest/` files and writes a deterministic `build/publishing-manifest.json` beside `dest/`. It creates `build/` when needed and refuses to place reports inside the source content root. Reports are outside the deployed `dest/` tree. In default mode, analysis does not filter, copy, delete, or rewrite site output. Indexed pages and known CMS artifacts/runtime resources are publication roots. HTML links, form actions, `srcset`, CSS `url()`/`@import`, SVG links, and literal JavaScript resource references are followed. Generated sitemap dependencies are read from the generated sitemap HTML. Directory URLs and matching existing `.html`/`.php` extensionless outputs are resolved; query strings, fragments, percent-encoded paths, literal spaces, and browser-style parent-segment normalization are handled within the output root. Symlink escapes are rejected. The JSON records file classifications plus missing references, uncertain dependencies, collisions, and unreferenced candidates.

`required-generated-page`, `required-cms-artifact`, `required-cms-resource`, `required-explicit-include`, and `required-copied-asset` mean the analyzer found a declared root or supported reference. `unreferenced-candidate` means supported analysis did not discover a reference; it is not a safe-to-remove determination. Computed arguments to JavaScript resource-loading operations such as `fetch()` or `import()` are reported with the source file and operation; ordinary DOM and string expressions do not trigger uncertainty. If such dynamic resource paths are detected, candidates are labeled `unreferenced-candidate-review-required`. PHP files are not automatically uncertain when their local references are statically resolved. Parser and static-analysis limits mean all candidate files require human review. The manifest schema is documented in `docs/architecture.md`.

## 10. Troubleshooting and known limitations

- **Missing input:** The CMS expects exactly one non-empty path, relative to the current working directory or absolute, and checks that it is a regular file before clearing `dest/`.
- **Missing or untransformed pages:** Check that the `link` path exactly matches a well-formed XHTML source file under the index XML's parent directory. Only indexed pages are transformed.
- **Image dimensions and diagnostics:** The dimension index is a required build artifact because page generation reads it. Failure to scan source files or write `dest/image-dimensions.xml` fails the CMS invocation with the underlying cause. An individual malformed image is warned about and skipped; unsupported image data or an unavailable reader also produces no index entry. After generation, a best-effort console report checks final HTML `<img>` elements and separates missing local files from existing images whose HTML dimensions are incomplete. This is diagnostic only and does not affect build status. CSS backgrounds are not scanned, and the report does not distinguish unsupported formats from malformed files or unavailable readers. Supported extensions remain JPG/JPEG, PNG, GIF, WebP, AVIF, SVG and BMP.
- **Keyword source read warning:** An individual generated page that cannot be read during keyword scanning produces a warning and keyword coverage may be incomplete; the scan continues. Failure to parse the index or write either required keyword artifact fails the CMS invocation with a nonzero status and reports the underlying cause.
- **Matomo absent:** URL, site ID and `<address>` must be present and non-empty in `<all>`, and the page must be opened on the host of `<address>`.
- **`sun.misc.Unsafe` warning:** This warning originates from Guava bundled with the system Maven installation. It is separate from Maven Shade and its duplicate-class warnings.
- **Shade duplicate-class warnings:** These concern duplicate classes encountered while assembling the shaded JAR, often because an incremental build shaded an artifact that was already shaded. Re-run `mvn clean verify` to build from a clean target directory.
- **Failure after output clearing:** Input validation protects `dest/` from invalid arguments or a missing input, but later copy or transformation failures can occur after the old `dest/` has been deleted. Keep source content authoritative and deploy only after a successful generation.

## 11. License

The CMS is available under the [MIT License](LICENSE). The built JAR also contains Saxon-HE (Mozilla Public License 2.0) and XML Resolver (Apache License 2.0); their terms apply when you distribute it.
