import { writeFileSync } from 'node:fs';
import { request } from 'node:http';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { startPreviewServer } from '../src/preview-server.mjs';
import { createProject } from './project.js';

const TIMEOUT_MS = 10_000;

describe('startPreviewServer', () => {
  it('開いたフォルダの一覧を返し、保存したファイルを知らせる', async () => {
    const folder = join(createProject(), 'forms');
    const { url, close } = await startPreviewServer(folder, 0);
    try {
      const list = (await (await fetch(`${url}__preview/files`)).json()) as { files: string[] };
      expect(list.files).toEqual(['batch.json', 'catalog.json', 'item-label-v2.json']);
      const signal = AbortSignal.timeout(TIMEOUT_MS);
      const reader = (await fetch(`${url}__preview/events`, { signal })).body!.getReader();
      await reader.read();
      writeFileSync(join(folder, 'batch.json'), '[]');
      const { value } = await reader.read();
      expect(new TextDecoder().decode(value)).toContain('"path":"batch.json"');
      await reader.cancel();
    } finally {
      close();
    }
  });

  it('ほかの名前で来た要求には答えない（DNS リバインディング）', async () => {
    const { url, close } = await startPreviewServer(createProject(), 0);
    try {
      const status = await new Promise((resolve, reject) => {
        const headers = { host: 'example.com' };
        request(`${url}__preview/files`, { headers }, ({ statusCode }) => resolve(statusCode))
          .on('error', reject)
          .end();
      });
      expect(status).toBe(403);
    } finally {
      close();
    }
  });

  it('使われているポートは、別の番号を指定するように知らせる', async () => {
    const folder = createProject();
    const { url, close } = await startPreviewServer(folder, 0);
    try {
      const port = Number(new URL(url).port);
      await expect(startPreviewServer(folder, port)).rejects.toThrow(`ポート ${port}`);
    } finally {
      close();
    }
  });
});
