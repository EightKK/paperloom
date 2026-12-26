import { access, readFile } from 'node:fs/promises';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { main } from '../../packages/cli/src/main.mjs';

/**
 * AI エージェント用の手順（SKILL・AGENTS.md）と作業の文書が、今の CLI と合っていることを確かめる。
 * 手順書は業務アプリに配布するので、ないコマンドを案内しても、利用側では直せない。
 */

const ROOT = new URL('../../', import.meta.url);
const SKILL = '.claude/skills/paperloom-form-authoring/SKILL.md';
const DOCUMENTS = [SKILL, 'docs/commands.md', 'packages/cli/README.md'];

const read = (path: string) => readFile(new URL(path, ROOT), 'utf8');

afterEach(() => {
  vi.restoreAllMocks();
});

/** コマンドの名前と、使い方の文。 */
async function commandUsages(): Promise<Map<string, string>> {
  const log = vi.spyOn(console, 'log').mockImplementation(() => undefined);
  await main(['--help']);
  const help = String(log.mock.calls[0]?.[0]);
  const usages = new Map<string, string>();
  for (const [, name, rest] of help.matchAll(/^ {2}paperloom ([a-z-]+)(.*)$/gm)) {
    usages.set(name!, `${usages.get(name!) ?? ''}${rest}`);
  }
  return usages;
}

/** 文書に書いたコマンドの行。表の中と文の中の `verify --only …` と、npm run paperloom -- … を拾う。 */
function commandLines(text: string, names: readonly string[]): string[] {
  const prefix = /^(?:npm run (?:--silent )?paperloom -- |paperloom )/;
  return [...text.matchAll(/`([^`\n]+)`/g)]
    .map((match) => match[1]!)
    .filter((code) => prefix.test(code) || names.includes(code.split(' ')[0]!))
    .map((code) => code.replace(prefix, ''))
    .filter((code) => /^[a-z]/.test(code));
}

describe('AI エージェント用の手順', () => {
  it.each(DOCUMENTS)('%s に書いたコマンドとオプションが、CLI にある', async (path) => {
    const usages = await commandUsages();
    const lines = commandLines(await read(path), [...usages.keys()]);
    expect(lines.length).toBeGreaterThan(5);
    for (const line of lines) {
      const usage = usages.get(line.split(' ')[0]!);
      expect(usage, line).toBeDefined();
      for (const [option] of line.matchAll(/--[a-z-]+/g)) {
        if (option !== '--help') expect(usage, line).toContain(option);
      }
    }
  });

  it('SKILL に、新規作成・修正・レビューの手順と、不合格のときの扱いがある', async () => {
    const headings = [...(await read(SKILL)).matchAll(/^## (.+)$/gm)].map((match) => match[1]);
    expect(headings).toEqual(
      expect.arrayContaining([
        'When a check fails',
        'Workflow: new form',
        'Workflow: update',
        'Workflow: review',
      ]),
    );
  });

  it('AGENTS.md が案内するファイルがすべてある', async () => {
    const links = [...(await read('AGENTS.md')).matchAll(/\]\(([^)]+)\)/g)].map((m) => m[1]!);
    expect(links).toContain(SKILL);
    for (const link of links) await expect(access(new URL(link, ROOT))).resolves.toBeUndefined();
  });
});
