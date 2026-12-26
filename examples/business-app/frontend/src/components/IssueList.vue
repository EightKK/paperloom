<script setup lang="ts">
import type { Issue } from '@paperloom/core';
import type { PropType } from 'vue';

/** 検証結果の一覧。AIや担当者が直す場所（path）とコードを、そのまま見せる。 */
defineProps({
  title: { type: String, required: true },
  issues: { type: Array as PropType<readonly Issue[]>, required: true },
});
</script>

<template>
  <section class="issue-list">
    <h3>{{ title }}</h3>
    <p v-if="issues.length === 0" class="issue-list__empty">問題はありません</p>
    <ul v-else>
      <!-- data-* は確認用のスクリプト（scripts/lib/chrome.mjs）が読み取る。 -->
      <li
        v-for="(issue, index) in issues"
        :key="index"
        :class="`issue issue--${issue.severity}`"
        :data-severity="issue.severity"
        :data-code="issue.code"
        :data-path="issue.path"
        :data-component-id="issue.componentId"
        :data-source-file="issue.source?.file"
        :data-source-path="issue.source?.path"
        :data-message="issue.message"
      >
        <span class="issue__badge">{{ issue.severity === 'error' ? 'エラー' : '警告' }}</span>
        <span class="issue__message">{{ issue.message }}</span>
        <code class="issue__where"
          >{{ issue.code }} {{ issue.path || '/'
          }}{{ issue.componentId ? `（${issue.componentId}）` : ''
          }}{{
            issue.source ? `［共通部品 ${issue.source.file} の ${issue.source.path}］` : ''
          }}</code
        >
      </li>
    </ul>
  </section>
</template>
