// 静的検査の設定。開発標準のうち、機械で確かめられるものをここで強制する。
// 決まりが実際に検査されることは test/consistency/eslint-rules.test.ts で確かめる。
import { builtinModules } from 'node:module';
import eslintConfigPrettier from 'eslint-config-prettier';
import pluginVue from 'eslint-plugin-vue';
import globals from 'globals';
import tseslint from 'typescript-eslint';

/** 既定のエクスポートの形のうち、export default 以外のもの（export { x as default } など）。開発標準 5章 */
const RESTRICTED_DEFAULT_EXPORTS = {
  restrictDefaultExports: { named: true, defaultFrom: true, namedFrom: true, namespaceFrom: true },
};

/** core で使わない Node.js のグローバル。開発標準 2章（core は画面にも Node.js にも依存しない） */
const NODE_GLOBALS = [
  'process',
  'Buffer',
  '__dirname',
  '__filename',
  'require',
  'module',
  'exports',
  'global',
];

export default tseslint.config(
  {
    ignores: [
      '**/dist/**',
      'output/**',
      'coverage/**',
      'schema/**',
      '**/node_modules/**',
      // 生成物（scripts/generate/skill-validator.mjs が作る）
      '.claude/skills/paperloom-form-authoring/scripts/validate.mjs',
    ],
  },
  ...tseslint.configs.recommended,
  ...pluginVue.configs['flat/recommended'],
  {
    files: ['**/*.vue'],
    languageOptions: {
      parserOptions: { parser: tseslint.parser },
      globals: globals.browser,
    },
  },
  {
    // 開発標準 5章・11章
    rules: {
      '@typescript-eslint/no-explicit-any': 'error',
      '@typescript-eslint/no-non-null-assertion': 'error',
      '@typescript-eslint/consistent-type-imports': 'error',
      'no-eval': 'error',
      'no-implied-eval': 'error',
      'no-new-func': 'error',
      'vue/no-v-html': 'error',
      // 文字列を HTML として読ませる経路を作らない（開発標準 11章）。テストでは部品の組み立てに使ってよい。
      'no-restricted-properties': [
        'error',
        ...['innerHTML', 'outerHTML', 'insertAdjacentHTML'].map((property) => ({
          property,
          message: '文字列を HTML として読ませないでください（開発標準 11章）',
        })),
        ...['write', 'writeln'].map((property) => ({
          object: 'document',
          property,
          message: '文字列を HTML として読ませないでください（開発標準 11章）',
        })),
      ],
      'max-depth': ['error', 3],
      'max-lines-per-function': ['warn', { max: 40, skipBlankLines: true, skipComments: true }],
      'max-lines': ['warn', { max: 350, skipBlankLines: true, skipComments: true }],
      'no-restricted-syntax': [
        'error',
        {
          selector: 'ExportDefaultDeclaration',
          message: '名前付きエクスポートを使ってください（開発標準 5章）',
        },
      ],
      'no-restricted-exports': ['error', RESTRICTED_DEFAULT_EXPORTS],
    },
  },
  {
    // Vue の単一ファイルコンポーネントと設定ファイルは、既定のエクスポートが決まりになっている。
    files: ['**/*.vue', '**/*.config.ts', '**/*.config.js'],
    rules: { 'no-restricted-syntax': 'off', 'no-restricted-exports': 'off' },
  },
  {
    // core は画面にも Node.js にも依存しない（開発標準 2章）。コマンドだけは Node.js を使う。
    files: ['packages/core/src/**/*.ts'],
    ignores: ['packages/core/src/cli/**'],
    rules: {
      'no-restricted-imports': [
        'error',
        {
          // node: を付けない書き方（fs・path など）も止める。名前と完全に一致するものだけにし、
          // 相対パスの中の同じ名前（./path/x.js）は止めない。
          paths: builtinModules.map((name) => ({
            name,
            message: 'core から Node.js の機能を使わないでください',
          })),
          patterns: [
            {
              group: ['node:*', 'vue', '@paperloom/vue'],
              message: 'core から画面や Node.js の機能を使わないでください',
            },
          ],
        },
      ],
      'no-restricted-globals': [
        'error',
        ...NODE_GLOBALS.map((name) => ({
          name,
          message: 'core から Node.js の機能を使わないでください',
        })),
      ],
    },
  },
  {
    // テストでは、仕様に合わない値を作るために any と ! を使ってよい。長い表形式のテストも認める。
    // 画面の部品のテストで、調べる DOM を組み立てるために innerHTML を使ってよい（入れるのはテストの固定の文字列）。
    files: ['**/test/**/*.ts'],
    rules: {
      '@typescript-eslint/no-explicit-any': 'off',
      '@typescript-eslint/no-non-null-assertion': 'off',
      'max-lines-per-function': 'off',
      'no-restricted-properties': 'off',
    },
  },
  {
    files: ['scripts/**/*.mjs', 'packages/cli/src/**/*.mjs', '**/*.config.ts', '**/*.config.js'],
    languageOptions: { globals: globals.node },
  },
  {
    files: ['examples/**/*.vue', 'tools/**/*.vue'],
    rules: { 'vue/multi-word-component-names': 'off' },
  },
  eslintConfigPrettier,
);
