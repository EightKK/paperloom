// PostScript で書かれた定義（/名前 値 def の並び）を読む、小さな解釈器。
// bwip-js の barcode.ps にある GS1 の AI の規則の表を読むために使う（scripts/lib/gs1-syntax.mjs）。
// 表を読むのに要る命令だけを扱い、知らない命令や形があれば、違う値を黙って作らずに例外にする。

const MARK = Symbol('mark');
const TOKEN = /\s+|%[^\n]*|<<|>>|[[\]{}]|\((?:\\.|[^\\()])*\)|\/?[^\s/[\]{}()<>%]+/y;

/**
 * PostScript の文を実行し、def で定義した名前と値を返す。
 * 辞書は Map、配列は配列、名前と文字列はどちらも文字列（PostScript では辞書のキーとして同じ）、手続きは { procedure } にする。
 *
 * @param {string} source PostScript の文
 * @returns {Map<string, unknown>} 定義した名前と値（定義した順）
 * @example readPostScriptDefinitions('/a << /b [ (c) ] >> def') // Map { 'a' => Map { 'b' => ['c'] } }
 */
export function readPostScriptDefinitions(source) {
  const state = { stack: [], definitions: new Map() };
  execute(nest(tokenize(source)), state);
  if (state.stack.length !== 0) {
    throw new Error('PostScript を読んだ後に、使われない値が残りました');
  }
  return state.definitions;
}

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

/** { } で囲んだ手続きを、中の字句の配列にまとめる。 */
function nest(tokens) {
  const open = [[]];
  for (const token of tokens) {
    if (token === '{') {
      const procedure = [];
      open.at(-1).push({ procedure });
      open.push(procedure);
    } else if (token === '}') {
      open.pop();
      if (open.length === 0) throw new Error('PostScript の } が多すぎます');
    } else {
      open.at(-1).push(token);
    }
  }
  if (open.length !== 1) throw new Error('PostScript の { が閉じていません');
  return open[0];
}

function execute(items, state) {
  for (const item of items) {
    const literal = literalOf(item);
    if (literal !== undefined) {
      state.stack.push(literal);
      continue;
    }
    // OPERATORS[item] だけで引くと、constructor や toString のような Object.prototype の名前が
    // 命令として見つかり、例外にならずに違う値を作ってしまう。自分の持つ名前だけを命令とする。
    if (!Object.hasOwn(OPERATORS, item)) {
      throw new Error(`PostScript の読めない命令「${item}」があります`);
    }
    OPERATORS[item](state);
  }
}

/** 値を表す字句ならその値。命令なら undefined。 */
function literalOf(item) {
  if (typeof item === 'object') return item;
  if (/^-?\d+$/.test(item)) return Number(item);
  if (item === 'true' || item === 'false') return item === 'true';
  if (item.startsWith('/')) return item.slice(1);
  if (item.startsWith('(')) return item.slice(1, -1).replace(/\\(.)/g, unescapeCharacter);
  return undefined;
}

function unescapeCharacter(escape, character) {
  if ('()\\'.includes(character)) return character;
  throw new Error(`PostScript の文字列に、読めないエスケープ ${escape} があります`);
}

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
  add: ({ stack }) => stack.push(pop(stack) + pop(stack)),
  readonly: () => undefined,
  def: ({ stack, definitions }) => {
    const value = pop(stack);
    definitions.set(pop(stack), value);
  },
  forall: (state) => {
    const { procedure } = pop(state.stack);
    for (const element of elementsOf(pop(state.stack))) {
      state.stack.push(element);
      execute(procedure, state);
    }
  },
};

function pop(stack) {
  if (stack.length === 0 || stack.at(-1) === MARK) {
    throw new Error('PostScript を読む途中で、値が足りません');
  }
  return stack.pop();
}

function popToMark(stack) {
  const start = stack.lastIndexOf(MARK);
  if (start < 0) throw new Error('PostScript の >> か ] に対応する << か [ がありません');
  return stack.splice(start).slice(1);
}

function dictionaryOf(items) {
  if (items.length % 2 !== 0) throw new Error('PostScript の辞書のキーと値の数が合いません');
  const dictionary = new Map();
  for (let index = 0; index < items.length; index += 2) {
    dictionary.set(items[index], items[index + 1]);
  }
  return dictionary;
}

/** forall で順に取り出す要素。文字列は文字コードの並び。 */
function elementsOf(collection) {
  if (Array.isArray(collection)) return collection;
  if (typeof collection === 'string') {
    return [...collection].map((character) => character.charCodeAt(0));
  }
  throw new Error('PostScript の forall に、配列でも文字列でもない値が渡されました');
}
