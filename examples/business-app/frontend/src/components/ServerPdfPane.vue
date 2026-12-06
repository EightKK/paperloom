<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { ApiError } from '../api/http.js';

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
  try {
    const response = await fetch(props.url, { cache: 'no-store' });
    if (!response.ok) {
      const problem = (await response.json().catch(() => ({}))) as { detail?: string };
      throw new ApiError(problem.detail ?? `HTTP ${response.status}`, response.status);
    }
    const blob = await response.blob();
    if (current !== request) return;
    release();
    objectUrl.value = URL.createObjectURL(blob);
  } catch (cause) {
    if (current !== request) return;
    release();
    error.value = cause instanceof Error ? cause.message : String(cause);
  } finally {
    if (current === request) loading.value = false;
  }
}

watch(() => props.url, load, { immediate: true });
onBeforeUnmount(release);
</script>

<template>
  <div class="server-pdf">
    <p v-if="error" class="load-error" role="alert">サーバで PDF を作れません：{{ error }}</p>
    <p v-else-if="loading && !objectUrl" class="server-pdf__loading">
      サーバで PDF を作っています…
    </p>
    <iframe
      v-if="objectUrl"
      class="server-pdf__frame"
      :src="objectUrl"
      title="サーバが作った PDF"
    ></iframe>
  </div>
</template>
