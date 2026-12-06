import { z } from 'zod';

/**
 * 帳票で使える書体。名前（キー）で選び、実際のフォントファイルはアプリが読み込む。
 * 端末にある書体に頼ると折り返しの位置が変わるので、どれも Web フォントとして同梱できるものに限る。
 */
export const FONTS = {
  gothic: {
    family: 'BIZ UDGothic',
    fallback: 'sans-serif',
    label: 'ゴシック。全角・半角とも1文字の幅が決まっている（等幅）',
    package: '@fontsource/biz-udgothic',
  },
  mincho: {
    family: 'BIZ UDMincho',
    fallback: 'serif',
    label: '明朝（UD 書体。線の太さの差が小さく、小さい文字でも読みやすい）。等幅',
    package: '@fontsource/biz-udmincho',
  },
  pgothic: {
    family: 'BIZ UDPGothic',
    fallback: 'sans-serif',
    label: 'ゴシックのプロポーショナル版。かなと英数字の幅が文字ごとに違い、英文や詰めた表に向く',
    package: '@fontsource/biz-udpgothic',
  },
  pmincho: {
    family: 'BIZ UDPMincho',
    fallback: 'serif',
    label: '明朝のプロポーショナル版',
    package: '@fontsource/biz-udpmincho',
  },
  oldmincho: {
    family: 'Zen Old Mincho',
    fallback: 'serif',
    label: '明朝（線の太さに強弱のある伝統的な書体）。宛名・挨拶状・表彰状など、改まった書類に使う',
    package: '@fontsource/zen-old-mincho',
  },
  rounded: {
    family: 'Zen Maru Gothic',
    fallback: 'sans-serif',
    label: '丸ゴシック。案内・送り状など、柔らかく見せたい帳票に使う',
    package: '@fontsource/zen-maru-gothic',
  },
} as const;

export type FontKey = keyof typeof FONTS;

const FONT_KEYS = Object.keys(FONTS) as [FontKey, ...FontKey[]];

export const fontSchema = z
  .enum(FONT_KEYS)
  .describe(
    `書体。${FONT_KEYS.map((key) => `${key}（${FONTS[key].family}）`).join('・')}。アプリがフォントを読み込んでいないと、描画時に render.font_unavailable を知らせる`,
  );

/** CSS の font-family に書く値。 */
export function fontFamilyOf(key: FontKey): string {
  const font = FONTS[key];
  return `"${font.family}", ${font.fallback}`;
}
