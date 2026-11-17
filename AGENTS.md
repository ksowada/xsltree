# CMS Project Instructions

## 1. Project Overview

This repository contains the shared Java-based CMS used to generate static websites.

The CMS uses:
- Java for orchestration and additional processing.
- Saxon-HE 13.0 for XSLT transformations.
- XSLT 3.0 for XML processing and HTML generation.
- Java helper classes for tasks such as image dimension indexing and keyword indexing.

The CMS is shared infrastructure. It may be used by several independent website repositories.

## 2. Architecture

- `Cms.java` coordinates the website generation pipeline.
- `XsltRunner.java` executes XSLT transformations.
- XSLT stylesheets are central to the generation process.
- Java helper classes provide additional processing.
- Website source directories are separate from generated output.
- The generated output directory is named `dest/`.

Understand the existing architecture before proposing changes.

## 3. Important Technical Constraints

- Preserve the existing Java and XSLT architecture.
- Preserve Saxon-HE 13.0 unless explicitly asked to change it.
- Preserve existing XSLT 3.0 functionality.
- Do not introduce Node.js, npm, frontend frameworks or bundlers into the CMS.
- Do not change the order of processing steps without understanding their dependencies.
- Do not modify generated files when the actual source files should be changed.
- Do not assume that the CMS is used by only one website.

## 4. Development Rules

- Inspect existing code before making changes.
- Prefer simple, readable and maintainable solutions.
- Prefer small, focused changes over large refactorings.
- Preserve existing behavior unless explicitly asked otherwise.
- Avoid unnecessary dependencies and abstractions.
- Explain architectural implications before implementing significant changes.
- Identify all affected websites before changing shared CMS behavior.
- Distinguish confirmed facts from assumptions.

## 5. Build and Data Safety

- Never delete or overwrite website source data.
- The CMS build deletes and recreates the `dest/` output directory. Understand the consequences before running it.
- Do not run the CMS build without explicit permission.
- Do not modify files in website repositories unless the task requires it.
- Do not commit or push changes without explicit permission.
- Do not install dependencies or change build configuration without asking first.
- Report errors and incomplete checks honestly.

## 6. Initial Priority

First understand and document the existing CMS architecture.

Do not modernize, refactor or redesign the CMS just because a different approach might be possible. Make changes only when they solve a clearly identified problem or implement an explicitly requested feature.

## Code Documentation and Comments

The CMS is maintained over long periods, so its implementation must remain understandable without reconstructing previous development conversations.

- Write code comments in English.
- Document each significant processing stage with a short explanation of its purpose.
- Explain **why** non-obvious implementations, workarounds and safety checks are necessary.
- Document dependencies between processing stages when their order matters.
- Clearly identify operations that delete, overwrite or generate files.
- When introducing temporary files, explain their purpose and cleanup requirements.
- For XSLT, document non-obvious templates, parameters, URI resolution and `xsl:result-document` behavior.
- Prefer comments directly above the relevant code.
- Avoid comments that merely repeat the Java or XSLT syntax.
- Keep comments concise, factual and synchronized with the implementation.
- When modifying code, update any existing comments that become inaccurate.
- Do not add excessive comments to trivial statements.

For every significant change, the resulting source code should explain both what the change accomplishes and why its implementation is necessary.

Do not rely on Git history, commit messages or external conversations as the only explanation of important design decisions.

## Documentation and Development History

Documentation is part of every significant development task.

### README.md

Keep `README.md` synchronized with the current implementation.

Update it when commands, configuration, features, directory structure, build procedures or usage change.

Do not add development history or lengthy implementation discussions to the README.

### docs/

Maintain technical documentation in `docs/`, organized by topic rather than by conversation.

Suggested documents:

- `docs/architecture.md` — CMS processing pipeline, Java/XSLT interaction and resource resolution.
- `docs/build-and-testing.md` — Maven build, regression tests, packaging and troubleshooting.
- `docs/decisions.md` — Important architectural decisions and their rationale.

Create additional documents only when a topic becomes substantial enough to justify one.

### Development decisions

For each significant implementation change, document:

- What changed.
- Why the change was necessary.
- Important design decisions and rejected alternatives, when relevant.
- How the change was verified.
- Any remaining limitations or follow-up work.

Update the relevant existing document instead of creating duplicate explanations.

### Before committing

Before proposing a commit:

1. Review whether the README needs updating.
2. Review whether technical documentation needs updating.
3. Ensure important implementation decisions are documented in source comments.
4. Include related documentation changes in the same commit as the code.
5. Summarize the documentation changes in the final development report.

Do not document every minor edit or create a new file for every conversation.

Do not commit or push unless explicitly requested.

## Console output conventions

All CMS console output must use concise, deterministic progress groups and diagnostics.

### File generation

- Java-generated artifact: `ComponentName => relative/output-file` (for example, `ImageDimensionIndexer => dest/image-dimensions.xml`, `SourceTimestampIndexer => dest/timestamps.xml`, or `PublishingAnalysis => dest-publishing-manifest.json`).
- XSLT transformation: `input.xml => stylesheet.xsl => output-file` (for example, `index.xml => sitemap.xsl => dest/sitemap.xml`).
- Prefer paths relative to the website working directory. Do not print absolute paths in normal progress output.

### Groups and spacing

- Use `=== ComponentName ===` for multi-step operations.
- Separate groups and independent operations with exactly one blank line.
- Within groups, print concise statistics and generated artifact announcements; do not list every processed file or page.
- Do not add redundant component completion messages.

### Severity

- `ERROR:` identifies a definite problem.
- `WARNING:` identifies a potential problem requiring attention.
- `NOTICE:` identifies advisory findings.
- Routine progress, statistics, successful operations, and filenames have no severity prefix.
- Warnings and errors identify affected files or operations and preserve useful diagnostic details.

### CMS lifecycle and tests

- Start with `=== CMS Orchestrator ===`.
- End successful generation with `=== CMS completed successfully ===`, separated from the preceding group by one blank line.
- Never print a success message after a fatal failure.
- All new CMS operations follow these conventions. Add or update regression assertions when significant console output changes.
- Do not add a logging framework solely for formatting or modify site-specific `cms.sh` scripts to change CMS output.
