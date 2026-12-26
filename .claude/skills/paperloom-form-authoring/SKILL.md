---
name: paperloom-form-authoring
description: 'Create, update or review Paperloom form/label definition JSON (帳票定義・ラベル・現品票・伝票・納品書), including per-customer or per-language variants (extends) and parts shared by several forms (part): inputs, layout, pagination, versioning, validation, render check and comparison with approved output.'
---

# Paperloom form definition authoring

A form definition (formatVersion 1) is a JSON file that `@paperloom/vue` renders into a printable page. Definitions are swapped at runtime without deployment, so a broken definition breaks printing in production. Always validate it, render it and look at the pages.

Bundled resources (read only when needed):

| File                        | Use it for                                                                                               |
| --------------------------- | -------------------------------------------------------------------------------------------------------- |
| `references/components.md`  | Every top-level key, component, property, default, field reference and format                            |
| `references/layout.md`      | Sizing math (mm/pt), label/slip/report layout patterns, barcode and printer constraints                  |
| `references/issue-codes.md` | What each validation/diagnostic code means and how to fix it                                             |
| `templates/*.json`          | Starting points: `label-single`, `report-flow`, `slip-fixed-rows` (each with `.data.json`)               |
| `scripts/validate.mjs`      | Validator bundled from `@paperloom/core` (same rules as the library; needs Node.js 18+ and nothing else) |

If this skill and the Paperloom repo disagree, the repo wins: `schema/form-definition.schema.json`, then `docs/definition-reference.md`.

## Commands

Every check uses the Paperloom CLI, through the `paperloom` script in `package.json`. The commands are the same in a business-app repo and in the Paperloom repo:

```bash
npm run --silent paperloom -- <command> --json
```

| Command                                                             | Use it to                                                                                                                                                        |
| ------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `doctor`                                                            | Check that Chrome, Java, poppler and the fonts are available. Run it first.                                                                                      |
| `validate <def.json> <data.json> [--lint --dpi <dpi>]`              | Validate one definition and its data. Add `--monochrome` for thermal or monochrome printers. `--min-font-pt <pt>` changes the smallest allowed text (default 6). |
| `validate`                                                          | Validate every version and dataset in the catalog                                                                                                                |
| `parts [--part <part id or file>]`                                  | List the forms (every version) that use each shared part. Run it before changing a part.                                                                         |
| `resolve <def.json> [--out <file>]`                                 | Print the definition with `extends`, shared parts and `overrides` applied. With `--json`, `overrides[]` lists each changed attribute with `before` and `after`.  |
| `render <def.json> <data.json>`                                     | Render one definition that may not be in the catalog yet                                                                                                         |
| `sample-test --only <id>`                                           | Render generated data: row-count boundaries, longest text, empty values, conditions. Uses the newest version only.                                               |
| `verify --only <id>`                                                | Validate, render, check expected values and compare with the approved output                                                                                     |
| `diff --baseline <dir> --candidate <dir> --plan <change-plan.json>` | Compare two versions, allowing only the planned changes                                                                                                          |

- `paperloom.config.json` holds the paths: `catalog`, `tests` (expected values), `baselines` (approved output) and `output` (default `output/paperloom`).
- Rendered output goes to `<output>/<id>-v<version>-<dataset>/` (`<id>-v<version>/` for `render <def> <data>`, `samples/<id>-v<version>/` for `sample-test`): `page-1.png`, `browser.pdf`, `java.pdf` and the render traces. `sample-test` writes only PDFs and traces for each generated case.
- `--json` prints the result to stdout. Each entry of `steps[].results[]` has `status`, `reason` and `details`. Rendering commands also write it to `<output>/result.json`. `validate` returns `files[].issues[]` with `code` and `path` (a JSON Pointer: `/body/children/3` is the 4th child of body).

| Exit code | Meaning                                        | What to do                                                                                |
| --------- | ---------------------------------------------- | ----------------------------------------------------------------------------------------- |
| 0         | Passed                                         | Read the notes and warnings too. A step marked `notConfigured` was not checked.           |
| 1         | A form, an expected value or a baseline failed | Find the cause (see "When a check fails")                                                 |
| 2         | Wrong arguments or config, or nothing to check | Fix the command. This is not a pass.                                                      |
| 3         | Something is missing, so checks did not run    | Run `doctor` and report what is missing. Never report a check that did not run as passed. |

If the `paperloom` script is missing, do not run `npx paperloom`: without a local install, npm would look for a package of that name on the public registry. Use `node <skill>/scripts/validate.mjs <def.json> <data.json> --json --quiet` (`<skill>` is this skill's folder), size boxes conservatively with `references/layout.md`, and tell the user that nothing was rendered and that the CLI needs to be installed.

Inside the Paperloom repo, run `npm run pack:cli` once before the first rendering command (needs Maven).

## Hard rules

1. Definitions are data. Use only schema properties; never put CSS, HTML or script into strings. Lengths are mm (`…Mm`), font sizes pt (`fontPt`), colors `#RRGGBB`.
2. Never modify a published version, or a shared part version that any form uses. Copy it to `<name>-v<N+1>.json`, set `version: N+1`, and add the file to the catalog `versions` with a short `note`. Change `publishedVersion` only when the user asks.
3. Declare every referenced field in `inputs`. Keep input keys and types stable across versions. Renaming, removing or retyping a key breaks the data provider, so ask the user first.
4. Use only what `references/components.md` lists. Some things cannot be expressed yet: several values in one text (use two texts side by side), per-page totals in `flow`, and a background or watermark in `flow`. Do not fake them with spaces or extra hacks. Tell the user which capability is missing.
5. Never make a check pass by weakening it. See "When a check fails".
6. The work is done only when all of these hold:
   - `validate` reports 0 issues, with `--lint --dpi <dpi>` when the printer is known.
   - `sample-test` passes for the form.
   - `verify` passes, except for output that no person has approved yet.
   - The page count is what you expect, and you have looked at every page image.
   - Inside the Paperloom repo, for a form in `samples/catalog.json`, `npm run compare-renderers -- --only <id>` reports that the browser and Java images match.

## When a check fails

Fix the definition, and only the part you were asked to work on. Do not do any of the following to get a pass, even when it is the quickest way:

| Do not                                                                                           | Why                                                                                                                         |
| ------------------------------------------------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------------------- |
| Run `approve` (or `baseline -- approve`), or edit or delete approved output                      | Approval means that a person looked at the images. Only run it when the user has seen the images and names what to approve. |
| Edit expected values, copy them from rendered output, or delete a test                           | They were confirmed against business data. If one looks wrong, ask the user.                                                |
| Raise `maxLength`, `max` or a tolerance, remove a limit, or lower `minFontPt` or `--min-font-pt` | The limit describes the business data. The layout has to fit it.                                                            |
| Add an entry to a change plan for a difference that was not requested, or remove a `protect`     | The plan is the request. An unexpected difference is a defect in the new version.                                           |
| Set `renderers` to one renderer, narrow `--only`, or drop a form or dataset from the catalog     | The failing case would no longer be checked.                                                                                |

If you cannot fix it within these limits, stop and report:

- the form `id`, version and dataset, and the check that failed (with its command)
- the part, by `id` or JSON Pointer `path`, and the page
- what is different, and the cause: definition, print data, expected value, approved output, or environment
- the options, and what the user has to decide

## Workflow: new form

1. Collect the requirements. Ask only for what you cannot infer:
   - purpose, paper size and margin
   - printer type (thermal label or office printer)
   - data items: type, required, longest realistic value
   - lists, and whether per-page subtotals are needed
   - barcodes: symbology and content, and whether a table needs one per row
   - parts shown only in some cases (cool-delivery band, rush stamp, notice box), and the condition for each
   - carbon-copy sets (納品書・受領書・控): use `copies`, and `$copy.*` or `when` for the parts that differ
   - preprinted stationery (重ね刷り): get a scan or SVG of the blank form for `background`, usually with `print: false`
   - vertical writing (envelopes, certificates) and rotated codes or text
   - stamps such as 再発行 or 控 over the content: `watermark`
   - logos
2. Pick the pagination mode:
   - `single`: one record is one page (labels, one-sheet forms).
   - `flow`: an open-ended list with no per-page totals. The browser breaks pages and repeats table headers. For lists by customer and the like, `group` and `rowBreaks` on the table repeat the group heading and keep subtotals with their rows.
   - `fixedRows`: a fixed number of rows per page, or a need for per-page subtotals or carry-forward (頁計・繰越).
   - `labelSheet`: one record per label, many labels on stock sheets (A4 12-up address labels etc.).
3. Copy the matching template, or the closest existing definition in the repo's forms folder. Set `id` (identifier, unchanged across versions), `version: 1`, `title` and `description`.
4. Write `inputs` first, then top-level `formats` and `texts`, then `body`.
   - Reference every date, number and code format, and every wording that may vary, by name (`"format": "date"`, `"field": "$text.honorific"`). See `references/components.md`.
   - If the project already has a shared part for a block (address, own company details), use it (`type: "part"`) instead of copying its components. See "Shared parts" in `references/components.md`.
   - Give an `id` (letters, digits, `_`; unique in the form) to parts that must never go wrong: numbers, quantities, totals, barcodes. Issues then name the part in `componentId`, and reviews can follow it across versions.
   - Pick `font` for the tone of the document (formal: `oldmincho`/`mincho`; English: `pgothic`; friendly: `rounded`; default `gothic`), and tell the user which `@fontsource` package the app must load.
   - Size boxes with `references/layout.md` for the chosen font, not by guesswork.
   - Use `when` for parts that appear only in some cases, a column `barcode` for per-row codes, a `table` column `image` for per-row figures, and `locale: "en"` date formats for English documents. See `references/components.md`.
   - Write the real limits into `inputs` (`maxLength`, `max`, `maxRows`). `sample-test` fills them to check for overflow. `maxLength` counts characters and is tested with full-width ones, so a 16-character code needs room for 16 full-width characters at `minFontPt`. A field that also feeds a barcode or an image keeps its sample value in `sample-test`, so render its longest value yourself with a separate data file.
5. Write realistic sample data next to the definition, with several records for labels. Never use real customer data. `sample-test` generates the extreme cases.
6. Run `validate <def.json> <data.json>` after every edit, and fix each issue at its `path`. When the target printer is known, add `--lint --dpi <dpi>`. Fix the `lint.*` warnings, or tell the user why one is acceptable.
7. Run `render <def.json> <data.json>` and look at every `page-*.png`. Check alignment, clipping, overlaps, barcode size and clear space, page breaks, and how empty values look. Image `src` paths resolve from the folder that holds `catalog.json`; use `--assets <dir>` to override this.
8. Register the form in `catalog.json`: `id`, `title`, `publishedVersion`, `versions[{version, file, note}]`, `datasets[{id, name, file}]`. For a new form, `publishedVersion` is 1; tell the user that this makes it available to the app.
9. Run `sample-test --only <id>` and `verify --only <id>`. A new form has no approved output, so `verify` exits 1 with only the `diff` step failed ("not approved yet"). That is expected: show the images to the user and ask them to approve.
10. Ask the user for expected values of the parts that must never be wrong (numbers, totals, barcodes). Do not write them from your own output.

## Workflow: update

1. Read the catalog and the published definition. Restate the requested change precisely, and run `verify --only <id>` first, so that you know what already failed.
2. Copy the definition to the next version file and bump `version`.
3. Write a change plan (schema `change-plan.schema.json`) before editing, from the request alone: `form`, `fromVersion`, `toVersion`, `dataset`, and one `allow` entry for each requested change (`operation` `add`, `remove` or `change`, the part's `id` or `path`, and `attributes` for `change`). Put parts that must not change, such as barcodes, in `protect` (a part's `id` or `path`, or a setting such as `/inputs`). Keep it with the other change plans of the project, or in `changes/` next to the catalog if there are none.

   ```json
   {
     "planVersion": 1,
     "name": "Add the order number",
     "form": "partTag",
     "fromVersion": 1,
     "toVersion": 2,
     "dataset": "standard",
     "allow": [
       { "description": "requested", "operation": "add", "id": "purchaseOrder" },
       {
         "description": "requested",
         "operation": "change",
         "id": "itemName",
         "attributes": ["font"]
       }
     ],
     "protect": [{ "id": "tagQr" }]
   }
   ```

4. Make the minimal change. Keep `id`s and untouched coordinates as they are. A presentation-only change (date shape, grouping, wording) should touch only `formats`/`texts`.
5. Add the catalog `versions` entry with a `note`. Leave `publishedVersion` unchanged unless the user asks.
6. Run `validate`, then `sample-test --only <id>`, then `verify --only <id>`. In `verify`, earlier versions must still pass, and only the new version may be reported as not approved yet. `verify` does not point out that a version has no expected values, so check `tests` yourself: if the previous version has a file there and the new one does not, report it and ask the user to confirm the values for the new version.
7. Compare with the approved previous version:
   - `diff --baseline <baselines> --candidate <output> --plan <change-plan.json>`
   - Fix every difference that the plan does not allow. Look at the `page-*-diff.png` images.
   - Without approved output, render both versions with the same data (`render <def.json> <data.json> --out <dir>`) and run `diff --baseline <dir>/<id>-v<N> --candidate <dir>/<id>-v<N+1>`. It exits 1 on the requested change too, so check that every listed difference was requested.
8. Show the new images to the user and ask them to approve. Do not approve them yourself.

## Workflow: review

Review a definition that someone else wrote. Do not edit any file unless the user asks for fixes.

1. Read the request, the previous version and the new version. List what was asked for.
2. Check that no published version, expected value, approved output or limit was changed along with the form (use `git diff`; without a git history, `verify` on the previous version shows whether it still matches its approved output, and you should say that the rest could not be checked). Check that the change plan allows only what was requested.
3. Run `validate --lint --dpi <dpi>` on the new definition, then `verify --only <id>`, `sample-test --only <id>`, and `diff --baseline <baselines> --candidate <output> --plan <change-plan.json>` (the candidate is the output that `verify` has just written). Run all of them even if one fails, because each finds different defects:
   - `verify`: wrong values and wrong data fields
   - `sample-test`: text that overflows only with long data, and lost or repeated rows
   - `diff`: changes that were not requested
4. Look at every page image from `verify`. Overlaps, crowded text and wrong wording are not found by the checks. `sample-test` writes PDFs, not images; open one only when its result does not explain the defect.
5. Report each defect once, with the part, the check that shows it and the cause. A problem that the approved previous version already has is not a defect of the new version: report it separately, with other suggestions. Say which checks did not run. A form that has only "not approved yet" left is ready for the user to approve.

## Workflow: variant (same body, different presentation)

Use this when a customer, site or language needs different date shapes, number styles, code labels, wording or form-wide typeface, or a different position, size, font size or image for a few components, but otherwise the same layout and data.

1. Make sure the base definition keeps every such setting in top-level `formats`/`texts`, including table column headers (`"header": "$text.colItem"`). If it does not, first move them there in a new version of the base.
2. Create a variant file (schema `form-variant.schema.json`) next to the base: `formatVersion`, a new `id`, `version`, `title`, `extends: "./<base file>.json"`, and only the `formats`/`texts`/`overrides` entries that differ (plus `font` when the form-wide typeface differs, e.g. `pgothic` for English). Never copy `body`, `paper`, `pagination` or `inputs` into a variant (the validator rejects them).
3. Validate the variant like any definition (`validate <variant.json> <data.json>`). The validator loads the base relative to the variant file. Fix `reference.unused_override` warnings, which usually mean a misspelt name.
   - To change one component, write `overrides: { "<component id>": { … } }` with only the attributes that differ (see "Variant definition" in `references/components.md`). A component inside a shared part is `<place id>_<id>`.
   - A component without an `id` cannot be overridden. Add the `id` in a new version of the base or part; do not edit the published version.
   - Colors, bold, alignment, table column widths, `field` and `when` cannot be overridden. If the request needs them, tell the user, and propose a separate definition.
   - Run `resolve <variant.json>` to see the result with the base, parts and overrides applied.
4. Register the variant in the catalog as its own form, then run the same checks as for a new form.
5. A later change to the base `body` also changes every variant. Run `verify` for the variants (`--only <variant id>`) whenever the base changes.

## Workflow: shared part (same block in several forms)

Use a shared part when several forms contain the same block, such as an address or the company details, but differ in the rest. When the whole body is the same, use a variant instead.

1. To create one, write `parts/<name>-v1.json` (schema `form-part.schema.json`, see "Shared parts" in `references/components.md`), and place it in each form with `type: "part"`. Validate the part file alone (`validate <part.json>`), then each form.
2. To change one, first run `parts --part <id>`, and tell the user which forms and versions use it. If it exits 1, some forms could not be read and may be missing from the list: say which.
3. Copy the part to `<name>-v<N+1>.json` with `version: N+1`, and edit the copy. Do not edit the version that forms use.
4. Ask the user which forms should move to the new version, unless the request says so. For each one, follow "Workflow: update": the only edit in the new form version is `file` and `version` at the place of use (and `fields`, if the part's fields changed).
5. An issue inside a part has `source` with the part file and the `path` in it. Fix it there, not at `path` in the form.
6. Run `parts --part <id>` again, and report which forms still use the old version.

## Report to the user

List:

- files created or changed
- form `id` and version
- pagination mode
- result of each check: passed, failed or not run, with the reason
- pages, and each remaining warning or note with the reason it is acceptable
- image paths, and what is waiting for the user's approval
- defects you could not fix, as described in "When a check fails"
- open questions or missing capabilities

Write the report in the user's language.
