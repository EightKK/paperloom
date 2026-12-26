<script setup lang="ts">
import { ref, type PropType } from 'vue';
import type { OverlayOptions } from '../overlay-options.js';
import type { FileSource } from '../sources/file-source.js';
import { ZOOM_RANGE } from '../zoom.js';

/**
 * 帳票プレビューの上の帯。読んでいる置き場の名前と、拡大・重ねる表示・欄の表示の切り替え、ファイルとフォルダを
 * 開くボタンを出す。選んだファイルは open で渡し、読み込みは App.vue が行う。
 */
defineProps({
  source: { type: Object as PropType<FileSource>, default: undefined },
  /** 開発サーバのフォルダを読めるか（npm run form-preview で開いたとき）。 */
  hasServer: { type: Boolean, required: true },
});

const emit = defineEmits<{ open: [files: File[]]; connectServer: [] }>();

const zoom = defineModel<number>('zoom', { required: true });
const options = defineModel<OverlayOptions>('options', { required: true });
const showsFiles = defineModel<boolean>('showsFiles', { required: true });
const showsInspector = defineModel<boolean>('showsInspector', { required: true });

/** 帳票に重ねる表示の切り替え。左から並べる順。 */
const OVERLAY_TOGGLES: readonly { readonly key: keyof OverlayOptions; readonly label: string }[] = [
  { key: 'outlines', label: '枠' },
  { key: 'labels', label: '項目名' },
  { key: 'capacity', label: '文字数' },
  { key: 'cells', label: '表のセル' },
  { key: 'structure', label: '入れ物・線' },
];

const fileInput = ref<HTMLInputElement>();
const folderInput = ref<HTMLInputElement>();

function toggleOption(key: keyof OverlayOptions, event: Event): void {
  options.value = { ...options.value, [key]: (event.target as HTMLInputElement).checked };
}

function onFilesChosen(event: Event): void {
  const input = event.target as HTMLInputElement;
  const files = Array.from(input.files ?? []);
  // 同じファイルを続けて選んでも change が届くように、選んだものを空にする。
  input.value = '';
  emit('open', files);
}

function openFolderPicker(): void {
  if (folderInput.value === undefined) return;
  folderInput.value.webkitdirectory = true;
  folderInput.value.click();
}
</script>

<template>
  <header class="app__header">
    <h1 class="app__name">Paperloom 帳票プレビュー</h1>
    <div class="app__source" :title="source?.name">
      {{ source?.name ?? '帳票定義のファイルかフォルダを開いてください' }}
      <span v-if="source?.isLive" class="badge badge--live">保存すると描き直す</span>
    </div>
    <div class="app__controls">
      <label class="control">
        拡大
        <input
          v-model.number="zoom"
          type="range"
          :min="ZOOM_RANGE.min"
          :max="ZOOM_RANGE.max"
          :step="ZOOM_RANGE.step"
        />
        <span class="control__value">{{ Math.round(zoom * 100) }}%</span>
      </label>
      <label v-for="toggle in OVERLAY_TOGGLES" :key="toggle.key" class="control"
        ><input
          type="checkbox"
          :checked="options[toggle.key]"
          @change="toggleOption(toggle.key, $event)"
        />{{ toggle.label }}</label
      >
      <button
        type="button"
        class="button"
        :class="{ 'button--on': showsFiles }"
        @click="showsFiles = !showsFiles"
      >
        一覧
      </button>
      <button
        type="button"
        class="button"
        :class="{ 'button--on': showsInspector }"
        @click="showsInspector = !showsInspector"
      >
        詳細
      </button>
      <button type="button" class="button" @click="fileInput?.click()">ファイルを開く</button>
      <button type="button" class="button" @click="openFolderPicker">フォルダを開く</button>
      <button
        v-if="hasServer && source?.isLive === false"
        type="button"
        class="button"
        @click="emit('connectServer')"
      >
        サーバのフォルダに戻る
      </button>
      <input ref="fileInput" type="file" multiple hidden @change="onFilesChosen" />
      <input ref="folderInput" type="file" multiple hidden @change="onFilesChosen" />
    </div>
  </header>
</template>
