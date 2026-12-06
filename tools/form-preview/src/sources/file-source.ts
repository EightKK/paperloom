/**
 * 帳票定義などのファイルを読む先。開発サーバが見ているフォルダか、画面で開いたファイル。
 * どちらでも同じように扱えるよう、読み方だけをそろえる。
 */
export interface FileSource {
  /** 画面に出す名前（フォルダの場所など）。 */
  readonly name: string;
  /** ファイルを保存したときに知らせが来て、描き直せるか。 */
  readonly isLive: boolean;
  /** 置き場の中の JSON ファイル（区切りは /）。 */
  readonly files: readonly string[];
  /** JSON を読む。読めない・JSON でないときは例外にする。 */
  readJson(path: string): Promise<unknown>;
  /** 画像などを表示する URL。置き場にないときは undefined。 */
  assetUrl(path: string): string | undefined;
  /** 作った URL などを片付ける。 */
  dispose(): void;
}

/** 文字列を JSON として読む。Windows のエディタが付ける BOM は取り除く。 */
export function parseJsonText(text: string, path: string): unknown {
  try {
    return JSON.parse(text.replace(/^﻿/, ''));
  } catch (error) {
    const reason = error instanceof Error ? error.message : String(error);
    throw new Error(`${path} は JSON として読めません：${reason}`);
  }
}
