<script setup lang="ts">
import { computed, ref, type PropType } from 'vue';
import type { DefinitionEntry, FileIndex } from '../forms/file-index.js';
import { directoryOf } from '../sources/relative-path.js';
import PartList from './PartList.vue';

/** 置き場の帳票定義の一覧。チェックした帳票を右に並べて表示する。 */
const props = defineProps({
  index: { type: Object as PropType<FileIndex>, required: true },
  selectedPaths: { type: Array as PropType<readonly string[]>, required: true },
});

const emit = defineEmits<{ toggle: [path: string]; clear: [] }>();

const filter = ref('');

/** フォルダごとにまとめ、絞り込みの文字を含むもの（題名・id・パス）だけを出す。 */
const groups = computed(() => {
  const keyword = filter.value.trim().toLowerCase();
  const matches = (entry: DefinitionEntry) =>
    keyword === '' ||
    [entry.title, entry.id, entry.path].some((text) => text.toLowerCase().includes(keyword));
  const byFolder = new Map<string, DefinitionEntry[]>();
  for (const entry of props.index.definitions.filter(matches)) {
    const folder = directoryOf(entry.path);
    byFolder.set(folder, [...(byFolder.get(folder) ?? []), entry]);
  }
  return [...byFolder.entries()].map(([folder, entries]) => ({ folder, entries }));
});
</script>

<template>
  <nav class="file-list">
    <div class="file-list__tools">
      <input v-model="filter" type="search" class="file-list__filter" placeholder="絞り込み" />
      <button
        type="button"
        class="text-button"
        :disabled="selectedPaths.length === 0"
        @click="emit('clear')"
      >
        すべて外す
      </button>
    </div>
    <p v-if="index.definitions.length === 0" class="file-list__empty">
      帳票定義（formatVersion と、body か extends を持つ JSON）が見つかりません。
    </p>
    <section v-for="group in groups" :key="group.folder" class="file-list__group">
      <h3 class="file-list__folder">{{ group.folder || '（直下）' }}</h3>
      <label
        v-for="entry in group.entries"
        :key="entry.path"
        class="file-list__item"
        :title="`${entry.title}
${entry.path}`"
      >
        <input
          type="checkbox"
          :checked="selectedPaths.includes(entry.path)"
          @change="emit('toggle', entry.path)"
        />
        <span class="file-list__text">
          <span class="file-list__title">{{ entry.title }}</span>
          <span class="file-list__id">
            {{ entry.id
            }}<template v-if="entry.version !== undefined"> v{{ entry.version }}</template>
            <template v-if="entry.isVariant"> · 派生</template>
          </span>
        </span>
      </label>
    </section>
    <PartList :index="index" />
    <section v-if="index.unreadable.length > 0" class="file-list__group">
      <h3 class="file-list__folder">読めないファイル</h3>
      <p v-for="file in index.unreadable" :key="file.path" class="file-list__unreadable">
        <code>{{ file.path }}</code> {{ file.message }}
      </p>
    </section>
  </nav>
</template>
