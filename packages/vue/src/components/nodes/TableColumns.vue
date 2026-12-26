<script setup lang="ts">
import type { TableComponent } from '@paperloom/core';
import { computed } from 'vue';

/** 流し込み型の表の、列の幅（weight の比）。グループごとの表も同じ幅にして、縦の罫線をそろえる。 */
const props = defineProps<{ node: TableComponent }>();
const totalWeight = computed(() =>
  props.node.columns.reduce((total, column) => total + column.weight, 0),
);
</script>

<template>
  <colgroup>
    <col
      v-for="(column, index) in node.columns"
      :key="index"
      :style="{ width: `${(column.weight / totalWeight) * 100}%` }"
    />
  </colgroup>
</template>
