import { readdir, readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import type { RenderTrace } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { expectedText, scanBarcode } from '../../scripts/lib/barcode-reader.mjs';
import { readSbpl, readZpl, type Bitmap } from '../../scripts/lib/label-data.mjs';
import { decodePng } from '../../packages/cli/src/lib/png.mjs';
import { listScanCases } from '../../scripts/lib/scan-cases.mjs';
import { barcodesOf } from '../../scripts/lib/scan-runner.mjs';

/** バーコードの読取試験（npm run scan-test）の部品。描いて読み取ることは、コマンドで確かめる。 */

const ROOT = fileURLToPath(new URL('../../', import.meta.url));
const BLACK = 0;
const WHITE = 255;

describe('プリンタの言語のデータの読み戻し', () => {
  it('SBPL の図形を、ラベルの大きさで切り取って読む', () => {
    // 幅10・高さ9ドット。横2バイト・縦2段。1行目の左端と10ドット目、9行目の左端が黒。
    const graphic = Buffer.alloc(32);
    graphic.set([0x80, 0x40], 0);
    graphic.set([0x80], 16);
    const head = '\x02\x1bA\x1bA100090010\x1bV0001\x1bH0001\x1bGB002002';
    const label = Buffer.concat([Buffer.from(head, 'latin1'), graphic, Buffer.from('\x1bQ1\x1bZ')]);
    const labels = readSbpl(Buffer.concat([label, label]));
    expect(labels).toHaveLength(2);
    const { width, height, pixels } = labels[0] as Bitmap;
    expect([width, height]).toEqual([10, 9]);
    const black = [...pixels].flatMap((value, index) => (value === BLACK ? [index] : []));
    expect(black).toEqual([0, 9, 80]);
  });

  it('ZPL の圧縮（繰り返し・残りを埋める・前の行と同じ）を戻す', () => {
    // 1行4バイト（8文字）。I は 3回、「,」は残りを 0、「!」は残りを F、「:」は前の行と同じ。
    const zpl =
      '^XA\n^PW32\n^LL5\n^LH0,0\n^FO0,0^GFA,12,12,4,IF,:80!^FS\n^FO0,3^GFA,8,8,4,M0F1,^FS\n^XZ\n';
    const [label] = readZpl(Buffer.from(zpl));
    const rows = Array.from({ length: 5 }, (_, y) =>
      [...(label?.pixels.subarray(y * 32, (y + 1) * 32) ?? [])]
        .map((value) => (value === BLACK ? '1' : '0'))
        .join(''),
    );
    const bits = (hex: string) => Number.parseInt(hex, 16).toString(2).padStart(32, '0');
    expect(rows).toEqual(['FFF00000', 'FFF00000', '80FFFFFF', '0000000F', '10000000'].map(bits));
  });

  it('途中で切れたデータを受け付けない', () => {
    expect(() => readSbpl(Buffer.from('\x1bA100090010\x1bGB002002\x00', 'latin1'))).toThrow('切れ');
    expect(() => readSbpl(Buffer.from('nothing'))).toThrow('ラベルがありません');
    const short = '^XA^PW32^LL2^FO0,0^GFA,8,8,4,FF,^FS^XZ';
    expect(() => readZpl(Buffer.from(short))).toThrow('長さ');
    expect(() => readZpl(Buffer.from('nothing'))).toThrow('ラベルがありません');
  });
});

describe('expectedText', () => {
  it('長さの決まっていない GS1 の項目の後だけに、区切りの文字を入れる', () => {
    expect(expectedText('gs1-128', '(01)04912345678904(10)0A(21)01(17)271231')).toBe(
      '0104912345678904100A\x1d2101\x1d17271231',
    );
    expect(expectedText('gs1-datamatrix', '(17)271231(10)A')).toBe('1727123110A');
  });

  it('GS1 でない値は、括弧も先頭のゼロもそのまま比べる', () => {
    expect(expectedText('code128', '(10)001')).toBe('(10)001');
    expect(expectedText('upca', '012345678905')).toBe('0012345678905');
  });
});

describe('scanBarcode', async () => {
  // 現品票のQRコード（承認済みの基準の画像）を使う。
  const png = await readFile(`${ROOT}samples/baselines/itemLabel-v2-batch/page-1.png`);
  const { width, height, pixels } = decodePng(png);
  const page = { width, height, pixels: pixels.filter((_, index) => index % 3 === 0) };
  const boundsMm = { x: 49, y: 10.5, width: 17.5, height: 17.5 };
  const qr = { symbology: 'qrcode' as const, text: 'TAG-261204-017', boundsMm };
  const scan = (image: Bitmap, barcode: Partial<typeof qr> = {}) =>
    scanBarcode(image, 150, { ...qr, ...barcode });

  it('元の値と同じなら ok、違えば読み取った値を返す', async () => {
    expect(await scan(page)).toEqual({ status: 'ok', expected: 'TAG-261204-017' });
    expect(await scan(page, { text: 'LOT-JP-261204-A' })).toMatchObject({
      status: 'mismatch',
      actual: expect.stringContaining('TAG-261204-017') as string,
    });
  });

  it('消えたバーコードを、読み取れないものとして区別する', async () => {
    const blank = { ...page, pixels: page.pixels.map(() => WHITE) };
    expect(await scan(blank)).toMatchObject({ status: 'unreadable' });
  });

  it('枠の外にある別のバーコードでは合格にしない', async () => {
    const beside = { ...boundsMm, x: 30, width: 15 };
    expect(await scan(page, { boundsMm: beside })).toMatchObject({ status: 'unreadable' });
  });

  it('読み取りに対応しない種類を、失敗と区別する', async () => {
    const barcode = { ...qr, symbology: 'japanpost' as const };
    expect(await scanBarcode(page, 150, barcode)).toMatchObject({ status: 'unsupported' });
  });
});

describe('試験の対象', () => {
  it('描けなかったバーコードを対象に残し、条件で隠したものと値のないものを除く', () => {
    const barcode = { type: 'barcode', symbology: 'code128' };
    const definition = {
      body: { children: [barcode, barcode, barcode, barcode, { type: 'text' }] },
    };
    const entry = (index: number, extra: object) => ({
      ...{ path: `/body/children/${index}`, type: 'barcode', page: 1, recordIndex: 0 },
      ...{ visible: true, displayText: 'A', boundsMm: { x: 0, y: 0, width: 1, height: 1 } },
      ...extra,
    });
    const hidden = { visible: false, displayText: undefined, boundsMm: undefined, value: 'B' };
    const entries = [
      entry(0, {}),
      entry(1, { ...hidden, hiddenReason: 'renderError' }),
      entry(2, { ...hidden, hiddenReason: 'when' }),
      entry(3, { displayText: '' }),
      entry(4, {}),
    ];
    const found = barcodesOf(definition, { entries } as unknown as RenderTrace);
    expect(found.map(({ text, boundsMm }) => [text, boundsMm !== undefined])).toEqual([
      ['A', true],
      ['B', false],
    ]);
  });

  it('バーコードのある帳票をすべて対象にし、得意先別ラベルはプリンタの言語も試験する', async () => {
    const cases = await listScanCases(ROOT);
    const names = cases.map(({ name }) => name);
    const labels = await readdir(`${ROOT}samples/labels`);
    const withBarcode = await Promise.all(
      labels.map(async (file) => {
        const text = await readFile(`${ROOT}samples/labels/${file}`, 'utf8');
        return text.includes('"symbology"') ? [file.replace('.json', '')] : [];
      }),
    );
    expect(names).toEqual(expect.arrayContaining(['bomList-v1-standard', ...withBarcode.flat()]));
    expect(names).not.toContain('estimate-v1-standard');
    const paperForms = cases.filter(({ isLabel }) => !isLabel).map(({ form }) => form);
    expect(
      paperForms.filter((form) => labels.some((file) => file.startsWith(`${form}-v`))),
    ).toEqual([]);
  });
});
