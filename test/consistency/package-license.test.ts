import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';

/**
 * 配るもの（npm のパッケージ、Java の JAR）に、プロジェクトの LICENSE を含める。
 * npm は LICENSE をパッケージのフォルダからしか自動で含めないので、ルートの LICENSE の写しを
 * 各パッケージに置く。写しがずれないよう、ここでルートと同じ内容であることも確かめる。
 * （prepack で写す方法は、publish 以外の経路や作業ツリーの汚れで抜けやすいので採らない。）
 */
describe('配るパッケージの LICENSE', () => {
  const root = readFileSync('LICENSE', 'utf8');

  it.each(['core', 'vue'])('@paperloom/%s の pack に、ルートと同じ LICENSE が入る', (name) => {
    const output = execFileSync(
      'npm',
      ['pack', '--dry-run', '--json', '-w', `@paperloom/${name}`],
      {
        encoding: 'utf8',
        shell: process.platform === 'win32',
      },
    );
    const [pack] = JSON.parse(output) as { files: { path: string }[] }[];
    expect(pack?.files.map((file) => file.path)).toContain('LICENSE');
    expect(readFileSync(`packages/${name}/LICENSE`, 'utf8')).toBe(root);
  });

  it.each(['pdfbox', 'print'])(
    'Java の JAR に入れる packages/%s/LICENSE も、ルートと同じ',
    (name) => {
      expect(readFileSync(`packages/${name}/LICENSE`, 'utf8')).toBe(root);
    },
  );
});
