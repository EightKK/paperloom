---
name: paperloom-form-authoring
description: 'Create or update Paperloom form/label definition JSON (帳票定義・ラベル・現品票・伝票・納品書), including per-customer or per-language variants (extends): inputs, layout, pagination, versioning, validation and render check.'
---

# Paperloom form definition authoring

A form definition (formatVersion 1) is a JSON file that `@paperloom/vue` renders into a printable page. Definitions are swapped at runtime without deployment, so a broken definition breaks printing in production. Always validate and render-check.

Bundled resources (read only when needed):

| File                        | Use it for                                                                                               |
| --------------------------- | -------------------------------------------------------------------------------------------------------- |
| `references/components.md`  | Every top-level key, component, property, default, field reference and format                            |
| `references/layout.md`      | Sizing math (mm/pt), label/slip/report layout patterns, barcode and printer constraints                  |
| `references/issue-codes.md` | What each validation/diagnostic code means and how to fix it                                             |
| `templates/*.json`          | Starting points: `label-single`, `report-flow`, `slip-fixed-rows` (each with `.data.json`)               |
| `scripts/validate.mjs`      | Validator bundled from `@paperloom/core` (same rules as the library; needs Node.js 18+ and nothing else) |

If this skill and the Paperloom repo disagree, the repo wins: `schema/form-definition.schema.json`, then `docs/definition-reference.md`.

## Hard rules

1. Definitions are data. Use only schema properties; never put CSS, HTML or script into strings. Lengths are mm (`…Mm`), font sizes pt (`fontPt`), colors `#RRGGBB`.
2. Never modify a published version. Copy it to `<name>-v<N+1>.json`, set `version: N+1`, and add the file to the catalog `versions` with a short `note`. Change `publishedVersion` only when the user asks.
3. Declare every referenced field in `inputs`. Keep input keys and types stable across versions. Renaming, removing or retyping a key breaks the data provider, so ask the user first.
4. Use only what `references/components.md` lists. Some things cannot be expressed yet: several values in one text (use two texts side by side), per-page totals in `flow`, and a background or watermark in `flow`. Do not fake them with spaces or extra hacks. Tell the user which capability is missing.
5. The work is done only when all of these hold:
   - The validator reports 0 issues.
   - `render-check` (when available) reports no errors and no unexplained warnings.
   - The page count is what you expect.
   - You have looked at the page images.
   - Inside the Paperloom repo, for a form in the example catalog (`samples/catalog.json`), `npm run compare-renderers -- --only <id>` reports that the browser and Java outputs match (needs Maven and `pdftoppm`).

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
   - `flow`: an open-ended list with no per-page totals. The browser breaks pages and repeats table headers.
   - `fixedRows`: a fixed number of rows per page, or a need for per-page subtotals or carry-forward (頁計・繰越).
   - `labelSheet`: one record per label, many labels on stock sheets (A4 12-up address labels etc.).
3. Copy the matching template, or the closest existing definition in the repo's forms folder. Set `id` (identifier, unchanged across versions), `version: 1`, `title` and `description`.
4. Write `inputs` first, then top-level `formats` and `texts`, then `body`.
   - Reference every date, number and code format, and every wording that may vary, by name (`"format": "date"`, `"field": "$text.honorific"`). See `references/components.md`.
   - Give an `id` (letters, digits, `_`; unique in the form) to parts that must never go wrong: numbers, quantities, totals, barcodes. Issues then name the part in `componentId`, and reviews can follow it across versions.
   - Pick `font` for the tone of the document (formal: `oldmincho`/`mincho`; English: `pgothic`; friendly: `rounded`; default `gothic`), and tell the user which `@fontsource` package the app must load.
   - Size boxes with `references/layout.md` for the chosen font, not by guesswork.
   - Use `when` for parts that appear only in some cases, a column `barcode` for per-row codes, and `locale: "en"` date formats for English documents. See `references/components.md`.
5. Write sample data next to the definition, including the worst case: longest strings, the maximum row count, empty optional values, and several records for labels. Inside the Paperloom repo, `npm run sample-data -- <def.json> <data.json> --out <worst.json>` generates the worst case from `inputs` limits (`maxLength`, `max`, `maxRows`); render-check that file too.
6. Validate with the bundled validator after every edit (`<skill>` is this skill's folder):
   - `node <skill>/scripts/validate.mjs <def.json> <data.json> --json --quiet`
   - Output `[]` means no problems. Otherwise fix each issue at its JSON Pointer `path` (`/body/children/3` is the 4th child of body) and run again.
   - It works anywhere, including business-app repos without the Paperloom source. Inside the Paperloom repo, `npm run validate -- …` is equivalent.
   - When the target printer is known, add `--lint --dpi <dpi>` (and `--monochrome` for thermal or monochrome printers). Fix the `lint.*` warnings or tell the user why one is acceptable.
7. Render-check. This step needs the Paperloom repo, because it uses the built sample app and Chrome:
   - `npm run build` (only needed after code changes)
   - `npm run render-check -- <def.json> <data.json> --expect-pages <n> --json`
   - Look at every PNG listed under `images`. Check alignment, clipping, overlaps, barcode size and clear space, page breaks, and empty-value rendering.
   - Image `src` paths resolve from the folder that holds `catalog.json`. Use `--assets <dir>` to override this.
   - Without the repo, skip this step. Size every box conservatively with `references/layout.md`, and tell the user that rendering was not checked.
8. Register the form in `catalog.json`: `id`, `title`, `publishedVersion`, `versions[{version, file, note}]`, `datasets[{id, name, file}]`.
9. Inside the Paperloom repo, when the form is in the example catalog, run `npm run compare-renderers -- --only <id>` and fix any mismatch between the browser and Java.

## Workflow: update

1. Read the catalog and the published definition. Restate the requested change precisely.
2. Copy the definition to the next version file and bump `version`.
3. Make the minimal change. Keep `id`s and untouched coordinates as they are. A presentation-only change (date shape, grouping, wording) should touch only `formats`/`texts`.
4. Run `node <skill>/scripts/validate.mjs --catalog <catalog.json> --quiet`. This checks every version and dataset, and that each file's `id` and `version` match the catalog. Then render-check with the existing datasets (regression) and any new data.
5. Compare with the previous version using the same data. Only the requested areas may differ.
   - Inside the Paperloom repo: `npm run compare-definitions -- <previous.json> <new.json> <data.json>` (add `--data-after <file>` when the new version needs new inputs). It allows no tolerance and exits 1 on any difference, including the requested one.
   - Check every area it lists (mm from the top-left of the paper) and look at the `page-*-diff.png` images. Report any area the request does not explain, and fix it.
   - Without the repo, tell the user that this comparison was not done.
6. Add the catalog `versions` entry with a `note`. Leave `publishedVersion` unchanged unless the user asks.

## Workflow: variant (same body, different presentation)

Use this when a customer, site or language needs different date shapes, number styles, code labels, wording or form-wide typeface, but the same layout and data.

1. Make sure the base definition keeps every such setting in top-level `formats`/`texts`, including table column headers (`"header": "$text.colItem"`). If it does not, first move them there in a new version of the base.
2. Create a variant file (schema `form-variant.schema.json`) next to the base: `formatVersion`, a new `id`, `version`, `title`, `extends: "./<base file>.json"`, and only the `formats`/`texts` entries that differ (plus `font` when the form-wide typeface differs, e.g. `pgothic` for English). Never copy `body`, `paper`, `pagination` or `inputs` into a variant (the validator rejects them).
3. Validate the variant like any definition. The validator loads the base relative to the variant file. Fix `reference.unused_override` warnings, which usually mean a misspelt name.
4. Render-check the variant, and register it in the catalog as its own form.
5. A later change to the base `body` also changes every variant. Render-check the variants whenever the base changes.

## Report to the user

List:

- files created or changed
- form `id` and version
- pagination mode
- validator result
- render-check result (pages, and each remaining warning with the reason it is acceptable), or a note that rendering was not checked
- image paths
- open questions or missing capabilities

Write the report in the user's language.
