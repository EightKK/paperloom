import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { renderBarcode, validateDefinition, type BarcodeSymbology } from '../src/index.js';
import { copy, fixedRowsDefinition, labelDefinition } from './fixtures.js';

interface ModulesParity {
  readonly cases: readonly {
    symbology: BarcodeSymbology;
    value: string;
    widthModules: number;
    heightModules: number;
  }[];
}

const parity = JSON.parse(
  readFileSync(new URL('../../../test/parity/barcode-modules.json', import.meta.url), 'utf8'),
) as ModulesParity;

describe('バーコードのモジュールの数（Java と同じ結果）', () => {
  it.each(parity.cases)('$symbology', ({ symbology, value, widthModules, heightModules }) => {
    const result = renderBarcode({ symbology, value });
    expect(result.ok && [result.widthModules, result.heightModules]).toEqual([
      widthModules,
      heightModules,
    ]);
  });
});

describe('moduleMm の検証', () => {
  function issuesOf(barcode: Record<string, unknown>) {
    const definition = copy(labelDefinition) as Record<string, any>;
    Object.assign(definition.body.children[1], barcode);
    return validateDefinition(definition).issues.map(({ code, path }) => ({ code, path }));
  }

  it('barcode 部品に書ける', () => {
    expect(issuesOf({ moduleMm: 0.25 })).toEqual([]);
    expect(issuesOf({ symbology: 'qrcode', moduleMm: 0.5 })).toEqual([]);
  });

  it('カスタマバーコード（japanpost）には使えない（バーと間隔の比が規格で決まっている）', () => {
    expect(issuesOf({ symbology: 'japanpost', moduleMm: 0.6 })).toEqual([
      { code: 'layout.module_not_supported', path: '/body/children/1/moduleMm' },
    ]);
  });

  it('範囲外の値と、表の列のバーコードには書けない', () => {
    expect(issuesOf({ moduleMm: 0 })).toEqual([
      { code: 'schema.invalid', path: '/body/children/1/moduleMm' },
    ]);
    const slip = copy(fixedRowsDefinition) as Record<string, any>;
    slip.body.children[1].columns[0].barcode = { symbology: 'code128', moduleMm: 0.25 };
    expect(validateDefinition(slip).issues.map(({ code }) => code)).toEqual(['schema.invalid']);
  });
});
