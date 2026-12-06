import { FONTS, fontUsagesOf, type FormDefinition, type Issue } from '@paperloom/core';

/** 読み込まれている書体の情報。ブラウザでは document.fonts（FontFaceSet）を渡す。 */
export interface LoadedFontFace {
  readonly family: string;
}

/**
 * 帳票定義が使う書体のうち、アプリが読み込んでいないものを render.font_unavailable として返す。
 * 読み込まれていない書体は端末の別の書体で描かれ、折り返しや縮小の位置が変わる。
 */
export function findMissingFonts(
  definition: FormDefinition,
  fontFaces: Iterable<LoadedFontFace>,
): Issue[] {
  const families = new Set(Array.from(fontFaces, (face) => unquote(face.family)));
  return fontUsagesOf(definition)
    .filter((usage) => !families.has(FONTS[usage.font].family))
    .map((usage) => {
      const font = FONTS[usage.font];
      return {
        severity: 'warning',
        code: 'render.font_unavailable',
        path: usage.path,
        message: `書体「${usage.font}」（${font.family}）が読み込まれていません。アプリで ${font.package} を読み込んでください。別の書体で描くため、折り返しや縮小の位置が変わります`,
      } satisfies Issue;
    });
}

function unquote(family: string): string {
  return family.replace(/^["']|["']$/g, '');
}
