import { readFileSync } from 'node:fs';
import bwipjs from 'bwip-js';
import { describe, expect, it } from 'vitest';
import { findBarcodeProblem, renderBarcode } from '../src/index.js';

/**
 * 郵便のカスタマバーコード（japanpost）。test/parity/japanpost.json のバーの形（Java の JapanPost の出力）と、
 * core が描く SVG のバーの形が同じであることを確かめる。また、bwip-js の japanpost がチェックディジットを
 * 誤らない値では、bwip-js の japanpost と同じ SVG になる（大きさ・モジュールの数が変わらない）ことを確かめる。
 */
interface JapanPostParity {
  readonly cases: readonly { value: string; bars: string }[];
}

const parity = JSON.parse(
  readFileSync(new URL('../../../test/parity/japanpost.json', import.meta.url), 'utf8'),
) as JapanPostParity;

/** チェックディジットの3本のバーの位置（スタートの2本と、データ20文字の60本の後ろ）。 */
const CHECK_BARS = { start: 62, end: 65 } as const;

/**
 * SVG の線（M x 下端 L x 上端）を F（上下）・A（上だけ）・D（下だけ）・T（タイミングバー）にする。
 * 線の端が viewBox の上端（0）・下端（高さ）に届いているかで、バーの形を決める。
 */
function barsOf(svg: string): string {
  const height = Number(/viewBox="0 0 \S+ (\S+)"/.exec(svg)?.[1]);
  return [...svg.matchAll(/M([\d.]+) ([\d.]+)L[\d.]+ ([\d.]+)/g)]
    .map(([, , from = '', to = '']) => {
      const [top, bottom] = [
        Math.min(Number(from), Number(to)),
        Math.max(Number(from), Number(to)),
      ];
      if (top === 0) return bottom === height ? 'F' : 'A';
      return bottom === height ? 'D' : 'T';
    })
    .join('');
}

/** SVG の線の横の位置。 */
function xsOf(svg: string): string[] {
  return [...svg.matchAll(/M([\d.]+) /g)].map(([, x = '']) => x);
}

function svgOf(value: string): string {
  const result = renderBarcode({ symbology: 'japanpost', value });
  if (!result.ok) throw new Error(result.message);
  return result.svg;
}

/**
 * bwip-js の japanpost が描く SVG（renderBarcode と同じ設定で、枠いっぱいに引き伸ばす印を付けたもの）。
 * bwip-js が描けない値は undefined。
 */
function bwipSvgOf(value: string): string | undefined {
  let svg: string;
  try {
    svg = bwipjs.toSVG({
      bcid: 'japanpost',
      text: value,
      scale: 1,
      includetext: false,
      paddingwidth: 0,
      paddingheight: 0,
    });
  } catch {
    return undefined;
  }
  return svg.replace('<svg ', '<svg preserveAspectRatio="none" ');
}

/** 郵便番号と住所表示番号らしい値を、決まった順に作る（毎回同じ値で確かめる）。 */
function sampleValues(count: number): string[] {
  let seed = 7;
  const next = (limit: number) => {
    seed = (seed * 1103515245 + 12345) % 2147483648;
    // 線形合同法の下の桁は周期が短いので、上の桁を使う。
    return Math.floor(seed / 65536) % limit;
  };
  const characters = '0123456789-0123456789-ABCDEFGHIJKLMNOPQRSTUVWXYZ';
  return Array.from({ length: count }, () => {
    const postal = Array.from({ length: 7 }, () => String(next(10))).join('');
    const rest = Array.from({ length: next(10) }, () => characters[next(characters.length)]);
    return `${postal}${rest.join('')}`;
  });
}

describe('カスタマバーコードのバー（Java と同じ結果）', () => {
  it.each(parity.cases)('$value', ({ value, bars }) => {
    expect(barsOf(svgOf(value))).toBe(bars);
  });

  it('合計が19の倍数のときのチェックディジットは 0（bwip-js はここにスタートコードを描く）', () => {
    // 1050011-3-5-8 は作例（長3封筒）の値。
    const bars = barsOf(svgOf('1050011-3-5-8'));
    expect(bars.slice(CHECK_BARS.start, CHECK_BARS.end)).toBe('FTT');
  });
});

describe('カスタマバーコードの SVG（bwip-js の japanpost と同じ形）', () => {
  it.each(sampleValues(300))('%s', (value) => {
    const expected = bwipSvgOf(value);
    if (expected === undefined) {
      // 長すぎる値は、bwip-js と同じく描かない。
      expect(renderBarcode({ symbology: 'japanpost', value }).ok).toBe(false);
      return;
    }
    const actual = svgOf(value);
    const [ours, theirs] = [barsOf(actual), barsOf(expected)];
    // チェックディジットのほかは、バーも位置・幅・高さも同じ。
    expect(ours.length).toBe(67);
    expect(ours.slice(0, CHECK_BARS.start)).toBe(theirs.slice(0, CHECK_BARS.start));
    expect(ours.slice(CHECK_BARS.end)).toBe(theirs.slice(CHECK_BARS.end));
    if (ours === theirs) {
      expect(actual).toBe(expected);
    } else {
      // 違ってよいのは、bwip-js がチェックディジットを誤る場合（合計が19の倍数で、正しくは 0）だけ。
      // bwip-js はそこにスタートコード（FD）と短いバーを描く。バーの位置・幅と、SVG のほかの部分は同じ。
      expect(ours.slice(CHECK_BARS.start, CHECK_BARS.end)).toBe('FTT');
      expect(theirs.slice(CHECK_BARS.start, CHECK_BARS.start + 2)).toBe('FD');
      expect(xsOf(actual)).toEqual(xsOf(expected));
      expect(actual.replace(/ d="[^"]*"/, '')).toBe(expected.replace(/ d="[^"]*"/, ''));
    }
  });

  it('色を指定すると、バーをその色で描く', () => {
    const result = renderBarcode({
      symbology: 'japanpost',
      value: '1050011-3-5-8',
      color: '#C62828',
    });
    expect(result.ok && result.svg).toContain('stroke="#c62828"');
  });
});

describe('カスタマバーコードにできない値', () => {
  it.each([
    ['小文字', '1050011-a'],
    ['使えない記号', '1050011 3'],
    ['英字を含めて21文字分', '1234567890123456789A'],
    ['数字21文字', '123456789012345678901'],
  ])('%s', (_, value) => {
    expect(renderBarcode({ symbology: 'japanpost', value }).ok).toBe(false);
    expect(findBarcodeProblem({ symbology: 'japanpost', value })).toContain(
      'バーコードにできない値です',
    );
  });

  it('英字を含めて20文字分までは描ける', () => {
    expect(renderBarcode({ symbology: 'japanpost', value: '123456789012345678A' }).ok).toBe(true);
    expect(findBarcodeProblem({ symbology: 'japanpost', value: '123456789012345678A' })).toBe(
      undefined,
    );
  });
});
