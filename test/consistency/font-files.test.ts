import { readFile } from 'node:fs/promises';
import { describe, expect, it } from 'vitest';
import { FONT_SOURCES } from '../../scripts/lib/font-coverage.mjs';

/**
 * 帳票の書体のファイル名は、Java のライブラリの FontLibrary.java に1か所で書く（Java の作例のサーバは
 * FontLibrary.fileNames() を使う）。Java を読めないスクリプト（書体の取得・開発用の起動・字形の表の生成）は同じ名前を
 * 写しているので、写しが FontLibrary と同じ書体のファイルを並べていることを確かめる。ずれると、取得しなかった書体を
 * Java が探したり、字形の表を別の書体から作ったりする。
 */
const FONT_LIBRARY_JAVA = new URL(
  '../../packages/pdfbox/src/main/java/dev/paperloom/pdf/text/FontLibrary.java',
  import.meta.url,
);
const DOWNLOAD_FONTS_SH = new URL(
  '../../packages/pdfbox/scripts/download-fonts.sh',
  import.meta.url,
);
/** 取得した書体が決めた版かを確かめるハッシュ（sha256sum の形）。 */
const FONT_HASHES = new URL('../../packages/pdfbox/scripts/fonts.sha256', import.meta.url);
const DEV_PS1 = new URL('../../scripts/dev.ps1', import.meta.url);

/** FontLibrary.java の FILE_STEMS（書体のキーと、ファイル名の前半）を書いた順に読む。 */
async function readJavaStems(): Promise<readonly (readonly [string, string])[]> {
  const source = await readFile(FONT_LIBRARY_JAVA, 'utf8');
  const declaration = /FILE_STEMS\s*=([\s\S]*?);/.exec(source)?.[1] ?? '';
  return [...declaration.matchAll(/Map\.entry\("(\w+)",\s*"(\w+)"\)/g)].map(
    ([, key, stem]) => [key ?? '', stem ?? ''] as const,
  );
}

/** FontLibrary.fileNames() と同じ並びのファイル名（書体ごとに Regular・Bold）。 */
function fileNamesOf(stems: readonly string[], weights: readonly string[]): string[] {
  return stems.flatMap((stem) => weights.map((weight) => `${stem}-${weight}.ttf`));
}

/** Google Fonts の取得元の「フォルダ/ファイル名の前半」の並びから、ファイル名を作る。 */
function fileNamesOfEntries(entries: readonly string[], weights: readonly string[]): string[] {
  return fileNamesOf(
    entries.map((entry) => entry.split('/').at(-1) ?? ''),
    weights,
  );
}

describe('書体のファイル名の写し', () => {
  it('FontLibrary.java から6書体を読める', async () => {
    expect((await readJavaStems()).map(([key]) => key)).toEqual([
      'gothic',
      'mincho',
      'pgothic',
      'pmincho',
      'oldmincho',
      'rounded',
    ]);
  });

  it('書体を取得するスクリプト（download-fonts.sh）', async () => {
    const source = await readFile(DOWNLOAD_FONTS_SH, 'utf8');
    const entries = /for entry in \\\n([\s\S]*?)\ndo\n/.exec(source)?.[1] ?? '';
    const weights = /for weight in ([\w ]+); do/.exec(source)?.[1] ?? '';
    const stems = (await readJavaStems()).map(([, stem]) => stem);
    expect(
      fileNamesOfEntries(
        entries
          .split('\\')
          .map((line) => line.trim())
          .filter((line) => line !== ''),
        weights.split(' '),
      ),
    ).toEqual(fileNamesOf(stems, ['Regular', 'Bold']));
  });

  it('開発用の起動（dev.ps1）', async () => {
    const source = await readFile(DEV_PS1, 'utf8');
    const entries = /\$FontEntries = @\(([\s\S]*?)\)/.exec(source)?.[1] ?? '';
    const weights = /foreach \(\$weight in @\(([^)]*)\)\)/.exec(source)?.[1] ?? '';
    const quoted = (text: string): string[] =>
      [...text.matchAll(/'([^']+)'/g)].map(([, value]) => value ?? '');
    const stems = (await readJavaStems()).map(([, stem]) => stem);
    expect(fileNamesOfEntries(quoted(entries), quoted(weights))).toEqual(
      fileNamesOf(stems, ['Regular', 'Bold']),
    );
  });

  it('取得する版とハッシュは、2つのスクリプトで同じものを使う', async () => {
    const shell = await readFile(DOWNLOAD_FONTS_SH, 'utf8');
    const powerShell = await readFile(DEV_PS1, 'utf8');
    const commit = /^COMMIT="([0-9a-f]{40})"$/m.exec(shell)?.[1];
    expect(commit).toBeDefined();
    expect(/^\$FontCommit = '([0-9a-f]{40})'$/m.exec(powerShell)?.[1]).toBe(commit);
    const lines = (await readFile(FONT_HASHES, 'utf8')).trimEnd().split('\n');
    expect(lines.every((line) => /^[0-9a-f]{64} {2}\S+$/.test(line))).toBe(true);
    const stems = (await readJavaStems()).map(([, stem]) => stem);
    expect(lines.map((line) => line.slice(66)).sort()).toEqual(
      fileNamesOf(stems, ['Regular', 'Bold']).sort(),
    );
  });

  it('字形の表の生成（scripts/lib/font-coverage.mjs）', async () => {
    const sources = Object.entries(FONT_SOURCES).map(([key, { stem }]) => [key, stem] as const);
    expect(sources).toEqual(await readJavaStems());
  });
});
