/** pt を mm に直す係数（1pt = 1/72 インチ、1インチ = 25.4mm）。 */
export const MM_PER_PT = 25.4 / 72;

export function ptToMm(valuePt: number): number {
  return valuePt * MM_PER_PT;
}
