# Definition model (formatVersion 1)

Notation: `name: type = default`. `?` means optional. `mm` and `pt` are numbers.

## Top level

| Key                     | Value                                                                                                                                                                                 |
| ----------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `formatVersion`         | `1`                                                                                                                                                                                   |
| `id`                    | identifier `^[A-Za-z][A-Za-z0-9_]*$`, same across versions                                                                                                                            |
| `version`               | integer 1–2147483647 (Java reads it as int)                                                                                                                                           |
| `title`, `description?` | strings. `description` is for humans and AI and is not rendered                                                                                                                       |
| `paper`                 | `{ widthMm ≥ 10, heightMm ≥ 10, marginMm }`. Content area = (W − 2m) × (H − 2m); `marginMm` must be less than half of W and H (otherwise `layout.out_of_bounds` at `/paper/marginMm`) |
| `pagination`            | one of the four modes below                                                                                                                                                           |
| `inputs`                | `{ values?: {key: Field}, lists?: {name: {label?, description?, fields: {key: Field}}} }`                                                                                             |
| `font?`                 | form-wide typeface key (below). Omit for the app default (`gothic`)                                                                                                                   |
| `formats?`              | `{name: Format}`: named formats. Components reference them as `"format": "name"`                                                                                                      |
| `texts?`                | `{name: string}`: named wording. Components reference it as `"field": "$text.name"`                                                                                                   |
| `background?`           | preprinted-stationery underlay (below). Not in `flow`; needs `marginMm: 0`                                                                                                            |
| `watermark?`            | large faint text over the body, e.g. 再発行 or 控 (below). Not in `flow`                                                                                                              |
| `copies?`               | carbon-copy set: 2–10 `{id, label}` parts, each record is drawn once per part (below)                                                                                                 |
| `body`                  | one component (the tree root)                                                                                                                                                         |

`Field` = `{ type: "string" | "number" | "date" | "datetime" | "time", label?, required? = false, description? }`. A `date` is a `YYYY-MM-DD` string. A `date` before year 1000 is still written with four digits (`0099-01-01`). A `datetime` is `YYYY-MM-DDTHH:mm` or `YYYY-MM-DDTHH:mm:ss` local time with no offset (`Z`, `+09:00` and fractions of a second are `data.type_mismatch`); use it for production, print or receipt times instead of a preformatted string. A `time` is `HH:mm` or `HH:mm:ss` (two-digit hour, `00:00`–`23:59:59`, no offset or fractions) for a time without a date, such as a start or cut-off time; when the value belongs to a date, use one `datetime` instead of a `date` plus a `time`. Limits: `maxLength` (characters, string only, up to 10000), `min`/`max` (number only; `min` ≤ `max`, otherwise `schema.invalid`; print data numbers are limited to ±9007199254740991, so `min` above it or `max` below its negative is also `schema.invalid`); a list may have `maxRows` (up to 10000). Data outside them is an error (`data.too_long`, `data.out_of_range`, `data.too_many_rows`). Write the business system's real limits (database column lengths): the worst-case sample generator uses them.

A list may also have `detailWhen` (a condition on its row keys, same operators as `when`). Only rows that satisfy it count in `$list.L.sum.F`, `$list.L.count`, `$page.sum.F` and `$page.carriedSum.F`; tables still draw every row. Write it whenever the data producer inserts subtotal or heading rows into the list, otherwise those rows are summed twice.

Pagination modes:

| Mode         | Shape                                                                                                                                                                                                    | Body                                      |
| ------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------- |
| `single`     | `{ mode: "single" }`                                                                                                                                                                                     | `box`                                     |
| `flow`       | `{ mode: "flow", pageNumber?: { position, format? = "current-total", fontPt? = 9, color? } }`                                                                                                            | flow component, usually `stack`           |
| `fixedRows`  | `{ mode: "fixedRows", list, rowsPerPage: 1..200 }`                                                                                                                                                       | `box` containing exactly one `fixedTable` |
| `labelSheet` | `{ mode: "labelSheet", columns: 1..20, rows: 1..50, labelWidthMm, labelHeightMm, pitchXMm? = labelWidthMm, pitchYMm? = labelHeightMm, offsetXMm? = 0, offsetYMm? = 0, order?: across \| down = across }` | `box` of one label                        |

- `pageNumber.position`: `top-left`, `top-center`, `top-right`, `bottom-left`, `bottom-center` or `bottom-right`. It is drawn in the page margin, so `marginMm` must be at least `fontPt × 0.353 + 2`.
- `pageNumber.format`: `current` or `current-total`.
- `labelSheet` places one record per label on stock label sheets (A4 12-up etc.). Offsets are measured from the content area's top-left, so use `marginMm: 0` and take offsets and pitches from the label stock's spec. The app skips used labels on a partly used sheet with `PaperloomDocument`'s `label-skip`. `$page.number` is the sheet number; `$record.number` is the record number. Overlapping labels give `layout.labels_overlap`; a grid that leaves the paper gives `layout.out_of_bounds`.

Sheet options (all optional):

- `background: { src, print? = true, opacity? = 1 }` stretches an image (png/jpg/webp/svg) over the whole paper, margin included, under the body. Use it for preprinted stationery (重ね刷り): a scan or an SVG of the official form. `print: false` shows it on screen only, for aligning values that will be printed on the real preprinted paper. It requires `paper.marginMm: 0` (`layout.background_margin`), so body coordinates are measured from the paper's top-left. Not allowed in `flow` (`layout.flow_not_supported`).
- `watermark: { text | field, when?, font?, fontPt? = 48, bold? = true, color? = #c62828, opacity? = 0.2, angleDeg? = 30 }` draws one line of text centered on the body (on each label in `labelSheet`), above the content. Exactly one of `text` and `field` (`schema.exactly_one_of`). Positive `angleDeg` rises to the right. Typical: `{"field": "$copy.label", "when": {"field": "$copy.id", "equals": "copy"}}`, or `{"text": "再発行", "when": {"field": "reissued", "equals": "true"}}`. Not allowed in `flow`.
- `copies: [{id, label}, …]` (2–10 parts, ids unique) prints each record once per part, in order: 納品書・受領書・控 and similar carbon-copy sets. Tell the parts apart with `$copy.label`, `$copy.id`, `$copy.number` and `$copy.count`, in text fields, `when` and the watermark. Works in every mode: in `flow` each part starts a new page and page numbers run across the whole document; in `labelSheet` each part is its own label.

Fonts (`font`, also on `text`, `table`, `fixedTable` and `watermark`). The app must load the matching `@fontsource` package, otherwise rendering reports `render.font_unavailable`:

| Key         | Typeface                                    | Use for                                           |
| ----------- | ------------------------------------------- | ------------------------------------------------- |
| `gothic`    | BIZ UDGothic (fixed width)                  | labels, slips, shop-floor forms (default)         |
| `mincho`    | BIZ UDMincho (fixed width, low contrast)    | serif forms that must stay legible at small sizes |
| `pgothic`   | BIZ UDPGothic (proportional)                | English documents, dense tables                   |
| `pmincho`   | BIZ UDPMincho (proportional)                | formal documents with English                     |
| `oldmincho` | Zen Old Mincho (traditional, high contrast) | addresses, estimates, letters, certificates       |
| `rounded`   | Zen Maru Gothic                             | friendly forms such as waybills and notices       |

Data file: `{ values?: {key: scalar}, lists?: {name: [{key: scalar}]} }`, or an array of these to print several records. A scalar is a string, number, boolean or null.

Character coverage: the BIZ UD fonts (`gothic`, `mincho`, `pgothic`, `pmincho`) have about 11,700 characters; `oldmincho` and `rounded` about 7,800 and lack some JIS X 0213 forms such as 剝・頰. Values whose printed text (after `format`, with `prefix`/`suffix`, or `emptyText` when empty) has characters the component's font lacks give the warning `data.unsupported_character`, so also keep `map` entries, `prefix`, `suffix` and `emptyText` within the font. Greek letters, Ⅰ–Ⅻ, ⅓ and ≒ are in the fonts but not in the browser web fonts, so the browser draws them in a system font; this is not reported. Invisible format characters (soft hyphen, zero-width space and joiners, direction marks, word joiner, variation selectors including IVS, BOM) are drawn as nothing with zero width by both renderers and are not reported; an IVS does not select the variant glyph.

## Placement

Where a component sits decides how it is positioned.

| Parent                      | Positioning                                                                                                                                                              |
| --------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `box`                       | Absolute. `xMm`, `yMm` are measured from the box's top-left; `widthMm` and `heightMm` are required. Exceptions: `line` uses its endpoints, `fixedTable` sizes itself.    |
| `stack` (and a `flow` body) | Vertical flow. `xMm`/`yMm` are forbidden. Optional `widthMm`/`heightMm`.                                                                                                 |
| `row`                       | Horizontal flow. Each child uses `widthMm` (fixed) or `weight` (shares the remaining width); with neither it takes its natural width. `weight` is allowed only in a row. |

| Component          | box | stack | row | Notes                                                                                  |
| ------------------ | --- | ----- | --- | -------------------------------------------------------------------------------------- |
| `box`              | ✓   | ✓     | ✓   | Needs `heightMm` in stack and row. As the body, its size defaults to the content area. |
| `stack`, `row`     | ✓   | ✓     | ✓   |                                                                                        |
| `text`             | ✓   | ✓     | ✓   |                                                                                        |
| `line`, `rect`     | ✓   |       |     |                                                                                        |
| `rule`             |     | ✓     |     |                                                                                        |
| `spacer`           |     | ✓     | ✓   | `heightMm` in stack; `widthMm` or `weight` in row                                      |
| `image`, `barcode` | ✓   | ✓     | ✓   | Always need `widthMm` and `heightMm`                                                   |
| `table`            |     | ✓     |     |                                                                                        |
| `fixedTable`       | ✓   |       |     | Only in `fixedRows` forms                                                              |

Every component accepts `id?` (identifier, unique within the form, shown in diagnostics) and `description?`. Children draw in array order, so later children appear on top: put `rect` backgrounds before text.

## Components

Every component accepts `when?` (see "Conditional display" below).

**box**: `fill?`, `stroke?`, `strokeWidthMm? = 0.2`, `children[]`. The stroke is drawn inside the box and does not move children.

**stack**: `gapMm? = 0`, `children[]`.

**row**: `gapMm? = 0`, `verticalAlign?: top | middle | bottom | stretch = top`, `children[]`.

`heightMm` on a stack or row does not shrink its children: children that do not fit spill out of it, overlap what follows and are cut at the paper edge (in both renderers). Validation reports `layout.out_of_bounds` at the stack when the children's heights plus `gapMm` between them exceed its `heightMm`, and at the row when a child is taller than the row. It counts only heights fixed by the definition (`heightMm`, and a `rule`'s `thicknessMm`); a stack with a child whose height depends on the data (text or table without `heightMm`) is not checked, and stack children with `when` are not counted because they may be hidden. Size a fixed-height stack as the sum of its children plus `gapMm × (n − 1)`. In `single`, `fixedRows` and `labelSheet`, a component that renders outside the content area (or the label) is cut and reported as `render.page_overflow` (an error that blocks printing), so give text inside a fixed-height stack a `heightMm` (with `fit: "shrink"` or `"wrapShrink"`) to let validation check the stack, and render-check the worst-case data.

**text**: exactly one of `text` (fixed wording) or `field` (a reference).

- `format?`, `prefix?`, `suffix?`, `emptyText? = ""`. These apply only to `field`. When the value is empty, prefix and suffix are dropped and `emptyText` is shown.
- `fontPt? = 10`, `bold?`, `lineHeight? = 1.2`, `color? = #000000`, `backgroundColor?`, `font?`.
- `cells?: { count: 1..40, align?: left | right = left, lineMm?, lineColor? }` puts one character per equal-width cell (postal codes, amount digit boxes). `widthMm` is required and is split into `count` cells; characters are centered. `align: right` fills from the right. Omit `lineMm` to draw no cell lines. Extra characters beyond the box are cut off (in both the browser and Java) and the browser reports `render.text_overflow`. `fit` is ignored.
- `align?: left | center | right | distribute = left`. `distribute` is 均等割付 and is meant for headings.
- `verticalAlign?: top | middle | bottom = top`.
- `fit?: wrap | clip | shrink | wrapShrink = wrap`:
  - `wrap` wraps lines; overflow becomes a warning.
  - `clip` keeps one line and cuts the rest, with no warning.
  - `shrink` keeps one line and scales down to `minFontPt? = 5`; overflow below that becomes a warning. Without `heightMm`, the text is as tall as one line at the original `fontPt`, however much it shrinks, so following components do not move with the data length.
  - `wrapShrink` wraps lines and, if they still do not fit the box height, scales down to `minFontPt`. Use it for addresses, item names and free-text notes of varying length in a fixed box. Without a fixed height it just wraps.
- Spaces are kept as written. `\n` breaks a line in `wrap` mode. Table headers, cells and `emptyText` also keep spaces and `\n` as written.
- `writingMode?: horizontal | vertical = horizontal`. `vertical` is 縦書き: characters run top to bottom and lines go right to left. `widthMm` and `heightMm` are required, and `cells` is not allowed (`layout.vertical_text_cells`). In vertical text, `align` positions characters within a line (`left` = top, `right` = bottom) and `verticalAlign` positions the lines across the box (`top` = right edge, `bottom` = left edge). `shrink` and `clip` keep one column.
- `textOrientation?: mixed | upright = mixed` (vertical only). `mixed` turns Latin letters and digits sideways; `upright` stands every character up (house numbers in addresses such as `１－２－３`).
- `rotateDeg?: 0 | 90 | 180 | 270 = 0` turns the text clockwise. `xMm`/`yMm`/`widthMm`/`heightMm` describe the box after rotation on the page, so at 90/270 the text runs along `heightMm`. Use it for spine labels or text along a narrow side band. Prefer `writingMode: vertical` for Japanese written top to bottom.

**line** (box only): `xMm`, `yMm`, `toXMm`, `toYMm` (all required), `thicknessMm? = 0.2`, `color?`, `style?: solid | dashed | dotted`. The stroke is centered on the coordinates.

**rect** (box only): position and size, `fill?`, `stroke?`, `strokeWidthMm? = 0.2`, `radiusMm?`. The stroke is drawn inside the size.

**rule** (stack only): a full-width horizontal line. `thicknessMm? = 0.2`, `color?`, `style?`.

**spacer**: empty space. `heightMm` in a stack; `widthMm` or `weight` in a row.

**image**: exactly one of `src` (relative path ending in .png/.jpg/.jpeg/.webp/.svg, any letter case) or `field` (a plain `inputs.values` key whose value is such a path), plus `widthMm`, `heightMm`, `fit?: contain | cover = contain`, `alt?`.

- Use `field` for per-record images: photos, signatures, drawings, personal seals (印影). An empty value draws nothing; pair it with a `text` that has `when: { field, isEmpty: true }` for a 「写真なし」 note. A value that is not a relative image path is the data error `data.invalid_asset_path`. Example: `nonconformance-report-v1.json`. For one image per list row, use a `table` column `image`.

- `src` is a relative path to a png, jpg, webp or svg file, resolved from the catalog root folder.
- Paths with `..` and URLs are rejected.
- `rotateDeg?: 0 | 90 | 180 | 270` turns the image clockwise inside the given (post-rotation) box.

**barcode**: exactly one of `text` or `field`, plus `widthMm`, `heightMm`.

- `symbology` and the value it takes:

| Symbology        | Value                                                                                   | Notes                                                                 |
| ---------------- | --------------------------------------------------------------------------------------- | --------------------------------------------------------------------- |
| `qrcode`         | any text (UTF-8)                                                                        | 2D. `errorCorrection` L/M/Q/H                                         |
| `datamatrix`     | any text (UTF-8)                                                                        | 2D, square                                                            |
| `gs1-datamatrix` | GS1 AIs in parentheses: `(01)04912345678904(17)271231(10)LOT1`                          | 2D. Pharmaceutical and parts marking                                  |
| `pdf417`         | any text                                                                                | Stacked. Width:height about 3:1; the box stretches it, keep the ratio |
| `code128`        | ASCII only (other characters are rejected)                                              | Linear                                                                |
| `gs1-128`        | GS1 AIs in parentheses: `(00)…`, `(01)…(10)…`                                           | Linear                                                                |
| `code39`         | `0-9 A-Z - . space $ / + %`                                                             | Linear                                                                |
| `codabar`        | NW-7 with start/stop characters A–D: `A123456A`                                         | Linear                                                                |
| `ean13`          | 12 or 13 digits (JAN standard)                                                          | Linear, check digit added or verified                                 |
| `ean8`           | 7 or 8 digits (JAN short)                                                               | Linear                                                                |
| `upca`           | 11 or 12 digits                                                                         | Linear                                                                |
| `itf14`          | 13 or 14 digits (GTIN-14 for cartons)                                                   | Linear with bearer bars; `showText` prints the digits                 |
| `japanpost`      | Japan Post customer barcode: 7-digit postal code + address number, e.g. `1050011-3-2-1` | 4-state. Fixed height ratio; box about 3.6mm tall                     |

- `showText?`: prints the value under linear codes, at `textFontPt? = 7`. 2D codes, `pdf417` and `japanpost` never show text.
- `rotateDeg?: 0 | 90 | 180 | 270` turns the code clockwise inside the given (post-rotation) box, e.g. a vertical code128 along a carton edge.
- `code128`, `code39`, `codabar` and `gs1-128` values are limited to 500 characters (for `gs1-128`, count 3 extra characters per AI).
- `errorCorrection?: L | M | Q | H = M` (QR only). `color?`.
- Linear codes stretch to fill the box. 2D codes keep their aspect ratio, so make width equal to height.
- `moduleMm?` (0.05–5) draws the code at that module width instead of stretching, centred in the box (linear codes and pdf417 keep the box height; 2D codes are `modules × moduleMm` square). If it does not fit the box, the code is not drawn and `render.barcode_invalid` reports the width needed. Not allowed for `japanpost` (`layout.module_not_supported`). Only on `barcode` components, not on table column barcodes.
- The value is used raw, without format. An invalid value renders a red placeholder and the error `render.barcode_invalid`; data validation already warns with `data.barcode_invalid` (except for qrcode, datamatrix and pdf417, which fail only when the value is too long).
- `ean13` takes 12 or 13 digits. `gs1-128` uses AIs in parentheses: `(01)04912345678904(10)LOT1`.

**table** (stack only, flow forms): `source` (list name) and `columns[]`.

- Each column: `header`, `field` (a row key, no `$`), `weight`, `align?`, `format?`, `prefix?`, `suffix?`, `emptyText?`, `color?`, `backgroundColor?`, `barcode?`, `image?`.
- Column `barcode?: { symbology, heightMm? = 8, showText?, textFontPt?, errorCorrection? }` draws a barcode per row instead of text, as wide as the column. Only `format` applies to the value (no prefix, suffix or emptyText); rows with an empty value get no barcode. `showText` digits are always black, regular weight, in the form's `font` (column color, table font and `rowStyles` do not apply). Give linear codes a wide column (40mm or more) so the quiet zone fits.
- Column `image?: { heightMm? = 30, fit?: contain | cover = contain }` draws the image named by the row value instead of text: step figures, part photos. The value is a relative image path, as for the `image` component's `field` (`data.invalid_asset_path`, `render.asset_missing`). The width is the column width minus the cell padding. An empty value draws nothing and takes no height. `format`, `prefix`, `suffix`, `emptyText`, `color` and `align` are ignored; `verticalAlign` applies. An image is never split across pages, so keep `heightMm` below the page height minus the header. `barcode` and `image` on one column is `schema.exactly_one_of`. Not in `fixedTable` or `lower`.
- Table options:
  - `fontPt? = 9`, `headerFontPt?`, `cellPaddingMm? = 1.2`
  - `borders?: all | horizontal | outer | none = all`, `lineColor? = #808080`, `lineMm? = 0.2`
  - `headerFill?`, `headerColor?`, `stripeFill?`
  - `rowStyles?` (below)
  - `headerAlign?` left/center/right for the column headers (default: each column's `align`; header groups are always centred)
  - `verticalAlign?` top (default)/middle/bottom for text, barcodes and images in every header and body cell; use `middle` with `headerGroups` or `minRowHeightMm`. A row taller than a page stays top-aligned. `fixedTable` has neither property (it centres vertically)
  - `headerGroups?`, `minRowHeightMm?` (see "Column spans and row height" below)
  - `group?`, `rowBreaks?` (see "Groups and page breaks" below)
  - `emptyText?`: shown when the list has no rows
- The header repeats on every printed page, and rows never split across pages.
- Borders print in about 0.265mm steps, unlike `line`, `rule`, `rect` and `fixedTable`, which print at the exact thickness.
- Column `lower?: { header, field, align?, format?, prefix?, suffix?, emptyText? }` makes a two-tier detail (2段明細); see "Two-tier rows" below.

**fixedTable** (box only, `fixedRows` only): `xMm`, `yMm`, `source` (must equal `pagination.list`), `rowHeightMm`, `columns[]`.

- Each column: `header`, `field`, `widthMm`, `align?`, `fit?: clip | shrink | wrapShrink = shrink` (`wrapShrink` wraps inside the row height, then shrinks down to 5pt), `hideRepeated?`, `format?`, `prefix?`, `suffix?`, `emptyText?`, `barcode?`, `lower?` (two-tier rows, below; `lower` also takes `fit?`).
- `hideRepeated: true` blanks a cell whose displayed text equals the row above (repeated customer names or dates). It still shows on the first row of each page, and on any row where a `hideRepeated` column further left changed. Empty cells count as changed, so leave the customer cell of a subtotal row empty and the next customer's name appears. Only in `fixedTable`.
- Column `barcode?: { symbology, showText?, textFontPt?, errorCorrection? }` draws a barcode per row, inset inside the cell (2mm left and right for linear codes, 0.8mm for 2D; 0.8mm top and bottom). Its height comes from `rowHeightMm`, so `heightMm` is ignored. Use `rowHeightMm` of 8 or more for linear codes and a square-ish cell for 2D codes.
- Table options:
  - `headerHeightMm? = 6` (0 hides the header)
  - `fontPt? = 9`, `headerFontPt?`
  - `borders? = all`, `lineColor? = #808080`, `lineMm? = 0.2`
  - `headerFill?`, `headerColor?`
  - `rowStyles?` (below), `headerGroups?` (see "Column spans and row height" below)
- Size: width = sum of column `widthMm`; height = `headerHeightMm + rowsPerPage × rowHeightMm`. Unused rows are drawn as empty ruled lines.

**Two-tier rows** (`lower` on `table` and `fixedTable` columns): one record printed on two lines, such as item code above item name and quantity above unit.

- A column with `lower` splits into an upper cell (the column's own `header`/`field`/…) and a lower cell (`lower`), in the header too.
- Once any column has `lower`, every column without it becomes one cell spanning both tiers (line number, price, amount, long remarks). A table with no `lower` looks exactly as before.
- `lower` has no width, colour, background, barcode or image of its own: it uses the column's width, `color` and `backgroundColor`. `barcode`, `image` and `hideRepeated` go on the column (upper tier) only. A barcode or image column may still have a text `lower`.
- `fixedTable`: each tier is half of `rowHeightMm` (and of `headerHeightMm`); allow about 4.5mm per tier for 9pt text, so `rowHeightMm` ≥ 10. `lower` also takes `fit`. `hideRepeated` on a column with `lower` compares the upper and lower text together and blanks both.
- `table`: each tier is as tall as its tallest cell. A spanning cell taller than both tiers (long remarks) stretches the two tiers in proportion; the browser and Java agree. A record never splits across pages.
- The line between tiers is drawn under `borders: all | horizontal`, only across columns with `lower`. `rowStyles` and `stripeFill` cover both tiers.
- Errors point at the lower cell, e.g. `/body/children/3/columns/1/lower/field`.
- Examples: `purchase-slip-v1.json` (fixedRows) and `parts-quotation-v1.json` (flow).

**Groups and page breaks** (`group` and `rowBreaks` on `table` only, not `fixedTable`):

- `group: { by, header, keepTogether?, pageBreak? }` starts a new group wherever the value of row key `by` changes. Rows are never sorted, so the data producer must order them.
  - `header: { field, format?, prefix?, suffix?, emptyText?, fill?, color?, bold? = true }` draws a full-width heading row from the group's first row. It repeats under the column header on each continued page and never stays alone at the bottom of a page. Do not put heading rows in the data. Keep it to one line.
  - `keepTogether: true` moves a group that does not fit the rest of the page to the next page. Only a group taller than a page is split.
  - `pageBreak: true` starts every group after the first on a new page.
  - Rows whose `by` value is empty get no heading. Use this for a grand total row.
- `rowBreaks`: 1–20 entries of `{ when, rule }`. Unlike `rowStyles`, every matching entry applies.
  - `keepWithPrevious`: for subtotal and total rows, so they never start a page alone. An empty-`by` row with this rule continues the previous group.
  - `keepWithNext`: for heading rows that are in the data.
  - `pageBreakBefore`: always break before the row (ignored on the first row).
  - The keep rules work between rows of one group.
- When rules conflict: paper height, then forced breaks, then the keep rules, then `keepTogether`. No row is ever lost. `sample-test` prints a note for each rule it could not keep; this is normal when a group is longer than a page.
- `keepTogether`, `pageBreak` and `rowBreaks` work only on a table placed directly in the body of a `flow` form, or in stacks without `heightMm` inside it. Elsewhere: `layout.page_break_not_available`. A `group` with only a `header` works wherever a `table` does.
- With `group` or `rowBreaks`, a single row taller than a page is the error `render.row_too_tall`. Limit the text with `maxLength`.
- Example: `customer-sales-list-v1.json`.

**Column spans and row height** (`headerGroups` on both tables, `mergedCells` in a row style, `minRowHeightMm` on `table` only). Columns are numbered from 1 and `toColumn` is included.

- `headerGroups: [[{ fromColumn, toColumn, header }, …], …]`: 1–2 tiers of grouped headings above the column headers, top tier first. `header` may be `$text.name` and is centred. A column without a group in a tier gets a header cell stretched up over it.
  - A lower-tier group must fit inside one upper-tier group, or cover only columns with no upper-tier group.
  - `fixedTable` divides `headerHeightMm` equally between all tiers (groups + column header, +1 with `lower`): allow about 4.5mm per tier for 9pt.
  - In `table` all tiers repeat on every page. Chrome stops repeating a header taller than about a quarter of the page, so keep it short on small paper.
- `rowStyles[].mergedCells: [{ fromColumn, toColumn, field, align?, format?, prefix?, suffix?, emptyText?, fit? }]` merges two or more columns into one cell, only on rows that use that row style. Typical: the label of a subtotal row, or a note across the whole table. `fit` is for `fixedTable` only.
  - Values, barcodes, images and `lower` of the covered columns are not drawn. Colours come from the row style, else from the first covered column. Alignment and format are not inherited from the column.
  - With two-tier rows the merged cell spans both tiers. After a merged row, `hideRepeated` columns it covered are shown again.
- `minRowHeightMm` is the minimum height of every detail row; `minHeightMm` in a row style overrides it for matching rows. Longer text still makes the row taller. `fixedTable` rows always use `rowHeightMm`.
- Vertical merging is not supported. Use `hideRepeated` in a `fixedTable`, or tell the user.
- Errors: `layout.invalid_column_range`, `layout.column_range_overlap`.
- Examples: `monthly-stock-list-v1.json` (flow) and `dimension-inspection-report-v1.json` (fixedRows).

**Row styles** (`rowStyles` on `table` and `fixedTable`): 1–20 entries of `{ when, fill?, color?, bold?, mergedCells?, minHeightMm? }` (the last two: see above; `minHeightMm` on `table` only).

- Each row uses the first entry whose `when` is true; entries never combine, so put combined conditions (`all`) first.
- `when` takes the same operators as "Conditional display" below, but `field` is a row key of the table's list (no `$` references: `reference.invalid_syntax`; unknown keys: `reference.unknown_list_field`).
- `fill` is the row background and beats the column `backgroundColor` and `stripeFill`; `color` beats the column `color`; `bold` makes the row's text bold. Barcode columns keep their bar colour but get the fill.
- Typical: highlight the running operation `{ "when": { "field": "status", "equals": "RUNNING" }, "fill": "#fff3c4", "bold": true }`, or rows with defects `{ "when": { "field": "ngQty", "greaterThan": 0 }, "color": "#c62828" }`. For subtotal or total rows, the data producer inserts them into the list with a kind field (for example `kind: "subtotal"`) and a row style picks them out; the library does not compute groups.

## Field references (`field`)

| Reference                         | Value                                                                     | Allowed in                          |
| --------------------------------- | ------------------------------------------------------------------------- | ----------------------------------- |
| `key`                             | `values.key`                                                              | all modes                           |
| `$record.number`, `$record.count` | Index (from 1) and total when printing several records                    | all modes                           |
| `$list.L.count`, `$list.L.sum.F`  | Row count, or sum of number field F, over list L                          | all modes                           |
| `$page.number`, `$page.count`     | Page number and page total (sheet number and sheet total in `labelSheet`) | `single`, `fixedRows`, `labelSheet` |
| `$page.isLast`                    | `true` on the last page, otherwise `false`                                | `single`, `fixedRows`, `labelSheet` |
| `$page.sum.F`                     | Sum of F on this page (頁計)                                              | `fixedRows`                         |
| `$page.carriedSum.F`              | Sum of F on all previous pages (繰越)                                     | `fixedRows`                         |
| `$text.name`                      | Wording from top-level `texts`                                            | all modes                           |
| `$copy.label`, `$copy.id`         | Label and id of the part being drawn                                      | forms with `copies`                 |
| `$copy.number`, `$copy.count`     | Part index (from 1) and number of parts                                   | forms with `copies`                 |

Sums require `F` to be a `number` field. For format type checks, `$text.name`, `$copy.label` and `$copy.id` are strings, `$page.isLast` is a boolean, and the other `$` references are numbers. Table and fixedTable columns take plain row keys only. `$copy.*` without `copies` gives `reference.copy_value_not_available`.

Grouped reports (subtotals per customer and so on): the data producer computes the groups and inserts subtotal rows with a kind field; the library never sorts or sums by key. In a `flow` table, use `group` for the headings and `rowBreaks` to keep subtotals with their rows (above). In the form, use `detailWhen` on the list so totals skip those rows, `rowStyles` to make them bold or shaded, `hideRepeated` on the grouping columns, and `{ "field": "$page.isLast", "equals": true }` to show the grand total only on the last page (with `not` for a 「次頁へ続く」 note on the other pages). Example: `samples/definitions/sales-ledger-v1.json`.

## Conditional display (`when`)

Any component may have `when`. If the condition is false the component is not drawn; inside `stack` or `row` its space collapses too.

- Comparison: `field` plus exactly one operator.
  - `equals` / `notEquals`: compared as text (`1` equals `"1"`; null equals `""`).
  - `in` / `notIn`: a list of values, compared as text.
  - `isEmpty: true | false`: null or `""` counts as empty.
  - `greaterThan`, `greaterOrEqual`, `lessThan`, `lessOrEqual`: numbers compare as numbers, everything else as text. An empty value fails every one of these.
- Groups: exactly one of `all: [...]`, `any: [...]` or `not: {...}`, with no `field`.
- `field` takes the same references as components (`$page.number`, `$list.lines.count` and so on).
- Examples:
  - `{ "field": "coolType", "isEmpty": false }`
  - `{ "all": [ { "field": "priority", "equals": "1" }, { "not": { "field": "status", "in": ["done", "cancelled"] } } ] }`
- Use it for optional stamps, bands and notice boxes. To vary the look of table rows, use `rowStyles`; to vary text per row, use a `map` format on the column.
- A malformed condition gives `schema.exactly_one_of`. An undeclared field gives `reference.unknown_field`, with a path like `/body/children/3/when/all/0/field`.

## Formats (`format`)

`format` takes either an inline format or the name of a format in top-level `formats`.

| type     | Shape                                                                                                                                         | Example output                                                                                                                                                                 |
| -------- | --------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `number` | `{ fractionDigits?: 0..6, grouping? = true, minIntegerDigits?: 1..21, negative?: minus \| triangle \| blackTriangle \| parentheses = minus }` | `1,250`; `00123`; `-100`, `△100`, `▲100`, `(100)`                                                                                                                              |
| `date`   | `{ pattern, calendar?: gregorian \| japanese, locale?: ja \| en = ja }`                                                                       | `yyyy/MM/dd` gives 2026/12/04; `MMM d, yyyy` with `en` gives Dec 4, 2026; with `japanese`, `yyyy` gives 令和8 (令和元 in the first year; dates before 1873-01-01 stay Western) |
| `text`   | `{ padStart?: { length: 1..50, char? = "0" } }` (`char` is one character; not 𠮷 or emoji)                                                    | `4512` padded to 8 gives `00004512`; longer values stay as they are                                                                                                            |
| `map`    | `{ entries: {"value": "label"}, fallback? }`                                                                                                  | `"2"` gives 出荷済. Values are matched as text, so number 1 matches `"1"`. Unmatched values show `fallback`, or the value itself if there is no fallback.                      |

Notes:

- Date pattern tokens are `yyyy`, `yy`, `MMMM`, `MMM`, `MM`, `M`, `dd`, `d`, `EEEE` and `EEE`. The letters y, M, d and E are always read as tokens, so keep them out of literal text.
- On a `datetime` value the same `date` format also replaces `HH`/`H` (24-hour), `hh`/`h` (12-hour; 0 and 12 o'clock are 12), `mm`/`m` (minutes), `ss` (seconds) and `a` (午前/午後, AM/PM with `en`), so keep H, h, m, s and a out of literal text too. Examples: `yyyy/MM/dd HH:mm`, `M月d日 a h時m分`, `MMM d, yyyy h:mm a` with `en`. Put words such as "at" or "Printed" in `prefix`/`suffix`, not in the pattern (`at` would become `PMt`). On a `date` value these letters stay literal, and a pattern with `HH`/`H`/`hh`/`mm`/`ss` on a `date` field is `reference.format_type_mismatch`: make the field `datetime`. On a `time` value only the time tokens are replaced (`a h:mm` → `午後 1:07`), a pattern without any time token prints the value as is, and a pattern with `yyyy`/`yy`/`M`/`d`/`EEE` on a `time` field is `reference.format_type_mismatch`.
- `MMMM`/`MMM` are month names and `EEEE`/`EEE` weekdays, in the language of `locale`. `en`: `December`/`Dec`, `Friday`/`Fri`. `ja`: `12月`/`12月`, `金曜日`/`金` (so `M月d日（EEE）` gives `12月4日（金）`).
- English documents: `{ "type": "date", "pattern": "MMM d, yyyy", "locale": "en" }` (US style) or `"d MMMM yyyy"` (UK style).
- Values that do not fit the format are printed as they are.
- A `number` format on a non-number field, or a `date` format on a field that is not `date`, `datetime` or `time`, produces the warning `reference.format_type_mismatch`.
- A `number` format applied to a string value formats it only if it is a plain decimal (`1250`, `-3.5`, `.5`, `1e3`, surrounding spaces allowed). Anything else (`0x10`, `12f`, `1,000`, full-width digits) is shown as is.

## Formats and texts: where to put settings

- Put every presentation setting that might differ per customer, site or language (date shape, grouping, negative style, code labels, honorifics, headings) in top-level `formats` and `texts`, and reference them by name.
- Table column headers take `"$text.name"` too, so a language variant can translate them.
- A variant for another audience is a variant file (below) with only the changed `formats`/`texts` (and the form-wide `font` if it differs); `body` is never copied.
- Fixed wording that never varies may stay inline (`"text": "..."`).

## Variant definition (`extends`)

A separate file (schema `form-variant.schema.json`) that reuses a base definition's body and overrides presentation only.

```json
"overrides": { "issuer_logo": { "src": "images/logo-mono.png" }, "shipTo_name": { "fontPt": 14 } }
```

| Key                                                       | Rule                                                                                                                                                                                                                                                                                                                                                                                                        |
| --------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `formatVersion`, `id`, `version`, `title`, `description?` | As in a normal definition. `id` must differ from the base. These win over the base.                                                                                                                                                                                                                                                                                                                         |
| `extends`                                                 | Path of the base definition relative to the variant file, e.g. `./inspection-certificate-v1.json`. No `..`, no URL. The base must not itself use `extends`.                                                                                                                                                                                                                                                 |
| `formats?`, `texts?`                                      | Only the names that differ. Merged per name over the base; unspecified names keep the base value. A name not in the base is unused (warning `reference.unused_override`).                                                                                                                                                                                                                                   |
| `font?`                                                   | Form-wide typeface (e.g. `pgothic` for an English variant). Replaces the base `font`; component-level `font`s stay as in the base.                                                                                                                                                                                                                                                                          |
| `overrides?`                                              | Per component `id`: only the attributes to change. Allowed: `xMm`, `yMm`, `widthMm`, `heightMm`, `weight`, `toXMm`, `toYMm` (line), `fontPt` (text, tables), `minFontPt` (text), `headerFontPt` (tables), `textFontPt` (barcode), `src`, `alt` (image with `src`, not `field`). The attribute must exist on that component type. A component inside a shared part is `<place id>_<id>`, e.g. `issuer_logo`. |
| anything else                                             | Not allowed (`paper`, `pagination`, `inputs`, `body` come from the base).                                                                                                                                                                                                                                                                                                                                   |

Issue paths for a variant point into the merged definition, so `/body/...` refers to the base file. When the issue's `componentId` is in `overrides`, fix the override. `/overrides/...` paths refer to the variant file.

## Shared parts (`type: "part"`)

A block that several forms use, kept in its own file and pinned by version. The loader replaces the place of use with the part's body before validation and rendering.

Part file (schema `form-part.schema.json`):

| Key                                                                          | Notes                                                                                                                                                                                               |
| ---------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `formatVersion: 1`, `kind: "part"`, `id`, `version`, `title`, `description?` | `id` stays the same across versions.                                                                                                                                                                |
| `fields?`                                                                    | Values the part receives: `{ "<name>": { "type": "string"\|"number"\|"date"\|"datetime"\|"time", "label?", "description?" } }`. Components inside refer to these names, not to the form's `inputs`. |
| `formats?`, `texts?`                                                         | Names used inside the part only.                                                                                                                                                                    |
| `body`                                                                       | A `box`, `stack` or `row`. Give a box `widthMm` and `heightMm`. Do not write `id`, `xMm`, `yMm`, `weight` or `when` on it: they belong to the place of use.                                         |

Place of use in a form (or in another part):

```json
{
  "id": "shipTo",
  "type": "part",
  "file": "./parts/address-v1.json",
  "version": 1,
  "fields": { "postalCode": "shipToPostalCode", "name": "shipToName" },
  "xMm": 0,
  "yMm": 13
}
```

- `id`, `file` and `version` are required. `file` is relative to the file it is written in (no `..`, no URL). `version` must equal the version in that file.
- `fields` maps every field of the part to an `inputs.values` name or `$text.<name>` of the form. Types must be the same (`$text` counts as `string`).
- `when`, `xMm`, `yMm`, `widthMm`, `heightMm`, `weight` and `description` work as on any component. `widthMm` and `heightMm` replace the part's own size.
- Names inside the part get the place's `id` as a prefix: `shipTo_name`, or `header_shipTo_name` for a part inside a part. Use these names in change plans, expected values, and in the `formats`/`texts` of a variant.
- Not allowed inside a part: `table`, `fixedTable`, `$list.*`, `$page.sum.*`, `$page.carriedSum.*`. `$page.number`, `$page.count`, `$record.*` and `$copy.*` work.
- Parts can use other parts, without cycles, up to 200 per form.
- Image `src` paths are relative to the folder of `catalog.json`, as in a form.
