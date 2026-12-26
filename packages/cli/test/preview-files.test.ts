import {
  chmodSync,
  mkdirSync,
  mkdtempSync,
  openSync,
  closeSync,
  rmSync,
  symlinkSync,
  writeFileSync,
} from 'node:fs';
import { createServer, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import {
  contentTypeOf,
  listJsonFiles,
  resolvePreviewFile,
  serveFile,
} from '../src/lib/preview-files.mjs';

/**
 * プレビューの開発サーバが、開いたフォルダの中のファイルだけを返すことを確かめる（README の「注意」）。
 * 以前はパスの文字列だけで確かめていたので、フォルダの中のリンク（シンボリックリンク・ジャンクション）を
 * たどって、フォルダの外のファイルを返していた。
 */
let base: string;
let root: string;

/** リンクを作る。作れない（Windows で権限がない）ときは false。 */
function tryLink(target: string, path: string, type: 'junction' | 'file'): boolean {
  try {
    symlinkSync(target, path, type);
    return true;
  } catch {
    return false;
  }
}

beforeAll(() => {
  base = mkdtempSync(join(tmpdir(), 'paperloom-preview-files-'));
  root = join(base, 'root');
  mkdirSync(join(root, 'sub'), { recursive: true });
  mkdirSync(join(base, 'outside'));
  writeFileSync(join(root, 'sub', 'a.json'), '{}');
  writeFileSync(join(root, 'logo.SVG'), '<svg/>');
  writeFileSync(join(base, 'outside', 'secret.json'), '{"secret":true}');
  writeFileSync(join(base, 'root-sibling.json'), '{}');
});

afterAll(() => {
  rmSync(base, { recursive: true, force: true });
});

describe('resolvePreviewFile', () => {
  it('フォルダの中のファイルの場所にする', () => {
    expect(resolvePreviewFile(root, '/sub/a.json')).toBe(join(root, 'sub', 'a.json'));
    expect(resolvePreviewFile(root, '/sub/%61.json')).toBe(join(root, 'sub', 'a.json'));
  });

  it.each([
    '/../outside/secret.json',
    '/..%2foutside%2fsecret.json',
    '/..%5coutside%5csecret.json',
    '/%2e%2e/outside/secret.json',
    '/%2e%2e%2froot-sibling.json',
    '/C:%5cWindows%5cwin.ini',
    '/%2fetc%2fpasswd',
  ])('フォルダの外を指すパス（%s）は返さない', (path) => {
    expect(resolvePreviewFile(root, path)).toBeUndefined();
  });

  it('ないファイル・フォルダ・% の書き方の誤り・NUL は、例外にせずに返さない', () => {
    expect(resolvePreviewFile(root, '/missing.json')).toBeUndefined();
    expect(resolvePreviewFile(root, '/sub')).toBeUndefined();
    expect(resolvePreviewFile(root, '/100%-x.json')).toBeUndefined();
    expect(resolvePreviewFile(root, '/%E0%A4%A')).toBeUndefined();
    expect(resolvePreviewFile(root, '/sub/a.json%00')).toBeUndefined();
  });

  it('フォルダの外を指すジャンクション（ディレクトリのリンク）の先は返さない', (context) => {
    if (!tryLink(join(base, 'outside'), join(root, 'linked'), 'junction')) {
      context.skip();
      return;
    }
    expect(resolvePreviewFile(root, '/linked/secret.json')).toBeUndefined();
    expect(listJsonFiles(root)).not.toContain('linked/secret.json');
  });

  it('フォルダの外を指すファイルのリンクは返さない', (context) => {
    // Windows では、開発者モードか管理者の権限がないとファイルのリンクを作れない。
    if (!tryLink(join(base, 'outside', 'secret.json'), join(root, 'secret.json'), 'file')) {
      context.skip();
      return;
    }
    expect(resolvePreviewFile(root, '/secret.json')).toBeUndefined();
    expect(listJsonFiles(root)).not.toContain('secret.json');
  });

  it('フォルダの中を指すリンクの先は返す', (context) => {
    if (!tryLink(join(root, 'sub'), join(root, 'alias'), 'junction')) {
      context.skip();
      return;
    }
    expect(resolvePreviewFile(root, '/alias/a.json')).toBe(join(root, 'sub', 'a.json'));
  });

  it('開いたフォルダ自体がリンクでも、中のファイルは返す', (context) => {
    const linkedRoot = join(base, 'linked-root');
    if (!tryLink(root, linkedRoot, 'junction')) {
      context.skip();
      return;
    }
    expect(resolvePreviewFile(linkedRoot, '/sub/a.json')).toBe(join(root, 'sub', 'a.json'));
    expect(resolvePreviewFile(linkedRoot, '/../outside/secret.json')).toBeUndefined();
  });
});

describe('listJsonFiles', () => {
  it('フォルダの中の JSON を、/ 区切りの相対パスで返す', () => {
    expect(listJsonFiles(root)).toContain('sub/a.json');
    expect(listJsonFiles(root).every((file) => !file.includes('\\'))).toBe(true);
  });
});

describe('contentTypeOf', () => {
  it('拡張子の大文字・小文字を問わない（logo.SVG を画像として返す）', () => {
    expect(contentTypeOf('logo.SVG')).toBe('image/svg+xml');
    expect(contentTypeOf('photo.JPG')).toBe('image/jpeg');
    expect(contentTypeOf('form.Json')).toBe('application/json; charset=utf-8');
    expect(contentTypeOf('notes.txt')).toBe('application/octet-stream');
  });
});

describe('serveFile', () => {
  let server: Server;
  let url: string;

  beforeAll(async () => {
    server = createServer((request, response) =>
      serveFile(root, request.url ?? '/', response, () => response.writeHead(404).end()),
    );
    await new Promise<void>((done) => server.listen(0, '127.0.0.1', done));
    url = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
  });

  afterAll(() => {
    server.close();
  });

  it('フォルダの中のファイルを、拡張子に合う種類で返す', async () => {
    const response = await fetch(`${url}/logo.SVG`);
    expect(response.status).toBe(200);
    expect(response.headers.get('content-type')).toBe('image/svg+xml');
    expect(await response.text()).toBe('<svg/>');
  });

  it('外を指すパスと読めないパスは、次の処理に回す', async () => {
    expect((await fetch(`${url}/..%2froot-sibling.json`)).status).toBe(404);
    expect((await fetch(`${url}/100%-x.json`)).status).toBe(404);
  });

  it('開けないファイル（保存中など）は、プロセスを止めずに失敗を返す', async (context) => {
    const file = join(root, 'locked.json');
    writeFileSync(file, '{}');
    chmodSync(file, 0o000);
    // Windows や管理者の権限では、読む権限を外しても開けるので確かめられない。
    try {
      closeSync(openSync(file, 'r'));
      context.skip();
      return;
    } catch {
      // 開けないので確かめられる。
    }
    expect((await fetch(`${url}/locked.json`)).status).toBe(500);
    expect((await fetch(`${url}/sub/a.json`)).status).toBe(200);
  });
});
