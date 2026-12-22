<script setup lang="ts">
import { onMounted, ref, shallowRef } from 'vue';
import { getJson, messageOf } from './api/http.js';
import type { ServerStatus } from './api/types.js';
import LabelsScreen from './labels/LabelsScreen.vue';
import SamplesScreen from './samples/SamplesScreen.vue';
import { IS_STATIC_SITE, screenOf, screensFor, screenUrl } from './screen.js';
import MonitorView from './shopfloor/MonitorView.vue';
import { parseRoute } from './shopfloor/route.js';
import ShopfloorScreen from './shopfloor/ShopfloorScreen.vue';

/**
 * 業務アプリの作例。すべての画面が、同じ帳票の置き場（samples）の帳票定義を使う。
 * 画面の表示とブラウザの印刷は @paperloom/vue、サーバの PDF は Java（packages/pdfbox）が描く。
 * 帳票の見本は、サーバが動いていなくても画面とブラウザの印刷だけで使える。
 * 公開用の見本（IS_STATIC_SITE）ではサーバがないと決まっているので、サーバに問い合わせず、帳票の見本だけを出す。
 */
const screens = screensFor(IS_STATIC_SITE);
const screen = screenOf(location.search, IS_STATIC_SITE);
const shopfloorRoute = parseRoute(location.search);
const isMonitor = screen === 'shopfloor' && shopfloorRoute.view === 'monitor';

const server = shallowRef<ServerStatus>();
const serverError = ref('');

onMounted(async () => {
  if (IS_STATIC_SITE) return;
  try {
    server.value = await getJson<ServerStatus>('api/status');
  } catch (error) {
    serverError.value = messageOf(error);
  }
});
</script>

<template>
  <MonitorView v-if="isMonitor" :route="shopfloorRoute" />
  <div v-else class="app">
    <header class="app-header pl-screen-only">
      <div class="app-header__brand">
        <strong>Paperloom</strong>
        <span>業務アプリの作例</span>
      </div>
      <nav v-if="screens.length > 1" class="app-nav" aria-label="画面">
        <a
          v-for="entry in screens"
          :key="entry.id"
          :href="screenUrl(entry.id)"
          :aria-current="entry.id === screen ? 'page' : undefined"
          >{{ entry.title }}</a
        >
      </nav>
      <span
        v-if="IS_STATIC_SITE"
        class="server-status"
        title="サーバを使わず、ブラウザだけで描画と印刷をする公開用の見本"
      >
        公開用の見本（ブラウザで描画・印刷）
      </span>
      <span
        v-else
        class="server-status"
        :class="{
          'server-status--ok': server?.pdf,
          'server-status--warn': server && !server.pdf,
          'server-status--off': serverError,
        }"
        :title="server?.message ?? serverError"
      >
        {{
          server
            ? server.pdf
              ? 'サーバ：接続中（PDF を作れる）'
              : 'サーバ：接続中（PDF は作れない）'
            : serverError
              ? 'サーバ：未接続（画面とブラウザの印刷だけ）'
              : 'サーバ：確認中'
        }}
      </span>
    </header>
    <SamplesScreen v-if="screen === 'samples'" :server="server" />
    <LabelsScreen v-else-if="screen === 'labels'" :server="server" />
    <ShopfloorScreen v-else :route="shopfloorRoute" :server="server" />
  </div>
</template>
