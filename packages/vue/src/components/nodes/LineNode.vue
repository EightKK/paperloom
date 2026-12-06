<script setup lang="ts">
import { DEFAULTS, type LineComponent } from '@paperloom/core';
import { computed } from 'vue';
import { nodeProps } from '../../injection.js';
import LineShape from '../shapes/LineShape.vue';

const props = defineProps(nodeProps<LineComponent>());

const line = computed(() => ({
  fromXMm: props.node.xMm,
  fromYMm: props.node.yMm,
  toXMm: props.node.toXMm,
  toYMm: props.node.toYMm,
  thicknessMm: props.node.thicknessMm ?? DEFAULTS.lineMm,
  color: props.node.color ?? DEFAULTS.lineColor,
  style: props.node.style ?? DEFAULTS.lineStyle,
}));
</script>

<template>
  <LineShape :line="line" :data-pl-path="path" />
</template>
