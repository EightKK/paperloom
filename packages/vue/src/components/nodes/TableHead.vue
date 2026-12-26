<script setup lang="ts">
import type { TableComponent } from '@paperloom/core';
import { computed } from 'vue';
import { useRenderContext } from '../../injection.js';
import { cellKeyOf, headerTiersOf } from '../../layout/flow-table-rows.js';

/** 流し込み型の表の、列の見出し（thead）。 */
const props = defineProps<{ node: TableComponent }>();
const context = useRenderContext();
const headerTiers = computed(() => headerTiersOf(props.node, context.texts));
</script>

<template>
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
</template>
