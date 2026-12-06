import { spawnSync } from 'node:child_process';
import { access, mkdtemp, readdir, readFile, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { validateDefinition, validateRecords, type Issue } from '@paperloom/core';
import { coreSourceHash } from '../scripts/lib/core-source-hash.mjs';

/**
 * 帳票定義を書くための SKILL（.claude/skills/paperloom-form-authoring）が、今の仕様と合っていることを確かめる。
 * 部品や項目を変えたときにテンプレートや同梱の検証スクリプトが古くなると、ここで失敗する（開発標準 12章）。
 */

const skillDirectory = new URL('../.claude/skills/paperloom-form-authoring/', import.meta.url);
const validatorPath = fileURLToPath(new URL('scripts/validate.mjs', skillDirectory));
const examplesCatalog = fileURLToPath(
  new URL('../examples/business-app/forms/catalog.json', import.meta.url),
);

async function readJson(name: string): Promise<unknown> {
  return JSON.parse(await readFile(new URL(name, skillDirectory), 'utf8'));
}

function runValidator(...args: string[]) {
  const result = spawnSync(process.execPath, [validatorPath, ...args], { encoding: 'utf8' });
  return { status: result.status, stdout: result.stdout };
}

/** 行末の空白と改行の違いをそろえる（LICENSE は CRLF で取り出されることがある）。 */
function normalizeLines(text: string): string {
  return text
    .split(/\r?\n/)
    .map((line) => line.trimEnd())
    .join('\n')
    .trim();
}

/** 検証スクリプトの、行の先頭から始まる注釈（// の行）の文。 */
function lineCommentText(source: string): string {
  const comments = source.split(/\r?\n/).filter((line) => line.startsWith('//'));
  return normalizeLines(comments.map((line) => line.replace(/^\/\/ ?/, '')).join('\n'));
}

/** core が依存するライブラリ（検証スクリプトに含まれる）の LICENSE の文。 */
async function coreDependencyLicenses(): Promise<{ name: string; text: string }[]> {
  const corePackage = JSON.parse(
    await readFile(new URL('../packages/core/package.json', import.meta.url), 'utf8'),
  ) as { dependencies: Record<string, string> };
  const licenses = [];
  for (const name of Object.keys(corePackage.dependencies)) {
    const directory = fileURLToPath(new URL(`../node_modules/${name}/`, import.meta.url));
    const file = (await readdir(directory)).find((entry) =>
      /^licen[cs]e(\.md|\.txt)?$/i.test(entry),
    );
    licenses.push({ name, text: await readFile(join(directory, file!), 'utf8') });
  }
  return licenses;
}

const templateFiles = (await readdir(new URL('templates/', skillDirectory)))
  .filter((file) => file.endsWith('.json') && !file.endsWith('.data.json'))
  .sort();

describe('SKILL のテンプレート', () => {
  it('3種類のテンプレートがある', () => {
    expect(templateFiles).toEqual([
      'label-single.json',
      'report-flow.json',
      'slip-fixed-rows.json',
    ]);
  });

  it.each(templateFiles)('%s と印字データに問題がない', async (file) => {
    const definition = validateDefinition(await readJson(`templates/${file}`));
    const issues: Issue[] = [...definition.issues];
    if (definition.ok) {
      const data = await readJson(`templates/${file.replace('.json', '.data.json')}`);
      issues.push(...validateRecords(definition.value, data).issues);
    }
    expect(issues).toEqual([]);
  });

  it('SKILL.md が参照するファイルがすべてある', async () => {
    const skill = await readFile(new URL('SKILL.md', skillDirectory), 'utf8');
    const referenced = [...skill.matchAll(/`((?:references|scripts)\/[\w-]+\.(?:md|mjs))`/g)].map(
      (match) => match[1]!,
    );
    expect(referenced).toContain('scripts/validate.mjs');
    for (const file of referenced) {
      await expect(access(new URL(file, skillDirectory))).resolves.toBeUndefined();
    }
  });
});

describe('SKILL に同梱した検証スクリプト', () => {
  it('今の core から作られている（古ければ npm run build:skill で作り直す）', async () => {
    const header = (await readFile(validatorPath, 'utf8')).slice(0, 500);
    expect(header).toContain(`source-hash: ${await coreSourceHash()}`);
  });

  // zod・bwip-js は MIT で、複製には著作権表示と許諾の文を含める条件がある。minify すると元の注釈は消えるので、
  // ビルドで書き足していることを確かめる。以前は何も書き足しておらず、公開したリポジトリで条件を満たしていなかった。
  it('まとめたライブラリの LICENSE の文を含む', async () => {
    const comments = lineCommentText(await readFile(validatorPath, 'utf8'));
    for (const license of await coreDependencyLicenses()) {
      expect(comments, license.name).toContain(normalizeLines(license.text));
    }
  });

  it('bwip-js が移植した BWIPP と stb_truetype の著作権表示を含む（LICENSE ではなくソースの注釈にある）', async () => {
    const comments = lineCommentText(await readFile(validatorPath, 'utf8'));
    expect(comments).toMatch(/Copyright \(c\) [\d-]+ Terry Burton/);
    expect(comments).toMatch(/Copyright \(c\) [\d-]+ Sean Barrett/);
  });

  it('テンプレートを問題なしと判定する', () => {
    for (const file of templateFiles) {
      const definition = fileURLToPath(new URL(`templates/${file}`, skillDirectory));
      const result = runValidator(
        definition,
        definition.replace('.json', '.data.json'),
        '--json',
        '--quiet',
      );
      expect(result.status).toBe(0);
      expect(JSON.parse(result.stdout)).toEqual([]);
    }
  });

  it('誤りのある定義を、場所とコード付きで知らせる', async () => {
    const directory = await mkdtemp(join(tmpdir(), 'paperloom-validator-'));
    const broken = (await readJson('templates/label-single.json')) as {
      body: { children: { field?: string }[] };
    };
    broken.body.children[4]!.field = 'missingField';
    const file = join(directory, 'broken.json');
    await writeFile(file, JSON.stringify(broken));
    const result = runValidator(file, '--json');
    expect(result.status).toBe(1);
    expect(JSON.parse(result.stdout)[0].issues).toMatchObject([
      { code: 'reference.unknown_field', path: '/body/children/4/field' },
    ]);
  });

  it('カタログに書かれたすべての版と印字データを検証できる', () => {
    const result = runValidator('--catalog', examplesCatalog, '--quiet');
    expect(result.status).toBe(0);
    expect(result.stdout).toContain('エラー 0 件、警告 0 件');
  });
});
