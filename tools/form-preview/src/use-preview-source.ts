import { onBeforeUnmount, onMounted, ref, shallowRef, type Ref, type ShallowRef } from 'vue';
import { readFileIndex, type FileIndex } from './forms/file-index.js';
import { createLatestRunner } from './latest-runner.js';
import type { FileSource } from './sources/file-source.js';
import { createLocalSource } from './sources/local-source.js';
import { PREVIEW_EVENTS_URL } from './sources/preview-protocol.js';
import { connectServerSource } from './sources/server-source.js';

/** エディタは1回の保存で何度も書き込むことがあるので、続けて来た知らせは1回にまとめる。 */
const CHANGE_DEBOUNCE_MS = 150;

/**
 * 帳票定義を読む先（開発サーバのフォルダか、画面で開いたファイル）と、その索引を持つ。
 * 開発サーバのフォルダでは、ファイルが保存されたら索引を作り直し、revision を増やして描き直させる。
 */
export function usePreviewSource() {
  const source = shallowRef<FileSource>();
  const index = shallowRef<FileIndex>();
  const revision = ref(0);
  const isLoading = ref(true);
  const hasServer = ref(false);
  const error = ref<string>();
  const use = createSourceSwitcher({ source, index, revision, error });

  // 読み込みを頼むたびに増やす番号。サーバの一覧を待っている間にファイルを開かれたら、後から届いた
  // サーバの結果で読み先を戻さないために、頼んだ時点の番号と比べる（索引の読み込みだけを見る
  // createLatestRunner では、その手前の一覧の取得を守れない）。
  let loadGeneration = 0;

  /** 開発サーバのフォルダを読む（読み直す）。表示中の帳票はそのまま残して描き直す。 */
  async function connectServer(): Promise<void> {
    const generation = ++loadGeneration;
    const server = await connectServerSource();
    // サーバがあるかどうかは、後から頼まれた読み込みがあっても変わらない事実なので、いつでも反映する。
    hasServer.value = server !== undefined;
    if (generation !== loadGeneration) {
      // 読み込み中の表示は、後から頼んだ側（ファイルを開く・もう一度サーバを読む）が終えるときに消す。
      server?.dispose();
      return;
    }
    if (server !== undefined) await use(server);
    isLoading.value = false;
  }

  async function openFiles(files: readonly File[]): Promise<void> {
    // 読み込み中のサーバの接続は、開いたファイルより古い頼みなので捨てる。
    loadGeneration += 1;
    await use(createLocalSource(files));
    isLoading.value = false;
  }

  // ファイルが増えたり消えたりしたときのため、変わったら一覧からサーバに聞き直す。
  onPreviewChange(() => {
    if (source.value?.isLive === true) void connectServer();
  });
  onMounted(connectServer);
  onBeforeUnmount(() => source.value?.dispose());

  return { source, index, revision, isLoading, hasServer, error, connectServer, openFiles };
}

interface SourceState {
  readonly source: ShallowRef<FileSource | undefined>;
  readonly index: ShallowRef<FileIndex | undefined>;
  readonly revision: Ref<number>;
  readonly error: Ref<string | undefined>;
}

/**
 * 読み先を切り替え、索引を作り直す関数を作る。
 * 続けて切り替えると（ファイルを開き直す・保存の知らせで読み直す）、前の索引が後から読み終わることがある。
 * 最後に頼んだ読み先の結果だけを使い、新しい読み先と古い索引を組み合わせない（createLatestRunner）。
 */
function createSourceSwitcher(state: SourceState): (next: FileSource) => Promise<void> {
  const runLatest = createLatestRunner();
  let requested: FileSource | undefined;
  return async (next) => {
    requested = next;
    const outcome = await runLatest(() => readFileIndex(next));
    if (outcome.kind === 'superseded') {
      if (next !== state.source.value && next !== requested) next.dispose();
      return;
    }
    // 読み先と索引は、読み終わってから同時に切り替える。途中で読み先だけを変えると、表示中の帳票が
    // 古い索引のパスを新しい読み先から読もうとして失敗するため。
    if (state.source.value !== next) state.source.value?.dispose();
    state.source.value = next;
    if (outcome.kind === 'done') state.index.value = outcome.value;
    state.error.value = outcome.kind === 'failed' ? outcome.message : undefined;
    state.revision.value += 1;
  };
}

/** サーバから、置き場のファイルが変わった知らせを受ける。続けて来た知らせは1回にまとめる。 */
function onPreviewChange(callback: () => void): void {
  // Vite の開発サーバでも CLI のサーバでも動くように、Vite の仕組み（import.meta.hot）は使わない。
  let timer: ReturnType<typeof setTimeout> | undefined;
  let events: EventSource | undefined;
  onMounted(() => {
    if (typeof EventSource === 'undefined') return;
    events = new EventSource(PREVIEW_EVENTS_URL);
    events.addEventListener('message', () => {
      clearTimeout(timer);
      timer = setTimeout(callback, CHANGE_DEBOUNCE_MS);
    });
  });
  onBeforeUnmount(() => {
    clearTimeout(timer);
    events?.close();
  });
}
