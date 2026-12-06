<script setup lang="ts">
import type { SpacerComponent } from '@paperloom/core';
import { nodeProps } from '../../injection.js';
import { placementStyle } from '../../layout/placement-style.js';

defineProps(nodeProps<SpacerComponent>());
</script>

<template>
  <div
    class="pl-spacer"
    :style="placementStyle(node, placement)"
    :data-pl-path="path"
    aria-hidden="true"
  ></div>
</template>
