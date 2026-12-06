<script setup lang="ts">
import type { Catalog } from '@paperloom/core';
import type { PropType } from 'vue';
import { selectionOf, type Selection } from '../form-selection.js';

/**
 * 帳票の見本で、カタログの帳票・版・試し刷りのデータを選ぶ欄。選び直した結果を select で渡す。
 * 帳票を選び直すと、版とデータはその帳票の公開版と最初のデータに戻す（form-selection.ts の selectionOf）。
 * 見本の画面の操作欄（.controls）の中に、欄を1つずつ並べるため、要素で包まずに置く。
 */
const props = defineProps({
  catalog: { type: Object as PropType<Catalog>, required: true },
  selection: { type: Object as PropType<Selection>, required: true },
});

const emit = defineEmits<{ select: [selection: Selection] }>();

function selectForm(formId: string): void {
  const form = props.catalog.forms.find((entry) => entry.id === formId);
  if (form !== undefined) emit('select', selectionOf(form));
}

function selectVersion(version: number): void {
  emit('select', selectionOf(props.selection.form, version, props.selection.datasetId));
}

function selectDataset(datasetId: string): void {
  emit('select', selectionOf(props.selection.form, props.selection.version, datasetId));
}
</script>

<template>
  <label>
    帳票
    <select
      :value="selection.form.id"
      @change="selectForm(($event.target as HTMLSelectElement).value)"
    >
      <option v-for="form in catalog.forms" :key="form.id" :value="form.id">
        {{ form.title }}
      </option>
    </select>
  </label>
  <label>
    版
    <select
      :value="selection.version"
      @change="selectVersion(Number(($event.target as HTMLSelectElement).value))"
    >
      <option v-for="entry in selection.form.versions" :key="entry.version" :value="entry.version">
        第{{ entry.version }}版{{
          entry.version === selection.form.publishedVersion ? '（公開版）' : ''
        }}
        {{ entry.note ? `― ${entry.note}` : '' }}
      </option>
    </select>
  </label>
  <label v-if="selection.form.datasets">
    印字データ
    <select
      :value="selection.datasetId"
      @change="selectDataset(($event.target as HTMLSelectElement).value)"
    >
      <option v-for="dataset in selection.form.datasets" :key="dataset.id" :value="dataset.id">
        {{ dataset.name }}
      </option>
    </select>
  </label>
</template>
