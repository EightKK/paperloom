// CLI の名前・版と、同梱したファイル（画面・JAR・書体の取得用のファイル）の場所。
// ビルドでは全体を dist/paperloom.mjs の1つにまとめる。src と dist のどちらから見ても同じ場所になるように、
// このファイルは src の直下に置く。
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const PACKAGE_DIRECTORY = join(dirname(fileURLToPath(import.meta.url)), '..');
const RESOURCES = join(PACKAGE_DIRECTORY, 'dist');

/** @type {{ name: string, version: string }} */
const manifest = JSON.parse(readFileSync(join(PACKAGE_DIRECTORY, 'package.json'), 'utf8'));

/** 結果の JSON に入れる、CLI の名前と版。 */
export const TOOL = Object.freeze({ name: manifest.name, version: manifest.version });

/** 帳票を描く画面と、プレビューの画面（render.html・preview.html）。 */
export const WEB_DIRECTORY = join(RESOURCES, 'web');

/** 同梱した Java のライブラリ。manifest.json に、版とファイルごとの SHA-256 がある。 */
export const JAVA_DIRECTORY = join(RESOURCES, 'java');

/** 書体（TTF）を取得するスクリプトと、ファイル名・ハッシュの一覧。 */
export const FONT_TOOLS_DIRECTORY = join(RESOURCES, 'fonts');
