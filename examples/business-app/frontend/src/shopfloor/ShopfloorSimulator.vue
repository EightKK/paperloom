<script setup lang="ts">
/**
 * 製造現場の操作画面の上の帯。製造実行システムの代わりに、サーバの実績を進める・自動で進める・初期状態に戻す
 * 操作と、最終更新の時刻・更新の配信の接続を出す。操作は親（ShopfloorScreen.vue）がサーバに送る。
 */
defineProps({
  /** 最終更新の時刻の表示（order-text.ts の updatedAtText）。 */
  updatedAt: { type: String, required: true },
  /** サーバから実績の更新を受け取っているか。 */
  isConnected: { type: Boolean, required: true },
  /** 生産中の指図を自動で進めているか。 */
  isSimulating: { type: Boolean, required: true },
  /** 実績を進める指図を選んでいるか。 */
  canAdvance: { type: Boolean, required: true },
});

const emit = defineEmits<{ advance: []; simulate: [isOn: boolean]; reset: [] }>();
</script>

<template>
  <div class="simulator pl-screen-only" aria-label="実績の模擬">
    <span class="simulator__clock">製造実行システム（模擬） 最終更新 {{ updatedAt }}</span>
    <span
      class="connection"
      :class="{ 'connection--on': isConnected }"
      :title="
        isConnected
          ? 'サーバから実績の更新を受け取っています'
          : 'サーバからの更新を受け取れていません'
      "
      >{{ isConnected ? '更新の配信：接続中' : '更新の配信：未接続' }}</span
    >
    <span class="toolbar__spacer"></span>
    <button type="button" :disabled="!canAdvance" @click="emit('advance')">
      この指図の実績を進める（+20分）
    </button>
    <label class="toggle">
      <input
        type="checkbox"
        :checked="isSimulating"
        @change="emit('simulate', ($event.target as HTMLInputElement).checked)"
      />
      生産中の指図を自動で進める
    </label>
    <button type="button" class="button--quiet" @click="emit('reset')">初期状態に戻す</button>
  </div>
</template>
