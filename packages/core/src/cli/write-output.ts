import { writeFile } from 'node:fs/promises';
import { errorReasonOf } from '../definition/unknown-value.js';

/**
 * コマンドの結果をファイルに書く。書けないとき（フォルダがない、書き込めないなど）は、例外とスタックトレースの
 * 代わりに、読んで分かる理由を返す。
 *
 * @returns 書けたら undefined、書けなければ理由
 * @example await writeOutputFile('out/worst.json', text) // 'out/worst.json を書き出せません（…）'（out がないとき）
 */
export async function writeOutputFile(file: string, text: string): Promise<string | undefined> {
  try {
    await writeFile(file, text);
    return undefined;
  } catch (error) {
    return `${file} を書き出せません。書き出すフォルダがあるか、書き込めるかを確かめてください（${errorReasonOf(error)}）`;
  }
}
