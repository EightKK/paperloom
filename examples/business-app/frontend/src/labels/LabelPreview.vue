<script setup lang="ts">
import { PaperloomDocument } from '@paperloom/vue';
import { computed, toRef, type PropType } from 'vue';
import type { ServerStatus, ShipmentLabels } from '../api/types.js';
import IssueSummary from '../components/IssueSummary.vue';
import { resolveFormAsset } from '../forms-source.js';
import { useLabelSheet } from './use-label-sheet.js';
import { labelsPdfUrl } from './use-labels.js';

/**
 * 1つの出荷のラベル。箱ごとに帳票が違うことがある（食品とそれ以外が混ざる出荷など）。
 * ブラウザの印刷は帳票の種類ごと（用紙の大きさが違うため）、サーバの PDF は出荷のすべての箱を1つにまとめる。
 */
const props = defineProps({
  labels: { type: Object as PropType<ShipmentLabels>, required: true },
  server: { type: Object as PropType<ServerStatus>, default: undefined },
  /** 今選んでいる出荷のラベルを、まだ読み込んでいるか（設定を変えたあとの読み直しなど）。 */
  isLoading: { type: Boolean, default: false },
});

/** 小さいラベルは、画面で見やすいように拡大して表示する（印刷には影響しない）。 */
const SMALL_PAPER_WIDTH_MM = 120;

// 印刷できるのは、今の出荷のラベルが届き、表示している帳票の描画が終わり、エラーがないとき（use-label-sheet.ts）。
const sheet = useLabelSheet(
  toRef(props, 'labels'),
  computed(() => !props.isLoading),
);
const { groupIndex, group, prepared, issues, onRendered, canPrint, printError } = sheet;
const zoom = computed(() => {
  const width = prepared.value?.definition?.paper.widthMm ?? Infinity;
  return width < SMALL_PAPER_WIDTH_MM ? 2 : 1;
});
const reads = computed(() =>
  Object.entries(props.labels.reads)
    .map(([kind, count]) => `${kind} ${count}`)
    .join('・'),
);
const canPdf = computed(() => props.server?.pdf === true);
</script>

<template>
  <section class="label-preview">
    <div class="toolbar pl-screen-only">
      <div v-if="labels.groups.length > 1" class="tabs" role="tablist" aria-label="ラベルの帳票">
        <button
          v-for="(entry, index) in labels.groups"
          :key="index"
          type="button"
          role="tab"
          class="tab"
          :aria-selected="index === groupIndex"
          @click="groupIndex = index"
        >
          {{ entry.title }} ×{{ entry.records.length }}
        </button>
      </div>
      <strong v-else-if="group">{{ group.title }} ×{{ group.records.length }}</strong>
      <IssueSummary :issues="issues" />
      <span class="toolbar__spacer"></span>
      <a
        class="button"
        :class="{ 'button--disabled': !canPdf }"
        :href="canPdf ? labelsPdfUrl(labels.shipmentNo) : undefined"
        :title="canPdf ? '出荷のすべての箱のラベルを、箱の順に1つの PDF に' : server?.message"
        target="_blank"
        rel="noopener"
        >サーバで PDF（すべての箱）</a
      >
      <button type="button" class="button--primary" :disabled="!canPrint" @click="sheet.print()">
        ブラウザで印刷（この帳票）
      </button>
    </div>
    <p v-if="printError" class="load-error pl-screen-only" role="alert">{{ printError }}</p>

    <table class="data-table pl-screen-only">
      <caption>
        箱ごとのラベル（割り当てのマスタで決まる）。読んだ業務のデータ：{{
          reads || 'なし'
        }}
      </caption>
      <thead>
        <tr>
          <th>箱</th>
          <th>帳票</th>
          <th>版</th>
          <th>プリンタ</th>
          <th>マスタの行</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="label in labels.labels" :key="label.packageNo">
          <td>{{ label.packageNo }}</td>
          <td>{{ label.title }}（{{ label.formId }}）</td>
          <td>{{ label.version }}</td>
          <td>{{ label.printer }}</td>
          <td>{{ label.assignmentRow }}</td>
        </tr>
      </tbody>
    </table>

    <p v-if="prepared?.error" class="load-error" role="alert">{{ prepared.error }}</p>
    <!-- rendered には関数をそのまま渡す。描いた帳票を閉じ込めた関数なので、前の帳票の描画の完了を、
         切り替えた帳票の完了と取り違えない（use-label-sheet.ts）。 -->
    <div
      v-else-if="prepared?.definition && prepared.records"
      class="preview__zoom label-preview__sheet"
      :style="{ '--preview-zoom': zoom }"
    >
      <PaperloomDocument
        :definition="prepared.definition"
        :records="prepared.records"
        :resolve-asset="resolveFormAsset"
        @rendered="onRendered"
      />
    </div>
  </section>
</template>
