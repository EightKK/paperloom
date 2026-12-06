<script setup lang="ts">
import type { Issue } from '@paperloom/core';
import { computed, type PropType } from 'vue';

/** 印字データの検証と描画で見つかった問題の件数。詳しい内容は開いて見る。 */
const props = defineProps({
  issues: { type: Array as PropType<readonly Issue[]>, required: true },
});

const errors = computed(() => props.issues.filter((issue) => issue.severity === 'error').length);
const warnings = computed(() => props.issues.length - errors.value);
</script>

<template>
  <span v-if="issues.length === 0" class="issue-summary issue-summary--ok">問題なし</span>
  <details v-else class="issue-summary issue-summary--found">
    <summary>エラー {{ errors }} 件・警告 {{ warnings }} 件</summary>
    <ul>
      <li v-for="(issue, index) in issues" :key="index">
        {{ issue.message }}<small v-if="issue.path"> {{ issue.path }}</small>
      </li>
    </ul>
  </details>
</template>
