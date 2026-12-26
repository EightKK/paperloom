<script setup lang="ts">
import { fontFamilyStyle } from '../../layout/font-style.js';
import { DEFAULTS, type FixedTableComponent } from '@paperloom/core';
import { computed } from 'vue';
import { nodeProps, useRenderContext } from '../../injection.js';
import { mm, pt } from '../../layout/css-units.js';
import { fixedTableBarcodes } from '../../layout/fixed-table-barcodes.js';
import { fixedTableBodyOf } from '../../layout/fixed-table-body.js';
import { fixedTableCells, fixedTableRowFills } from '../../layout/fixed-table-cells.js';
import { layoutFixedTable } from '../../layout/fixed-table-layout.js';
import { viewBoxOf } from '../../layout/stroke.js';
import BarcodeNode from './BarcodeNode.vue';
import CellText from './CellText.vue';

const props = defineProps(nodeProps<FixedTableComponent>());
const context = useRenderContext();

const rows = computed(() => context.scope.page?.rows ?? []);
const body = computed(() => fixedTableBodyOf(props.node, rows.value, context.formats));
const layout = computed(() =>
  layoutFixedTable(
    props.node,
    context.rowsPerPage,
    body.value.rowStyles.map((style) => style?.mergedCells),
  ),
);
const cells = computed(() => fixedTableCells(props.node, layout.value, body.value, context.texts));
const rowFills = computed(() => fixedTableRowFills(props.node, layout.value, body.value));
const barcodes = computed(() => fixedTableBarcodes(props.node, layout.value, body.value));
const lineMm = computed(() => props.node.lineMm ?? DEFAULTS.lineMm);
const tableStyle = computed(() => ({
  left: mm(props.node.xMm),
  top: mm(props.node.yMm),
  width: mm(layout.value.widthMm),
  height: mm(layout.value.heightMm),
  fontSize: pt(props.node.fontPt ?? DEFAULTS.tableFontPt),
  fontFamily: fontFamilyStyle(props.node.font),
  '--pl-table-cell-padding': mm(DEFAULTS.tableCellPaddingMm),
}));
</script>

<template>
  <div class="pl-fixed-table" :style="tableStyle" :data-pl-path="path">
    <div
      v-if="node.headerFill !== undefined && layout.headerHeightMm > 0"
      class="pl-fixed-table__header-fill"
      :style="{ height: mm(layout.headerHeightMm), backgroundColor: node.headerFill }"
    ></div>
    <div
      v-for="rowFill in rowFills"
      :key="rowFill.key"
      class="pl-fixed-table__row-fill"
      :style="{ top: mm(rowFill.yMm), height: mm(rowFill.heightMm), backgroundColor: rowFill.fill }"
    ></div>
    <CellText
      v-for="cell in cells"
      :key="cell.key"
      :data-pl-cell="cell.key"
      :text="cell.text"
      :x-mm="cell.xMm"
      :y-mm="cell.yMm"
      :width-mm="cell.widthMm"
      :height-mm="cell.heightMm"
      :font-pt="cell.fontPt"
      :min-font-pt="DEFAULTS.shrinkMinFontPt"
      :align="cell.align"
      :fit="cell.fit"
      :bold="cell.bold"
      :color="cell.color"
    />
    <BarcodeNode
      v-for="barcode in barcodes"
      :key="barcode.key"
      :data-pl-cell="barcode.key"
      :node="barcode.node"
      :path="`${path}/columns/${barcode.columnIndex}`"
      placement="box"
    />
    <!-- 罫線は1つの SVG にまとめて描く。太さを正確に出すため（layout/stroke.ts）。 -->
    <svg
      class="pl-fixed-table__grid"
      :viewBox="viewBoxOf(layout.widthMm, layout.heightMm)"
      aria-hidden="true"
    >
      <line
        v-for="(line, index) in layout.lines"
        :key="index"
        :x1="line.fromXMm"
        :y1="line.fromYMm"
        :x2="line.toXMm"
        :y2="line.toYMm"
        :stroke="node.lineColor ?? DEFAULTS.tableLineColor"
        :stroke-width="lineMm"
        stroke-linecap="square"
      />
    </svg>
  </div>
</template>
