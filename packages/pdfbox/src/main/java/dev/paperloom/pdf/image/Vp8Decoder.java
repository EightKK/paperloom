package dev.paperloom.pdf.image;

import java.io.IOException;
import java.util.Arrays;

/**
 * WebP の非可逆圧縮（VP8 のキーフレーム）を読む。Go の golang.org/x/image/vp8（BSD ライセンス）の手順に合わせて書いた。
 * 結果は輝度（Y）と色差（Cb・Cr。縦横とも半分）の面で返す。
 */
final class Vp8Decoder {

  /** 読んだ画像。y の1行は yStride、cb と cr の1行は cStride。 */
  record Frame(int width, int height, byte[] y, byte[] cb, byte[] cr, int yStride, int cStride) {}

  private static final int UNIFORM = 128;
  private static final int[] BANDS = {0, 1, 2, 3, 6, 4, 5, 6, 6, 6, 6, 6, 6, 6, 6, 7, 0};
  private static final int[] ZIGZAG = {0, 1, 4, 8, 5, 2, 3, 6, 9, 12, 13, 10, 7, 11, 14, 15};

  private static final int PLANE_Y1_WITH_Y2 = 0;
  private static final int PLANE_Y2 = 1;
  private static final int PLANE_UV = 2;
  private static final int PLANE_Y1_SANS_Y2 = 3;

  private static final int PRED_DC = 0;
  private static final int PRED_TM = 1;
  private static final int PRED_VE = 2;
  private static final int PRED_HE = 3;
  private static final int PRED_RD = 4;
  private static final int PRED_VR = 5;
  private static final int PRED_LD = 6;
  private static final int PRED_VL = 7;
  private static final int PRED_HD = 8;
  private static final int PRED_HU = 9;
  private static final int PRED_DC_TOP = 10;
  private static final int PRED_DC_LEFT = 11;
  private static final int PRED_DC_TOP_LEFT = 12;

  private static final int B_COEFF_BASE = 256;
  private static final int R_COEFF_BASE = 256 + 64;
  private static final int WHT_COEFF_BASE = 256 + 128;

  /** 作業領域（26 行 × 32 列）の1行の長さ。 */
  private static final int S = 32;
  private static final int YBR_YX = 8;
  private static final int YBR_YY = 1;
  private static final int YBR_BX = 8;
  private static final int YBR_BY = 18;
  private static final int YBR_RX = 24;
  private static final int YBR_RY = 18;

  // ---- 算術符号の読み手 ----

  private static final class Partition {

    private final byte[] buf;
    private final int end;
    private int position;
    private int rangeM1 = 254;
    private int bits;
    private int bitCount;

    Partition(byte[] buf, int start, int length) {
      this.buf = buf;
      this.position = start;
      this.end = start + length;
    }

    boolean bit(int prob) {
      if (bitCount < 8) {
        // 終わりを越えたら 0 を補う（libwebp と同じく、壊れたデータでも止まらない）。
        int next = position < end ? buf[position] & 0xFF : 0;
        position++;
        bits |= next << (8 - bitCount);
        bitCount += 8;
      }
      int split = ((rangeM1 * prob) >> 8) + 1;
      boolean bit = bits >= (split << 8);
      if (bit) {
        rangeM1 -= split;
        bits -= split << 8;
      } else {
        rangeM1 = split - 1;
      }
      if (rangeM1 < 127) {
        int shift = Vp8Tables.LUT_SHIFT[rangeM1];
        rangeM1 = Vp8Tables.LUT_RANGE_M1[rangeM1];
        bits <<= shift;
        bitCount -= shift;
      }
      return bit;
    }

    int unsigned(int prob, int count) {
      int value = 0;
      for (int n = count - 1; n >= 0; n--) {
        if (bit(prob)) {
          value |= 1 << n;
        }
      }
      return value;
    }

    int signed(int prob, int count) {
      int value = unsigned(prob, count);
      return bit(prob) ? -value : value;
    }

    int optionalSigned(int prob, int count) {
      return bit(prob) ? signed(prob, count) : 0;
    }
  }

  // ---- 状態 ----

  private int width;
  private int height;
  private int mbw;
  private int mbh;
  private byte[] planeY;
  private byte[] planeCb;
  private byte[] planeCr;
  private int yStride;
  private int cStride;

  private boolean useSegment;
  private boolean updateMap;
  private boolean relativeDelta;
  private final int[] segmentQuantizer = new int[4];
  private final int[] segmentFilterStrength = new int[4];
  private final int[] segmentProb = {255, 255, 255};

  private boolean simpleFilter;
  private int filterLevel;
  private int sharpness;
  private boolean useLfDelta;
  private final int[] refLfDelta = new int[4];
  private final int[] modeLfDelta = new int[4];

  private Partition first;
  private final Partition[] partitions = new Partition[8];
  private int partitionCount;

  /** 区分ごとの量子化の値：y1 の DC・AC、y2 の DC・AC、uv の DC・AC。 */
  private final int[][] quant = new int[4][6];
  private final int[] tokenProb = Vp8Tables.DEFAULT_TOKEN_PROB.clone();
  private boolean useSkipProb;
  private int skipProb;

  /** 区分 × （16×16 予測か 4×4 予測か）ごとの絞り：level・ilevel・hlevel・inner。 */
  private final int[][][] filterParams = new int[4][2][4];
  private int[][] blockFilter;

  private int segment;
  private final int[] leftPred = new int[4];
  private int leftNzMask;
  private int leftNzY16;
  private int[][] upPred;
  private int[] upNzMask;
  private int[] upNzY16;
  private int nzDcMask;
  private int nzAcMask;

  private boolean usePredY16;
  private int predY16;
  private int predC8;
  private final int[][] predY4 = new int[4][4];
  private final int[] coeff = new int[16 * 16 + 2 * 8 * 8 + 4 * 4];
  private final int[] ybr = new int[26 * S];

  private Vp8Decoder() {}

  /** VP8 のチャンクの中身を読む。 */
  static Frame decode(byte[] data, int offset, int length) throws IOException {
    return new Vp8Decoder().frame(data, offset, length);
  }

  private Frame frame(byte[] data, int offset, int length) throws IOException {
    if (length < 10) {
      throw new IOException("VP8 のデータが短すぎます");
    }
    int b0 = data[offset] & 0xFF;
    int b1 = data[offset + 1] & 0xFF;
    int b2 = data[offset + 2] & 0xFF;
    if ((b0 & 1) != 0) {
      throw new IOException("VP8 のキーフレームではありません");
    }
    int firstLength = (b0 >> 5) | (b1 << 3) | (b2 << 11);
    if ((data[offset + 3] & 0xFF) != 0x9d || (data[offset + 4] & 0xFF) != 0x01 || (data[offset + 5] & 0xFF) != 0x2a) {
      throw new IOException("VP8 の見出しが正しくありません");
    }
    width = ((data[offset + 7] & 0x3f) << 8) | (data[offset + 6] & 0xFF);
    height = ((data[offset + 9] & 0x3f) << 8) | (data[offset + 8] & 0xFF);
    if (width == 0 || height == 0) {
      throw new IOException("VP8 の大きさが正しくありません");
    }
    // 見出しの大きさだけで画素の面を作るので、作る前に上限を確かめる（10 バイトの見出しで 1 万画素四方を書ける）。
    ImageLimits.check(width, height);
    mbw = (width + 15) >> 4;
    mbh = (height + 15) >> 4;
    yStride = 16 * mbw;
    cStride = 8 * mbw;
    planeY = new byte[yStride * 16 * mbh];
    planeCb = new byte[cStride * 8 * mbh];
    planeCr = new byte[cStride * 8 * mbh];
    blockFilter = new int[mbw * mbh][];
    upPred = new int[mbw][4];
    upNzMask = new int[mbw];
    upNzY16 = new int[mbw];

    int end = offset + length;
    int position = offset + 10;
    if (position + firstLength > end) {
      throw new IOException("VP8 のデータが途中で終わっています");
    }
    first = new Partition(data, position, firstLength);
    position += firstLength;
    first.bit(UNIFORM);
    first.bit(UNIFORM);
    segmentHeader();
    filterHeader();
    otherPartitions(data, position, end);
    quantizers();
    first.bit(UNIFORM);
    tokenProbabilities();
    useSkipProb = first.bit(UNIFORM);
    if (useSkipProb) {
      skipProb = first.unsigned(UNIFORM, 8);
    }

    for (int mby = 0; mby < mbh; mby++) {
      Arrays.fill(leftPred, PRED_DC);
      leftNzMask = 0;
      leftNzY16 = 0;
      for (int mbx = 0; mbx < mbw; mbx++) {
        boolean skip = reconstruct(mbx, mby);
        int[] params = filterParams[segment][usePredY16 ? 0 : 1].clone();
        params[3] = params[3] != 0 || !skip ? 1 : 0;
        blockFilter[mbw * mby + mbx] = params;
      }
    }
    if (filterLevel != 0) {
      if (simpleFilter) {
        simpleLoopFilter();
      } else {
        normalLoopFilter();
      }
    }
    return new Frame(width, height, planeY, planeCb, planeCr, yStride, cStride);
  }

  // ---- 見出し ----

  private void segmentHeader() {
    useSegment = first.bit(UNIFORM);
    if (!useSegment) {
      updateMap = false;
      return;
    }
    updateMap = first.bit(UNIFORM);
    if (first.bit(UNIFORM)) {
      relativeDelta = !first.bit(UNIFORM);
      for (int i = 0; i < 4; i++) {
        segmentQuantizer[i] = first.optionalSigned(UNIFORM, 7);
      }
      for (int i = 0; i < 4; i++) {
        segmentFilterStrength[i] = first.optionalSigned(UNIFORM, 6);
      }
    }
    if (!updateMap) {
      return;
    }
    for (int i = 0; i < 3; i++) {
      segmentProb[i] = first.bit(UNIFORM) ? first.unsigned(UNIFORM, 8) : 255;
    }
  }

  private void filterHeader() {
    simpleFilter = first.bit(UNIFORM);
    filterLevel = first.unsigned(UNIFORM, 6);
    sharpness = first.unsigned(UNIFORM, 3);
    useLfDelta = first.bit(UNIFORM);
    if (useLfDelta && first.bit(UNIFORM)) {
      for (int i = 0; i < 4; i++) {
        refLfDelta[i] = first.optionalSigned(UNIFORM, 6);
      }
      for (int i = 0; i < 4; i++) {
        modeLfDelta[i] = first.optionalSigned(UNIFORM, 6);
      }
    }
    if (filterLevel != 0) {
      filterParameters();
    }
  }

  private void filterParameters() {
    for (int i = 0; i < 4; i++) {
      int baseLevel = filterLevel;
      if (useSegment) {
        baseLevel = segmentFilterStrength[i];
        if (relativeDelta) {
          baseLevel += filterLevel;
        }
      }
      for (int j = 0; j < 2; j++) {
        int[] p = filterParams[i][j];
        p[3] = j != 0 ? 1 : 0;
        int level = baseLevel;
        if (useLfDelta) {
          level += refLfDelta[0];
          if (j != 0) {
            level += modeLfDelta[0];
          }
        }
        if (level <= 0) {
          p[0] = 0;
          continue;
        }
        level = Math.min(level, 63);
        int ilevel = level;
        if (sharpness > 0) {
          ilevel >>= sharpness > 4 ? 2 : 1;
          ilevel = Math.min(ilevel, 9 - sharpness);
        }
        ilevel = Math.max(ilevel, 1);
        p[1] = ilevel;
        p[0] = 2 * level + ilevel;
        p[2] = level < 15 ? 0 : level < 40 ? 1 : 2;
      }
    }
  }

  private void otherPartitions(byte[] data, int position, int end) throws IOException {
    partitionCount = 1 << first.unsigned(UNIFORM, 2);
    int sizes = 3 * (partitionCount - 1);
    int remaining = end - position - sizes;
    if (remaining < 0) {
      throw new IOException("VP8 のデータが途中で終わっています");
    }
    int[] lengths = new int[partitionCount];
    for (int i = 0; i < partitionCount - 1; i++) {
      int at = position + 3 * i;
      int length = (data[at] & 0xFF) | ((data[at + 1] & 0xFF) << 8) | ((data[at + 2] & 0xFF) << 16);
      if (length > remaining) {
        throw new IOException("VP8 のデータが途中で終わっています");
      }
      lengths[i] = length;
      remaining -= length;
    }
    lengths[partitionCount - 1] = remaining;
    int start = position + sizes;
    for (int i = 0; i < partitionCount; i++) {
      partitions[i] = new Partition(data, start, lengths[i]);
      start += lengths[i];
    }
  }

  private void quantizers() {
    int base = first.unsigned(UNIFORM, 7);
    int y1Dc = first.optionalSigned(UNIFORM, 4);
    int y2Dc = first.optionalSigned(UNIFORM, 4);
    int y2Ac = first.optionalSigned(UNIFORM, 4);
    int uvDc = first.optionalSigned(UNIFORM, 4);
    int uvAc = first.optionalSigned(UNIFORM, 4);
    for (int i = 0; i < 4; i++) {
      int q = base;
      if (useSegment) {
        q = relativeDelta ? q + segmentQuantizer[i] : segmentQuantizer[i];
      }
      int[] values = quant[i];
      values[0] = Vp8Tables.DEQUANT_DC[clip(q + y1Dc, 0, 127)];
      values[1] = Vp8Tables.DEQUANT_AC[clip(q, 0, 127)];
      values[2] = Vp8Tables.DEQUANT_DC[clip(q + y2Dc, 0, 127)] * 2;
      values[3] = Math.max(Vp8Tables.DEQUANT_AC[clip(q + y2Ac, 0, 127)] * 155 / 100, 8);
      values[4] = Vp8Tables.DEQUANT_DC[clip(q + uvDc, 0, 117)];
      values[5] = Vp8Tables.DEQUANT_AC[clip(q + uvAc, 0, 127)];
    }
  }

  private void tokenProbabilities() {
    for (int i = 0; i < tokenProb.length; i++) {
      if (first.bit(Vp8Tables.TOKEN_PROB_UPDATE[i])) {
        tokenProb[i] = first.unsigned(UNIFORM, 8);
      }
    }
  }

  private static int clip(int value, int min, int max) {
    return Math.max(min, Math.min(max, value));
  }

  // ---- マクロブロック ----

  private boolean reconstruct(int mbx, int mby) {
    if (updateMap) {
      segment =
          !first.bit(segmentProb[0])
              ? first.unsigned(segmentProb[1], 1)
              : first.unsigned(segmentProb[2], 1) + 2;
    }
    boolean skip = useSkipProb && first.bit(skipProb);
    Arrays.fill(coeff, 0);
    prepareYbr(mbx, mby);
    usePredY16 = first.bit(145);
    if (usePredY16) {
      predModeY16(mbx);
    } else {
      predModeY4(mbx);
    }
    predModeC8();
    if (!skip) {
      skip = residuals(mbx, mby);
    } else {
      if (usePredY16) {
        leftNzY16 = 0;
        upNzY16[mbx] = 0;
      }
      leftNzMask = 0;
      upNzMask[mbx] = 0;
      nzDcMask = 0;
      nzAcMask = 0;
    }
    reconstructMacroblock(mbx, mby);
    for (int y = 0; y < 16; y++) {
      int at = (16 * mby + y) * yStride + 16 * mbx;
      int from = (YBR_YY + y) * S + YBR_YX;
      for (int x = 0; x < 16; x++) {
        planeY[at + x] = (byte) ybr[from + x];
      }
    }
    for (int y = 0; y < 8; y++) {
      int at = (8 * mby + y) * cStride + 8 * mbx;
      int fromB = (YBR_BY + y) * S + YBR_BX;
      int fromR = (YBR_RY + y) * S + YBR_RX;
      for (int x = 0; x < 8; x++) {
        planeCb[at + x] = (byte) ybr[fromB + x];
        planeCr[at + x] = (byte) ybr[fromR + x];
      }
    }
    return skip;
  }

  private void prepareYbr(int mbx, int mby) {
    if (mbx == 0) {
      for (int y = 0; y < 17; y++) {
        ybr[y * S + 7] = 0x81;
      }
      for (int y = 17; y < 26; y++) {
        ybr[y * S + 7] = 0x81;
        ybr[y * S + 23] = 0x81;
      }
    } else {
      for (int y = 0; y < 17; y++) {
        ybr[y * S + 7] = ybr[y * S + 23];
      }
      for (int y = 17; y < 26; y++) {
        ybr[y * S + 7] = ybr[y * S + 15];
        ybr[y * S + 23] = ybr[y * S + 31];
      }
    }
    if (mby == 0) {
      for (int x = 7; x < 28; x++) {
        ybr[x] = 0x7f;
      }
      for (int x = 7; x < 16; x++) {
        ybr[17 * S + x] = 0x7f;
      }
      for (int x = 23; x < 32; x++) {
        ybr[17 * S + x] = 0x7f;
      }
    } else {
      int row = (16 * mby - 1) * yStride + 16 * mbx;
      for (int i = 0; i < 16; i++) {
        ybr[8 + i] = planeY[row + i] & 0xFF;
      }
      int chromaRow = (8 * mby - 1) * cStride + 8 * mbx;
      for (int i = 0; i < 8; i++) {
        ybr[17 * S + 8 + i] = planeCb[chromaRow + i] & 0xFF;
        ybr[17 * S + 24 + i] = planeCr[chromaRow + i] & 0xFF;
      }
      for (int i = 16; i < 20; i++) {
        ybr[8 + i] = planeY[row + (mbx == mbw - 1 ? 15 : i)] & 0xFF;
      }
    }
    for (int y = 4; y < 16; y += 4) {
      for (int x = 24; x < 28; x++) {
        ybr[y * S + x] = ybr[x];
      }
    }
  }

  private void predModeY16(int mbx) {
    int p;
    if (!first.bit(156)) {
      p = !first.bit(163) ? PRED_DC : PRED_VE;
    } else if (!first.bit(128)) {
      p = PRED_HE;
    } else {
      p = PRED_TM;
    }
    for (int i = 0; i < 4; i++) {
      upPred[mbx][i] = p;
      leftPred[i] = p;
    }
    predY16 = p;
  }

  private void predModeC8() {
    if (!first.bit(142)) {
      predC8 = PRED_DC;
    } else if (!first.bit(114)) {
      predC8 = PRED_VE;
    } else if (!first.bit(183)) {
      predC8 = PRED_HE;
    } else {
      predC8 = PRED_TM;
    }
  }

  private void predModeY4(int mbx) {
    for (int j = 0; j < 4; j++) {
      int p = leftPred[j];
      for (int i = 0; i < 4; i++) {
        int base = (upPred[mbx][i] * 10 + p) * 9;
        int[] prob = Vp8Tables.PRED_PROB;
        if (!first.bit(prob[base])) {
          p = PRED_DC;
        } else if (!first.bit(prob[base + 1])) {
          p = PRED_TM;
        } else if (!first.bit(prob[base + 2])) {
          p = PRED_VE;
        } else if (!first.bit(prob[base + 3])) {
          if (!first.bit(prob[base + 4])) {
            p = PRED_HE;
          } else if (!first.bit(prob[base + 5])) {
            p = PRED_RD;
          } else {
            p = PRED_VR;
          }
        } else if (!first.bit(prob[base + 6])) {
          p = PRED_LD;
        } else if (!first.bit(prob[base + 7])) {
          p = PRED_VL;
        } else if (!first.bit(prob[base + 8])) {
          p = PRED_HD;
        } else {
          p = PRED_HU;
        }
        predY4[j][i] = p;
        upPred[mbx][i] = p;
      }
      leftPred[j] = p;
    }
  }

  // ---- 係数 ----

  private static int probIndex(int plane, int band, int context) {
    return ((plane * 8 + band) * 3 + context) * 11;
  }

  private int residuals4(Partition r, int plane, int context, int quantDc, int quantAc, boolean skipFirst, int coeffBase) {
    int n = skipFirst ? 1 : 0;
    int p = probIndex(plane, BANDS[n], context);
    if (!r.bit(tokenProb[p])) {
      return 0;
    }
    while (n != 16) {
      n++;
      if (!r.bit(tokenProb[p + 1])) {
        p = probIndex(plane, BANDS[n], 0);
        continue;
      }
      int v;
      if (!r.bit(tokenProb[p + 2])) {
        v = 1;
        p = probIndex(plane, BANDS[n], 1);
      } else {
        if (!r.bit(tokenProb[p + 3])) {
          v = !r.bit(tokenProb[p + 4]) ? 2 : 3 + r.unsigned(tokenProb[p + 5], 1);
        } else if (!r.bit(tokenProb[p + 6])) {
          if (!r.bit(tokenProb[p + 7])) {
            v = 5 + r.unsigned(159, 1);
          } else {
            v = 7 + 2 * r.unsigned(165, 1);
            v += r.unsigned(145, 1);
          }
        } else {
          int b1 = r.unsigned(tokenProb[p + 8], 1);
          int b0 = r.unsigned(tokenProb[p + 9 + b1], 1);
          int cat = 2 * b1 + b0;
          v = 0;
          for (int i = 0; Vp8Tables.CAT3456[cat * 12 + i] != 0; i++) {
            v = 2 * v + r.unsigned(Vp8Tables.CAT3456[cat * 12 + i], 1);
          }
          v += 3 + (8 << cat);
        }
        p = probIndex(plane, BANDS[n], 2);
      }
      int z = ZIGZAG[n - 1];
      int c = v * (z > 0 ? quantAc : quantDc);
      if (r.bit(UNIFORM)) {
        c = -c;
      }
      coeff[coeffBase + z] = (short) c;
      if (n == 16 || !r.bit(tokenProb[p])) {
        return 1;
      }
    }
    return 1;
  }

  private static int pack(int[] values, int shift) {
    return (values[0] | (values[1] << 1) | (values[2] << 2) | (values[3] << 3)) << shift;
  }

  private static int[] unpack(int mask) {
    return new int[] {mask & 1, (mask >> 1) & 1, (mask >> 2) & 1, (mask >> 3) & 1};
  }

  private boolean residuals(int mbx, int mby) {
    Partition partition = partitions[mby & (partitionCount - 1)];
    int plane = PLANE_Y1_SANS_Y2;
    int[] q = quant[segment];
    if (usePredY16) {
      int nz = residuals4(partition, PLANE_Y2, leftNzY16 + upNzY16[mbx], q[2], q[3], false, WHT_COEFF_BASE);
      leftNzY16 = nz;
      upNzY16[mbx] = nz;
      inverseWht16();
      plane = PLANE_Y1_WITH_Y2;
    }
    int[] nzDc = new int[4];
    int[] nzAc = new int[4];
    int dcMask = 0;
    int acMask = 0;
    int coeffBase = 0;
    int[] lnz = unpack(leftNzMask & 0x0f);
    int[] unz = unpack(upNzMask[mbx] & 0x0f);
    for (int y = 0; y < 4; y++) {
      int nz = lnz[y];
      for (int x = 0; x < 4; x++) {
        nz = residuals4(partition, plane, nz + unz[x], q[0], q[1], usePredY16, coeffBase);
        unz[x] = nz;
        nzAc[x] = nz;
        nzDc[x] = coeff[coeffBase] != 0 ? 1 : 0;
        coeffBase += 16;
      }
      lnz[y] = nz;
      dcMask |= pack(nzDc, y * 4);
      acMask |= pack(nzAc, y * 4);
    }
    int lnzMask = pack(lnz, 0);
    int unzMask = pack(unz, 0);
    lnz = unpack(leftNzMask >> 4);
    unz = unpack(upNzMask[mbx] >> 4);
    for (int c = 0; c < 4; c += 2) {
      for (int y = 0; y < 2; y++) {
        int nz = lnz[y + c];
        for (int x = 0; x < 2; x++) {
          nz = residuals4(partition, PLANE_UV, nz + unz[x + c], q[4], q[5], false, coeffBase);
          unz[x + c] = nz;
          nzAc[y * 2 + x] = nz;
          nzDc[y * 2 + x] = coeff[coeffBase] != 0 ? 1 : 0;
          coeffBase += 16;
        }
        lnz[y + c] = nz;
      }
      dcMask |= pack(nzDc, 16 + c * 2);
      acMask |= pack(nzAc, 16 + c * 2);
    }
    lnzMask |= pack(lnz, 4);
    unzMask |= pack(unz, 4);
    leftNzMask = lnzMask & 0xFF;
    upNzMask[mbx] = unzMask & 0xFF;
    nzDcMask = dcMask;
    nzAcMask = acMask;
    return dcMask == 0 && acMask == 0;
  }

  // ---- 予測と逆変換 ----

  private void reconstructMacroblock(int mbx, int mby) {
    if (usePredY16) {
      predict16(topLeft(mbx, mby, predY16), 1, 8);
      for (int j = 0; j < 4; j++) {
        for (int i = 0; i < 4; i++) {
          addResidual(4 * j + i, 4 * j + 1, 4 * i + 8);
        }
      }
    } else {
      for (int j = 0; j < 4; j++) {
        for (int i = 0; i < 4; i++) {
          predict4(predY4[j][i], 4 * j + 1, 4 * i + 8);
          addResidual(4 * j + i, 4 * j + 1, 4 * i + 8);
        }
      }
    }
    int p = topLeft(mbx, mby, predC8);
    predict8(p, YBR_BY, YBR_BX);
    if ((nzAcMask & 0x0f0000) != 0) {
      inverseDct8(YBR_BY, YBR_BX, B_COEFF_BASE);
    } else if ((nzDcMask & 0x0f0000) != 0) {
      inverseDct8DcOnly(YBR_BY, YBR_BX, B_COEFF_BASE);
    }
    predict8(p, YBR_RY, YBR_RX);
    if ((nzAcMask & 0xf00000) != 0) {
      inverseDct8(YBR_RY, YBR_RX, R_COEFF_BASE);
    } else if ((nzDcMask & 0xf00000) != 0) {
      inverseDct8DcOnly(YBR_RY, YBR_RX, R_COEFF_BASE);
    }
  }

  private void addResidual(int n, int y, int x) {
    int mask = 1 << n;
    if ((nzAcMask & mask) != 0) {
      inverseDct4(y, x, 16 * n);
    } else if ((nzDcMask & mask) != 0) {
      inverseDct4DcOnly(y, x, 16 * n);
    }
  }

  private static int topLeft(int mbx, int mby, int p) {
    if (p != PRED_DC) {
      return p;
    }
    if (mbx == 0) {
      return mby == 0 ? PRED_DC_TOP_LEFT : PRED_DC_LEFT;
    }
    return mby == 0 ? PRED_DC_TOP : PRED_DC;
  }

  private static int clip8(int value) {
    return value < 0 ? 0 : value > 255 ? 255 : value;
  }

  private int at(int y, int x) {
    return ybr[y * S + x];
  }

  private void set(int y, int x, int value) {
    ybr[y * S + x] = value;
  }

  private void inverseDct4(int y, int x, int coeffBase) {
    final int c1 = 85627;
    final int c2 = 35468;
    int[] m = new int[16];
    int base = coeffBase;
    for (int i = 0; i < 4; i++) {
      int a = coeff[base] + coeff[base + 8];
      int b = coeff[base] - coeff[base + 8];
      int c = ((coeff[base + 4] * c2) >> 16) - ((coeff[base + 12] * c1) >> 16);
      int d = ((coeff[base + 4] * c1) >> 16) + ((coeff[base + 12] * c2) >> 16);
      m[i * 4] = a + d;
      m[i * 4 + 1] = b + c;
      m[i * 4 + 2] = b - c;
      m[i * 4 + 3] = a - d;
      base++;
    }
    for (int j = 0; j < 4; j++) {
      int dc = m[j] + 4;
      int a = dc + m[8 + j];
      int b = dc - m[8 + j];
      int c = ((m[4 + j] * c2) >> 16) - ((m[12 + j] * c1) >> 16);
      int d = ((m[4 + j] * c1) >> 16) + ((m[12 + j] * c2) >> 16);
      set(y + j, x, clip8(at(y + j, x) + ((a + d) >> 3)));
      set(y + j, x + 1, clip8(at(y + j, x + 1) + ((b + c) >> 3)));
      set(y + j, x + 2, clip8(at(y + j, x + 2) + ((b - c) >> 3)));
      set(y + j, x + 3, clip8(at(y + j, x + 3) + ((a - d) >> 3)));
    }
  }

  private void inverseDct4DcOnly(int y, int x, int coeffBase) {
    int dc = (coeff[coeffBase] + 4) >> 3;
    for (int j = 0; j < 4; j++) {
      for (int i = 0; i < 4; i++) {
        set(y + j, x + i, clip8(at(y + j, x + i) + dc));
      }
    }
  }

  private void inverseDct8(int y, int x, int coeffBase) {
    inverseDct4(y, x, coeffBase);
    inverseDct4(y, x + 4, coeffBase + 16);
    inverseDct4(y + 4, x, coeffBase + 32);
    inverseDct4(y + 4, x + 4, coeffBase + 48);
  }

  private void inverseDct8DcOnly(int y, int x, int coeffBase) {
    inverseDct4DcOnly(y, x, coeffBase);
    inverseDct4DcOnly(y, x + 4, coeffBase + 16);
    inverseDct4DcOnly(y + 4, x, coeffBase + 32);
    inverseDct4DcOnly(y + 4, x + 4, coeffBase + 48);
  }

  private void inverseWht16() {
    int[] m = new int[16];
    int base = WHT_COEFF_BASE;
    for (int i = 0; i < 4; i++) {
      int a0 = coeff[base + i] + coeff[base + 12 + i];
      int a1 = coeff[base + 4 + i] + coeff[base + 8 + i];
      int a2 = coeff[base + 4 + i] - coeff[base + 8 + i];
      int a3 = coeff[base + i] - coeff[base + 12 + i];
      m[i] = a0 + a1;
      m[8 + i] = a0 - a1;
      m[4 + i] = a3 + a2;
      m[12 + i] = a3 - a2;
    }
    int out = 0;
    for (int i = 0; i < 4; i++) {
      int dc = m[i * 4] + 3;
      int a0 = dc + m[3 + i * 4];
      int a1 = m[1 + i * 4] + m[2 + i * 4];
      int a2 = m[1 + i * 4] - m[2 + i * 4];
      int a3 = dc - m[3 + i * 4];
      coeff[out] = (short) ((a0 + a1) >> 3);
      coeff[out + 16] = (short) ((a3 + a2) >> 3);
      coeff[out + 32] = (short) ((a0 - a1) >> 3);
      coeff[out + 48] = (short) ((a3 - a2) >> 3);
      out += 64;
    }
  }

  private void fill(int y, int x, int size, int value) {
    for (int j = 0; j < size; j++) {
      for (int i = 0; i < size; i++) {
        set(y + j, x + i, value);
      }
    }
  }

  private void trueMotion(int y, int x, int size) {
    int delta0 = -at(y - 1, x - 1);
    for (int j = 0; j < size; j++) {
      int delta1 = delta0 + at(y + j, x - 1);
      for (int i = 0; i < size; i++) {
        set(y + j, x + i, clip8(delta1 + at(y - 1, x + i)));
      }
    }
  }

  private int sumTop(int y, int x, int size) {
    int sum = 0;
    for (int i = 0; i < size; i++) {
      sum += at(y - 1, x + i);
    }
    return sum;
  }

  private int sumLeft(int y, int x, int size) {
    int sum = 0;
    for (int j = 0; j < size; j++) {
      sum += at(y + j, x - 1);
    }
    return sum;
  }

  /** 8×8 と 16×16 の予測。size は 8 か 16、shift は log2(size)。 */
  private void predictBlock(int mode, int y, int x, int size, int shift) {
    switch (mode) {
      case PRED_DC -> fill(y, x, size, (size + sumTop(y, x, size) + sumLeft(y, x, size)) >> (shift + 1));
      case PRED_TM -> trueMotion(y, x, size);
      case PRED_VE -> {
        for (int j = 0; j < size; j++) {
          for (int i = 0; i < size; i++) {
            set(y + j, x + i, at(y - 1, x + i));
          }
        }
      }
      case PRED_HE -> {
        for (int j = 0; j < size; j++) {
          for (int i = 0; i < size; i++) {
            set(y + j, x + i, at(y + j, x - 1));
          }
        }
      }
      case PRED_DC_TOP -> fill(y, x, size, (size / 2 + sumLeft(y, x, size)) >> shift);
      case PRED_DC_LEFT -> fill(y, x, size, (size / 2 + sumTop(y, x, size)) >> shift);
      default -> fill(y, x, size, 0x80);
    }
  }

  private void predict8(int mode, int y, int x) {
    predictBlock(mode, y, x, 8, 3);
  }

  private void predict16(int mode, int y, int x) {
    predictBlock(mode, y, x, 16, 4);
  }

  private static int avg3(int a, int b, int c) {
    return (a + 2 * b + c + 2) / 4;
  }

  private static int avg2(int a, int b) {
    return (a + b + 1) / 2;
  }

  /** 4×4 の予測。値の名前は Go の版に合わせた（a〜h は上、p〜s は左）。 */
  private void predict4(int mode, int y, int x) {
    switch (mode) {
      case PRED_DC -> fill(y, x, 4, (4 + sumTop(y, x, 4) + sumLeft(y, x, 4)) / 8);
      case PRED_TM -> trueMotion(y, x, 4);
      case PRED_VE -> predict4Ve(y, x);
      case PRED_HE -> predict4He(y, x);
      case PRED_RD -> predict4Rd(y, x);
      case PRED_VR -> predict4Vr(y, x);
      case PRED_LD -> predict4Ld(y, x);
      case PRED_VL -> predict4Vl(y, x);
      case PRED_HD -> predict4Hd(y, x);
      default -> predict4Hu(y, x);
    }
  }

  private void rows(int y, int x, int[]... rows) {
    for (int j = 0; j < 4; j++) {
      for (int i = 0; i < 4; i++) {
        set(y + j, x + i, rows[j][i]);
      }
    }
  }

  private void predict4Ve(int y, int x) {
    int a = at(y - 1, x - 1);
    int b = at(y - 1, x);
    int c = at(y - 1, x + 1);
    int d = at(y - 1, x + 2);
    int e = at(y - 1, x + 3);
    int f = at(y - 1, x + 4);
    int[] row = {avg3(a, b, c), avg3(b, c, d), avg3(c, d, e), avg3(d, e, f)};
    rows(y, x, row, row, row, row);
  }

  private void predict4He(int y, int x) {
    int s = at(y + 3, x - 1);
    int r = at(y + 2, x - 1);
    int q = at(y + 1, x - 1);
    int p = at(y, x - 1);
    int a = at(y - 1, x - 1);
    int ssr = avg3(s, s, r);
    int srq = avg3(s, r, q);
    int rqp = avg3(r, q, p);
    int apq = avg3(a, p, q);
    rows(y, x, new int[] {apq, apq, apq, apq}, new int[] {rqp, rqp, rqp, rqp}, new int[] {srq, srq, srq, srq}, new int[] {ssr, ssr, ssr, ssr});
  }

  private void predict4Rd(int y, int x) {
    int s = at(y + 3, x - 1);
    int r = at(y + 2, x - 1);
    int q = at(y + 1, x - 1);
    int p = at(y, x - 1);
    int a = at(y - 1, x - 1);
    int b = at(y - 1, x);
    int c = at(y - 1, x + 1);
    int d = at(y - 1, x + 2);
    int e = at(y - 1, x + 3);
    int srq = avg3(s, r, q);
    int rqp = avg3(r, q, p);
    int qpa = avg3(q, p, a);
    int pab = avg3(p, a, b);
    int abc = avg3(a, b, c);
    int bcd = avg3(b, c, d);
    int cde = avg3(c, d, e);
    rows(y, x, new int[] {pab, abc, bcd, cde}, new int[] {qpa, pab, abc, bcd}, new int[] {rqp, qpa, pab, abc}, new int[] {srq, rqp, qpa, pab});
  }

  private void predict4Vr(int y, int x) {
    int r = at(y + 2, x - 1);
    int q = at(y + 1, x - 1);
    int p = at(y, x - 1);
    int a = at(y - 1, x - 1);
    int b = at(y - 1, x);
    int c = at(y - 1, x + 1);
    int d = at(y - 1, x + 2);
    int e = at(y - 1, x + 3);
    int ab = avg2(a, b);
    int bc = avg2(b, c);
    int cd = avg2(c, d);
    int de = avg2(d, e);
    int rqp = avg3(r, q, p);
    int qpa = avg3(q, p, a);
    int pab = avg3(p, a, b);
    int abc = avg3(a, b, c);
    int bcd = avg3(b, c, d);
    int cde = avg3(c, d, e);
    rows(y, x, new int[] {ab, bc, cd, de}, new int[] {pab, abc, bcd, cde}, new int[] {qpa, ab, bc, cd}, new int[] {rqp, pab, abc, bcd});
  }

  private void predict4Ld(int y, int x) {
    int a = at(y - 1, x);
    int b = at(y - 1, x + 1);
    int c = at(y - 1, x + 2);
    int d = at(y - 1, x + 3);
    int e = at(y - 1, x + 4);
    int f = at(y - 1, x + 5);
    int g = at(y - 1, x + 6);
    int h = at(y - 1, x + 7);
    int abc = avg3(a, b, c);
    int bcd = avg3(b, c, d);
    int cde = avg3(c, d, e);
    int def = avg3(d, e, f);
    int efg = avg3(e, f, g);
    int fgh = avg3(f, g, h);
    int ghh = avg3(g, h, h);
    rows(y, x, new int[] {abc, bcd, cde, def}, new int[] {bcd, cde, def, efg}, new int[] {cde, def, efg, fgh}, new int[] {def, efg, fgh, ghh});
  }

  private void predict4Vl(int y, int x) {
    int a = at(y - 1, x);
    int b = at(y - 1, x + 1);
    int c = at(y - 1, x + 2);
    int d = at(y - 1, x + 3);
    int e = at(y - 1, x + 4);
    int f = at(y - 1, x + 5);
    int g = at(y - 1, x + 6);
    int h = at(y - 1, x + 7);
    int ab = avg2(a, b);
    int bc = avg2(b, c);
    int cd = avg2(c, d);
    int de = avg2(d, e);
    int abc = avg3(a, b, c);
    int bcd = avg3(b, c, d);
    int cde = avg3(c, d, e);
    int def = avg3(d, e, f);
    int efg = avg3(e, f, g);
    int fgh = avg3(f, g, h);
    rows(y, x, new int[] {ab, bc, cd, de}, new int[] {abc, bcd, cde, def}, new int[] {bc, cd, de, efg}, new int[] {bcd, cde, def, fgh});
  }

  private void predict4Hd(int y, int x) {
    int s = at(y + 3, x - 1);
    int r = at(y + 2, x - 1);
    int q = at(y + 1, x - 1);
    int p = at(y, x - 1);
    int a = at(y - 1, x - 1);
    int b = at(y - 1, x);
    int c = at(y - 1, x + 1);
    int d = at(y - 1, x + 2);
    int sr = avg2(s, r);
    int rq = avg2(r, q);
    int qp = avg2(q, p);
    int pa = avg2(p, a);
    int srq = avg3(s, r, q);
    int rqp = avg3(r, q, p);
    int qpa = avg3(q, p, a);
    int pab = avg3(p, a, b);
    int abc = avg3(a, b, c);
    int bcd = avg3(b, c, d);
    rows(y, x, new int[] {pa, pab, abc, bcd}, new int[] {qp, qpa, pa, pab}, new int[] {rq, rqp, qp, qpa}, new int[] {sr, srq, rq, rqp});
  }

  private void predict4Hu(int y, int x) {
    int s = at(y + 3, x - 1);
    int r = at(y + 2, x - 1);
    int q = at(y + 1, x - 1);
    int p = at(y, x - 1);
    int pq = avg2(p, q);
    int qr = avg2(q, r);
    int rs = avg2(r, s);
    int pqr = avg3(p, q, r);
    int qrs = avg3(q, r, s);
    int rss = avg3(r, s, s);
    rows(y, x, new int[] {pq, pqr, qr, qrs}, new int[] {qr, qrs, rs, rss}, new int[] {rs, rss, s, s}, new int[] {s, s, s, s});
  }

  // ---- ループフィルタ ----

  private static int clamp15(int x) {
    return x < -16 ? -16 : x > 15 ? 15 : x;
  }

  private static int clamp127(int x) {
    return x < -128 ? -128 : x > 127 ? 127 : x;
  }

  private static byte clamp255(int x) {
    return (byte) (x < 0 ? 0 : x > 255 ? 255 : x);
  }

  private static void filter2(byte[] pix, int level, int index, int iStep, int jStep) {
    for (int n = 16; n > 0; n--, index += iStep) {
      int p1 = pix[index - 2 * jStep] & 0xFF;
      int p0 = pix[index - jStep] & 0xFF;
      int q0 = pix[index] & 0xFF;
      int q1 = pix[index + jStep] & 0xFF;
      if ((Math.abs(p0 - q0) << 1) + (Math.abs(p1 - q1) >> 1) > level) {
        continue;
      }
      int a = 3 * (q0 - p0) + clamp127(p1 - q1);
      int a1 = clamp15((a + 4) >> 3);
      int a2 = clamp15((a + 3) >> 3);
      pix[index - jStep] = clamp255(p0 + a2);
      pix[index] = clamp255(q0 - a1);
    }
  }

  private static void filter246(
      byte[] pix, int n, int level, int ilevel, int hlevel, int index, int iStep, int jStep, boolean fourNotSix) {
    for (; n > 0; n--, index += iStep) {
      int p3 = pix[index - 4 * jStep] & 0xFF;
      int p2 = pix[index - 3 * jStep] & 0xFF;
      int p1 = pix[index - 2 * jStep] & 0xFF;
      int p0 = pix[index - jStep] & 0xFF;
      int q0 = pix[index] & 0xFF;
      int q1 = pix[index + jStep] & 0xFF;
      int q2 = pix[index + 2 * jStep] & 0xFF;
      int q3 = pix[index + 3 * jStep] & 0xFF;
      if ((Math.abs(p0 - q0) << 1) + (Math.abs(p1 - q1) >> 1) > level) {
        continue;
      }
      if (Math.abs(p3 - p2) > ilevel
          || Math.abs(p2 - p1) > ilevel
          || Math.abs(p1 - p0) > ilevel
          || Math.abs(q1 - q0) > ilevel
          || Math.abs(q2 - q1) > ilevel
          || Math.abs(q3 - q2) > ilevel) {
        continue;
      }
      if (Math.abs(p1 - p0) > hlevel || Math.abs(q1 - q0) > hlevel) {
        int a = 3 * (q0 - p0) + clamp127(p1 - q1);
        int a1 = clamp15((a + 4) >> 3);
        int a2 = clamp15((a + 3) >> 3);
        pix[index - jStep] = clamp255(p0 + a2);
        pix[index] = clamp255(q0 - a1);
      } else if (fourNotSix) {
        int a = 3 * (q0 - p0);
        int a1 = clamp15((a + 4) >> 3);
        int a2 = clamp15((a + 3) >> 3);
        int a3 = (a1 + 1) >> 1;
        pix[index - 2 * jStep] = clamp255(p1 + a3);
        pix[index - jStep] = clamp255(p0 + a2);
        pix[index] = clamp255(q0 - a1);
        pix[index + jStep] = clamp255(q1 - a3);
      } else {
        int a = clamp127(3 * (q0 - p0) + clamp127(p1 - q1));
        int a1 = (27 * a + 63) >> 7;
        int a2 = (18 * a + 63) >> 7;
        int a3 = (9 * a + 63) >> 7;
        pix[index - 3 * jStep] = clamp255(p2 + a3);
        pix[index - 2 * jStep] = clamp255(p1 + a2);
        pix[index - jStep] = clamp255(p0 + a1);
        pix[index] = clamp255(q0 - a1);
        pix[index + jStep] = clamp255(q1 - a2);
        pix[index + 2 * jStep] = clamp255(q2 - a3);
      }
    }
  }

  private void simpleLoopFilter() {
    for (int mby = 0; mby < mbh; mby++) {
      for (int mbx = 0; mbx < mbw; mbx++) {
        int[] f = blockFilter[mbw * mby + mbx];
        if (f[0] == 0) {
          continue;
        }
        int l = f[0];
        boolean inner = f[3] != 0;
        int yIndex = (mby * yStride + mbx) * 16;
        if (mbx > 0) {
          filter2(planeY, l + 4, yIndex, yStride, 1);
        }
        if (inner) {
          for (int k = 4; k < 16; k += 4) {
            filter2(planeY, l, yIndex + k, yStride, 1);
          }
        }
        if (mby > 0) {
          filter2(planeY, l + 4, yIndex, 1, yStride);
        }
        if (inner) {
          for (int k = 4; k < 16; k += 4) {
            filter2(planeY, l, yIndex + yStride * k, 1, yStride);
          }
        }
      }
    }
  }

  private void normalLoopFilter() {
    for (int mby = 0; mby < mbh; mby++) {
      for (int mbx = 0; mbx < mbw; mbx++) {
        int[] f = blockFilter[mbw * mby + mbx];
        if (f[0] == 0) {
          continue;
        }
        int l = f[0];
        int il = f[1];
        int hl = f[2];
        boolean inner = f[3] != 0;
        int yIndex = (mby * yStride + mbx) * 16;
        int cIndex = (mby * cStride + mbx) * 8;
        if (mbx > 0) {
          filter246(planeY, 16, l + 4, il, hl, yIndex, yStride, 1, false);
          filter246(planeCb, 8, l + 4, il, hl, cIndex, cStride, 1, false);
          filter246(planeCr, 8, l + 4, il, hl, cIndex, cStride, 1, false);
        }
        if (inner) {
          for (int k = 4; k < 16; k += 4) {
            filter246(planeY, 16, l, il, hl, yIndex + k, yStride, 1, true);
          }
          filter246(planeCb, 8, l, il, hl, cIndex + 4, cStride, 1, true);
          filter246(planeCr, 8, l, il, hl, cIndex + 4, cStride, 1, true);
        }
        if (mby > 0) {
          filter246(planeY, 16, l + 4, il, hl, yIndex, 1, yStride, false);
          filter246(planeCb, 8, l + 4, il, hl, cIndex, 1, cStride, false);
          filter246(planeCr, 8, l + 4, il, hl, cIndex, 1, cStride, false);
        }
        if (inner) {
          for (int k = 4; k < 16; k += 4) {
            filter246(planeY, 16, l, il, hl, yIndex + yStride * k, 1, yStride, true);
          }
          filter246(planeCb, 8, l, il, hl, cIndex + cStride * 4, 1, cStride, true);
          filter246(planeCr, 8, l, il, hl, cIndex + cStride * 4, 1, cStride, true);
        }
      }
    }
  }
}
