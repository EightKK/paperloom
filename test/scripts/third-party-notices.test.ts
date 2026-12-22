import { mkdir, mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { thirdPartyNotices } from '../../scripts/lib/third-party-notices.mjs';

/**
 * SKILL に同梱する検証スクリプトの末尾に書く、まとめたライブラリの著作権表示と許諾の文。
 * MIT などの条件を満たすため、パッケージの LICENSE と、ソースの注釈にしかない著作権表示（bwip-js の BWIPP など）を写す。
 */
describe('thirdPartyNotices', () => {
  let root: string;

  async function write(path: string, content: unknown): Promise<string> {
    const file = join(root, path);
    await mkdir(dirname(file), { recursive: true });
    await writeFile(file, typeof content === 'string' ? content : JSON.stringify(content));
    return file;
  }

  beforeEach(async () => {
    root = await mkdtemp(join(tmpdir(), 'paperloom-notices-'));
    await write('node_modules/lib/package.json', { name: 'lib', version: '1.2.3', license: 'MIT' });
    await write('node_modules/lib/LICENSE', 'MIT License\r\n\r\nCopyright (c) 2025 Lib Author\r\n');
  });

  afterEach(async () => {
    await rm(root, { recursive: true, force: true });
  });

  it('パッケージの LICENSE と、まとめたファイルの Copyright を含む注釈を書き、ほかの注釈とコードは書かない', async () => {
    const file = await write(
      'node_modules/lib/dist/lib.mjs',
      [
        '// lib',
        '// Copyright (c) 2004 Ported Author',
        '',
        '// 説明だけの注釈',
        'const url = "http://example.com"; // Copyright in a trailing comment',
        '  // ported from stb.h',
        '  // Copyright (c) 2017 Inner Author',
        'export { url };',
      ].join('\n'),
    );
    const notices = await thirdPartyNotices([file]);
    expect(notices).toContain('// == lib 1.2.3 (MIT) ==');
    expect(notices).toContain('// MIT License\n//\n// Copyright (c) 2025 Lib Author');
    expect(notices).toContain('// lib\n// Copyright (c) 2004 Ported Author');
    expect(notices).toContain('// ported from stb.h\n// Copyright (c) 2017 Inner Author');
    expect(notices).not.toContain('説明だけの注釈');
    expect(notices).not.toContain('example.com');
  });

  it('注釈の前後の中身のない // の行は落とす（区切りの // と重ねない）', async () => {
    const file = await write(
      'node_modules/lib/index.mjs',
      '//\n// Copyright (c) 2011 Padded Author\n//\n"use strict";\n',
    );
    const notices = await thirdPartyNotices([file]);
    expect(notices).toContain('Lib Author\n//\n// Copyright (c) 2011 Padded Author\n');
    expect(notices).not.toContain('//\n//\n');
  });

  it('ファイルごとに同じ表示を書くライブラリでも、1度だけ書く', async () => {
    const header = '// Copyright (c) 2011 Same Author\n';
    const first = await write('node_modules/lib/a.mjs', `${header}export const a = 1;\n`);
    const second = await write('node_modules/lib/b.mjs', `${header}export const b = 2;\n`);
    const notices = await thirdPartyNotices([first, second, first]);
    expect(notices.split('Same Author')).toHaveLength(2);
    expect(notices.split('Lib Author')).toHaveLength(2);
  });

  it('node_modules の外のモジュール（core 自身）は含めず、なければ空文字列を返す', async () => {
    const own = await write('packages/core/src/index.ts', '// Copyright (c) 2026 Own\n');
    expect(await thirdPartyNotices([own, '\0rolldown/runtime.js'])).toBe('');
  });

  it('@scope のパッケージと、入れ子の node_modules に入ったパッケージを、それぞれのフォルダから読む', async () => {
    await write('node_modules/@scope/pkg/package.json', { name: '@scope/pkg', version: '2.0.0' });
    await write('node_modules/@scope/pkg/LICENSE.md', 'Scoped License');
    await write('packages/core/node_modules/lib/package.json', { name: 'lib', version: '9.0.0' });
    await write('packages/core/node_modules/lib/COPYING', 'Nested License');
    const scoped = await write('node_modules/@scope/pkg/index.mjs', 'export {};\n');
    const nested = await write('packages/core/node_modules/lib/index.mjs', 'export {};\n');
    const notices = await thirdPartyNotices([`${scoped}?commonjs-es-import`, nested]);
    expect(notices).toContain('// == @scope/pkg 2.0.0 (license unknown) ==\n//\n// Scoped License');
    expect(notices).toContain('// == lib 9.0.0 (license unknown) ==\n//\n// Nested License');
    expect(notices).not.toContain('Lib Author');
  });

  it('/* */ の注釈も写し、どの行も // で始まる（ファイルの末尾に足してもコードにならない）', async () => {
    await write(
      'node_modules/lib/LICENSE',
      `Ends a comment */ here${String.fromCodePoint(0x2028)}alert(1)\n`,
    );
    const file = await write(
      'node_modules/lib/index.mjs',
      '/*!\n * Copyright (c) 2020 Block Author\n */\nexport {};\n/* not a notice */\n',
    );
    const notices = await thirdPartyNotices([file]);
    expect(notices).toContain('// /*!\n// * Copyright (c) 2020 Block Author\n// */');
    expect(notices).not.toContain('not a notice');
    expect(notices.endsWith('\n')).toBe(true);
    for (const line of notices.trimEnd().split(/\r\n|[\n\r\p{Zl}\p{Zp}]/u)) {
      expect(line).toMatch(/^\/\//);
    }
  });
});
