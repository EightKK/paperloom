<script setup lang="ts">
import type { PropType } from 'vue';
import type { FileIndex, PartEntry } from '../forms/file-index.js';
import PartUsageList from './PartUsageList.vue';

/** 置き場の共通部品の一覧。開くと、使っている帳票定義を表示する。 */
const props = defineProps({
  index: { type: Object as PropType<FileIndex>, required: true },
});

function formsOf({ path }: PartEntry) {
  return props.index.partUsages.usages.find(({ file }) => file === path)?.forms ?? [];
}
</script>

<template>
  <section v-if="index.parts.length > 0" class="file-list__group">
    <h3 class="file-list__folder">共通部品</h3>
    <details v-for="part in index.parts" :key="part.path" class="part-list__item">
      <summary :title="part.path">
        {{ part.title }}
        <span class="part-usages__detail">
          {{ part.id }}<template v-if="part.version !== undefined"> v{{ part.version }}</template> ·
          {{ formsOf(part).length }} 件の帳票定義で使用
        </span>
      </summary>
      <PartUsageList :forms="formsOf(part)" />
    </details>
    <p v-if="index.partUsages.undetermined.length > 0" class="part-usages__none">
      誤りのある帳票定義は、使っている共通部品が分からないため含めていません：{{
        index.partUsages.undetermined.map(({ path }) => path).join('、')
      }}
    </p>
  </section>
</template>
