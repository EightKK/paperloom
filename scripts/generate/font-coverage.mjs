// 書体ごとの描ける文字の表（印字データの検証 data.unsupported_character が使う）を作り直す。
// 使い方：npm run font-coverage（書体や @fontsource を上げたら実行する。古いままだと test/consistency/font-coverage.test.ts が失敗する）
// TTF は環境変数 PAPERLOOM_FONTS のフォルダ、なければ fonts から読む（packages/pdfbox/scripts/download-fonts.sh で取得）。
import { writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  buildFontCoverage,
  formatJson,
  formatTypeScriptModule,
  JAVA_OUTPUT,
  TS_OUTPUT,
} from '../lib/font-coverage.mjs';

const fontsDirectory =
  process.env.PAPERLOOM_FONTS ?? join(fileURLToPath(new URL('../../', import.meta.url)), 'fonts');
const coverage = await buildFontCoverage(fontsDirectory);
await writeFile(TS_OUTPUT, formatTypeScriptModule(coverage));
await writeFile(JAVA_OUTPUT, formatJson(coverage));
console.log(
  `packages/core/…/font-coverage-data.ts と packages/pdfbox/…/font-coverage.json を書き出しました（文字の集まり ${Object.keys(coverage.sets).length} 種類）`,
);
