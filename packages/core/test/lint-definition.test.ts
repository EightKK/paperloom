import { describe, expect, it } from 'vitest';
import { lintDefinition, type LintOptions } from '../src/index.js';
import { copy, fixedRowsDefinition, flowDefinition, labelDefinition } from './fixtures.js';
import { validDefinitionOf } from './helpers.js';

/**
 * 点検（lint）。labelDefinition（70×40mm、text・code128・line）を書き換えて確かめる。
 * fixture の code128 は左端から 2mm で余白が足りないので、5mm に動かしたものを基にする。
 */
function lint(mutate: (definition: Record<string, any>) => void, options: LintOptions = {}) {
  const definition = copy(labelDefinition) as Record<string, any>;
  definition.body.children[1].xMm = 5;
  mutate(definition);
  return lintDefinition(validDefinitionOf(definition), options).map(({ code, path }) => ({
    code,
    path,
  }));
}

describe('lintDefinition', () => {
  it('問題のない定義は何も知らせない', () => {
    expect(lint(() => undefined)).toEqual([]);
  });

  it('小さい文字と、縮小の下限（省略すると 5pt）を知らせる', () => {
    expect(
      lint((definition) => {
        Object.assign(definition.body.children[0], { fontPt: 5.5, fit: 'shrink' });
      }),
    ).toEqual([
      { code: 'lint.small_font', path: '/body/children/0/fontPt' },
      { code: 'lint.small_font', path: '/body/children/0/minFontPt' },
    ]);
    expect(
      lint((definition) => (definition.body.children[0].fontPt = 5.5), { minFontPt: 5 }),
    ).toEqual([]);
  });

  it.each(['qrcode', 'pdf417', 'japanpost'])(
    '文字を添えないバーコード（%s）の textFontPt は、描かないので知らせない',
    (symbology) => {
      const small = { symbology, showText: true, textFontPt: 5 };
      expect(
        lint((definition) => Object.assign(definition.body.children[1], small)).filter(
          ({ code }) => code === 'lint.small_font',
        ),
      ).toEqual([]);
      const definition = copy(flowDefinition) as Record<string, any>;
      definition.body.children[1].columns[0].barcode = small;
      const issues = lintDefinition(validDefinitionOf(definition));
      expect(issues.filter(({ code }) => code === 'lint.small_font')).toEqual([]);
    },
  );

  it('dpi を渡すと、moduleMm がない・ドットの整数倍でないバーコードを知らせる', () => {
    expect(lint(() => undefined, { dpi: 203 })).toEqual([
      { code: 'lint.barcode_module', path: '/body/children/1' },
    ]);
    expect(
      lint((definition) => (definition.body.children[1].moduleMm = 0.375), { dpi: 203 }),
    ).toEqual([]);
    expect(
      lint((definition) => (definition.body.children[1].moduleMm = 0.333), { dpi: 305 }),
    ).toEqual([]);
    expect(
      lint((definition) => (definition.body.children[1].moduleMm = 0.3), { dpi: 203 }),
    ).toEqual([{ code: 'lint.barcode_module', path: '/body/children/1/moduleMm' }]);
  });

  it('moduleMm の直し方は、1ドットより細いときは1ドットの幅だけを、それ以外は前後の幅を示す', () => {
    const messageOf = (moduleMm: number): string => {
      const definition = copy(labelDefinition) as Record<string, any>;
      definition.body.children[1].moduleMm = moduleMm;
      const issues = lintDefinition(validDefinitionOf(definition), { dpi: 203 });
      return issues.find(({ code }) => code === 'lint.barcode_module')?.message ?? '';
    };
    expect(messageOf(0.06)).toContain('0.125mm にしてください');
    expect(messageOf(0.06)).not.toContain('0.125mm か');
    expect(messageOf(0.3)).toContain('0.250mm か 0.375mm にしてください');
  });

  it('枠いっぱいの1次元バーコードの左右に、2.5mm の余白がないと知らせる', () => {
    expect(lint((definition) => (definition.body.children[1].xMm = 1))).toEqual([
      { code: 'lint.quiet_zone', path: '/body/children/1' },
    ]);
    // 隣の文字が、縦に重なって近い。
    expect(
      lint((definition) => {
        definition.body.children.push({
          type: 'text',
          text: '注',
          xMm: 53,
          yMm: 12,
          widthMm: 5,
          heightMm: 4,
        });
      }),
    ).toEqual([{ code: 'lint.quiet_zone', path: '/body/children/1' }]);
    // moduleMm なら枠の中で中央に置くので、枠の端は確かめない。
    expect(
      lint((definition) => Object.assign(definition.body.children[1], { xMm: 1, moduleMm: 0.25 })),
    ).toEqual([]);
  });

  it('白黒のプリンタでは、色のついた文字・塗り・行の書式を知らせる（灰色はよい）', () => {
    expect(
      lint(
        (definition) => {
          definition.body.children[0].color = '#c62828';
          definition.body.children.push({
            type: 'rect',
            xMm: 0,
            yMm: 0,
            widthMm: 5,
            heightMm: 5,
            fill: '#808080',
          });
        },
        { isMonochrome: true },
      ),
    ).toEqual([{ code: 'lint.color_on_monochrome', path: '/body/children/0/color' }]);
  });

  it('白黒のプリンタでは、表の列の色・桁枠の線の色・ページ番号の色も知らせる', () => {
    expect(
      lintFlow(
        (definition) => {
          Object.assign(definition.body.children[1].columns[0], {
            color: '#1565c0',
            backgroundColor: '#fff3e0',
          });
          definition.pagination.pageNumber.color = '#c62828';
        },
        { isMonochrome: true },
      ),
    ).toEqual([
      { code: 'lint.color_on_monochrome', path: '/body/children/1/columns/0/color' },
      { code: 'lint.color_on_monochrome', path: '/body/children/1/columns/0/backgroundColor' },
      { code: 'lint.color_on_monochrome', path: '/pagination/pageNumber/color' },
    ]);
    expect(
      lint(
        (definition) => {
          definition.body.children[0].cells = { count: 7, lineMm: 0.2, lineColor: '#c62828' };
        },
        { isMonochrome: true },
      ),
    ).toEqual([{ code: 'lint.color_on_monochrome', path: '/body/children/0/cells/lineColor' }]);
  });

  it('fixedTable の列は縮小する（省略すると shrink）ので、縮小の下限（5pt）を知らせる。clip の列は知らせない', () => {
    expect(
      lintFixedRows((definition) => {
        definition.body.children[1].columns[1].fit = 'clip';
      }),
    ).toEqual([{ code: 'lint.small_font', path: '/body/children/1/columns/0/fit' }]);
    expect(lintFixedRows(() => undefined, { minFontPt: 5 })).toEqual([]);
  });

  it('表の列のバーコードの文字・ページ番号・透かしの文字の大きさも知らせる', () => {
    expect(
      lintFlow((definition) => {
        definition.body.children[1].columns[0].barcode = {
          symbology: 'code128',
          showText: true,
          textFontPt: 5,
        };
        definition.pagination.pageNumber.fontPt = 5;
      }),
    ).toEqual([
      { code: 'lint.small_font', path: '/body/children/1/columns/0/barcode/textFontPt' },
      { code: 'lint.small_font', path: '/pagination/pageNumber/fontPt' },
    ]);
    expect(lint((definition) => (definition.watermark = { text: '控', fontPt: 4 }))).toEqual([
      { code: 'lint.small_font', path: '/watermark/fontPt' },
    ]);
  });

  it('縮小の下限が文字の大きさより大きいときは、文字の大きさまでしか縮めないので、その大きさで比べる', () => {
    expect(
      lint((definition) => {
        Object.assign(definition.body.children[0], { fontPt: 8, minFontPt: 20, fit: 'shrink' });
      }),
    ).toEqual([]);
  });

  it('180度回したバーコードも横向きなので、左右の余白を確かめる（90・270度は確かめない）', () => {
    expect(
      lint((definition) => Object.assign(definition.body.children[1], { xMm: 1, rotateDeg: 180 })),
    ).toEqual([{ code: 'lint.quiet_zone', path: '/body/children/1' }]);
    expect(
      lint((definition) =>
        Object.assign(definition.body.children[1], {
          xMm: 1,
          rotateDeg: 90,
          widthMm: 10,
          heightMm: 25,
        }),
      ),
    ).toEqual([]);
  });
});

function lintFlow(mutate: (definition: Record<string, any>) => void, options: LintOptions = {}) {
  const definition = copy(flowDefinition) as Record<string, any>;
  mutate(definition);
  return lintDefinition(validDefinitionOf(definition), options).map(({ code, path }) => ({
    code,
    path,
  }));
}

/** fixedRows の帳票の box に、2列の fixedTable を置いたもの。 */
function lintFixedRows(
  mutate: (definition: Record<string, any>) => void,
  options: LintOptions = {},
) {
  const definition = copy(fixedRowsDefinition) as Record<string, any>;
  mutate(definition);
  return lintDefinition(validDefinitionOf(definition), options).map(({ code, path }) => ({
    code,
    path,
  }));
}
