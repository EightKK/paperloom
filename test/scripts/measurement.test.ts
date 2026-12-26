import { describe, expect, it } from 'vitest';
import { versionLineOf } from '../../scripts/lib/measurement.mjs';

/** 計測の記録（compare-renderers の measurement.json）に残す、コマンドの版。 */
describe('versionLineOf', () => {
  it('java が一緒に出す環境変数の中身を、記録に残さない', () => {
    const output =
      'Picked up JAVA_TOOL_OPTIONS: -Dhttps.proxyHost=proxy\nopenjdk version "21.0.1"\n';
    expect(versionLineOf(output)).toBe('openjdk version "21.0.1"');
  });

  it('改行が CRLF でも読む', () => {
    expect(versionLineOf('pdftoppm version 24.02.0\r\nCopyright\r\n')).toBe(
      'pdftoppm version 24.02.0',
    );
  });

  it('版の行がなければ「不明」にする', () => {
    expect(versionLineOf('')).toBe('不明');
  });
});
