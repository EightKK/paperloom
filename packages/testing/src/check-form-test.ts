import type { FormDefinition, RenderTrace, TraceEntry } from '@paperloom/core';
import { checkEntry, checkMinFont, type EntryMismatch } from './check-entry.js';
import { definitionPartsOf, PAGE_NUMBER_PATH, type DefinitionParts } from './definition-parts.js';
import type { FormTest, FormTestAssertion } from './form-test.js';
import type { FormTestFailure } from './form-test-failure.js';

/** 期待値と描画の記録を比べるときに渡すもの。 */
export interface FormTestInput {
  readonly test: FormTest;
  /** 描いた帳票定義（派生定義は、基の定義と重ねた後のもの）。 */
  readonly definition: FormDefinition;
  /** 描画の記録。value・text を確かめるには、値を含めて記録したものを渡す。 */
  readonly trace: RenderTrace;
  /**
   * 失敗に、印字データの値（value・text の期待値と実測値）を含めるか。省略すると含めない。実データで描いた
   * 記録を確かめたときに、得意先名や金額がログに残らないようにするため。
   */
  readonly disclosesValues?: boolean | undefined;
}

export interface FormTestResult {
  readonly failures: readonly FormTestFailure[];
  /**
   * 測れないために確かめなかったことの数。ブラウザで描いた flow の帳票の、ページと位置（ADR 0009）だけを数える。
   * 0 でなければ、Java の記録でも確かめる必要がある。
   */
  readonly unmeasured: number;
}

/**
 * 描画の記録が、期待値どおりかを確かめる。
 *
 * @example
 * const { failures } = checkFormTest({ test, definition, trace, disclosesValues: true });
 * failures.map(formatFormTestFailure);
 */
export function checkFormTest(input: FormTestInput): FormTestResult {
  const { test, trace } = input;
  const reporter = reporterOf(input);
  const actualForm = { form: trace.formId, version: trace.formVersion };
  if (trace.formId !== test.form || trace.formVersion !== test.version) {
    const expected = { form: test.form, version: test.version };
    return {
      failures: [reporter.fail({ code: 'form_mismatch', expected, actual: actualForm })],
      unmeasured: 0,
    };
  }
  const parts = definitionPartsOf(input.definition);
  // 前のページの続き（分けた行と、繰り返した見出し）は、同じものを2回数えないように除く。
  const entries = trace.entries.filter((entry) => entry.continued === undefined);
  const isPaged = trace.pageCount !== null;
  const results = test.assertions.map((assertion, index) =>
    isPaged || !needsPage(assertion)
      ? checkAssertion(assertion, entries, parts, isPaged, reporter.forAssertion(assertion, index))
      : undefined,
  );
  return {
    failures: [
      ...checkPageCount(test, trace, reporter),
      ...checkAllFonts(test, trace, reporter),
      ...results.flatMap((failures) => failures ?? []),
    ],
    unmeasured:
      results.filter((failures) => failures === undefined).length +
      (!isPaged && test.pageCount !== undefined ? 1 : 0),
  };
}

/** ページか位置が分からないと確かめられないか。ページ番号の文字も、印刷のときにブラウザが描くので読めない。 */
function needsPage({ page, boundsMm, path }: FormTestAssertion): boolean {
  return page !== undefined || boundsMm !== undefined || path === PAGE_NUMBER_PATH;
}

type FailureDetails = EntryMismatch & Pick<FormTestFailure, 'id' | 'path' | 'position'>;

/** 失敗に、テストと帳票の名前を付ける。値を出さない指定では、期待値と実測値を除く。 */
interface Reporter {
  fail(details: FailureDetails): FormTestFailure;
  forAssertion(assertion: FormTestAssertion, assertionIndex: number): Reporter;
}

function reporterOf(
  input: FormTestInput,
  extra: Pick<FormTestFailure, 'assertionIndex' | 'description'> = {},
): Reporter {
  const { test, trace } = input;
  return {
    fail({ containsData, expected, actual, ...details }) {
      const isRedacted = containsData === true && input.disclosesValues !== true;
      return {
        testName: test.name,
        form: test.form,
        version: test.version,
        dataset: test.dataset,
        renderer: trace.renderer,
        ...extra,
        ...details,
        ...(isRedacted ? { isRedacted } : { expected, actual }),
      };
    },
    forAssertion: ({ description }, assertionIndex) =>
      reporterOf(input, {
        assertionIndex,
        ...(description === undefined ? {} : { description }),
      }),
  };
}

function checkPageCount(test: FormTest, trace: RenderTrace, reporter: Reporter) {
  const { pageCount: expected } = test;
  const { pageCount: actual } = trace;
  if (expected === undefined || actual === null || expected === actual) return [];
  return [reporter.fail({ code: 'page_count', expected, actual })];
}

function checkAllFonts(test: FormTest, trace: RenderTrace, reporter: Reporter): FormTestFailure[] {
  const isPaged = trace.pageCount !== null;
  return trace.entries
    .filter((entry) => entry.visible && entry.fontPt !== undefined)
    .filter((entry) => isPaged || entry.type !== 'pageNumber')
    .flatMap((entry) =>
      checkMinFont(test.minFontPt, entry).map((mismatch) =>
        reporter.fail({ ...mismatch, ...placeOf(entry) }),
      ),
    );
}

function checkAssertion(
  assertion: FormTestAssertion,
  entries: readonly TraceEntry[],
  parts: DefinitionParts,
  isPaged: boolean,
  reporter: Reporter,
): FormTestFailure[] {
  const path = pathOf(assertion, parts);
  const target = {
    ...(assertion.id === undefined ? {} : { id: assertion.id }),
    ...(path === undefined ? {} : { path }),
  };
  if (path === undefined || !parts.paths.has(path)) {
    return [reporter.fail({ code: 'unknown_target', ...target })];
  }
  const candidates = entries.filter((entry) => entry.path === path && isSelected(entry, assertion));
  if (assertion.isEmpty !== undefined && candidates.some(hasUnknownText)) {
    return [reporter.fail({ code: 'undetermined', ...target })];
  }
  const isVisible = assertion.visible ?? true;
  const matched = candidates.filter((entry) => entry.visible === isVisible);
  const { count } = assertion;
  if (count === undefined && candidates.length !== 1) {
    const code = candidates.length === 0 ? 'not_found' : 'ambiguous';
    return [reporter.fail({ code, ...target, expected: 1, actual: candidates.length })];
  }
  if (count === undefined && matched.length === 0) {
    const place = candidates.map(placeOf)[0] ?? target;
    return [reporter.fail({ code: 'visible', ...place, expected: isVisible, actual: !isVisible })];
  }
  return [
    ...checkCount(count, matched.length, target, reporter),
    ...matched.flatMap((entry) =>
      checkEntry(entry, assertion, isPaged).map((mismatch) =>
        reporter.fail({ ...mismatch, ...placeOf(entry) }),
      ),
    ),
  ];
}

function checkCount(
  expected: number | undefined,
  actual: number,
  target: Pick<FormTestFailure, 'id' | 'path'>,
  reporter: Reporter,
): FormTestFailure[] {
  if (expected === undefined || expected === actual) return [];
  return [reporter.fail({ code: 'count', ...target, expected, actual })];
}

function pathOf({ id, part, path }: FormTestAssertion, parts: DefinitionParts): string | undefined {
  if (id === undefined) return path;
  const base = parts.pathById.get(id);
  return base === undefined ? undefined : `${base}${part ?? ''}`;
}

function isSelected(entry: TraceEntry, assertion: FormTestAssertion): boolean {
  const names = ['page', 'recordIndex', 'copyId', 'slotIndex', 'rowIndex'] as const;
  return (
    names.every((name) => assertion[name] === undefined || assertion[name] === entry[name]) &&
    (assertion.isEmpty === undefined ||
      hasUnknownText(entry) ||
      (entry.visible && (entry.displayText === '') === assertion.isEmpty))
  );
}

/** 描いたのに、文字が分からないか（値を記録しなかったか、測れなかった）。 */
function hasUnknownText(entry: TraceEntry): boolean {
  return entry.visible && typeof entry.displayText !== 'string';
}

function placeOf(entry: TraceEntry): Pick<FormTestFailure, 'id' | 'path' | 'position'> {
  const { page, recordIndex, copyId, slotIndex, rowIndex } = entry;
  return {
    ...(entry.componentId === undefined ? {} : { id: entry.componentId }),
    path: entry.path,
    position: {
      page,
      recordIndex,
      ...(copyId === undefined ? {} : { copyId }),
      ...(slotIndex === undefined ? {} : { slotIndex }),
      ...(rowIndex === undefined ? {} : { rowIndex }),
    },
  };
}
