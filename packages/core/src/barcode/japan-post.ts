/**
 * 郵便のカスタマバーコード（4状態）の符号化。値は郵便番号7桁と住所表示番号（数字・英大文字・ハイフン）。
 * スタート・20文字分のデータ（足りない分は CC4 で埋める）・チェックディジット・ストップの67本のバーにする。
 *
 * bwip-js（BWIPP）の japanpost は、チェックディジットを 19 - (合計 % 19) で求めて最後に % 19 をしないので、
 * 合計が19の倍数の値（住所の約5%）でチェックディジットの位置に別の符号を描き、読み取れないバーコードになる。
 * そのため符号化はここで行い（Java の JapanPost と同じ手順）、bwip-js にはバーの形（daft）だけを描かせる。
 */

export type JapanPostEncoding =
  | {
      readonly ok: true;
      /** 67本のバーの形。F は上下に伸びるバー、A は上だけ、D は下だけ、T はタイミングバー（bwip-js の daft の文字）。 */
      readonly bars: string;
    }
  | { readonly ok: false; readonly message: string };

/**
 * 文字ごとの3本のバー。0〜9・ハイフン・CC1〜CC8 の順（Java の JapanPost の 0〜3 を T・D・A・F にしたもの）。
 */
const CODES: readonly string[] = [
  'FTT',
  'FFT',
  'FDA',
  'DFA',
  'FAD',
  'FTF',
  'DAF',
  'AFD',
  'ADF',
  'TFF',
  'TFT',
  'DAT',
  'DTA',
  'ADT',
  'TDA',
  'ATD',
  'TAD',
  'TTF',
  'FFF',
];
const START = 'FD';
const STOP = 'DF';
const CHARACTERS = '0123456789-ABCDEFGHIJKLMNOPQRSTUVWXYZ';
/** データの文字数。英字は制御コードと数字の2文字に数える。 */
const DATA_LENGTH = 20;
/** CODES の中の、ハイフンの番号。これより後ろの文字は英字。 */
const HYPHEN = 10;
/** CODES の中の CC1 の番号。英字は A〜J が CC1、K〜T が CC2、U〜Z が CC3 の後に数字を続ける。 */
const FIRST_CONTROL_CODE = 11;
/** 余った桁を埋める CC4 の番号。 */
const FILLER = 14;
/** チェックディジットは、データとの合計が19の倍数になる数。 */
const CHECK_MODULUS = 19;
const LETTERS_PER_CONTROL_CODE = 10;

/**
 * 値を67本のバーの形にする。使えない文字や、入りきらない長さのときは ok: false と理由を返す。
 *
 * @example encodeJapanPost('1050011-3-5-8') // { ok: true, bars: 'FDFFTFTT…' }
 */
export function encodeJapanPost(value: string): JapanPostEncoding {
  if (!/^[0-9A-Z-]+$/.test(value)) {
    return {
      ok: false,
      message: 'カスタマバーコードの値は、数字・英大文字・ハイフンで書いてください',
    };
  }
  const digits = [...value].flatMap(codesOf);
  if (digits.length > DATA_LENGTH) {
    return {
      ok: false,
      message: 'カスタマバーコードに入りきらない長さの値です（英字を含めて20文字まで）',
    };
  }
  const data = Array.from({ length: DATA_LENGTH }, (_, index) => digits[index] ?? FILLER);
  const sum = data.reduce((total, digit) => total + digit, 0);
  const check = (CHECK_MODULUS - (sum % CHECK_MODULUS)) % CHECK_MODULUS;
  const bars = [...data, check].map((digit) => CODES[digit] ?? '').join('');
  return { ok: true, bars: `${START}${bars}${STOP}` };
}

/** 1文字の CODES の番号。英字は制御コード（CC1〜CC3）と数字の2つにする。 */
function codesOf(character: string): number[] {
  const index = CHARACTERS.indexOf(character);
  if (index <= HYPHEN) {
    return [index];
  }
  const letter = index - FIRST_CONTROL_CODE;
  return [
    Math.floor(letter / LETTERS_PER_CONTROL_CODE) + FIRST_CONTROL_CODE,
    letter % LETTERS_PER_CONTROL_CODE,
  ];
}
