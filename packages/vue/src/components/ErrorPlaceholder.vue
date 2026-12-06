<script setup lang="ts">
/**
 * 描けなかった部品（読み込めない画像、バーコードにできない値など）の代わりに置く表示。
 * 診断（diagnostics/collect-diagnostics.ts）は data-pl-error-code・data-pl-error-message を読み、
 * この表示を検証結果（Issue）にする。属性の付け方をここだけにして、部品ごとにずれないようにする。
 */
defineProps({
  /** 検証結果のコード（render.asset_missing など）。 */
  code: { type: String, required: true },
  /** 検証結果のメッセージ。 */
  message: { type: String, required: true },
});
</script>

<template>
  <div class="pl-placeholder" :data-pl-error-code="code" :data-pl-error-message="message">
    <slot />
  </div>
</template>
