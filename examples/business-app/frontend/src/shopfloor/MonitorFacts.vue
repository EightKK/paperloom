<script setup lang="ts">
import type { PropType } from 'vue';
import type { OrderHeadline } from './order-text.js';

/** モニタ表示の上の帯に出す、製造指図の要点（品目・ロットと数量・進捗・現在の工程）。 */
defineProps({
  headline: { type: Object as PropType<OrderHeadline>, required: true },
});
</script>

<template>
  <dl class="monitor__facts">
    <div>
      <dt>品目</dt>
      <dd>{{ headline.item }}</dd>
    </div>
    <div>
      <dt>ロット・数量</dt>
      <dd>{{ headline.lot }}</dd>
    </div>
    <div>
      <dt>進捗</dt>
      <dd>{{ headline.progress }}</dd>
    </div>
    <div>
      <dt>現在の工程</dt>
      <dd class="monitor__current">{{ headline.current }}</dd>
    </div>
  </dl>
</template>
