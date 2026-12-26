/**
 * @paperloom/testing の公開API。帳票に正しい値が出ることを、期待値ファイルと描画の記録で確かめる。
 * 描く手段（ブラウザ・Java）には依存しない。記録は @paperloom/vue の collectRenderTrace か、Java の onRenderTrace で作る。
 */
export {
  buildFormTestJsonSchema,
  DEFAULT_TOLERANCE_MM,
  FORM_TEST_VERSION,
  formTestSchema,
  parseFormTest,
  type FormTest,
  type FormTestAssertion,
  type FormTestProblem,
} from './form-test.js';
export { checkFormTest, type FormTestInput, type FormTestResult } from './check-form-test.js';
export {
  formatFormTestFailure,
  type FormTestFailure,
  type FormTestFailureCode,
} from './form-test-failure.js';
