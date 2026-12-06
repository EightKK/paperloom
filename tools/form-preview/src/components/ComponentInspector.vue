<script setup lang="ts">
import { computed, type PropType } from 'vue';
import { fontNameOf } from '../inspect/describe-component.js';
import { countCharacters, formatCapacity, formatCharacterCount } from '../inspect/text-capacity.js';
import type { SelectedComponent } from '../overlay-options.js';

/** 選んだ部品の詳しい情報。何を・どこに・どの書体で・何文字ぐらい描くかを並べる。 */
const props = defineProps({
  selected: { type: Object as PropType<SelectedComponent>, default: undefined },
});

const FIT_LABELS: Readonly<Record<string, string>> = {
  wrap: '折り返す（wrap）',
  shrink: '1行のまま縮小（shrink）',
  clip: '1行のまま切る（clip）',
  wrapShrink: '折り返してから縮小（wrapShrink）',
};

const ALIGN_LABELS: Readonly<Record<string, string>> = {
  left: '左',
  center: '中央',
  right: '右',
  distribute: '均等割付',
};

const GEOMETRY_LABELS: Readonly<Record<string, string>> = {
  xMm: 'x',
  yMm: 'y',
  widthMm: '幅',
  heightMm: '高さ',
  weight: '比率',
};

const item = computed(() => props.selected?.item);
const summary = computed(() => item.value?.summary);
const textCount = computed(() =>
  item.value?.text === undefined
    ? undefined
    : formatCharacterCount(countCharacters(item.value.text)),
);
const geometryText = computed(() =>
  Object.entries(summary.value?.geometry ?? {})
    .map(([key, value]) => `${GEOMETRY_LABELS[key] ?? key} ${value}`)
    .join(' / '),
);
const drawnText = computed(() => {
  const box = item.value?.boxMm;
  if (box === undefined) return '';
  const fixed = (value: number) => value.toFixed(1);
  return `左上 ${fixed(box.x)}, ${fixed(box.y)} / 幅 ${fixed(box.width)} × 高さ ${fixed(box.height)}`;
});
function columnCapacityText(index: number): string | undefined {
  const capacity = item.value?.columnCapacities[index];
  return capacity === undefined ? undefined : formatCapacity(capacity);
}

const json = computed(() => JSON.stringify(summary.value?.json ?? {}, null, 2));
</script>

<template>
  <aside class="inspector">
    <p v-if="!selected || !item || !summary" class="inspector__empty">
      帳票の上の枠か、部品の一覧の行を押すと、ここに詳しい情報を表示します。
    </p>
    <template v-else>
      <div class="inspector__form">{{ selected.formTitle }}</div>
      <h3 class="inspector__title">
        {{ summary.typeLabel }}
        <span v-if="summary.id" class="inspector__id">#{{ summary.id }}</span>
        <span v-if="selected.isOverflowing" class="badge badge--warning">枠に収まっていない</span>
      </h3>
      <p v-if="summary.description" class="inspector__description">{{ summary.description }}</p>
      <dl class="inspector__list">
        <template v-if="summary.content.kind === 'field'">
          <dt>差し込む値</dt>
          <dd>
            {{ summary.content.label }}
            <code>{{ summary.content.reference }}</code>
            <span v-if="summary.content.valueType" class="inspector__muted">
              （{{ summary.content.valueType }}）</span
            >
          </dd>
        </template>
        <template v-else-if="summary.content.kind === 'text'">
          <dt>固定の文言</dt>
          <dd>{{ summary.content.text }}</dd>
        </template>
        <template v-else-if="summary.content.kind === 'image'">
          <dt>画像</dt>
          <dd>
            <code>{{ summary.content.src }}</code>
          </dd>
        </template>
        <template v-if="item.text !== undefined">
          <dt>描いた文字</dt>
          <dd>
            「{{ item.text }}」<span class="inspector__muted">{{ textCount }}</span>
          </dd>
        </template>
        <template v-if="item.capacity">
          <dt>入る目安</dt>
          <dd>
            <strong>{{ formatCapacity(item.capacity) }}</strong>
            <div v-if="item.shrinkCapacity" class="inspector__muted">
              縮小の下限（{{ summary.textStyle?.minFontPt }}pt）で
              {{ formatCapacity(item.shrinkCapacity) }}
            </div>
          </dd>
        </template>
        <template v-if="summary.columns.length > 0">
          <dt>列</dt>
          <dd>
            <ul class="inspector__columns">
              <li v-for="(column, index) in summary.columns" :key="index">
                <strong>{{ column.header || '（見出しなし）' }}</strong>
                {{ column.label }} <code>{{ column.field }}</code> · {{ column.width }}
                <template v-if="column.barcode"> · バーコード {{ column.barcode }}</template>
                <template v-else-if="columnCapacityText(index)">
                  · {{ columnCapacityText(index) }}
                </template>
              </li>
            </ul>
          </dd>
        </template>
        <template v-if="summary.textStyle">
          <dt>文字の設定</dt>
          <dd>
            {{ fontNameOf(summary.textStyle.font) }}
            <span v-if="!summary.textStyle.isFontSpecified" class="inspector__muted">（既定）</span>
            · {{ summary.textStyle.fontPt }}pt
            <template v-if="summary.textStyle.bold"> · 太字</template>
            · {{ FIT_LABELS[summary.textStyle.fit] }}
            <template v-if="summary.type === 'text'">
              · {{ ALIGN_LABELS[summary.textStyle.align] ?? summary.textStyle.align }}揃え
            </template>
            <template v-if="summary.textStyle.isVertical"> · 縦書き</template>
          </dd>
        </template>
        <template v-if="geometryText !== ''">
          <dt>定義の位置（mm）</dt>
          <dd>{{ geometryText }}</dd>
        </template>
        <dt>描いた位置（mm）</dt>
        <dd>
          {{ drawnText }}
          <span class="inspector__muted">（{{ item.pageNumber }}面目の用紙の左上から）</span>
        </dd>
        <dt>定義の場所</dt>
        <dd>
          <code>{{ summary.path }}</code>
        </dd>
      </dl>
      <details class="inspector__json">
        <summary>部品の定義（子の部品を除く）</summary>
        <pre>{{ json }}</pre>
      </details>
    </template>
  </aside>
</template>
