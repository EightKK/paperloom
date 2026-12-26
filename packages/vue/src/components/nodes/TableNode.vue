<script setup lang="ts">
import { fontFamilyStyle } from '../../layout/font-style.js';
import { DEFAULTS, ownValue, type TableComponent } from '@paperloom/core';
import { computed } from 'vue';
import { nodeProps, useRenderContext } from '../../injection.js';
import { mm, pt } from '../../layout/css-units.js';
import { bodyRecordsOf, headerTiersOf } from '../../layout/flow-table-rows.js';
import BarcodeNode from './BarcodeNode.vue';

const props = defineProps(nodeProps<TableComponent>());
const context = useRenderContext();

const rows = computed(() => ownValue(context.scope.lists, props.node.source) ?? []);
const headerTiers = computed(() => headerTiersOf(props.node, context.texts));
const records = computed(() => bodyRecordsOf(props.node, rows.value, context.formats));

const totalWeight = computed(() =>
  props.node.columns.reduce((total, column) => total + column.weight, 0),
);

/** 描画の記録（diagnostics/collect-render-trace.ts）がセルを見分ける名前。下段は -lower を付ける。 */
function cellKeyOf(row: string, columnIndex: number, tierIndex: number): string {
  return `${row}-${columnIndex}${tierIndex > 0 ? '-lower' : ''}`;
}

// 罫線や色は CSS 変数で渡し、セルの規則は paperloom.css にまとめる。
const tableStyle = computed(() => ({
  fontSize: pt(props.node.fontPt ?? DEFAULTS.tableFontPt),
  fontFamily: fontFamilyStyle(props.node.font),
  '--pl-table-line': `${mm(props.node.lineMm ?? DEFAULTS.lineMm)} solid ${props.node.lineColor ?? DEFAULTS.tableLineColor}`,
  '--pl-table-cell-padding': mm(props.node.cellPaddingMm ?? DEFAULTS.tableCellPaddingMm),
  '--pl-table-header-fill': props.node.headerFill,
  '--pl-table-header-color': props.node.headerColor,
  '--pl-table-header-font-size':
    props.node.headerFontPt === undefined ? undefined : pt(props.node.headerFontPt),
  '--pl-table-stripe-fill': props.node.stripeFill,
}));
</script>

<template>
  <table
    class="pl-table"
    :class="`pl-table--${node.borders ?? DEFAULTS.tableBorders}`"
    :style="tableStyle"
    :data-pl-path="path"
  >
    <colgroup>
      <col
        v-for="(column, index) in node.columns"
        :key="index"
        :style="{ width: `${(column.weight / totalWeight) * 100}%` }"
      />
    </colgroup>
    <thead>
      <tr v-for="(tier, tierIndex) in headerTiers" :key="tierIndex">
        <th
          v-for="cell in tier"
          :key="cell.columnIndex"
          :data-pl-cell="cellKeyOf('header', cell.columnIndex, tierIndex)"
          scope="col"
          :rowspan="cell.rowspan"
          :style="cell.style"
        >
          {{ cell.text }}
        </th>
      </tr>
    </thead>
    <tbody>
      <template v-for="(record, recordIndex) in records" :key="recordIndex">
        <tr
          v-for="(tier, tierIndex) in record.tiers"
          :key="tierIndex"
          :class="{ 'pl-table__stripe': record.isStriped, 'pl-table__upper': tier.isUpper }"
        >
          <td
            v-for="cell in tier.cells"
            :key="cell.columnIndex"
            :data-pl-cell="cellKeyOf(`cell-${recordIndex}`, cell.columnIndex, tierIndex)"
            :rowspan="cell.rowspan"
            :class="{ 'pl-table__linear-barcode': cell.linear }"
            :style="cell.style"
          >
            <BarcodeNode
              v-if="cell.barcode !== undefined"
              :node="cell.barcode"
              :path="`${path}/columns/${cell.columnIndex}`"
              placement="stack"
            />
            <template v-else>{{ cell.text }}</template>
          </td>
        </tr>
      </template>
      <tr v-if="rows.length === 0 && node.emptyText !== undefined">
        <td data-pl-cell="empty" :colspan="node.columns.length">{{ node.emptyText }}</td>
      </tr>
    </tbody>
  </table>
</template>
