# Paperloom

A library for issuing labels and business forms from line-of-business systems. Forms are defined as JSON and rendered by two renderers, TypeScript (Vue) and Java (PDFBox), which must produce the same result. A separate Java library (`packages/print`) sends finished documents straight to network printers.

## Name

- The official name is Paperloom. Do not add qualifiers such as "provisional" (仮称).
- Write `Paperloom` in prose, lowercase `paperloom` in package names, identifiers and file names (`@paperloom/core`, `dev.paperloom`, `paperloom-pdfbox`), and `PAPERLOOM_*` for environment variables.

## Commands

| Purpose                               | Command                                                                                                                                                                                             |
| ------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Definition of done (all TS checks)    | `npm run check` (format, lint, build, typecheck, test)                                                                                                                                              |
| Test a single file                    | `npx vitest run packages/core/test/format-value.test.ts`                                                                                                                                            |
| Test a single project                 | `npx vitest run --project core` (`core`, `vue`, `testing`, `cli`, `examples`, `form-preview`, `repo`)                                                                                               |
| Format                                | `npm run format`                                                                                                                                                                                    |
| Java build and test                   | `mvn install` (set `PAPERLOOM_FONTS` to a font folder to also run the PDF tests)                                                                                                                    |
| Java library only                     | `mvn -pl packages/pdfbox test`                                                                                                                                                                      |
| Network printing library only         | `mvn -pl packages/print test` (uses fake printers inside the tests; no real printer needed)                                                                                                         |
| Run the distributed CLI on `samples`  | `npm run paperloom -- <verify\|validate\|parts\|resolve\|render\|sample-test\|diff\|doctor> …` (same commands as in business apps; config in `paperloom.config.json`; run `npm run pack:cli` first) |
| Validate a form definition            | `npm run validate -- <definition.json> [data.json]` (after building core)                                                                                                                           |
| Lint a definition for printing        | `npm run validate -- <definition.json> --lint [--dpi 203] [--min-font-pt 6] [--monochrome]`                                                                                                         |
| List forms that use a shared part     | `npm run paperloom -- parts [--part <part id or file>]` (after `npm run pack:cli`; run before changing a part)                                                                                      |
| Print a definition fully resolved     | `npm run --silent paperloom -- resolve <definition.json> [--out <file>]` (after `npm run pack:cli`; applies `extends`, shared parts and `overrides`)                                                |
| Generate worst-case sample data       | `npm run sample-data -- <definition.json> [data.json] --out <out.json>` (then `render-check` it)                                                                                                    |
| Generate boundary and invalid data    | `npm run sample-data -- <definition.json> [data.json] --cases <folder> [--seed <n>]`                                                                                                                |
| Generate data types from `inputs`     | `npm run generate-types -- <definition.json> --ts <out.ts> --java <out.java> --package <pkg>`                                                                                                       |
| Preview definitions in the browser    | `npm run form-preview -- [folder]` (no build needed; redraws on save; see `tools/form-preview/README.md`)                                                                                           |
| Render and inspect as images          | `npm run render-check -- <definition.json> <data.json>` (after `npm run build`)                                                                                                                     |
| Check printed page counts             | `npm run print-check` (after `npm run build`)                                                                                                                                                       |
| Compare browser and Java output       | `npm run compare-renderers -- --only <form id>` (after build; needs Maven and `pdftoppm`)                                                                                                           |
| Compare two versions of a definition  | `npm run compare-definitions -- <before.json> <after.json> <data.json>` (Java only, exact match; exits 1 on any difference)                                                                         |
| Check values against expectations     | `npm run form-test -- [--only <name or form id>]` (after build; browser and Java; needs Maven)                                                                                                      |
| Check that form-test finds errors     | `npm run form-test-mutations` (same requirements)                                                                                                                                                   |
| Check forms with generated data       | `npm run sample-test -- [--only <form id>] [--seed <n>]` (after `npm run pack:cli`; browser and Java; all forms take about 4 minutes)                                                               |
| Scan barcodes in rendered output      | `npm run scan-test -- [--only <name or form id>]` (after build; Java only, PDF and SBPL/ZPL; needs Maven and `pdftoppm`)                                                                            |
| Compare with approved output          | `npm run baseline -- compare [--only <name or form id>]` (after build; needs Maven and `pdftoppm`)                                                                                                  |
| Check a change to a form              | `npm run baseline -- check-change <samples/changes/x.json> [--definition <new.json>]` (same requirements)                                                                                           |
| Build the distributable CLI           | `npm run pack:cli` (needs Maven; writes the tgz to `output/cli`; see `packages/cli/README.md`)                                                                                                      |
| Test the packed CLI                   | `npm run cli-package-test` (after `pack:cli`; installs it into an empty project)                                                                                                                    |
| Try the SKILL on practice tasks       | `npm run skill-task -- <prepare\|check> <create\|update\|review> <folder>` and `… self-test` (after `pack:cli`; see `test/skill-tasks/README.md`)                                                   |
| Regenerate schema and field docs      | `npm run schema`                                                                                                                                                                                    |
| Rebuild the SKILL's bundled validator | `npm run build:skill`                                                                                                                                                                               |
| Regenerate the GS1 AI table for Java  | `npm run gs1-syntax` (after upgrading bwip-js)                                                                                                                                                      |
| Regenerate the font coverage table    | `npm run font-coverage` (after changing fonts; reads the TTFs in `fonts/` or `PAPERLOOM_FONTS`)                                                                                                     |

- Tests run against unbuilt sources (aliases in `vitest.config.ts`). `validate`, `render-check`, `print-check`, `compare-renderers`, `form-test`, `scan-test` and `baseline` use `dist`, so build first.
- On Windows, `dev-start.cmd` / `dev-stop.cmd` (wrappers for `scripts\dev.ps1 start|stop|restart|status|logs`) start and stop the example app: frontend on 5173, backend on 8080, logs and PIDs in `output\dev`. They install or build only what is missing or outdated. Use `scripts\dev.ps1 status` to check whether it is already running before starting servers yourself. Keep `scripts\dev.ps1` compatible with Windows PowerShell 5.1 and saved as UTF-8 with BOM; keep `.cmd` files ASCII with CRLF line endings.
- If Chrome / Edge is not found, set `CHROME_PATH`. Fetch fonts into `fonts/` (git-ignored) with `packages/pdfbox/scripts/download-fonts.sh fonts`.

## Rules

The full rules are in [docs/development-standards.md](docs/development-standards.md) (Japanese). Read it before changing code or form definitions. The ones most easily missed:

- The zod schemas in `packages/core/src/definition` are the single source of truth for the definition format. When you change the format (components, fields, defaults, validation rules), do all of the following in the same change:
  - Update core, vue and pdfbox, and confirm they match with `npm run compare-renderers`.
  - Run `npm run schema` to regenerate `schema/`, `docs/definition-reference.md` and the JSON Schema copies in pdfbox, and update `docs/definition-format.md`.
  - Update the SKILL's references and templates (`.claude/skills/paperloom-form-authoring`) and run `npm run build:skill`. The SKILL is shipped in the CLI package, so it must also work in a repository without the Paperloom source.
- These files are generated. Never edit them by hand; fix the source and regenerate.
  - `schema/*.json`, `docs/definition-reference.md`, `packages/pdfbox/src/main/resources/dev/paperloom/pdf/validation/*.schema.json` (`npm run schema`)
  - `.claude/skills/paperloom-form-authoring/scripts/validate.mjs` (`npm run build:skill`)
  - `packages/pdfbox/src/main/resources/dev/paperloom/pdf/barcode/gs1-syntax.json` (`npm run gs1-syntax`, extracted from bwip-js's BWIPP)
  - `packages/core/src/validation/font-coverage-data.ts`, `packages/pdfbox/src/main/resources/dev/paperloom/pdf/validation/font-coverage.json` (`npm run font-coverage`, from the TTFs)
- No form-specific code paths. If a form cannot be expressed, add a generic component (see section 5 of [docs/architecture.md](docs/architecture.md)).
- Defaults for optional fields live only in `DEFAULTS` in `packages/core/src/definition/defaults.ts`.
- Behaviour both renderers must share (validation, value formatting, barcodes) is tested from the same cases in `test/parity`, read by both the core tests and the pdfbox JUnit tests. When you change such behaviour, add cases there.
- Look up records keyed by names from definitions or print data (`inputs`, `texts`, `formats`, values, lists) with `ownValue` from core, never `record[key]`: names such as `toString` are valid.
- Every schema field needs a `describe` description (tests fail without one).
- Errors in definitions or print data are returned as a list of `Issue`s, not thrown. `Issue` `code`s are public API; changing or removing one is a breaking change.
- Never disable or weaken validation, tests or lint to make something pass. When fixing a bug, write a failing test that reproduces it first.
- Never modify a published form definition version, or a shared part version (`kind: "part"`) that a form uses; create `<name>-v<N+1>.json` instead.
- Expected values in `samples/tests` are confirmed by a person against the business data. Never copy them from rendered output or change them to make `form-test` pass; ask the user to confirm new values.
- `samples/baselines` holds rendered output approved by a person. `npm run baseline -- compare` never changes it. Never run `baseline -- approve` or `paperloom -- approve` to make a comparison pass; show the candidate images to the user and approve only what they confirm.
- `packages/print` has no dependencies (JDK only) and knows nothing about form definitions. Printer addresses come from the application's configuration, never from definitions or print data. `PrintException.Reason` values are public API.

## Authoring form definitions

Follow the `paperloom-form-authoring` SKILL (`.claude/skills/paperloom-form-authoring/SKILL.md`), also for reviews. The work is not done until the validator reports 0 issues, `sample-test` passes and you have checked the page images. For forms added to the example catalog (`samples/catalog.json`), also run `compare-renderers -- --only <id>`.

## Writing conventions

- Code comments and docs in this repository are written in Japanese and explain why. In docs, use tables and lists, not box-drawing diagrams or aligned ASCII trees.
- Commit messages use `type: summary` (`feat`, `fix`, `docs`, `test`, `refactor`, `chore`). One purpose per change.
- Windows is a supported development platform. Scripts must not depend on path separators or line endings (files use LF).
