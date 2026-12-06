<script setup lang="ts">
import type { Issue } from '@paperloom/core';
import type { PropType } from 'vue';
import type { OperationRef } from '../api/types.js';
import type { FitMode } from '../components/fit-mode.js';
import IssueSummary from '../components/IssueSummary.vue';
import type { DocumentKind, OperationChoice } from './route.js';

/**
 * 製造現場の操作画面で、帳票の上に置く操作の帯。見る帳票・作業指示書の工程・表示の大きさを選び、
 * 問題の件数を出し、モニタ・サーバの PDF・ブラウザでの印刷を始める。開く・印刷するのは親（ShopfloorScreen.vue）。
 */
defineProps({
  /** 選んでいる製造指図の工程の一覧。指図を選んでいなければ空。 */
  routing: { type: Array as PropType<readonly OperationRef[]>, required: true },
  issues: { type: Array as PropType<readonly Issue[]>, required: true },
  /** サーバで PDF を作れるか。 */
  canPdf: { type: Boolean, required: true },
  /** サーバの PDF のボタンに出す説明（作れない理由）。作れるときは undefined。 */
  pdfTitle: { type: String, default: undefined },
  /** 製造指図を選んでいるか（作業パックは指図ごとに作る）。 */
  hasOrder: { type: Boolean, required: true },
  /** 今選んでいる帳票が届き、エラーがなく、描画が終わったか。 */
  canPrint: { type: Boolean, required: true },
});

const emit = defineEmits<{
  openMonitor: [];
  openDocumentPdf: [];
  openWorkPackPdf: [];
  print: [];
}>();

const doc = defineModel<DocumentKind>('doc', { required: true });
const op = defineModel<OperationChoice>('op', { required: true });
const fit = defineModel<FitMode>('fit', { required: true });

const DOCUMENTS: readonly { readonly kind: DocumentKind; readonly title: string }[] = [
  { kind: 'traveler', title: '工程管理票' },
  { kind: 'instruction', title: '作業指示書' },
];
</script>

<template>
  <div class="toolbar pl-screen-only">
    <div class="tabs" role="tablist" aria-label="帳票">
      <button
        v-for="entry in DOCUMENTS"
        :key="entry.kind"
        type="button"
        role="tab"
        class="tab"
        :aria-selected="doc === entry.kind"
        @click="doc = entry.kind"
      >
        {{ entry.title }}
      </button>
    </div>
    <label v-if="doc === 'instruction'" class="field">
      工程
      <select v-model="op">
        <option value="current">作業中の工程に合わせる</option>
        <option v-for="entry in routing" :key="entry.seq" :value="entry.seq">
          {{ entry.seq }}　{{ entry.name }}
        </option>
        <option value="all">全工程（まとめて印刷する用）</option>
      </select>
    </label>
    <label class="field">
      表示
      <select v-model="fit">
        <option value="width">幅に合わせる</option>
        <option value="page">1ページ全体</option>
      </select>
    </label>
    <IssueSummary :issues="issues" />
    <span class="toolbar__spacer"></span>
    <button type="button" @click="emit('openMonitor')">別タブでモニタ表示</button>
    <button type="button" :disabled="!canPdf" :title="pdfTitle" @click="emit('openDocumentPdf')">
      サーバで PDF
    </button>
    <button
      type="button"
      :disabled="!canPdf || !hasOrder"
      :title="pdfTitle ?? '工程管理票と全工程の作業指示書を1つの PDF に'"
      @click="emit('openWorkPackPdf')"
    >
      作業パック（PDF）
    </button>
    <!-- 印刷できるのは、今選んでいる帳票が届き、エラーがなく、描画が終わってから。 -->
    <button type="button" class="button--primary" :disabled="!canPrint" @click="emit('print')">
      ブラウザで印刷
    </button>
  </div>
</template>
