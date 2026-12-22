import bwipjs from 'bwip-js';
import type { BarcodeComponent } from '../definition/components.js';
import { DEFAULTS } from '../definition/defaults.js';
import { errorReasonOf } from '../definition/unknown-value.js';
import { bwipInputOf } from './barcode-input.js';

export type BarcodeSymbology = BarcodeComponent['symbology'];

export interface BarcodeRequest {
  readonly symbology: BarcodeSymbology;
  readonly value: string;
  readonly errorCorrection?: BarcodeComponent['errorCorrection'];
  readonly color?: string | undefined;
}

export type BarcodeResult =
  | {
      readonly ok: true;
      readonly svg: string;
      readonly dataUrl: string;
      /** 横のモジュールの数（moduleMm で描く幅の元）。 */
      readonly widthModules: number;
      /** 縦のモジュールの数。2次元バーコードのほかは、高さを枠に合わせるので 1。 */
      readonly heightModules: number;
    }
  | { readonly ok: false; readonly message: string };

/**
 * bwip-js の SVG（scale 1）の1モジュールの大きさ。1次元バーコードと PDF417 は横1、2次元バーコードは縦横2。
 * test/parity/barcode-modules.json で、Java のモジュールの数と同じになることを確かめている。
 */
const MATRIX_UNITS_PER_MODULE = 2;

/** 2次元バーコード。縦横の比を保って描く。 */
const TWO_DIMENSIONAL: readonly BarcodeSymbology[] = ['qrcode', 'datamatrix', 'gs1-datamatrix'];

/**
 * 値を文字で添えないバーコード。2次元バーコードのほか、PDF417 とカスタマバーコードは
 * 規格上、読み取り用の文字を下に付けない。
 */
const WITHOUT_TEXT: readonly BarcodeSymbology[] = [...TWO_DIMENSIONAL, 'pdf417', 'japanpost'];

/**
 * 高さを部品の枠で決める1次元バーコード。PDF417 とカスタマバーコードは、バーの高さの比に
 * 意味があるので bwip-js の高さのまま作り、枠いっぱいに引き伸ばす。
 */
const STACKED: readonly BarcodeSymbology[] = ['pdf417', 'japanpost'];

/** 1次元バーコードの、拡大前の高さ。描画時に部品の高さへ引き伸ばすので、値に意味はない。 */
const LINEAR_BASE_HEIGHT = 10;

/**
 * バーコードを SVG にする。値がその種類のバーコードにできないときは ok: false と理由を返す。
 *
 * 1次元バーコードは、部品の枠いっぱいに引き伸ばせるよう preserveAspectRatio="none" を付ける。
 * 値の文字（showText）は、描画側が帳票のフォントで描くので、ここでは含めない。
 *
 * @example renderBarcode({ symbology: 'code128', value: 'TAG-001' })
 */
export function renderBarcode(request: BarcodeRequest): BarcodeResult {
  if (request.value === '') {
    return { ok: false, message: 'バーコードにする値が空です' };
  }
  const input = bwipInputOf(request.symbology, request.value);
  if (!input.ok) {
    return { ok: false, message: `バーコードにできない値です（${input.problem}）` };
  }
  try {
    const svg = bwipjs.toSVG({
      bcid: input.bcid,
      text: input.text,
      ...(input.raw === true ? { raw: true } : {}),
      scale: 1,
      // height は1次元バーコードのバーの高さ。2次元に渡すと縦だけが縮み、正方形でなくなる。
      ...(isTwoDimensional(request.symbology) || STACKED.includes(request.symbology)
        ? {}
        : { height: LINEAR_BASE_HEIGHT }),
      includetext: false,
      paddingwidth: 0,
      paddingheight: 0,
      ...(request.symbology === 'qrcode'
        ? { eclevel: request.errorCorrection ?? DEFAULTS.qrErrorCorrection }
        : {}),
      ...colorOptionsOf(request.color),
    });
    const sized = isTwoDimensional(request.symbology) ? svg : stretchToFit(svg);
    return {
      ok: true,
      svg: sized,
      dataUrl: toDataUrl(sized),
      ...modulesOf(svg, request.symbology),
    };
  } catch (error) {
    return { ok: false, message: `バーコードにできない値です（${errorReasonOf(error)}）` };
  }
}

/**
 * バーの色。ITF-14 のベアラーバー（上下の枠）は bwip-js では bordercolor で描くので、同じ色を渡す
 * （渡さないと枠だけ黒になる。Java はバーと同じ色で描く）。
 */
function colorOptionsOf(color: string | undefined): {
  readonly barcolor?: string;
  readonly bordercolor?: string;
} {
  if (color === undefined) {
    return {};
  }
  const hex = color.replace('#', '');
  return { barcolor: hex, bordercolor: hex };
}

/**
 * どんな文字でも受け付け、入りきらないときだけ描けないバーコード。値の検査は描画のとき（render.barcode_invalid）に任せる。
 * 符号化に時間がかかり（QR コードで1件 2ms ほど）、印字データの検証で全件を確かめると大量の発行が遅くなるため。
 */
const CAPACITY_ONLY: readonly BarcodeSymbology[] = ['qrcode', 'datamatrix', 'pdf417'];

/**
 * 値がその種類のバーコードにできるかを、絵を作らずに確かめる（GS1 の AI の桁数・チェックデジット・日付、JAN の
 * チェックデジット、使えない文字など）。qrcode・datamatrix・pdf417 は確かめない（CAPACITY_ONLY）。
 *
 * @returns 問題の説明。問題がない・確かめない種類なら undefined
 * @example findBarcodeProblem({ symbology: 'ean13', value: '4901234567895' }) // 'バーコードにできない値です（EAN-13 のチェックディジットが合いません（正しくは 4））'
 */
export function findBarcodeProblem(request: BarcodeRequest): string | undefined {
  if (request.value === '' || CAPACITY_ONLY.includes(request.symbology)) {
    return undefined;
  }
  const input = bwipInputOf(request.symbology, request.value);
  if (!input.ok) {
    return `バーコードにできない値です（${input.problem}）`;
  }
  try {
    bwipjs.raw({ bcid: input.bcid, text: input.text });
    return undefined;
  } catch (error) {
    return `バーコードにできない値です（${errorReasonOf(error)}）`;
  }
}

export function isTwoDimensional(symbology: BarcodeSymbology): boolean {
  return TWO_DIMENSIONAL.includes(symbology);
}

/** showText で値を文字にして添えられるバーコードか。 */
export function supportsHumanReadableText(symbology: BarcodeSymbology): boolean {
  return !WITHOUT_TEXT.includes(symbology);
}

/** SVG の viewBox から、モジュールの数を求める。 */
function modulesOf(
  svg: string,
  symbology: BarcodeSymbology,
): { readonly widthModules: number; readonly heightModules: number } {
  const [, width = '0', height = '0'] = /viewBox="0 0 (\S+) (\S+)"/.exec(svg) ?? [];
  if (!isTwoDimensional(symbology)) {
    return { widthModules: Math.round(Number(width)), heightModules: 1 };
  }
  return {
    widthModules: Math.round(Number(width) / MATRIX_UNITS_PER_MODULE),
    heightModules: Math.round(Number(height) / MATRIX_UNITS_PER_MODULE),
  };
}

function stretchToFit(svg: string): string {
  return svg.replace('<svg ', '<svg preserveAspectRatio="none" ');
}

/** img 要素で表示するためのデータURL。img で読み込んだ SVG の中のスクリプトは実行されない。 */
function toDataUrl(svg: string): string {
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
}
