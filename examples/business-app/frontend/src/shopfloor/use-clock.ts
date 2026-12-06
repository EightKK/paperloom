import { onBeforeUnmount, onMounted, ref } from 'vue';

/** 現在の時刻（1秒ごとに更新）。モニタの時計に使う。 */
export function useClock() {
  const now = ref(new Date());
  let timer: ReturnType<typeof setInterval> | undefined;
  onMounted(() => {
    timer = setInterval(() => (now.value = new Date()), 1000);
  });
  onBeforeUnmount(() => clearInterval(timer));
  return now;
}
