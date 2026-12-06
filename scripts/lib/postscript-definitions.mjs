// PostScript で書かれた定義（/名前 値 def の並び）を読む、小さな解釈器。
// bwip-js の barcode.ps にある GS1 の AI の規則の表を読むために使う（scripts/lib/gs1-syntax.mjs）。
// 表を読むのに要る命令だけを扱い、知らない命令や形があれば、違う値を黙って作らずに例外にする。

const MARK = Symbol('mark');
const TOKEN = /\s+|%[^\n]*|<<|>>|[[\]{}]|\((?:\\.|[^\\()])*\)|\/?[^\s/[\]{}()<>%]+/y;

/** @typedef {{ procedure: Item[] }} Procedure { } で囲んだ手続き（中の字句と手続きの並び） */
/** @typedef {string | Procedure} Item 実行する字句か手続き */
/**
 * @typedef {object} State 実行中の状態
 * @property {unknown[]} stack 値と、<< か [ の印（MARK）を積んだもの
 * @property {Map<string, unknown>} definitions def で定義した名前と値
 */

/**
 * PostScript の文を実行し、def で定義した名前と値を返す。
 * 辞書は Map、配列は配列、名前と文字列はどちらも文字列（PostScript では辞書のキーとして同じ）、手続きは { procedure } にする。
 *
 * @param {string} source PostScript の文
 * @returns {Map<string, unknown>} 定義した名前と値（定義した順）
 * @example readPostScriptDefinitions('/a << /b [ (c) ] >> def') // Map { 'a' => Map { 'b' => ['c'] } }
 */
export function readPostScriptDefinitions(source) {
  /** @type {State} */
  const state = { stack: [], definitions: new Map() };
  execute(nest(tokenize(source)), state);
  if (state.stack.length !== 0) {
    throw new Error('PostScript を読んだ後に、使われない値が残りました');
  }
  return state.definitions;
}

/**
 * @param {string} source PostScript の文
 * @returns {string[]} 字句（空白と注釈を除く）
 */
function tokenize(source) {
  const pattern = new RegExp(TOKEN.source, 'y');
  const tokens = [];
  while (pattern.lastIndex < source.length) {
    const position = pattern.lastIndex;
    const match = pattern.exec(source);
    if (match === null) throw new Error(`PostScript の ${position} 文字目を読めません`);
    if (!/^(\s|%)/.test(match[0])) tokens.push(match[0]);
  }
  return tokens;
}

/**
 * { } で囲んだ手続きを、中の字句の配列にまとめる。
 *
 * @param {readonly string[]} tokens 字句
 * @returns {Item[]} 字句と手続きの並び
 */
function nest(tokens) {
  /** @type {Item[]} */
  const items = [];
  // 開いている手続きの中身。最後のものに、次の字句を入れる。
  const open = [items];
  for (const token of tokens) {
    const current = open.at(-1) ?? items;
    if (token === '{') {
      /** @type {Item[]} */
      const procedure = [];
      current.push({ procedure });
      open.push(procedure);
    } else if (token === '}') {
      open.pop();
      if (open.length === 0) throw new Error('PostScript の } が多すぎます');
    } else {
      current.push(token);
    }
  }
  if (open.length !== 1) throw new Error('PostScript の { が閉じていません');
  return items;
}

/**
 * @param {readonly Item[]} items 実行する字句と手続き
 * @param {State} state 実行中の状態
 */
function execute(items, state) {
  for (const item of items) {
    // 手続きは、forall などの命令が使う値として積む。
    if (typeof item === 'object') {
      state.stack.push(item);
      continue;
    }
    const literal = literalOf(item);
    if (literal !== undefined) {
      state.stack.push(literal);
      continue;
    }
    // OPERATORS[item] だけで引くと、constructor や toString のような Object.prototype の名前が
    // 命令として見つかり、例外にならずに違う値を作ってしまう。自分の持つ名前だけを命令とする。
    const operator = Object.hasOwn(OPERATORS, item) ? OPERATORS[item] : undefined;
    if (operator === undefined) {
      throw new Error(`PostScript の読めない命令「${item}」があります`);
    }
    operator(state);
  }
}

/**
 * 値を表す字句ならその値。命令なら undefined。
 *
 * @param {string} item 字句
 * @returns {number | boolean | string | undefined} 値
 */
function literalOf(item) {
  if (/^-?\d+$/.test(item)) return Number(item);
  if (item === 'true' || item === 'false') return item === 'true';
  if (item.startsWith('/')) return item.slice(1);
  if (item.startsWith('(')) return item.slice(1, -1).replace(/\\(.)/g, unescapeCharacter);
  return undefined;
}

/**
 * @param {string} escape エスケープ（\( など）
 * @param {string} character \ の後ろの文字
 * @returns {string} 戻した文字
 */
function unescapeCharacter(escape, character) {
  if ('()\\'.includes(character)) return character;
  throw new Error(`PostScript の文字列に、読めないエスケープ ${escape} があります`);
}

/** @type {Readonly<Record<string, (state: State) => void>>} */
const OPERATORS = {
  '<<': ({ stack }) => stack.push(MARK),
  '[': ({ stack }) => stack.push(MARK),
  '>>': ({ stack }) => stack.push(dictionaryOf(popToMark(stack))),
  ']': ({ stack }) => stack.push(popToMark(stack)),
  exch: ({ stack }) => {
    const top = pop(stack);
    const below = pop(stack);
    stack.push(top, below);
  },
  dup: ({ stack }) => {
    const top = pop(stack);
    stack.push(top, top);
  },
  pop: ({ stack }) => pop(stack),
  add: ({ stack }) => stack.push(numberOf(pop(stack), 'add') + numberOf(pop(stack), 'add')),
  readonly: () => undefined,
  def: ({ stack, definitions }) => {
    const value = pop(stack);
    const name = pop(stack);
    // 名前（/a）でないキーで定義すると、表を読む側が名前で引けないため。
    if (typeof name !== 'string')
      throw new Error(`PostScript の def の名前が名前ではありません：${name}`);
    definitions.set(name, value);
  },
  forall: (state) => {
    const procedure = pop(state.stack);
    if (!isProcedure(procedure)) {
      throw new Error('PostScript の forall に、手続きでない値が渡されました');
    }
    for (const element of elementsOf(pop(state.stack))) {
      state.stack.push(element);
      execute(procedure.procedure, state);
    }
  },
};

/**
 * @param {unknown} value 値
 * @returns {value is Procedure} 手続き（{ } で囲んだもの）か
 */
function isProcedure(value) {
  return typeof value === 'object' && value !== null && 'procedure' in value;
}

/**
 * @param {unknown[]} stack スタック
 * @returns {unknown} 一番上の値（取り除く）
 * @throws {Error} 値がない（空か、一番上が << か [ の印）とき
 */
function pop(stack) {
  if (stack.length === 0 || stack.at(-1) === MARK) {
    throw new Error('PostScript を読む途中で、値が足りません');
  }
  return stack.pop();
}

/**
 * @param {unknown} value 値
 * @param {string} operator 値を使う命令の名前（誤りの説明に使う）
 * @returns {number} 数
 * @throws {Error} 数でないとき
 */
function numberOf(value, operator) {
  if (typeof value !== 'number') {
    throw new Error(`PostScript の ${operator} に、数でない値が渡されました：${value}`);
  }
  return value;
}

/**
 * @param {unknown[]} stack スタック
 * @returns {unknown[]} 一番上の印（<< か [）より上の値。印も取り除く
 */
function popToMark(stack) {
  const start = stack.lastIndexOf(MARK);
  if (start < 0) throw new Error('PostScript の >> か ] に対応する << か [ がありません');
  return stack.splice(start).slice(1);
}

/**
 * @param {readonly unknown[]} items キーと値を交互に並べたもの
 * @returns {Map<unknown, unknown>} 辞書
 */
function dictionaryOf(items) {
  if (items.length % 2 !== 0) throw new Error('PostScript の辞書のキーと値の数が合いません');
  const dictionary = new Map();
  for (let index = 0; index < items.length; index += 2) {
    dictionary.set(items[index], items[index + 1]);
  }
  return dictionary;
}

/**
 * forall で順に取り出す要素。文字列は文字コードの並び。
 *
 * @param {unknown} collection 配列か文字列
 * @returns {readonly unknown[]} 要素
 */
function elementsOf(collection) {
  if (Array.isArray(collection)) return collection;
  if (typeof collection === 'string') {
    return [...collection].map((character) => character.charCodeAt(0));
  }
  throw new Error('PostScript の forall に、配列でも文字列でもない値が渡されました');
}
