import { printDocument } from '@paperloom/vue';
import { ref, type Ref } from 'vue';
import { messageOf } from './api/http.js';

export interface PrintDialog {
  /** 印刷画面を開けなかった理由。開けたときは空の文字列。 */
  readonly printError: Ref<string>;
  /** 描いている帳票の印刷画面を開く。開けなくても例外にせず、理由を printError に出す。 */
  openPrintDialog(): Promise<void>;
}

/**
 * ブラウザの印刷画面を開き、開けなかった理由（すでに印刷中、待つあいだに帳票が変わったなど）を画面に出す。
 * ボタンから直接 printDocument を呼ぶと、例外を受け取る人がいない（unhandled rejection になる）ので、
 * 押しても何も起きないように見える。印刷のボタンがあるどの画面でも、これを使う。
 *
 * @example
 * const { printError, openPrintDialog } = usePrintDialog();
 * // <button @click="openPrintDialog()"> <p v-if="printError" role="alert">{{ printError }}</p>
 */
export function usePrintDialog(): PrintDialog {
  const printError = ref('');
  return {
    printError,
    async openPrintDialog() {
      try {
        await printDocument();
        printError.value = '';
      } catch (cause) {
        printError.value = messageOf(cause);
      }
    },
  };
}
