# Build and testing

The Maven project is `cms/` within this repository. Everyday build commands and JAR invocation are in the top-level README.

## Maven lifecycle and package

The project targets Java release 26 and uses Saxon-HE 13.0. Surefire runs JUnit 5 tests in Maven's `test` phase. The Maven Shade plugin runs at `package`, creates the executable `target/cms-1.0-SNAPSHOT.jar`, and writes its dependency-reduced POM to `target/dependency-reduced-pom.xml` so the generated file stays with build output.

An incremental Shade invocation can encounter the already shaded artifact and shade dependency classes again, resulting in duplicate-class warnings. A clean package/verification starts without that prior artifact. The `sun.misc.Unsafe` warning sometimes observed during Maven execution comes from Guava bundled with the system Maven installation; it is separate from Shade warnings.

## Regression suite

`CmsRegressionTest` currently contains seven tests. Each test stages CMS classes and shared `xslt/` and `page/` resources under a JUnit temporary directory, copies the fixture site into a temporary site directory, and runs the CMS as a Java subprocess with that site as its working directory. No production website is used by this harness.

The tests cover:

1. Generated home and subpages, navigation, both sitemaps, and parseable escaped JSON-LD.
2. Matomo tracking when both URL and site ID are configured, and its absence when settings are omitted.
3. Byte-for-byte preservation of fixture source files during generation.
4. Preservation of an existing `dest/` sentinel when the CMS receives missing input or an invalid argument count.
5. Standalone navigation JSON generation, removal of a copied legacy `index.js`, root and nested `data-menu-url` values, and continued inclusion of keyword scripts.
6. JSON parsing and exact preservation of menu attribute strings containing quotes, backslashes, line breaks, Unicode and empty values.
7. A deterministic keyword artifact write failure, including a nonzero CMS exit and retained cause text.

Keyword scanning warns and continues when an individual page cannot be read; keyword coverage may then be incomplete. Failure to parse the index or write `keywords-data.js` or `keywords.json` fails the CMS process.

The test fixture is in `cms/src/test/resources/fixture/`. These tests exercise the classpath launch path and generation stages; they do not test creation of the shaded JAR. The executable artifact is produced in the `package` phase.
