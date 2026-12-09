import { FONTS, fontUsagesOf, type FormDefinition, type Issue } from '@paperloom/core';

/** 読み込まれている書体の情報。ブラウザでは document.fonts（FontFaceSet）を渡す。 */
export interface LoadedFontFace {
  readonly family: string;
  /** FontFace.status（unloaded・loading・loaded・error）。省略すると、読み込みに失敗していないものとして扱う。 */
  readonly status?: string;
}

/**
 * 帳票定義が使う書体のうち、アプリが読み込んでいないものを render.font_unavailable として返す。
 * 読み込まれていない書体は端末の別の書体で描かれ、折り返しや縮小の位置が変わる。
 * 書体は、登録がないときと、登録した断片がすべて読み込みに失敗した（status が error）ときに、使えないとする。
 * unloaded・loading は使えない扱いにしない。日本語の Web フォントは文字の範囲ごとの多数の断片に分かれ、
 * 使われない断片は読み込まれないまま残るため。
 */
export function findMissingFonts(
  definition: FormDefinition,
  fontFaces: Iterable<LoadedFontFace>,
): Issue[] {
  const registered = new Set<string>();
  const usable = new Set<string>();
  for (const face of fontFaces) {
    const family = unquote(face.family);
    registered.add(family);
    if (face.status !== 'error') usable.add(family);
  }
  return fontUsagesOf(definition)
    .filter((usage) => !usable.has(FONTS[usage.font].family))
    .map((usage) => {
      const font = FONTS[usage.font];
      const reason = registered.has(font.family)
        ? `の読み込みに失敗しました。${font.package} のフォントのファイルを配信できているか確かめてください`
        : `が読み込まれていません。アプリで ${font.package} を読み込んでください`;
      return {
        severity: 'warning',
        code: 'render.font_unavailable',
        path: usage.path,
        message: `書体「${usage.font}」（${font.family}）${reason}。別の書体で描くため、折り返しや縮小の位置が変わります`,
      } satisfies Issue;
    });
}

function unquote(family: string): string {
  return family.replace(/^["']|["']$/g, '');
}
