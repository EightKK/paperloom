<script setup lang="ts">
import type { TableComponent } from '@paperloom/core';
import { computed } from 'vue';
import { useRenderContext } from '../../injection.js';
import { headerTiersOf } from '../../layout/flow-table-rows.js';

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
        :key="cell.key"
        :data-pl-cell="cell.key"
        :class="{ 'pl-table__header-bottom': cell.isBottom }"
        :scope="cell.colspan === undefined ? 'col' : 'colgroup'"
        :rowspan="cell.rowspan"
        :colspan="cell.colspan"
        :style="cell.style"
      >
        {{ cell.text }}
      </th>
    </tr>
  </thead>
</template>
