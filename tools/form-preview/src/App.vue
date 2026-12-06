<script setup lang="ts">
import { computed, reactive, ref, shallowRef, watch } from 'vue';
import ComponentInspector from './components/ComponentInspector.vue';
import FileList from './components/FileList.vue';
import FormCard from './components/FormCard.vue';
import {
  DEFAULT_OVERLAY_OPTIONS,
  type OverlayOptions,
  type SelectedComponent,
} from './overlay-options.js';
import { usePaneWidth } from './use-pane-width.js';
import { usePreviewSource } from './use-preview-source.js';

/**
 * 帳票プレビューの画面。左に帳票定義の一覧、中央に選んだ帳票を並べ、右に選んだ部品の詳しい情報を出す。
 */
const { source, index, revision, isLoading, hasServer, error, connectServer, openFiles } =
  usePreviewSource();

const STORAGE_PREFIX = 'paperloom-preview';
const ZOOM_RANGE = { min: 0.25, max: 1.5, step: 0.05 } as const;
const DEFAULT_ZOOM = 0.6;

const zoom = ref(Number(localStorage.getItem(`${STORAGE_PREFIX}:zoom`)) || DEFAULT_ZOOM);
const options = reactive<{ -readonly [K in keyof OverlayOptions]: OverlayOptions[K] }>({
  ...DEFAULT_OVERLAY_OPTIONS,
});
const selectedPaths = ref<string[]>([]);
const selected = shallowRef<SelectedComponent>();
const showsFiles = ref(true);
const showsInspector = ref(true);
const filesPane = usePaneWidth(`${STORAGE_PREFIX}:files-width`, 280, 'left');
const inspectorPane = usePaneWidth(`${STORAGE_PREFIX}:inspector-width`, 380, 'right');
// 閉じた欄は幅を 0 にする。境目も閉じた欄の側は出さない。
const layoutStyle = computed(() => ({
  '--files-width': showsFiles.value ? `${filesPane.width.value}px` : '0px',
  '--inspector-width': showsInspector.value ? `${inspectorPane.width.value}px` : '0px',
}));
const isResizing = computed(() => filesPane.isDragging.value || inspectorPane.isDragging.value);
const SPLITTER_TITLE = 'ドラッグで幅を変える（ダブルクリックで元の幅に戻す）';
const fileInput = ref<HTMLInputElement>();
const folderInput = ref<HTMLInputElement>();

// 選んだ帳票は置き場ごとに覚えておき、開き直したときに同じ帳票を並べる。
const selectionKey = computed(() => `${STORAGE_PREFIX}:selected:${source.value?.name ?? ''}`);
watch(index, (current) => {
  if (current === undefined) return;
  const saved = parseSaved(localStorage.getItem(selectionKey.value));
  const known = new Set(current.definitions.map((entry) => entry.path));
  const kept = (selectedPaths.value.length > 0 ? selectedPaths.value : saved).filter((path) =>
    known.has(path),
  );
  selectedPaths.value = kept;
});
watch(selectedPaths, (paths) => localStorage.setItem(selectionKey.value, JSON.stringify(paths)));
watch(zoom, (value) => localStorage.setItem(`${STORAGE_PREFIX}:zoom`, String(value)));

function parseSaved(text: string | null): string[] {
  try {
    const value: unknown = JSON.parse(text ?? '[]');
    return Array.isArray(value) ? value.filter((item) => typeof item === 'string') : [];
  } catch {
    return [];
  }
}

const selectedEntries = computed(() =>
  selectedPaths.value.flatMap(
    (path) => index.value?.definitions.find((entry) => entry.path === path) ?? [],
  ),
);

function toggle(path: string): void {
  selectedPaths.value = selectedPaths.value.includes(path)
    ? selectedPaths.value.filter((item) => item !== path)
    : [...selectedPaths.value, path];
}

function onFilesChosen(event: Event): void {
  const input = event.target as HTMLInputElement;
  const files = Array.from(input.files ?? []);
  input.value = '';
  if (files.length > 0) void openLocal(files);
}

function onDrop(event: DragEvent): void {
  const files = Array.from(event.dataTransfer?.files ?? []);
  if (files.length > 0) void openLocal(files);
}

async function openLocal(files: readonly File[]): Promise<void> {
  selectedPaths.value = [];
  selected.value = undefined;
  await openFiles(files);
  // ファイルを開いたときは、見つかった帳票定義をすべて並べる（ファイルを選んだ意図に合わせる）。
  selectedPaths.value = index.value?.definitions.map((entry) => entry.path) ?? [];
}

function openFolderPicker(): void {
  if (folderInput.value === undefined) return;
  folderInput.value.webkitdirectory = true;
  folderInput.value.click();
}
</script>

<template>
  <div
    class="app"
    :class="{
      'app--no-files': !showsFiles,
      'app--no-inspector': !showsInspector,
      'app--resizing': isResizing,
    }"
    :style="layoutStyle"
    @dragover.prevent
    @drop.prevent="onDrop"
  >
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
        <label class="control"><input v-model="options.outlines" type="checkbox" />枠</label>
        <label class="control"><input v-model="options.labels" type="checkbox" />項目名</label>
        <label class="control"><input v-model="options.capacity" type="checkbox" />文字数</label>
        <label class="control"
          ><input v-model="options.structure" type="checkbox" />入れ物・線</label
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
          @click="connectServer"
        >
          サーバのフォルダに戻る
        </button>
        <input ref="fileInput" type="file" multiple hidden @change="onFilesChosen" />
        <input ref="folderInput" type="file" multiple hidden @change="onFilesChosen" />
      </div>
    </header>
    <FileList
      v-if="index"
      class="app__files"
      :index="index"
      :selected-paths="selectedPaths"
      @toggle="toggle"
      @clear="selectedPaths = []"
    />
    <div v-else class="app__files app__hint">
      {{
        isLoading
          ? '読み込んでいます…'
          : 'JSON ファイルをここにドロップするか、上のボタンで開いてください。'
      }}
    </div>
    <div
      v-if="showsFiles"
      class="splitter splitter--files"
      role="separator"
      aria-orientation="vertical"
      aria-label="帳票定義の一覧の幅"
      :aria-valuenow="filesPane.width.value"
      tabindex="0"
      :title="SPLITTER_TITLE"
      @pointerdown="filesPane.startDrag"
      @keydown="filesPane.onKeydown"
      @dblclick="filesPane.reset"
    ></div>
    <main class="app__cards" @click="selected = undefined">
      <p v-if="error" class="card__error">{{ error }}</p>
      <div v-if="index && selectedEntries.length === 0" class="app__hint">
        左の一覧で帳票定義にチェックを入れると、ここに並べて表示します（複数選べます）。
      </div>
      <template v-if="source && index">
        <FormCard
          v-for="entry in selectedEntries"
          :key="entry.path"
          :source="source"
          :entry="entry"
          :index="index"
          :zoom="zoom"
          :options="options"
          :revision="revision"
          :selected="selected"
          @click.stop
          @select="selected = $event"
          @close="toggle(entry.path)"
        />
      </template>
    </main>
    <div
      v-if="showsInspector"
      class="splitter splitter--inspector"
      role="separator"
      aria-orientation="vertical"
      aria-label="部品の詳しい情報の幅"
      :aria-valuenow="inspectorPane.width.value"
      tabindex="0"
      :title="SPLITTER_TITLE"
      @pointerdown="inspectorPane.startDrag"
      @keydown="inspectorPane.onKeydown"
      @dblclick="inspectorPane.reset"
    ></div>
    <ComponentInspector class="app__inspector" :selected="selected" />
  </div>
</template>
