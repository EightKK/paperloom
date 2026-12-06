import { chmod, mkdir, mkdtemp, open, rm, writeFile } from 'node:fs/promises';
import type { Server } from 'node:http';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
// @ts-expect-error 型定義のないスクリプト（scripts/lib）を読み込む
import { mountedFileUrl, resolveFile, startStaticServer } from '../scripts/lib/static-server.mjs';

/** 確認用サーバーが、URL を割り当てたフォルダの中のファイルにだけ変換することを確かめる。 */
describe('resolveFile', () => {
  const root = join('srv', 'app');
  const mounts = { '/__check/definition/': join('home', 'forms') };

  it('URL のパスを、OS の区切りのファイルの場所にする', () => {
    expect(resolveFile(root, mounts, '/assets/index.js')).toBe(join(root, 'assets', 'index.js'));
    expect(resolveFile(root, mounts, '/')).toBe(join(root, 'index.html'));
  });

  it('割り当てたフォルダの URL は、そのフォルダのファイルにする', () => {
    expect(resolveFile(root, mounts, '/__check/definition/%E7%8F%BE%E5%93%81%E7%A5%A8.json')).toBe(
      join('home', 'forms', '現品票.json'),
    );
  });

  it('.. を含む URL も、配信するフォルダの外には出ない', () => {
    // .. は先に取り除かれるので、どちらもアプリのフォルダの中のファイルになる。
    expect(resolveFile(root, mounts, '/../secret.txt')).toBe(join(root, 'secret.txt'));
    expect(resolveFile(root, mounts, '/__check/definition/..%2F..%2F..%2Fsecret.txt')).toBe(
      join(root, 'secret.txt'),
    );
  });
});

describe('mountedFileUrl', () => {
  const directory = join('home', 'forms');
  const mounts = { '/__check/definition/': directory };

  // render-check は、帳票定義のファイル名をそのまま URL に入れていた。% の後ろは文字の番号として読まれ、
  // # から後ろは URL の断片、? から後ろは問い合わせとして扱われるので、別のファイルを指すか読めなくなる。
  it.each(['100%-label.json', 'a#b.json', 'a?b.json', '現品票 v1.json', 'a%2F..%2Fb.json'])(
    'ファイル名（%s）をエスケープし、サーバーで同じファイルに戻せる',
    (name) => {
      const path = new URL(mountedFileUrl('/__check/definition/', name), 'http://localhost');
      expect(path.search).toBe('');
      expect(path.hash).toBe('');
      expect(resolveFile(join('srv', 'app'), mounts, path.pathname)).toBe(join(directory, name));
    },
  );
});

describe('startStaticServer', () => {
  let directory: string;
  let server: Server;
  let url: string;

  beforeAll(async () => {
    directory = await mkdtemp(join(tmpdir(), 'paperloom-static-server-'));
    await mkdir(join(directory, 'app'));
    await writeFile(join(directory, 'app', 'index.html'), '<p>ok</p>');
    await writeFile(join(directory, 'app', 'logo.SVG'), '<svg/>');
    ({ server, url } = await startStaticServer(join(directory, 'app')));
  });

  afterAll(async () => {
    server.close();
    await rm(directory, { recursive: true, force: true });
  });

  it('フォルダの中のファイルを、拡張子に合う種類で返す（拡張子の大文字・小文字は問わない）', async () => {
    const page = await fetch(url);
    expect(page.status).toBe(200);
    expect(await page.text()).toBe('<p>ok</p>');
    const image = await fetch(`${url}logo.SVG`);
    expect(image.headers.get('content-type')).toBe('image/svg+xml');
  });

  it('ないファイルは 404', async () => {
    expect((await fetch(`${url}missing.json`)).status).toBe(404);
  });

  // decodeURIComponent が投げる URIError を受け止めておらず、プロセスが止まっていた。
  it('% の書き方が誤った URL は 400 にし、その後も配信を続ける', async () => {
    expect((await fetch(`${url}100%-x.json`)).status).toBe(400);
    expect((await fetch(`${url}%E0%A4%A`)).status).toBe(400);
    expect((await fetch(url)).status).toBe(200);
  });

  it('読めないファイルは 500 にし、その後も配信を続ける', async (context) => {
    const file = join(directory, 'app', 'locked.json');
    await writeFile(file, '{}');
    await chmod(file, 0o000);
    // Windows や管理者の権限では、読む権限を外しても読めるので確かめられない。
    const isReadable = await open(file, 'r').then(
      async (handle) => (await handle.close(), true),
      () => false,
    );
    if (isReadable) {
      context.skip();
      return;
    }
    expect((await fetch(`${url}locked.json`)).status).toBe(500);
    expect((await fetch(url)).status).toBe(200);
  });
});
