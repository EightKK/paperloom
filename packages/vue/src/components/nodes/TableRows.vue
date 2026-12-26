<script setup lang="ts">
import type { BodyRecord } from '../../layout/flow-table-rows.js';
import { cellKeyOf } from '../../layout/flow-table-rows.js';
import BarcodeNode from './BarcodeNode.vue';

/** 流し込み型の表の行（tr）。path は表の場所。 */
defineProps<{ records: readonly BodyRecord[]; path: string }>();
</script>

<template>
  <template v-for="record in records" :key="record.index">
    <tr
      v-for="(tier, tierIndex) in record.tiers"
      :key="tierIndex"
      :class="{
        'pl-table__stripe': record.isStriped,
        'pl-table__upper': tier.isUpper,
        'pl-table__page-break': tierIndex === 0 && record.breakBefore === 'page',
        'pl-table__keep-with-previous': tierIndex === 0 && record.breakBefore === 'avoid',
      }"
    >
      <td
        v-for="cell in tier.cells"
        :key="cell.columnIndex"
        :data-pl-cell="cellKeyOf(`cell-${record.index}`, cell.columnIndex, tierIndex)"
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
</template>
