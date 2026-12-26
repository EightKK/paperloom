import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';

/**
 * 配るもの（npm のパッケージ、Java の JAR）に、プロジェクトの LICENSE を含める。
 * npm は LICENSE をパッケージのフォルダからしか自動で含めないので、ルートの LICENSE の写しを
 * 各パッケージに置く。写しがずれないよう、ここでルートと同じ内容であることも確かめる。
 * （prepack で写す方法は、publish 以外の経路や作業ツリーの汚れで抜けやすいので採らない。）
 */
function packedFilesOf(name: string): string[] {
  const output = execFileSync('npm', ['pack', '--dry-run', '--json', '-w', `@paperloom/${name}`], {
    encoding: 'utf8',
    shell: process.platform === 'win32',
  });
  const [pack] = JSON.parse(output) as { files: { path: string }[] }[];
  return pack?.files.map((file) => file.path) ?? [];
}

describe('配るパッケージの LICENSE', () => {
  const root = readFileSync('LICENSE', 'utf8');

  // core の DataMatrix の符号化は BWIPP（MIT）から移したので、複製には著作権表示と許諾の文を含める条件がある。
  it('@paperloom/core の pack に、移植した部分の著作権表示が入る', () => {
    expect(packedFilesOf('core')).toContain('THIRD-PARTY-NOTICES.md');
    const notices = readFileSync('packages/core/THIRD-PARTY-NOTICES.md', 'utf8');
    expect(notices).toMatch(/Copyright \(c\) [\d-]+ Terry Burton/);
    expect(notices).toContain('Permission is hereby granted, free of charge');
  });

  it.each(['core', 'vue', 'testing', 'cli'])(
    '@paperloom/%s の pack に、ルートと同じ LICENSE が入る',
    (name) => {
      expect(packedFilesOf(name)).toContain('LICENSE');
      expect(readFileSync(`packages/${name}/LICENSE`, 'utf8')).toBe(root);
    },
    // CLI の配布物は、画面用の書体と JAR を含めると約 50MB ある。圧縮に数秒かかり、並行するテストの負荷で既定の5秒を超える。
    30_000,
  );

  it.each(['pdfbox', 'print'])(
    'Java の JAR に入れる packages/%s/LICENSE も、ルートと同じ',
    (name) => {
      expect(readFileSync(`packages/${name}/LICENSE`, 'utf8')).toBe(root);
    },
  );
});
