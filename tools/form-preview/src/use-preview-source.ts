import { onBeforeUnmount, onMounted, ref, shallowRef, type Ref, type ShallowRef } from 'vue';
import { readFileIndex, type FileIndex } from './forms/file-index.js';
import type { FileSource } from './sources/file-source.js';
import { createLocalSource } from './sources/local-source.js';
import { PREVIEW_CHANGE_EVENT } from './sources/preview-protocol.js';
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

  /** 開発サーバのフォルダを読む（読み直す）。表示中の帳票はそのまま残して描き直す。 */
  async function connectServer(): Promise<void> {
    const server = await connectServerSource();
    hasServer.value = server !== undefined;
    if (server !== undefined) await use(server);
    isLoading.value = false;
  }

  function openFiles(files: readonly File[]): Promise<void> {
    return use(createLocalSource(files));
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
 * 最後に頼んだ読み先の結果だけを使い、新しい読み先と古い索引を組み合わせない（FormCard の loadCount と同じ）。
 */
function createSourceSwitcher(state: SourceState): (next: FileSource) => Promise<void> {
  let loadCount = 0;
  let requested: FileSource | undefined;
  return async (next) => {
    const current = ++loadCount;
    requested = next;
    let nextIndex: FileIndex | undefined;
    let failure: string | undefined;
    try {
      nextIndex = await readFileIndex(next);
    } catch (cause) {
      failure = cause instanceof Error ? cause.message : String(cause);
    }
    if (current !== loadCount) {
      if (next !== state.source.value && next !== requested) next.dispose();
      return;
    }
    // 読み先と索引は、読み終わってから同時に切り替える。途中で読み先だけを変えると、表示中の帳票が
    // 古い索引のパスを新しい読み先から読もうとして失敗するため。
    if (state.source.value !== next) state.source.value?.dispose();
    state.source.value = next;
    if (nextIndex !== undefined) state.index.value = nextIndex;
    state.error.value = failure;
    state.revision.value += 1;
  };
}

/** 開発サーバから、置き場のファイルが変わった知らせを受ける。続けて来た知らせは1回にまとめる。 */
function onPreviewChange(callback: () => void): void {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const onChange = (): void => {
    clearTimeout(timer);
    timer = setTimeout(callback, CHANGE_DEBOUNCE_MS);
  };
  import.meta.hot?.on(PREVIEW_CHANGE_EVENT, onChange);
  onBeforeUnmount(() => {
    clearTimeout(timer);
    import.meta.hot?.off(PREVIEW_CHANGE_EVENT, onChange);
  });
}
