import type * as NodeFs from 'node:fs';
import { mkdir, mkdtemp, rm, writeFile } from 'node:fs/promises';
import { createServer, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { Readable } from 'node:stream';
import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest';
import { createFormsMiddleware } from '../forms-middleware.js';

/** 開けないファイルの名前。保存中のファイル（Windows の EBUSY）のように、読み始めると失敗する。 */
const BUSY_FILE = 'busy.json';

vi.mock('node:fs', async (importOriginal) => {
  const actual = await importOriginal<typeof NodeFs>();
  return {
    ...actual,
    createReadStream: (path: string, ...rest: []) => {
      if (!path.endsWith(BUSY_FILE)) return actual.createReadStream(path, ...rest);
      // 本物の ReadStream と同じく、開けないときは読み始める前に error を出す。
      const stream = new Readable({ read: () => undefined });
      process.nextTick(() =>
        stream.destroy(
          Object.assign(new Error('EBUSY: resource busy or locked'), { code: 'EBUSY' }),
        ),
      );
      return stream;
    },
  };
});

/**
 * 開発サーバが帳票の置き場（samples）を /forms/ で返すミドルウェア。
 * 以前は、% の書き方が誤った URL（/forms/100%-x.json）で decodeURIComponent の例外が外に出て 500 になり、
 * 拡張子が大文字の画像（logo.PNG）を種類の分からないファイル（application/octet-stream）として返していた。
 */
describe('createFormsMiddleware', () => {
  let directory: string;
  let server: Server;
  let url: string;

  beforeAll(async () => {
    directory = await mkdtemp(join(tmpdir(), 'paperloom-forms-middleware-'));
    const forms = join(directory, 'forms');
    await mkdir(join(forms, 'definitions'), { recursive: true });
    await writeFile(join(forms, 'catalog.json'), '{"forms":[]}');
    await writeFile(join(forms, 'definitions', 'label-v1.json'), '{}');
    await writeFile(join(forms, 'logo.PNG'), 'png');
    await writeFile(join(forms, 'mark.SVG'), '<svg/>');
    await writeFile(join(forms, BUSY_FILE), '{}');
    await writeFile(join(directory, 'secret.txt'), 'secret');
    const middleware = createFormsMiddleware(forms);
    // connect（Vite）と同じく、登録した場所（/forms）より後ろを request.url に入れて呼ぶ。
    // ミドルウェアが投げた例外は 500 にし、next は次の処理（ここでは目印を付けた 404）に回す。
    server = createServer((request, response) => {
      try {
        middleware(request, response, () => response.writeHead(404, { 'x-next': 'yes' }).end());
      } catch {
        response.writeHead(500).end();
      }
    });
    await new Promise<void>((done) => server.listen(0, '127.0.0.1', done));
    url = `http://127.0.0.1:${(server.address() as AddressInfo).port}/`;
  });

  afterAll(async () => {
    server.close();
    await rm(directory, { recursive: true, force: true });
  });

  it('置き場の中のファイルを、拡張子に合う種類で、毎回確かめ直すように返す', async () => {
    const catalog = await fetch(`${url}catalog.json`);
    expect(catalog.status).toBe(200);
    expect(catalog.headers.get('content-type')).toBe('application/json');
    expect(catalog.headers.get('cache-control')).toBe('no-cache');
    expect(await catalog.text()).toBe('{"forms":[]}');
    expect((await fetch(`${url}definitions/label-v1.json`)).status).toBe(200);
  });

  it.each([
    ['logo.PNG', 'image/png'],
    ['mark.SVG', 'image/svg+xml'],
  ])('拡張子の大文字・小文字は問わない（%s）', async (name, type) => {
    const image = await fetch(`${url}${name}`);
    expect(image.status).toBe(200);
    expect(image.headers.get('content-type')).toBe(type);
  });

  it('% の書き方が誤った URL は 400 にし、その後も返し続ける', async () => {
    expect((await fetch(`${url}100%-x.json`)).status).toBe(400);
    expect((await fetch(`${url}%E0%A4%A`)).status).toBe(400);
    // NUL を含むパスは、ファイルを調べる処理（statSync）が例外にする。
    expect((await fetch(`${url}%00`)).status).toBe(400);
    expect((await fetch(`${url}catalog%00.json`)).status).toBe(400);
    expect((await fetch(`${url}catalog.json`)).status).toBe(200);
  });

  it('読み始めて失敗したファイルは 500 にし、開発サーバを止めずに返し続ける', async () => {
    // 以前は読み込みの誤りを受ける人がいなかったので、保存中のファイルを開くと開発サーバのプロセスごと落ちていた。
    expect((await fetch(`${url}${BUSY_FILE}`)).status).toBe(500);
    expect((await fetch(`${url}catalog.json`)).status).toBe(200);
  });

  it('置き場の外のファイルと、ないファイルは返さずに次の処理に回す', async () => {
    for (const path of ['..%2Fsecret.txt', 'definitions/..%2F..%2Fsecret.txt', 'missing.json']) {
      const response = await fetch(`${url}${path}`);
      expect(response.status).toBe(404);
      expect(response.headers.get('x-next')).toBe('yes');
    }
  });
});
