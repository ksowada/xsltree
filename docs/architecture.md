# CMS architecture

The CMS is a Java orchestrator with XSLT 3.0 transformations running on Saxon-HE 13.0. The site supplies `content/index.xml`; its `<all>` element holds site metadata and its nested `<page>` elements define page paths, hierarchy, and metadata. Each `link` is resolved against the index file's parent directory for source pages and output paths.

An optional direct-child `<publish>` can contain `<include>` paths for read-only publishing analysis. Includes are relative to the index file's parent (the website content root). A path naming a file includes that file; a path ending in `/` recursively includes files in that directory. Duplicate normalized paths are collapsed. Absolute paths, source-root escapes, missing paths, and symlink escapes are reported, not copied or filtered. These values do not alter `<page>` hierarchy or XSLT input.

## Processing pipeline

`eu.ardoid.cms.Cms` resolves the input against the process working directory and checks that it is a regular file before it clears `dest/`. It locates the CMS resource root from the running artifact's location, then:

1. Clears `dest/` and copies the content directory there. Source files remain the inputs; generated content is written to `dest/`.
2. Generates `dest/sitemap/index.html` from the source index, then generates standalone navigation data at `dest/index.json`. A copied legacy `dest/index.js` is removed during this clean-output stage.
3. Copies shared resources from the CMS `page/` directory to `dest/`.
4. Indexes image dimensions from source content into the required `dest/image-dimensions.xml`. A source scan or output write failure stops generation and is reported by `Cms` with the original exception. A malformed/unsupported individual image is warned about and omitted from the index.
5. Reads each indexed `.html` source file's last-modified time once into `dest/timestamps.xml`. Missing source files and generated sitemap entries have no timestamp entry; no build or destination timestamp is substituted.
6. Transforms each indexed XHTML page with `xslt/html/index-pages-add-js.xsl`. The transform adds shared structure and metadata and writes pages using their indexed paths. It also enhances the HTML sitemap. JSON-LD `dateModified` comes from the timestamp index when available; `datePublished` is omitted because the shared site-wide field is not a page-specific publication claim.
7. Generates `dest/sitemap.xml` from the index with source-based `<lastmod>` values, then generates keyword/related-topic files through `KeywordIndexer`. Failure to parse keyword index input or write either required keyword artifact propagates to `Cms`, which reports the error and exits nonzero. An individual page read failure during scanning remains a warning and can leave keyword coverage incomplete.
8. Scans generated `.html` files for `<img>` elements that lack complete positive width and height attributes. Local references are resolved from each generated page; missing files and existing files without complete dimensions are summarized separately. This best-effort diagnostic does not alter the build exit status.
9. Runs `SeoDiagnostics` over every generated `.html` file, including the HTML sitemap. It reports metadata omissions and duplicates, advisory text lengths, H1 counts, missing image alt attributes, and canonical declaration counts. Findings are deterministic, do not modify output, and never fail the build.
10. Runs `PublishingAnalysis` over the completed output tree and writes `dest-publishing-manifest.json` beside `dest/`. This final stage is read-only with respect to `dest/`; a report failure is a warning and does not fail generation.

The order ensures that copied assets and shared files are ready for generated pages, and image dimensions are available to the page transform. The transform uses matching index entries to add width and height attributes to images, cards and the logo. If an individual image has no usable dimensions, those attributes are omitted for that image. The XML index itself is required by this pipeline: failure to create it must stop generation rather than silently producing pages without indexed dimensions. A failure after output clearing can leave partial `dest/` output; source files are not the output target.

The final diagnostic handles generated `<img>` elements, including cards and logos, and ignores external URLs, data URLs, fragment-only references, other URI schemes, and paths escaping the generated website root. Query and fragment parts are removed before local file lookup. It does not scan CSS background images or infer why the dimension index lacks an entry; unsupported formats, malformed data, and unavailable readers remain grouped as existing images without complete HTML dimensions. Images with both positive dimensions already present are skipped.

SEO lengths count Java string characters after trimming surrounding whitespace; the 15–70 title and 70–180 description ranges are advisory heuristics rather than search-engine requirements. An empty `alt` is accepted as an explicit decorative-image declaration. Duplicate comparisons ignore letter case and group page paths in sorted order.

## Java and XSLT responsibilities

`Cms.java` coordinates file operations and stage order. `XsltRunner.java` constructs Saxon's `TransformerFactoryImpl`, compiles each stylesheet, passes optional parameters, and writes transformation results. Java indexers handle image dimensions and keyword data. XSLT handles HTML page enhancement, the HTML sitemap, browser-side page index, XML sitemap, and Schema.org JSON-LD serialization.

The main page transform receives the image-dimension document URI plus separate sitemap input and output URIs. JSON-LD and the navigation index are constructed as XSLT maps and arrays and emitted with `serialize(..., map {'method': 'json'})`, so JSON escaping and value serialization are handled by Saxon. The navigation file is pure JSON with the existing `{title, link, children?}` structure. Generated pages put a depth-relative `data-menu-url` on the shared `header.js` script element using `func:pathToRoot`; the header fetches and validates the data before initializing the sidebar and page navigation. Fetch, HTTP, parse, and data-shape errors are logged without unhandled promise rejections. Keyword scripts initialize independently.

## Resource resolution and output

The input index path is relative to the website process working directory unless absolute. Its parent is the site's content source directory. `dest/` is rooted in the working directory. Shared `xslt/` and `page/` resources are resolved relative to the CMS artifact: in a repository build the executable JAR is under `cms/target`, and the resource root is the CMS repository root.

The HTML sitemap uses `<all><name>` as the site label and `<all><address>` as the optional site URL in its document title and description. Missing or blank names fall back to `this website`; when the address is absent, the description omits it. These fields already exist in the site metadata used by page generation, so sitemap generation does not require new index attributes.

The page XSLT uses `document()` to load each indexed source page. Its `xsl:result-document` writes to the page's `link` path, relative to the output base; for the sitemap page, Java supplies explicit snapshot and final output URIs. Typical generated output includes transformed HTML, `index.json`, shared page assets, both sitemaps, keyword data, the image dimension index, and `timestamps.xml`.

Java resolves timestamp paths using the same `@link` mapping as page generation and passes the timestamp index URI to both date-producing XSLTs. Timestamps are normalized to whole-second UTC ISO 8601 values. This keeps page dates unchanged on rebuilds and prevents unrelated `index.xml` edits from changing them; filesystem modification times remain dependent on the checkout or copy process that established source timestamps.

## Read-only publishing manifest

The publishing analysis is informational only. It runs after `KeywordIndexer`, `ImageDiagnostics`, and `SeoDiagnostics`, so it cannot change their scan scope or output. It never changes the full-copy behavior.

The UTF-8 JSON manifest is stable by path and finding order and has this top-level shape:

```json
{
  "schemaVersion": 2,
  "semantics": {"required": "...", "unreferenced-candidate": "...", "uncertain": "..."},
  "publishingIncludes": [{"path": "...", "status": "included|missing|invalid"}],
  "files": [{"path": "...", "classification": "...", "producer": "...", "root": true, "includeOrigins": ["..."]}],
  "missingReferences": [{"from": "...", "detail": "..."}],
  "uncertainDependencies": [{"from": "...", "detail": "..."}],
  "collisions": [{"fact": "...", "output": "...", "path": "...", "source": "..."}]
}
```

Classifications are `required-generated-page` (an `index.xml` page link), `required-cms-artifact` (known generated sitemap/navigation/keyword/metadata and transform-intermediate output), `required-cms-resource` (a file supplied by shared `page/`), `required-explicit-include` (a source file named by `<publish><include>`), `required-copied-asset` (a discovered local dependency), and `unreferenced-candidate` (a file not discovered by supported analysis). When dynamic JavaScript paths are detected, candidates are conservatively marked `unreferenced-candidate-review-required`. A candidate is never a safety or deletion recommendation. The `producer` field identifies CMS resources/artifacts, website source, or unknown/generated output where distinguishable. `publishingIncludes` records each normalized declaration and its `included`, `missing`, or `invalid` status; explicitly included file entries carry an `includeOrigins` array. If an include overlaps a generated page or CMS artifact/resource, the established classification is preserved and its explicit origin is still recorded.

The analyzer resolves relative URLs from their referencing output file and root-relative URLs from `dest/`, removes query and fragment components, and decodes percent-encoded paths (including literal spaces accepted by browsers). It follows the generated HTML sitemap itself; source `index.xml` image metadata is not treated as though it were embedded at the sitemap URL. Directory URLs resolve to an existing `index.html`. For extensionless URLs, it checks only for matching existing `.html` or `.php` output files and does not infer arbitrary server rewrites. URL `..` segments normalize at the website root as in browser URL paths; filesystem access remains confined to `dest/`, with symlink escapes rejected. External schemes and protocol-relative URLs are ignored. HTML references include form `action`; CSS and JavaScript references use conservative pattern scanning. Literal JavaScript imports, `fetch`, and workers are recognized; computed paths remain uncertain. PHP files remain uncertain because application routing and runtime behavior are not statically established. This is not a JavaScript interpreter, and runtime loaders or server-specific rewrite rules may still require explicit review.

Detected source/output collisions report paths where a known generated destination overlaps a file in the content source tree. Collision facts distinguish expected indexed-page and generated-artifact overwrites from shared resources that are byte-identical or differ from their source counterpart. The report lists all files in `dest/`, including unreferenced candidates. Since current copying and generation remain unchanged, an analyzer limitation cannot remove a file from a deployment.
