<script setup lang="ts">
import type { Issue } from '@paperloom/core';
import type { PropType } from 'vue';

/** 検証結果・診断の一覧。path を押すと、その部品を選ぶ。 */
defineProps({
  title: { type: String, required: true },
  issues: { type: Array as PropType<readonly Issue[]>, required: true },
});

const emit = defineEmits<{ selectPath: [path: string] }>();
</script>

<template>
  <div v-if="issues.length > 0" class="issues">
    <div class="issues__title">{{ title }}（{{ issues.length }} 件）</div>
    <ul class="issues__list">
      <li
        v-for="(issue, index) in issues"
        :key="index"
        class="issues__item"
        :class="`issues__item--${issue.severity}`"
      >
        <span class="issues__severity">{{ issue.severity === 'error' ? 'エラー' : '警告' }}</span>
        <code class="issues__code">{{ issue.code }}</code>
        <button
          v-if="issue.path !== ''"
          type="button"
          class="issues__path"
          @click="emit('selectPath', issue.path)"
        >
          {{ issue.path }}
        </button>
        <span v-if="issue.source" class="issues__source">
          共通部品 <code>{{ issue.source.file }}</code> の <code>{{ issue.source.path }}</code>
        </span>
        <span class="issues__message">{{ issue.message }}</span>
      </li>
    </ul>
  </div>
</template>
