import { DEFAULTS, type ImageComponent, type TableColumn } from '@paperloom/core';

/** 流し込み型の表（table）の列の image の指定。 */
export type ColumnImageSpec = NonNullable<TableColumn['image']>;

/**
 * 表の列の値で選ぶ画像の部品（ImageNode に渡す形）。幅はセルに任せて、書かない。
 *
 * @param path 画像の相対パス。印字データの値なので、形は ImageNode が描く前に確かめる
 * @example columnImageOf({ heightMm: 46 }, 'images/step-1.png')
 */
export function columnImageOf(spec: ColumnImageSpec, path: string): ImageComponent {
  return {
    type: 'image',
    src: path,
    heightMm: spec.heightMm ?? DEFAULTS.tableImageHeightMm,
    fit: spec.fit,
  };
}
