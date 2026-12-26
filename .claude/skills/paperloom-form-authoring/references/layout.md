# Layout guide

## Coordinates and units

- The body box origin is the top-left of the content area, which is the paper minus `marginMm` on every side. Label sheets usually use `marginMm: 0`.
- 1pt = 0.3528mm.
- The default font is BIZ UDGothic (`gothic`). Widths depend on `font` (mm per 1pt per character, measured in Chrome):

| font               | Full-width (漢字・かな) | Digits | A–Z   | a–z   |
| ------------------ | ----------------------- | ------ | ----- | ----- |
| `gothic`, `mincho` | 0.353                   | 0.176  | 0.176 | 0.176 |
| `pgothic`          | 0.343                   | 0.263  | 0.269 | 0.219 |
| `pmincho`          | 0.336                   | 0.234  | 0.267 | 0.210 |
| `oldmincho`        | 0.353                   | 0.204  | 0.248 | 0.167 |
| `rounded`          | 0.353                   | 0.165  | 0.221 | 0.171 |

Proportional fonts are wider than `gothic` for digits and Latin letters, so re-check widths when switching fonts. The formulas below are for `gothic`/`mincho`.

Width needed ≈ `0.353 × fontPt × (full + 0.5 × half) + 0.3`.
Greek letters (Ω, μ) count as about 0.75 full.

Examples (measured in Chrome):

- `TAG-261204-017` at 9pt is 14 half → 0.353 × 9 × 7 ≈ 22.2mm.
- 「現品票番号」 at 6pt is 5 full → 10.6mm.

Single-line height ≈ `0.4234 × fontPt` (lineHeight 1.2). Make the box at least this plus 0.3mm.

| fontPt              | 6   | 7   | 8   | 9   | 10  | 11  | 12  | 14  | 16  | 19  |
| ------------------- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| min box height (mm) | 2.9 | 3.3 | 3.7 | 4.1 | 4.6 | 5.0 | 5.4 | 6.3 | 7.1 | 8.4 |

A wrapped block of n lines needs `n × 0.4234 × fontPt + 0.3` mm.

Vertical text (`writingMode: vertical`): one column is `0.4234 × fontPt` mm wide (lineHeight 1.2) and each full-width character takes `0.353 × fontPt` mm of height. Sideways Latin letters and digits take their horizontal width (table above) as height; with `textOrientation: upright` every character takes a full-width height. A 2-column address at 12pt therefore needs about 10.5mm of width.

## Choosing `fit`

| Content                                             | Setting                                                                                                                    |
| --------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------- |
| Codes, names and numbers that must stay on one line | `fit: "shrink"`, with `minFontPt` ≥ 6 on labels. Size the box for a typical value at full size; the longest value shrinks. |
| Addresses and notes                                 | `fit: "wrap"`, with height for the maximum number of lines                                                                 |
| Truncation acceptable and agreed with the user      | `fit: "clip"`                                                                                                              |

Use `verticalAlign: "middle"` for single-line fields in boxes. Validate data length rules upstream if a value must never shrink.

## Patterns

**Label field list (single)**

1. Heading column: `align: "distribute"`, 6–7pt, width 11–14mm.
2. Vertical `line` at heading end + 1mm.
3. Value column: `fit: "shrink"`, bold for key values. Row pitch = box height + 0.3–1mm.
4. Put a QR code (square) or a code128 strip in a free column or band.
5. For several records, print "N / M" as two texts, `$record.number` (right-aligned, suffix `" /"`) and `$record.count` (prefix `" "`).

**Report (flow)**

1. Body is a `stack`.
2. Title row: `row` with image | text (`weight: 1`, centered) | `spacer` of the image width, which keeps the title centered.
3. Party block: `row` with two `stack`s (weights 1.35 / 1).
4. Meta line: `row` of label/value text pairs with fixed `widthMm`.
5. `table`, then a totals `row` with `spacer weight 1` followed by fixed-width texts (`$list.L.count`, `$list.L.sum.F`).
6. Use `pageNumber` and a margin of at least 10mm.
7. Pages break only between the children of a `stack` without `heightMm` and between `table` rows (headers repeat). Every other component (`text`, `box`, `row`, `image`, `barcode`, `rule`, a `stack` with `heightMm`) is moved whole to the next page, unless it is taller than a page. Put blocks that must stay together, such as bank details beside the totals, in one `row` or `box`.
8. A `row` whose fixed-width children (plus gaps) exceed its width is cut on the right; rendering reports `render.row_overflow`. Compute widths as (available − gaps) / n.

**Slip (fixedRows)**

1. Header texts and a recipient `rect`, then the `fixedTable`.
2. Totals block below the table: `rect` + `line`s + texts for `$page.carriedSum.F`, `$page.sum.F` and `$list.L.sum.F`.
3. Put `$page.number` and `$page.count` in the header.
4. `rowHeightMm` ≥ line height + 2mm; 7–9mm is typical for 9pt. Two-tier rows (`lower` on columns) halve the row for each tier: use 10–12mm rows and a 9–10mm header for 9pt.
5. Choose `rowsPerPage` so that header + rows + totals fit the content height. Validate reports overflow as `layout.out_of_bounds`.

**Preprinted stationery (background)**

1. Get the blank form as an SVG (convert the vendor's PDF) or a 300 dpi scan, cropped exactly to the paper.
2. `paper` = the form size with `marginMm: 0`; `background: { "src": "…", "print": false }` when printing onto the real preprinted paper, or `print: true` when printing the whole form on plain paper.
3. Measure every field position from the paper's top-left on the form image, then put the texts in the body box.
4. Printers feed with 0.5–1mm error. Leave room inside each printed frame, and let the user correct the printer's offset in the app (`print-offset` in the browser, `printOffsetMm` in the Java renderer) rather than moving coordinates.

**Carbon-copy set (copies)**

1. One body for all parts. Put the part name in the title with `$copy.label`, or a corner text.
2. Hide or show part-specific blocks with `when` on `$copy.id` (the 受領印 box only on the receipt, prices hidden on the delivery copy).
3. Use `watermark` with `field: "$copy.label"` and a `when` for a faint 控 on the file copy.

## Printer constraints

| Printer                     | Constraints                                                                                                                                                                                                                                                                                                     |
| --------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Thermal label (SATO)        | Monochrome: colored fills turn into dither or disappear, so use black/white only. Resolution is typically 203 dpi (dot 0.125mm) or 305 dpi (dot 0.083mm). Lines ≥ 0.15mm. Text ≥ 6pt. Keep ≥ 1.5mm from the label edge (die-cut tolerance). `paper` must exactly match the label size configured in the driver. |
| Office (Ricoh, FUJIFILM BI) | Color is fine. Keep `marginMm` ≥ 5mm; most printers cannot print the outer ~4mm.                                                                                                                                                                                                                                |

If printer test results for the target printer exist (`docs/printer-check.md` in the Paperloom repo), use them instead of the general values above.

Label printers that cannot print PDF get the form from the server as SBPL (SATO) or ZPL (Zebra) data (`LabelPrinterData` in the Java renderer, ADR 0008). The page is turned into a black-and-white image at the printer's resolution, so design for it:

- Ask for the printer's resolution. SATO uses 203, 305 or 609 dpi (8, 12, 24 dots/mm); Zebra uses 203, 300 or 600 dpi. Do not assume 300 for SATO.
- Grey is split at 50% into black or white, with no dithering: light tints disappear and mid tones turn solid black. Use black and white only.
- Set `moduleMm` on every 1D/2D barcode to a whole number of dots and run `npm run paperloom -- validate <definition> --lint --dpi <dpi>` with 0 warnings. The renderer aligns barcodes to the dot grid when rendering for a label printer, but only whole-dot modules keep every bar the same width.

Line accuracy:

- `line`, `rule`, `rect`/`box` strokes and the `fixedTable` grid print at the exact thickness (±0.01mm).
- The borders of a flow `table` are rounded to about 0.265mm steps (a browser constraint), so don't rely on thin table borders.
- Large fills and element sizes can shift by up to about 0.13mm.

## Barcodes

| Symbology              | Guidance                                                                                                                                                                                                                                                     |
| ---------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| QR                     | Square, ≥ 10mm; ≥ 12mm for > 30 chars on 203 dpi. Leave ≥ 1mm clear (2mm preferred).                                                                                                                                                                         |
| code128                | Module ≥ 0.25mm on thermal printers. `widthMm` ≥ `0.25 × (11 × chars + 35)`; digit-only values need about half. Height ≥ 8mm. Leave ≥ 2.5mm quiet zone left and right (inside the layout, not the box).                                                      |
| ean13 / JAN            | About 30–37mm wide and ≥ 20mm tall.                                                                                                                                                                                                                          |
| codabar (NW-7)         | Used by Japanese carriers and libraries. Include start/stop characters (A–D). About 12 modules per character; keep the module ≥ 0.25mm.                                                                                                                      |
| gs1-128                | The value carries AIs in parentheses, e.g. `(02)14912345000016(37)24`; the data provider builds it. Keep ≤ about 160 modules per 120mm so the module stays ≥ 0.5mm on logistic labels; split long data into several barcodes and put the SSCC `(00)` lowest. |
| QR with ISO/IEC 15434  | The data provider builds `[)>` RS `06` GS `P…` GS `Q…` RS EOT, with the JSON escapes `\u001e` (RS), `\u001d` (GS) and `\u0004` (EOT). Error correction M, or Q for dirty environments.                                                                       |
| Linear with `showText` | The bottom `textFontPt × 0.42 + 0.5` mm of the box holds the text and the gap above it. Increase `heightMm` to compensate.                                                                                                                                   |
| ean8 / upca            | ean8 about 22–27mm wide, upca like ean13. Height ≥ 15mm.                                                                                                                                                                                                     |
| itf14                  | Carton (outer case) code with a bearer frame. Standard size about 140 × 32mm (module 1.02mm); not smaller than about 100 × 25mm. Add `showText` for the human-readable digits.                                                                               |
| datamatrix             | Square, ≥ 8mm (≥ 10mm on 203 dpi). Smaller than QR for the same data; good for parts marking. gs1-datamatrix needs the same space as its digits suggest.                                                                                                     |
| pdf417                 | Stacked; the symbol keeps its row heights, so give a box of about 3:1 (width:height), e.g. 60 × 20mm for 50 characters. Leave 2mm clear on all sides.                                                                                                        |
| japanpost              | Japan Post customer barcode for direct mail. The value is the 7-digit postal code plus the address number (`1050011-3-2-1`). Size about 60–65 × 3.6mm (module 0.6mm at 10pt equivalent); place it below the address, ≥ 2mm clear.                            |

Barcodes render without padding, so the clear space must come from the layout.

On label printers, set `moduleMm` on `barcode` components instead of relying on the box width: the code is then drawn at exactly that module width, centred in its box, and stays scannable whatever the value length. Use a whole number of printer dots: 203dpi → multiples of 0.125mm (0.25, 0.375, 0.5), 305dpi (12 dots/mm, SATO) → multiples of 0.0833mm (0.25, 0.333). Make the box wide enough for the longest value (`modules × moduleMm`), otherwise it renders as `render.barcode_invalid`. For 2D codes the box must hold `modules × moduleMm` in both directions (a version 1 QR code has 21 modules). Not for `japanpost`.

**Label sheet (labelSheet)**

1. `paper` is the sheet (A4) with `marginMm: 0`; take `labelWidthMm`, `labelHeightMm`, offsets and pitches from the stock's spec (e.g. A4 12-up 86.4×42.3mm: offsets 18.6/21.6).
2. `body` is a `box` of exactly one label. Keep 3–5mm inside each edge, because sheets feed with about 1mm error.
3. Postal codes fit well in `cells: { count: 8 }` with the value `123-4567`.

## Checks before validate

- Every box child satisfies `xMm + widthMm ≤ box width` and `yMm + heightMm ≤ box height`. For the body, the box size is the content area.
- No unintended overlap. Background rects come first in `children`.
- Fonts are ≥ 6pt on labels and ≥ 7pt on office forms, except shrink floors.
