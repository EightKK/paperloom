<script setup lang="ts">
import type { BodyRecord } from '../../layout/flow-table-rows.js';
import BarcodeNode from './BarcodeNode.vue';
import ImageNode from './ImageNode.vue';

/** 流し込み型の表の行（tr）。path は表の場所。 */
defineProps<{ records: readonly BodyRecord[]; path: string }>();
</script>

<template>
  <template v-for="record in records" :key="record.index">
    <tr
      v-for="(tier, tierIndex) in record.tiers"
      :key="tierIndex"
      :style="tier.style"
      :class="{
        'pl-table__stripe': record.isStriped,
        'pl-table__upper': tier.isUpper,
        'pl-table__page-break': tierIndex === 0 && record.breakBefore === 'page',
        'pl-table__keep-with-previous': tierIndex === 0 && record.breakBefore === 'avoid',
      }"
    >
      <td
        v-for="cell in tier.cells"
        :key="cell.key"
        :data-pl-cell="cell.key"
        :rowspan="cell.rowspan"
        :colspan="cell.colspan"
        :class="{ 'pl-table__linear-barcode': cell.linear }"
        :style="cell.style"
      >
        <BarcodeNode
          v-if="cell.barcode !== undefined"
          :node="cell.barcode"
          :path="`${path}/columns/${cell.columnIndex}`"
          placement="stack"
        />
        <ImageNode
          v-else-if="cell.image !== undefined"
          :node="cell.image"
          :path="`${path}/columns/${cell.columnIndex}`"
          placement="stack"
        />
        <template v-else>{{ cell.text }}</template>
      </td>
    </tr>
  </template>
</template>
