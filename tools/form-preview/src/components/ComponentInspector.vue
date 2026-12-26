<script setup lang="ts">
import { findPartAt } from '@paperloom/core';
import { computed, type PropType } from 'vue';
import { formatBoxMm, formatGeometry, formatOverflow } from '../inspect/format.js';
import { ALIGN_LABELS, FIT_LABELS, fontNameOf, OVERRIDE_LABELS } from '../inspect/labels.js';
import { positionLabelOf } from '../inspect/item-position.js';
import type { OverlayItem } from '../inspect/measure-sheet.js';
import { countCharacters, formatCapacity, formatCharacterCount } from '../inspect/text-capacity.js';
import { NO_PART_USAGES, type PartUsages } from '../forms/part-usages.js';
import type { SelectedComponent } from '../overlay-options.js';
import { directoryOf, joinPath } from '../sources/relative-path.js';
import PartUsageList from './PartUsageList.vue';

/** 場所の選択肢に付ける、描いた文字の最大の長さ。 */
const INSTANCE_TEXT_LENGTH = 16;

/** 選んだ部品の詳しい情報。何を・どこに・どの書体で・何文字ぐらい描くかを並べる。 */
const props = defineProps({
  selected: { type: Object as PropType<SelectedComponent>, default: undefined },
  /** 共通部品ごとの、使っている帳票定義。 */
  partUsages: { type: Object as PropType<PartUsages>, default: () => NO_PART_USAGES },
});

const emit = defineEmits<{
  /** 同じ帳票の別の場所に描いた部品を選んだとき。 */
  select: [item: OverlayItem];
}>();

const item = computed(() => props.selected?.item);
const summary = computed(() => item.value?.summary);
/** 同じ部品を描いたすべての場所（ページ・件・部・面・行）。 */
const instances = computed(() =>
  (props.selected?.items ?? []).filter(({ path }) => path === item.value?.path),
);
const table = computed(() =>
  props.selected?.items.find(
    ({ path, position }) =>
      path === summary.value?.tablePath &&
      position.sheetNumber === item.value?.position.sheetNumber &&
      position.slotIndex === item.value.position.slotIndex,
  ),
);
const issues = computed(() =>
  (props.selected?.issues ?? []).filter(
    ({ path }) => path !== '' && (path === item.value?.path || path === summary.value?.tablePath),
  ),
);

/** 選んだ部品を持ち込んだ共通部品と、それを使う帳票定義。 */
const part = computed(() => {
  const { selected } = props;
  if (selected === undefined || summary.value === undefined) return undefined;
  const found = findPartAt(summary.value.tablePath ?? summary.value.path, selected.parts);
  if (found === undefined) return undefined;
  const file = joinPath(directoryOf(selected.cardKey), found.file);
  const forms = props.partUsages.usages.find((usage) => usage.file === file)?.forms ?? [];
  return { ...found, file, forms };
});

/** 派生定義で変えた、選んだ部品の属性。表のセルを選んだときは表の属性。 */
const overrides = computed(() => {
  const path = summary.value?.tablePath ?? summary.value?.path;
  return (props.selected?.overrides ?? []).filter((override) => override.path === path);
});

function selectKey(event: Event): void {
  const { value } = event.target as HTMLSelectElement;
  const target = instances.value.find(({ key }) => key === value);
  if (target !== undefined) emit('select', target);
}

/** 場所の選択肢。同じ列の行どうしを見分けられるよう、描いた文字も付ける。 */
function instanceLabelOf({ position, text }: OverlayItem): string {
  const preview = text === undefined ? '' : `「${text.slice(0, INSTANCE_TEXT_LENGTH)}」`;
  return `${positionLabelOf(position)}${preview}`;
}

const textCount = computed(() =>
  item.value?.text === undefined
    ? undefined
    : formatCharacterCount(countCharacters(item.value.text)),
);
const geometryText = computed(() => formatGeometry(summary.value?.geometry ?? {}));
const isShrunk = computed(() => {
  const drawn = item.value?.drawnFontPt;
  const specified = summary.value?.textStyle?.fontPt;
  return drawn !== undefined && specified !== undefined && drawn < specified;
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
        <span v-if="item.overflowMm" class="badge badge--warning">枠に収まっていない</span>
      </h3>
      <p v-if="summary.description" class="inspector__description">{{ summary.description }}</p>
      <label v-if="instances.length > 1" class="inspector__instances">
        描いた場所（{{ instances.length }} か所）
        <select :value="item.key" @change="selectKey">
          <option v-for="instance in instances" :key="instance.key" :value="instance.key">
            {{ instanceLabelOf(instance) }}
          </option>
        </select>
      </label>
      <button v-if="table" type="button" class="button" @click="emit('select', table)">
        表全体を選ぶ
      </button>
      <dl class="inspector__list">
        <template v-if="issues.length > 0">
          <dt>描画の診断（同じ部品のほかの場所を含む）</dt>
          <dd v-for="(issue, index) in issues" :key="index" class="inspector__warning">
            {{ issue.message }} <code>{{ issue.code }}</code>
          </dd>
        </template>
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
        <template v-if="item.value !== undefined">
          <dt>書式を当てる前の値</dt>
          <dd>
            <code>{{ JSON.stringify(item.value) }}</code>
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
                <template v-else-if="column.isImage"> · 画像</template>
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
            <template v-if="summary.type === 'text' || summary.type === 'cell'">
              · {{ ALIGN_LABELS[summary.textStyle.align] }}揃え
            </template>
            <template v-if="summary.textStyle.isVertical"> · 縦書き</template>
          </dd>
        </template>
        <template v-if="item.drawnFontPt !== undefined">
          <dt>描いた文字の大きさ</dt>
          <dd>
            {{ item.drawnFontPt }}pt
            <span v-if="isShrunk" class="inspector__muted">（指定より縮小）</span>
          </dd>
        </template>
        <template v-if="item.overflowMm">
          <dt>枠からはみ出した長さ（mm）</dt>
          <dd class="inspector__warning">{{ formatOverflow(item.overflowMm) }}</dd>
        </template>
        <template v-if="geometryText !== ''">
          <dt>定義の位置（mm）</dt>
          <dd>{{ geometryText }}</dd>
        </template>
        <dt>枠の位置と大きさ（mm。用紙の左上から）</dt>
        <dd>
          {{ formatBoxMm(item.boxMm) }}
          <span v-if="item.position.page === null" class="inspector__muted">
            （改ページをしないときの位置）</span
          >
        </dd>
        <template v-if="item.textBoxMm">
          <dt>文字の範囲（mm。用紙の左上から）</dt>
          <dd>{{ formatBoxMm(item.textBoxMm) }}</dd>
        </template>
        <template v-if="overrides.length > 0">
          <dt>派生定義で変えた項目（基の帳票定義の値 → この帳票の値）</dt>
          <dd>
            <ul class="inspector__columns">
              <li v-for="{ attribute, before, after } in overrides" :key="attribute">
                {{ OVERRIDE_LABELS[attribute] }}：<code>{{ before ?? '指定なし' }}</code> →
                <code>{{ after }}</code>
              </li>
            </ul>
          </dd>
        </template>
        <dt>定義の場所</dt>
        <dd>
          <code>{{ summary.path }}</code>
        </dd>
        <template v-if="part">
          <dt>共通部品</dt>
          <dd>
            {{ part.title }}
            <span class="inspector__muted">{{ part.partId }} v{{ part.version }}</span>
            <div>
              <code>{{ part.file }}</code>
            </div>
          </dd>
          <dt>この共通部品を使う帳票（{{ part.forms.length }} 件）</dt>
          <dd><PartUsageList :forms="part.forms" /></dd>
        </template>
      </dl>
      <details class="inspector__json">
        <summary>部品の定義（子の部品を除く）</summary>
        <pre>{{ json }}</pre>
      </details>
    </template>
  </aside>
</template>
