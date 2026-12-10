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

const SUBJECT = '品目ラベル 第2版 バッチ';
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
    const first = direct.send(PATH, SUBJECT);
    const second = direct.send(PATH, SUBJECT);
    expect(direct.isSending.value).toBe(true);
    answer(resultOf());
    await Promise.all([first, second]);
    expect(postJson).toHaveBeenCalledTimes(1);
    expect(postJson).toHaveBeenCalledWith(PATH);
    expect(direct.isSending.value).toBe(false);
    expect(direct.outcome.value?.message).toBe(
      '「品目ラベル 第2版 バッチ」をプリンタ「label」へ送りました',
    );
  });

  it('送れなかったら理由を出し、次の操作を受け付ける', async () => {
    vi.mocked(postJson).mockRejectedValueOnce(
      new ApiError('プリンタに接続できません。電源とネットワークを確かめてください。', 502, {
        reason: 'UNREACHABLE',
        documentSent: false,
      }),
    );
    const direct = useDirectPrint();
    await direct.send(PATH, SUBJECT);
    expect(direct.outcome.value).toEqual({
      isError: true,
      message: `「${SUBJECT}」をプリンタへ送れませんでした\nプリンタに接続できません。電源とネットワークを確かめてください。`,
      warnings: [],
    });
    expect(direct.isSending.value).toBe(false);
    vi.mocked(postJson).mockResolvedValueOnce(resultOf());
    await direct.send(PATH, SUBJECT);
    expect(direct.outcome.value?.isError).toBe(false);
  });

  it('送る場所がない（試し刷りのデータがない）ときは送らない', async () => {
    const direct = useDirectPrint();
    await direct.send(undefined, SUBJECT);
    expect(postJson).not.toHaveBeenCalled();
    expect(direct.outcome.value).toBeUndefined();
  });

  it('応答を待つあいだに選び直しても、あとから届いた成功は、送った帳票の名前を付けて出す', async () => {
    let answer: (value: PrintResult) => void = () => undefined;
    vi.mocked(postJson).mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          answer = (value) => resolve(value as never);
        }),
    );
    const direct = useDirectPrint();
    const sending = direct.send(PATH, SUBJECT);
    direct.clear();
    expect(direct.outcome.value).toBeUndefined();
    answer(resultOf());
    await sending;
    expect(direct.outcome.value?.isError).toBe(false);
    expect(direct.outcome.value?.message).toContain(`「${SUBJECT}」`);
    expect(direct.isSending.value).toBe(false);
  });

  it('応答を待つあいだに選び直しても、あとから届いた失敗（送ったかもしれない）は警告と名前を付けて出す', async () => {
    let fail: (cause: unknown) => void = () => undefined;
    vi.mocked(postJson).mockImplementationOnce(
      () =>
        new Promise((_resolve, reject) => {
          fail = reject;
        }),
    );
    const direct = useDirectPrint();
    const sending = direct.send(PATH, SUBJECT);
    direct.clear();
    fail(
      new ApiError('通信の途中で切れました', 502, {
        reason: 'CONNECTION_LOST',
        documentSent: true,
      }),
    );
    await sending;
    const outcome = direct.outcome.value;
    expect(outcome?.isError).toBe(true);
    expect(outcome?.message).toContain(`「${SUBJECT}」をプリンタへ送れませんでした`);
    expect(outcome?.message).toContain('通信の途中で切れました');
    expect(outcome?.warnings).toHaveLength(1);
    expect(outcome?.warnings[0]).toContain('印刷されたかもしれません');
    expect(direct.isSending.value).toBe(false);
  });

  it('結果の表示を消せる', async () => {
    vi.mocked(postJson).mockResolvedValue(resultOf());
    const direct = useDirectPrint();
    await direct.send(PATH, SUBJECT);
    direct.clear();
    expect(direct.outcome.value).toBeUndefined();
  });
});

describe('結果の文', () => {
  it('IPP ではジョブの番号を出す', () => {
    expect(
      sentOutcome(resultOf({ printer: 'office', jobId: 42, jobState: 'PENDING' }), SUBJECT),
    ).toEqual({
      isError: false,
      message: '「品目ラベル 第2版 バッチ」をプリンタ「office」へ送りました（ジョブ番号 42）',
      warnings: [],
    });
  });

  it('プリンタが無視した指定があれば、名前を並べて知らせる', () => {
    const outcome = sentOutcome(
      resultOf({ ignoredAttributes: ['print-scaling', 'copies'] }),
      SUBJECT,
    );
    expect(outcome.warnings).toHaveLength(1);
    expect(outcome.warnings[0]).toContain('print-scaling、copies');
  });

  it('文書を送り始めた後の失敗は、印刷されたかもしれないと知らせる', () => {
    const outcome = failedOutcome(
      new ApiError('通信の途中で切れました', 502, {
        reason: 'CONNECTION_LOST',
        documentSent: true,
      }),
      SUBJECT,
    );
    expect(outcome.isError).toBe(true);
    expect(outcome.message).toBe(
      `「${SUBJECT}」をプリンタへ送れませんでした\n通信の途中で切れました`,
    );
    expect(outcome.warnings).toHaveLength(1);
    expect(outcome.warnings[0]).toContain('印刷されたかもしれません');
    expect(outcome.warnings[0]).not.toContain('結果を受け取れませんでした');
  });

  it('文書を送っていないとサーバが答えたら、印刷されたかもしれないとは言わない', () => {
    const outcome = failedOutcome(
      new ApiError('プリンタに接続できません。電源とネットワークを確かめてください。', 502, {
        reason: 'UNREACHABLE',
        documentSent: false,
      }),
      SUBJECT,
    );
    expect(outcome.warnings).toEqual([]);
  });

  it('要求の誤り（4xx）は、印刷されたかもしれないとは言わない', () => {
    expect(
      failedOutcome(new ApiError('このプリンタでは使えない指定です', 400, {}), SUBJECT).warnings,
    ).toEqual([]);
    expect(
      failedOutcome(new ApiError('帳票定義に誤りがあります', 422, { reason: 'INVALID' }), SUBJECT)
        .warnings,
    ).toEqual([]);
  });

  it('応答を受け取れなかった（接続が切れた）ときは、結果が分からないので印刷されたかもしれないと知らせる', () => {
    const outcome = failedOutcome(new ApiError('サーバに接続できません', 0), SUBJECT);
    expect(outcome.warnings).toHaveLength(1);
    expect(outcome.warnings[0]).toContain('結果を受け取れませんでした');
    expect(outcome.warnings[0]).toContain('印刷されたかもしれません');
  });

  it('5xx で documentSent がない（中継のサーバの HTML など）ときは、印刷されたかもしれないと知らせる', () => {
    const outcome = failedOutcome(new ApiError('Gateway Timeout', 504, {}), SUBJECT);
    expect(outcome.warnings).toHaveLength(1);
    expect(outcome.warnings[0]).toContain('結果を受け取れませんでした');
  });

  it('5xx で documentSent が真偽値でないときも、印刷されたかもしれないと知らせる', () => {
    const outcome = failedOutcome(
      new ApiError('失敗しました', 500, { documentSent: 'false' }),
      SUBJECT,
    );
    expect(outcome.warnings).toHaveLength(1);
    expect(outcome.warnings[0]).toContain('結果を受け取れませんでした');
  });

  it('ApiError でない失敗（成功の応答を読めないなど）は、印刷されたかもしれないと知らせる', () => {
    const outcome = failedOutcome(new SyntaxError('Unexpected token < in JSON'), SUBJECT);
    expect(outcome.isError).toBe(true);
    expect(outcome.warnings).toHaveLength(1);
    expect(outcome.warnings[0]).toContain('結果を受け取れませんでした');
  });
});
