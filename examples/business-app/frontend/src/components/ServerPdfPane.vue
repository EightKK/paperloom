<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { getBlob, messageOf } from '../api/http.js';

/**
 * サーバ（Java）が作った PDF を、画面の中に表示する。PDF を受け取ってから表示するので、サーバの誤り
 * （書体がない、帳票定義に誤りがあるなど）は、PDF の代わりに文で出せる。
 */
const props = defineProps({
  url: { type: String, required: true },
});

const objectUrl = ref<string>();
const error = ref('');
const loading = ref(false);
let request = 0;

function release(): void {
  if (objectUrl.value !== undefined) URL.revokeObjectURL(objectUrl.value);
  objectUrl.value = undefined;
}

async function load(): Promise<void> {
  const current = ++request;
  loading.value = true;
  error.value = '';
  // 届くまで前の PDF を出しておくと、選んだ帳票の PDF と取り違えて見比べてしまう。
  release();
  try {
    const blob = await getBlob(props.url);
    if (current !== request) return;
    objectUrl.value = URL.createObjectURL(blob);
  } catch (cause) {
    if (current !== request) return;
    error.value = messageOf(cause);
  } finally {
    if (current === request) loading.value = false;
  }
}

watch(() => props.url, load, { immediate: true });
onBeforeUnmount(() => {
  // 読み込み中の要求を古いものにする。閉じた後に届いた PDF の URL を作ると、手放す人がいない。
  request++;
  release();
});
</script>

<template>
  <div class="server-pdf">
    <p v-if="error" class="load-error" role="alert">サーバで PDF を作れません：{{ error }}</p>
    <p v-else-if="loading" class="server-pdf__loading">サーバで PDF を作っています…</p>
    <iframe
      v-if="objectUrl"
      class="server-pdf__frame"
      :src="objectUrl"
      title="サーバが作った PDF"
    ></iframe>
  </div>
</template>
