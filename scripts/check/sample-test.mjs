// 作例の帳票について、帳票定義から作った試験データ（行数の境界・長い文字・条件の分岐など）を描いて確かめる。
// 配布する CLI の sample-test を、作例の設定（samples/paperloom.config.json）で動かす。
//
// 使い方：npm run build && npm run sample-test -- [--only <帳票の id>]... [--seed <番号>] [--fonts <フォルダ>] [--out <フォルダ>]
// 前もって必要なもの：Java 21、Chrome、poppler、書体
// 終了コード：0 合格、1 不合格、2 引数の誤り、3 必要なものが足りない
import { fileURLToPath } from 'node:url';
import { main } from '../../packages/cli/src/main.mjs';
import { fontDirectoryOf } from '../lib/java-library.mjs';

const CONFIG = fileURLToPath(new URL('../../samples/paperloom.config.json', import.meta.url));

// 後から書いた引数が優先されるので、既定の設定を先に置く。
const defaults = ['--config', CONFIG, '--fonts', fontDirectoryOf(undefined)];
process.exitCode = await main(['sample-test', ...defaults, ...process.argv.slice(2)]);
