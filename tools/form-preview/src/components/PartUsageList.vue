<script setup lang="ts">
import type { PropType } from 'vue';
import type { PartUsages } from '../forms/part-usages.js';

/** 共通部品を使っている帳票定義の一覧。共通部品の一覧と、選んだ部品の詳しい情報で使う。 */
defineProps({
  /** 使っている帳票定義と場所。 */
  forms: {
    type: Array as PropType<PartUsages['usages'][number]['forms']>,
    required: true,
  },
});
</script>

<template>
  <p v-if="forms.length === 0" class="part-usages__none">この共通部品を使う帳票はありません。</p>
  <ul v-else class="part-usages">
    <li v-for="{ form, places } in forms" :key="form.path" :title="form.path">
      {{ form.title }}
      <span class="part-usages__detail">
        {{ form.id }}<template v-if="form.version !== undefined"> v{{ form.version }}</template>
        <template v-if="form.isVariant"> · 派生</template>
        · 使う場所 {{ places.map(({ id }) => id).join('、') }}
      </span>
    </li>
  </ul>
</template>
