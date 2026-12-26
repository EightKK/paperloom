<script setup lang="ts">
import type { ResolvedOverride } from '@paperloom/core';
import { computed, type PropType } from 'vue';
import { componentRowsOf } from '../inspect/component-rows.js';
import { formatBoxMmShort } from '../inspect/format.js';
import type { OverlayItem } from '../inspect/measure-sheet.js';
import { contentNameOf } from '../inspect/overlay-label.js';

/** 帳票の中身（文字・バーコード・画像・表）の一覧。どこに・何を・何文字ぐらい描くかを表で見せる。 */
const props = defineProps({
  items: { type: Array as PropType<readonly OverlayItem[]>, required: true },
  selectedPath: { type: String, default: undefined },
  /** 派生定義で変えた部品の属性。 */
  overrides: { type: Array as PropType<readonly ResolvedOverride[]>, default: () => [] },
});

const emit = defineEmits<{ select: [item: OverlayItem] }>();

const rows = computed(() => componentRowsOf(props.items));
/** はみ出した部品の場所。セルがはみ出した表は、表の場所にする。 */
const overflowPaths = computed(
  () =>
    new Set(
      props.items
        .filter(({ overflowMm }) => overflowMm !== undefined)
        .map(({ path, summary }) => summary.tablePath ?? path),
    ),
);

const overriddenPaths = computed(() => new Set(props.overrides.map(({ path }) => path)));

function referenceOf(item: OverlayItem): string {
  const content = item.summary.content;
  return content.kind === 'field' ? content.reference : '';
}
</script>

<template>
  <table class="component-table">
    <thead>
      <tr>
        <th>種類</th>
        <th>表示するもの</th>
        <th>位置・大きさ（mm）</th>
        <th>文字</th>
        <th>入る目安</th>
        <th>描いた最長</th>
      </tr>
    </thead>
    <tbody>
      <tr
        v-for="row in rows"
        :key="row.item.path"
        :class="{
          'component-table__row--selected': row.item.path === selectedPath,
          'component-table__row--overflow': overflowPaths.has(row.item.path),
        }"
        @click="emit('select', row.item)"
      >
        <td>
          {{ row.item.summary.typeLabel }}
          <span v-if="overriddenPaths.has(row.item.path)" class="badge">派生定義で変更</span>
        </td>
        <td>
          <div>{{ contentNameOf(row.item.summary) }}</div>
          <code v-if="referenceOf(row.item) !== ''" class="component-table__ref">{{
            referenceOf(row.item)
          }}</code>
        </td>
        <td class="component-table__number">{{ formatBoxMmShort(row.item.boxMm) }}</td>
        <td>
          <template v-if="row.item.summary.textStyle">
            {{ row.item.summary.textStyle.fontPt }}pt
            <span v-if="row.item.summary.textStyle.fit !== 'wrap'">
              · {{ row.item.summary.textStyle.fit }}</span
            >
          </template>
        </td>
        <td>
          <div v-for="line in row.capacityLines" :key="line">{{ line }}</div>
        </td>
        <td>
          {{ row.longestText ?? '' }}
          <span v-if="overflowPaths.has(row.item.path)" class="badge badge--warning">はみ出し</span>
        </td>
      </tr>
    </tbody>
  </table>
</template>
