import { execFileSync } from 'node:child_process';
import { access, mkdir, mkdtemp, readdir, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { crc32, deflateSync } from 'node:zlib';
import { changePlanSchema } from '@paperloom/testing';
import type { FormDefinition, RenderTrace } from '@paperloom/core';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import catalog from '../../samples/catalog.json' with { type: 'json' };
import {
  approveCandidate,
  conditionProblems,
  readBaseline,
  unlistedBaselines,
  writeBaseline,
} from '../../packages/cli/src/lib/baselines.mjs';
import { extractBaselines, listBaselineUpdates } from '../../scripts/lib/baseline-updates.mjs';
import { encodePng } from '../../packages/cli/src/lib/color-image.mjs';
import { findUnexpectedDifferences } from '../../packages/cli/src/lib/masked-compare.mjs';
import { decodePng } from '../../packages/cli/src/lib/png.mjs';

/** 承認済みの基準（npm run baseline）の読み書きと、ページ画像の比べ方。描くことは npm run baseline で確かめる。 */

const conditions = { data: 'd', images: { 'images/a.png': 'a' }, fonts: 'f', dpi: 150 };
const trace: RenderTrace = {
  traceVersion: 1,
  renderer: 'java',
  formId: 'label',
  formVersion: 1,
  jobIndex: 0,
  includesValues: true,
  pageCount: 1,
  pageBreaks: [],
  entries: [
    { path: '/body', type: 'box', page: 1, recordIndex: 0, visible: true },
    { path: '/body/children/0', type: 'text', page: 1, recordIndex: 0, visible: true },
  ],
};

describe('基準の読み書き', () => {
  let directory = '';
  beforeEach(async () => {
    directory = await mkdtemp(join(tmpdir(), 'baselines-'));
    const info = {
      form: 'label',
      version: 1,
      dataset: 'standard',
      paper: { widthMm: 70, heightMm: 40, marginMm: 0 },
      pages: 1,
      conditions,
      environment: { chrome: '1', java: '21', poppler: '24' },
    };
    await writeBaseline(directory, info, { id: 'label' } as FormDefinition, [trace]);
  });
  afterEach(() => rm(directory, { recursive: true, force: true }));

  it('書いたものを読み戻せる。記録は、描いたもの1件を1行にする', async () => {
    const baseline = await readBaseline(directory);
    expect(baseline).toMatchObject({ definition: { id: 'label' }, traces: [trace] });
    const lines = (await readFile(join(directory, 'java.trace.json'), 'utf8')).split('\n');
    expect(lines.filter((line) => line.startsWith('{"path"'))).toHaveLength(2);
  });

  it('基準がなければ undefined を返し、空の基準とはみなさない', async () => {
    expect(await readBaseline(join(directory, 'nothing'))).toBeUndefined();
  });

  it('承認した後に書き換えた定義を受け付けない', async () => {
    await writeFile(join(directory, 'definition.json'), '{"id":"other"}\n');
    await expect(readBaseline(directory)).rejects.toThrow('承認したものと違います');
  });

  it('承認では、基準に要るファイルだけを写し、前の基準を残さない', async () => {
    const approved = join(await mkdtemp(join(tmpdir(), 'baselines-approved-')), 'label');
    await writeFile(join(directory, 'page-2.png'), '');
    await approveCandidate(directory, approved);
    await rm(join(directory, 'page-2.png'));
    for (const name of ['page-1.png', 'page-1-diff.png', 'java.pdf']) {
      await writeFile(join(directory, name), '');
    }
    await approveCandidate(directory, approved);
    expect((await readdir(approved)).sort()).toEqual([
      'baseline.json',
      'definition.json',
      'java.trace.json',
      'page-1.png',
    ]);
    // 入れ替えに使ったフォルダを残さない。
    expect(await readdir(join(approved, '..'))).toEqual(['label']);
    await rm(join(approved, '..'), { recursive: true });
  });
});

describe('git にある基準', () => {
  let root = '';
  const git = (...args: string[]) =>
    execFileSync('git', ['-c', 'user.name=t', '-c', 'user.email=t@example.com', ...args], {
      cwd: root,
      stdio: 'pipe',
    });
  beforeEach(async () => {
    root = await mkdtemp(join(tmpdir(), 'baselines-git-'));
    git('init', '--quiet');
    await mkdir(join(root, 'samples/baselines/a'), { recursive: true });
    await writeFile(join(root, 'samples/baselines/a/baseline.json'), 'approved');
    git('add', '.');
    git('-c', 'commit.gpgsign=false', 'commit', '--quiet', '-m', 'test');
  });
  afterEach(() => rm(root, { recursive: true, force: true }));

  it('作業中の変更ではなく、参照にある基準を取り出す', async () => {
    const file = join(root, 'samples/baselines/a/baseline.json');
    await writeFile(file, 'edited');
    const directory = await extractBaselines(root, 'HEAD', join(root, 'output/.base'));
    expect(await readFile(join(directory, 'a/baseline.json'), 'utf8')).toBe('approved');
    expect(await readFile(file, 'utf8')).toBe('edited');
  });

  it('ない参照と、オプションに見える参照を受け付けない', async () => {
    const out = join(root, 'output/.base');
    await expect(extractBaselines(root, 'nothing', out)).rejects.toThrow('git');
    await expect(extractBaselines(root, '--output=x', out)).rejects.toThrow('git');
    await expect(access(join(root, 'x'))).rejects.toThrow();
  });

  it('更新された基準を、組ごとに追加・変更・削除に分けて一覧にする', async () => {
    const at = (path: string) => join(root, 'samples/baselines', path);
    const write = async (path: string) => {
      await mkdir(join(at(path), '..'), { recursive: true });
      await writeFile(at(path), path);
    };
    const commit = () => {
      git('add', '-A');
      git('-c', 'commit.gpgsign=false', 'commit', '--quiet', '-m', 'test');
    };
    await write('removed/baseline.json');
    await write('same/baseline.json');
    commit();
    expect(listBaselineUpdates(root, 'HEAD')).toEqual([]);
    await rm(at('removed'), { recursive: true });
    await write('new/baseline.json');
    await write('new/page-1.png');
    // 既存の基準にページが増えただけのものは、組の追加ではない。
    await write('a/page-2.png');
    await writeFile(join(root, 'other.txt'), '');
    commit();
    expect(listBaselineUpdates(root, 'HEAD^1')).toEqual([
      { name: 'a', kind: '変更' },
      { name: 'new', kind: '追加' },
      { name: 'removed', kind: '削除' },
    ]);
    expect(() => listBaselineUpdates(root, 'nothing')).toThrow('git diff');
    expect(await unlistedBaselines(at(''), ['a', 'same'])).toEqual(['new']);
    expect(await unlistedBaselines(join(root, 'nothing'), [])).toEqual([]);
  });
});

describe('conditionProblems', () => {
  it('データ・画像・書体・解像度の違いを知らせる', () => {
    expect(conditionProblems(conditions, conditions)).toEqual([]);
    const other = { data: 'x', images: { 'images/b.png': 'b' }, fonts: 'x', dpi: 300 };
    expect(conditionProblems(conditions, other)).toHaveLength(5);
  });
});

/** すべての画素が白の画像に、指定した画素だけ色を付ける。 */
function imageOf(width: number, height: number, marks: readonly [number, number][] = []) {
  const pixels = new Uint8Array(width * height * 3).fill(255);
  for (const [x, y] of marks) pixels.set([200, 10, 30], (y * width + x) * 3);
  return { width, height, pixels };
}

describe('decodePng', () => {
  it('書いた画像を読み戻せる', () => {
    const image = imageOf(4, 3, [
      [1, 1],
      [3, 2],
    ]);
    expect(decodePng(encodePng(image))).toEqual(image);
  });

  it('5種類のフィルターを元に戻す', () => {
    // 幅2・高さ5。行ごとにフィルター 0〜4 を使い、左・上・左上との差で書く。期待値は PNG の仕様から手で計算した。
    const rows = [
      [0, 10, 20, 30, 40, 50, 60],
      [1, 1, 2, 3, 4, 5, 6],
      [2, 1, 1, 1, 255, 255, 255],
      [3, 10, 10, 10, 10, 10, 10],
      [4, 5, 5, 5, 5, 5, 5],
    ];
    const expected = [
      [10, 20, 30, 40, 50, 60],
      [1, 2, 3, 5, 7, 9],
      [2, 3, 4, 4, 6, 8],
      [11, 11, 12, 17, 18, 20],
      [16, 16, 17, 22, 23, 25],
    ];
    const { pixels } = decodePng(pngOf(2, 5, Buffer.from(rows.flat())));
    expect([...pixels]).toEqual(expected.flat());
  });

  it('PNG でないものと、画素の足りないものを受け付けない', () => {
    expect(() => decodePng(Buffer.from('not a png'))).toThrow('PNG ではありません');
    expect(() => decodePng(pngOf(2, 5, Buffer.alloc(7)))).toThrow('画素が足りません');
  });
});

function pngOf(width: number, height: number, raw: Buffer): Buffer {
  const chunk = (type: string, data: Buffer) => {
    const body = Buffer.concat([Buffer.from(type, 'latin1'), data]);
    const [length, check] = [Buffer.alloc(4), Buffer.alloc(4)];
    length.writeUInt32BE(data.length);
    check.writeUInt32BE(crc32(body));
    return Buffer.concat([length, body, check]);
  };
  const header = Buffer.from([0, 0, 0, width, 0, 0, 0, height, 8, 2, 0, 0, 0]);
  const signature = encodePng(imageOf(1, 1)).subarray(0, 8);
  const chunks = [chunk('IHDR', header), chunk('IDAT', deflateSync(raw))];
  return Buffer.concat([signature, ...chunks, chunk('IEND', Buffer.alloc(0))]);
}

describe('findUnexpectedDifferences', () => {
  /** 1画素が 1mm になる解像度。 */
  const DPI = 25.4;
  const region = (x: number, y: number, width: number, height: number) => ({
    page: 1,
    boundsMm: { x, y, width, height },
  });
  const before = imageOf(20, 20);
  const after = imageOf(20, 20, [
    [5, 5],
    [15, 15],
  ]);

  it('変えてよい範囲の外の違いだけを返す', () => {
    const allowed = [region(4, 4, 3, 3)];
    const areas = findUnexpectedDifferences(before, after, DPI, { allowed, protectedRegions: [] });
    expect(areas).toMatchObject([{ x: 15, y: 15, width: 1, height: 1 }]);
  });

  it('保護した部品の範囲は、変えてよい範囲と重なっていても比べる', () => {
    const areas = findUnexpectedDifferences(before, after, DPI, {
      allowed: [region(0, 0, 20, 20)],
      protectedRegions: [region(5, 5, 1, 1)],
    });
    expect(areas).toMatchObject([{ x: 5, y: 5 }]);
  });

  it('用紙の外へ出る範囲も扱える', () => {
    const allowed = [region(-5, -5, 40, 40)];
    expect(
      findUnexpectedDifferences(before, after, DPI, { allowed, protectedRegions: [] }),
    ).toEqual([]);
  });
});

describe('作例の変更許可ファイル（samples/changes）', async () => {
  const directory = new URL('../../samples/changes/', import.meta.url);
  const names = await readdir(directory);

  it.each(names)('%s は形が正しく、一覧にある版とデータを指す', async (name) => {
    const plan = changePlanSchema.parse(
      JSON.parse(await readFile(new URL(name, directory), 'utf8')),
    );
    const form = catalog.forms.find(({ id }) => id === plan.form);
    const versions = form?.versions.map(({ version }) => version);
    expect(versions).toEqual(expect.arrayContaining([plan.fromVersion, plan.toVersion]));
    expect(form?.datasets.map(({ id }) => id)).toContain(plan.dataset);
  });
});
