import { describe, expect, it } from 'vitest';
import { valueAtPointer } from '../src/inspect/json-pointer.js';

describe('valueAtPointer', () => {
  it('JSON Pointer の指す値を返す', () => {
    const value = { a: [{ 'b/c': 1, 'd~e': 2 }] };
    expect(valueAtPointer(value, '/a/0/b~1c')).toBe(1);
    expect(valueAtPointer(value, '/a/0/d~0e')).toBe(2);
    expect(valueAtPointer(value, '')).toBe(value);
  });

  it('ない場所は undefined', () => {
    expect(valueAtPointer({ a: 1 }, '/b')).toBeUndefined();
    expect(valueAtPointer({ a: 1 }, '/a/b')).toBeUndefined();
    expect(valueAtPointer({ a: 1 }, 'a')).toBeUndefined();
  });
});
