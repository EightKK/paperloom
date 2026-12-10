import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError, getJson, postJson } from '../src/api/http.js';
import type { PrinterSummary, PrintResult } from '../src/api/types.js';
import { failedOutcome, sentOutcome, useDirectPrint } from '../src/samples/use-direct-print.js';

/**
 * プリンタへ直接送る操作の状態。プリンタの一覧を読めないときは送る操作を出さないこと、応答を待つあいだに
 * 2回目を送らないこと、結果（ジョブの番号・無視された指定・印刷されたかもしれないこと）を文にすることを確かめる。
 */

vi.mock(import('../src/api/http.js'), async (importOriginal) => ({
  ...(await importOriginal()),
  getJson: vi.fn(),
  postJson: vi.fn(),
}));

const PRINTERS: PrinterSummary[] = [
  { name: 'label', protocol: 'RAW' },
  { name: 'office', protocol: 'IPP' },
];

const PATH = 'api/samples/print?form=itemLabel&version=2&dataset=batch&labelSkip=0&printer=label';

function resultOf(overrides: Partial<PrintResult> = {}): PrintResult {
  return { printer: 'label', jobId: null, jobState: null, ignoredAttributes: [], ...overrides };
}

beforeEach(() => {
  vi.mocked(getJson).mockReset();
  vi.mocked(postJson).mockReset();
});

describe('プリンタの一覧', () => {
  it('読めたら最初のプリンタを選んでおく', async () => {
    vi.mocked(getJson).mockResolvedValue(PRINTERS);
    const direct = useDirectPrint();
    await direct.load();
    expect(getJson).toHaveBeenCalledWith('api/printers');
    expect(direct.printers.value).toEqual(PRINTERS);
    expect(direct.printer.value).toBe('label');
  });

  it('選んでいたプリンタが一覧に残っていれば、選び直さない', async () => {
    vi.mocked(getJson).mockResolvedValue(PRINTERS);
    const direct = useDirectPrint();
    direct.printer.value = 'office';
    await direct.load();
    expect(direct.printer.value).toBe('office');
  });

  it('読めないとき（サーバがない・古い）は、プリンタがないものとして扱う', async () => {
    vi.mocked(getJson).mockRejectedValue(new ApiError('見つかりません', 404));
    const direct = useDirectPrint();
    await direct.load();
    expect(direct.printers.value).toEqual([]);
    expect(direct.printer.value).toBeUndefined();
  });
});

describe('プリンタへ送る', () => {
  it('応答が届くまで、2回目を送らない', async () => {
    let answer: (value: PrintResult) => void = () => undefined;
    vi.mocked(postJson).mockImplementation(
      () =>
        new Promise((resolve) => {
          answer = (value) => resolve(value as never);
        }),
    );
    const direct = useDirectPrint();
    const first = direct.send(PATH);
    const second = direct.send(PATH);
    expect(direct.isSending.value).toBe(true);
    answer(resultOf());
    await Promise.all([first, second]);
    expect(postJson).toHaveBeenCalledTimes(1);
    expect(postJson).toHaveBeenCalledWith(PATH);
    expect(direct.isSending.value).toBe(false);
    expect(direct.outcome.value?.message).toBe('プリンタ「label」へ送りました');
  });

  it('送れなかったら理由を出し、次の操作を受け付ける', async () => {
    vi.mocked(postJson).mockRejectedValueOnce(
      new ApiError('socket://… に接続できません', 502, {
        reason: 'UNREACHABLE',
        documentSent: false,
      }),
    );
    const direct = useDirectPrint();
    await direct.send(PATH);
    expect(direct.outcome.value).toEqual({
      isError: true,
      message: 'socket://… に接続できません',
      warnings: [],
    });
    expect(direct.isSending.value).toBe(false);
    vi.mocked(postJson).mockResolvedValueOnce(resultOf());
    await direct.send(PATH);
    expect(direct.outcome.value?.isError).toBe(false);
  });

  it('送る場所がない（試し刷りのデータがない）ときは送らない', async () => {
    const direct = useDirectPrint();
    await direct.send(undefined);
    expect(postJson).not.toHaveBeenCalled();
    expect(direct.outcome.value).toBeUndefined();
  });

  it('結果の表示を消せる', async () => {
    vi.mocked(postJson).mockResolvedValue(resultOf());
    const direct = useDirectPrint();
    await direct.send(PATH);
    direct.clear();
    expect(direct.outcome.value).toBeUndefined();
  });
});

describe('結果の文', () => {
  it('IPP ではジョブの番号を出す', () => {
    expect(sentOutcome(resultOf({ printer: 'office', jobId: 42, jobState: 'PENDING' }))).toEqual({
      isError: false,
      message: 'プリンタ「office」へ送りました（ジョブ番号 42）',
      warnings: [],
    });
  });

  it('プリンタが無視した指定があれば、名前を並べて知らせる', () => {
    const outcome = sentOutcome(resultOf({ ignoredAttributes: ['print-scaling', 'copies'] }));
    expect(outcome.warnings).toHaveLength(1);
    expect(outcome.warnings[0]).toContain('print-scaling、copies');
  });

  it('文書を送り始めた後の失敗は、印刷されたかもしれないと知らせる', () => {
    const outcome = failedOutcome(
      new ApiError('通信の途中で切れました', 502, {
        reason: 'CONNECTION_LOST',
        documentSent: true,
      }),
    );
    expect(outcome.isError).toBe(true);
    expect(outcome.message).toBe('通信の途中で切れました');
    expect(outcome.warnings).toHaveLength(1);
    expect(outcome.warnings[0]).toContain('印刷されたかもしれません');
  });

  it('サーバに繋がらないなどの失敗は、印刷されたかもしれないとは言わない', () => {
    expect(failedOutcome(new Error('サーバに接続できません')).warnings).toEqual([]);
  });
});
