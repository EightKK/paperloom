<script setup lang="ts">
import { onMounted, ref, watch, type PropType } from 'vue';
import type { ServerStatus } from '../api/types.js';
import LabelPreview from './LabelPreview.vue';
import LabelSetupPanel from './LabelSetupPanel.vue';
import ShipmentList from './ShipmentList.vue';
import { useLabels, type SetupAction } from './use-labels.js';

/**
 * 得意先ラベル。出荷の箱ごとに、得意先ごとのラベル（様式も載せる項目も違う）をサーバが組み立てる。
 * 画面はサーバから帳票定義と印字データを受け取って描き、ブラウザで印刷する。まとめた PDF はサーバが作る。
 */
const props = defineProps({
  server: { type: Object as PropType<ServerStatus>, default: undefined },
});

const store = useLabels(new URLSearchParams(location.search).get('shipment') ?? undefined);
const showsSetup = ref(false);

watch(store.selected, (value) => {
  if (value === undefined) return;
  history.replaceState(null, '', `?screen=labels&shipment=${encodeURIComponent(value)}`);
});

onMounted(() => void store.open());

function change(action: SetupAction): void {
  void store.changeSetup(action);
}
</script>

<template>
  <div class="labels">
    <aside class="labels__list pl-screen-only">
      <h2>出荷</h2>
      <ShipmentList
        :shipments="store.shipments.value"
        :selected="store.selected.value"
        @select="store.select($event)"
      />
    </aside>
    <main class="labels__main">
      <p
        v-for="message in store.errors.value"
        :key="message"
        class="load-error pl-screen-only"
        role="alert"
      >
        {{ message }}
      </p>
      <div class="screen-title pl-screen-only">
        <span>{{ store.selected.value }}</span>
        <button type="button" class="link-button" @click="showsSetup = !showsSetup">
          {{
            showsSetup
              ? 'ラベルの設定を閉じる'
              : 'ラベルの設定（帳票定義・割り当てのマスタ・データ項目）'
          }}
        </button>
      </div>
      <LabelSetupPanel
        v-if="showsSetup && store.setup.value"
        class="pl-screen-only"
        :setup="store.setup.value"
        :is-changing="store.isChanging.value"
        @change="change"
      />
      <LabelPreview
        v-if="store.labels.value"
        :labels="store.labels.value"
        :server="props.server"
        :is-loading="store.isLoadingLabels.value"
      />
    </main>
  </div>
</template>
