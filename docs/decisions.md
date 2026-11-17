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

**Verified:** `emitsMatomoOnlyWhenBothSettingsArePresent` checks output with both values and output with no Matomo block. The condition is in `xslt/html/index-pages-add-js.xsl`.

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
