import {
  cpSync,
  existsSync,
  mkdirSync,
  readFileSync,
  rmSync,
  symlinkSync,
  writeFileSync,
} from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import type { RenderTrace } from '@paperloom/core';
import type { ChangePlan } from '@paperloom/testing';
import { describe, expect, it } from 'vitest';
import { loadSettings } from '../src/config.mjs';
import { compareWithBaseline } from '../src/lib/baseline-compare.mjs';
import { encodePng } from '../src/lib/color-image.mjs';
import { pageCountProblems } from '../src/lib/baseline-renderer.mjs';
import { approveCandidate, imageProblems, readBaseline } from '../src/lib/baselines.mjs';
import { decodePng } from '../src/lib/png.mjs';
import { foldersOverlap } from '../src/lib/folders.mjs';
import { createProject, runCli } from './project.js';

/** 検査と承認の仕組みが、誤って合格にしたり、承認済みの描画結果を失ったりしないこと。 */

const BASELINES = fileURLToPath(new URL('../../../samples/baselines/', import.meta.url));

/** 作例の承認済みの描画結果を、今の描画結果に見立てて写す。 */
function copyOf(name: string, renderers?: readonly RenderTrace['renderer'][]): string {
  const directory = join(createProject(), 'result');
  cpSync(join(BASELINES, name), directory, { recursive: true });
  if (renderers !== undefined) {
    editInfo(directory, (info) => {
      info.renderers = {
        traces: renderers,
        images: renderers.includes('java') ? 'java' : 'browser',
      };
    });
  }
  return directory;
}

function editInfo(directory: string, edit: (info: Record<string, any>) => void): void {
  const file = join(directory, 'baseline.json');
  const info = JSON.parse(readFileSync(file, 'utf8'));
  edit(info);
  writeFileSync(file, JSON.stringify(info));
}

async function compare(approved: string, current: string, plan?: ChangePlan) {
  const [before, after] = [await readBaseline(approved), await readBaseline(current)];
  if (before === undefined || after === undefined) throw new Error('描画結果がありません');
  return compareWithBaseline(before, after, plan);
}

const FLOW = 'deliveryNote-v1-short';
const PLAN: ChangePlan = {
  planVersion: 1,
  name: '見本',
  form: 'deliveryNote',
  fromVersion: 1,
  toVersion: 2,
  dataset: 'short',
  allow: [],
};

describe('出力先と、承認済みの描画結果のフォルダ', () => {
  it.each([
    ['同じ', 'approved', 'approved'],
    ['書き方だけが違う', 'approved', './forms/../approved/'],
    ['出力先が中にある', 'approved', 'approved/output'],
    ['出力先が外側にある', 'output/approved', 'output'],
  ])('重なる設定を、設定の誤りにする：%s', async (_name, baselines, output) => {
    createProject({ baselines, output });
    await expect(loadSettings({})).rejects.toThrow('重なっています');
  });

  it('--out で重ねたときも、描く前に終了コード 2 で止め、承認済みの描画結果を残す', async () => {
    const directory = createProject({ baselines: 'approved' });
    const approved = join(directory, 'approved', 'itemLabel-v2-batch');
    mkdirSync(approved, { recursive: true });
    writeFileSync(join(approved, 'baseline.json'), '{}');
    for (const command of [['verify'], ['render'], ['approve', '--all']]) {
      expect((await runCli(...command, '--out', 'approved')).exitCode).toBe(2);
    }
    expect(existsSync(join(approved, 'baseline.json'))).toBe(true);
  });

  it('名前が似ているだけのフォルダは、重なりとみなさない', async () => {
    createProject({ baselines: 'approved', output: 'approved-output' });
    await expect(loadSettings({})).resolves.toBeDefined();
  });

  it('リンクの先が同じフォルダも、重なりとみなす', async () => {
    const directory = createProject();
    mkdirSync(join(directory, 'approved'));
    // junction は、Windows でも管理者の権限なしに作れる。
    symlinkSync(join(directory, 'approved'), join(directory, 'link'), 'junction');
    const inside = join(directory, 'link', 'まだないフォルダ');
    expect(await foldersOverlap(join(directory, 'approved'), inside)).toBe(true);
  });

  it('diff で、同じフォルダどうしを比べて合格にしない', async () => {
    const directory = createProject();
    cpSync(join(BASELINES, FLOW), join(directory, 'approved', FLOW), { recursive: true });
    const folders = ['--baseline', 'approved', '--candidate', 'approved'];
    expect((await runCli('diff', ...folders)).exitCode).toBe(2);
  });
});

describe('ページ数の違い', () => {
  it('ブラウザだけで描いた流し込みの帳票で、ページの増減を不合格にする', async () => {
    const [one, two] = [copyOf(FLOW, ['browser']), copyOf(FLOW, ['browser'])];
    cpSync(join(two, 'page-1.png'), join(two, 'page-2.png'));
    editInfo(two, (info) => {
      info.pages = 2;
    });
    expect((await compare(one, one)).ok).toBe(true);
    expect(await compare(one, two)).toMatchObject({ ok: false });
    expect(await compare(two, one)).toMatchObject({ ok: false });
    expect((await compare(one, two, { ...PLAN, allowPageCountChange: true })).ok).toBe(true);
  });

  it('ブラウザと Java のページ数が違えば知らせる', () => {
    const browser = { renderer: 'ブラウザ', pages: 2 };
    expect(pageCountProblems([browser, { renderer: 'Java', pages: 2 }])).toEqual([]);
    expect(pageCountProblems([browser])).toEqual([]);
    expect(pageCountProblems([browser, { renderer: 'Java', pages: 1 }])).toEqual([
      'ページ数が、描画によって違います：ブラウザ 2・Java 1',
    ]);
  });
});

describe('承認', () => {
  const NAME = 'itemLabel-v2-batch';
  const problemsOf = async (directory: string) => {
    const baseline = await readBaseline(directory);
    return baseline === undefined ? [] : imageProblems(baseline);
  };

  it('ページの画像がそろった候補だけを受け付ける', async () => {
    const directory = copyOf(NAME);
    expect(await problemsOf(directory)).toEqual([]);
    const image = join(directory, 'page-2.png');
    const content = readFileSync(image);
    writeFileSync(image, content.subarray(0, content.length / 2));
    expect(await problemsOf(directory)).toHaveLength(1);
    rmSync(image);
    expect(await problemsOf(directory)).toHaveLength(1);
  });

  it('ページ数が記録と違う候補を受け付けない', async () => {
    const directory = copyOf(NAME);
    editInfo(directory, (info) => {
      info.pages -= 1;
    });
    expect((await problemsOf(directory)).join()).toContain('ページ数');
  });

  it('途中で失敗したら、前の基準をそのまま残す', async () => {
    const [candidate, approved] = [copyOf(NAME), copyOf(NAME)];
    const before = readFileSync(join(approved, 'baseline.json'), 'utf8');
    // ファイルの名前のフォルダは、ファイルとして写せない。
    rmSync(join(candidate, 'page-1.png'));
    mkdirSync(join(candidate, 'page-1.png'));
    await expect(approveCandidate(candidate, approved)).rejects.toThrow();
    expect(readFileSync(join(approved, 'baseline.json'), 'utf8')).toBe(before);
    expect(existsSync(join(approved, 'page-1.png'))).toBe(true);
  });

  it('候補と基準が同じフォルダなら、消さずに止める', async () => {
    const directory = copyOf(NAME);
    await expect(approveCandidate(directory, directory)).rejects.toThrow('重なっています');
    expect(existsSync(join(directory, 'baseline.json'))).toBe(true);
  });
});

describe('表のまとめの見出しと、横に結合したセル', () => {
  it.each([
    ['横に結合したセル', '/mergedCells/'],
    ['まとめの見出し', '/headerGroups/'],
  ])('描いた文字の違いを、ブラウザと Java のどちらの記録でも見つける：%s', async (_name, part) => {
    const approved = copyOf('monthlyStockList-v1-standard');
    for (const renderer of ['browser', 'java']) {
      const current = copyOf('monthlyStockList-v1-standard');
      const file = join(current, `${renderer}.trace.json`);
      const trace = JSON.parse(readFileSync(file, 'utf8')) as RenderTrace;
      const index = trace.entries.findIndex(({ path }) => path.includes(part));
      expect(index).toBeGreaterThanOrEqual(0);
      const entries = trace.entries.map((entry, at) =>
        at === index ? { ...entry, displayText: '999' } : entry,
      );
      writeFileSync(file, JSON.stringify({ ...trace, entries }));
      const { ok, findings } = await compare(approved, current);
      expect(ok).toBe(false);
      expect(findings).toMatchObject([{ source: renderer, attribute: 'text', count: 1 }]);
    }
  });
});

describe('変更許可と、画像の比較', () => {
  const NAME = 'itemLabel-v2-batch';

  /** 部品の印字した文字か、部品の範囲の見た目を変えた描画結果。 */
  async function changed({ rewords }: { readonly rewords: boolean }) {
    const directory = copyOf(NAME, ['browser']);
    const file = join(directory, 'browser.trace.json');
    const trace = JSON.parse(readFileSync(file, 'utf8')) as RenderTrace;
    const target = trace.entries.find(
      ({ page, displayText, boundsMm }) => page === 1 && displayText && boundsMm,
    );
    if (!target?.boundsMm) throw new Error('文字の部品がありません');
    if (rewords) {
      const entries = trace.entries.map((entry) =>
        entry === target ? { ...entry, displayText: '変更後' } : entry,
      );
      writeFileSync(file, JSON.stringify({ ...trace, entries }));
    }
    const image = decodePng(readFileSync(join(directory, 'page-1.png')));
    const { x, y, width, height } = target.boundsMm;
    const pixelOf = (mm: number) => Math.round((mm * 150) / 25.4);
    const middle = pixelOf(y + height / 2) * image.width + pixelOf(x + width / 2);
    image.pixels.set([255, 0, 0], middle * 3);
    writeFileSync(join(directory, 'page-1.png'), encodePng(image));
    const { componentId: id, path } = target;
    const part = id === undefined ? { path } : { id };
    const plan = {
      ...PLAN,
      allow: [{ operation: 'change' as const, ...part, attributes: ['text' as const] }],
    };
    return compare(copyOf(NAME, ['browser']), directory, plan);
  }

  it('ブラウザだけで描いた固定配置の帳票で、許した文字の変更を合格にする', async () => {
    expect(await changed({ rewords: true })).toMatchObject({ ok: true, images: [] });
  });

  it('使わなかった許可の範囲で、見た目だけが変われば不合格にする', async () => {
    const { ok, images, notes } = await changed({ rewords: false });
    expect(ok).toBe(false);
    expect(images).toMatchObject([{ page: 1, kind: 'image' }]);
    expect(notes.join()).toContain('使わなかった許可');
  });
});
