package dev.paperloom.pdf.text;

/**
 * 折り返しの規則（UAX #14「Unicode Line Breaking Algorithm」）の文字の種類（Line_Break 特性）。
 *
 * <p>Unicode の LineBreak.txt のうち、帳票に出てくる文字（英数字・記号・日本語・全角と半角の形・絵文字）の
 * 種類を書き写したもの。表にない文字は一般カテゴリ（文字・数字・括弧など）から決める。タイ語のように
 * 辞書で単語を区切る文字（SA）は扱わず、AL（区切らない）にする。
 *
 * <p>CJ（小書きの仮名・長音符）は、Vue の描画の CSS（line-break: strict）に合わせて NS（行頭に置かない）にする。
 * AI（幅のあいまいな文字）は、ICU と同じく AL にする。LineBreak.txt と Chrome（ICU）で扱いが違う文字は、
 * Chrome で測った結果に合わせた（コメントに書いた）。
 */
enum LineBreakClass {
  /** 英字など、前後で区切らない文字。 */
  AL,
  /** 後ろで区切れる文字（空白類・ハイフンなど）。 */
  BA,
  /** 前で区切れる文字。 */
  BB,
  /** 前後で区切れる文字（ダッシュ）。同じ文字が続くところでは区切らない。 */
  B2,
  /** 前後で区切れる、置き換える文字（U+FFFC）。 */
  CB,
  /** 閉じ括弧・句読点（、。など）。行頭に置かない。 */
  CL,
  /** 結合する文字（濁点・異体字セレクタ・書式の制御文字）。前の文字と一緒に扱う。 */
  CM,
  /** 閉じ丸括弧（ ) ］ ）。 */
  CP,
  /** 肌の色を変えられる絵文字（👍 など）。漢字と同じく前後で区切れるが、後ろの EM とは区切らない。 */
  EB,
  /** 絵文字の肌の色を変える文字（U+1F3FB〜U+1F3FF）。 */
  EM,
  /** 感嘆符・疑問符。行頭に置かない。 */
  EX,
  /** 改行しない空白・つなぎ（U+00A0 など）。前後で区切らない。 */
  GL,
  /** ハイフン（-）。 */
  HY,
  /** 漢字・仮名など、前後で区切れる文字。 */
  ID,
  /** ハングルの初声の字母。 */
  JL,
  /** ハングルの中声の字母。 */
  JV,
  /** ハングルの終声の字母。 */
  JT,
  /** 終声のないハングルの音節（字母の後ろに中声・終声が続ける）。 */
  H2,
  /** 終声のあるハングルの音節（字母の後ろに終声だけが続ける）。 */
  H3,
  /** 三点リーダ（…）など、前で区切らない文字。 */
  IN,
  /** 数の中の区切り（, . : ;）。 */
  IS,
  /** 行頭に置かない文字（・ ー 々 小書きの仮名 など）。 */
  NS,
  /** 数字。 */
  NU,
  /** 開き括弧。行末に置かない。 */
  OP,
  /** 数の後ろに付く記号（% ℃ など）。 */
  PO,
  /** 数の前に付く記号（$ ¥ など）。 */
  PR,
  /** 引用符。 */
  QU,
  /** 国旗の絵文字を作る地域指示記号。 */
  RI,
  /** 空白（U+0020）。 */
  SP,
  /** スラッシュ（/）。 */
  SY,
  /** 前後で区切らない文字（U+2060・U+FEFF）。 */
  WJ,
  /** ゼロ幅スペース（U+200B）。後ろで区切れる。 */
  ZW,
  /** ゼロ幅接合子（U+200D）。絵文字の組み合わせの途中なので、後ろで区切らない。 */
  ZWJ;

  /**
   * 文字の種類の表。{始まり, 終わり, 種類の番号} を、始まりの小さい順に並べる。
   * LineBreak.txt（Unicode 16）から、帳票で使う範囲を写した。
   */
  private static final int[][] RANGES = {
    // タブは LineBreak.txt では BA だが、Chrome は空白（SP）と同じに扱う（後ろの結合記号を英字にするなど）
    {0x0009, 0x0009, SP.ordinal()}, {0x0020, 0x0020, SP.ordinal()}, {0x0021, 0x0021, EX.ordinal()},
    {0x0022, 0x0022, QU.ordinal()}, {0x0024, 0x0024, PR.ordinal()}, {0x0025, 0x0025, PO.ordinal()},
    {0x0027, 0x0027, QU.ordinal()}, {0x0028, 0x0028, OP.ordinal()}, {0x0029, 0x0029, CP.ordinal()},
    {0x002B, 0x002B, PR.ordinal()}, {0x002C, 0x002C, IS.ordinal()}, {0x002D, 0x002D, HY.ordinal()},
    {0x002E, 0x002E, IS.ordinal()}, {0x002F, 0x002F, SY.ordinal()}, {0x0030, 0x0039, NU.ordinal()},
    {0x003A, 0x003B, IS.ordinal()}, {0x003F, 0x003F, EX.ordinal()}, {0x005B, 0x005B, OP.ordinal()},
    {0x005C, 0x005C, PR.ordinal()}, {0x005D, 0x005D, CP.ordinal()}, {0x007B, 0x007B, OP.ordinal()},
    {0x007C, 0x007C, BA.ordinal()}, {0x007D, 0x007D, CL.ordinal()},
    {0x00A0, 0x00A0, GL.ordinal()}, {0x00A1, 0x00A1, OP.ordinal()}, {0x00A2, 0x00A2, PO.ordinal()},
    {0x00A3, 0x00A5, PR.ordinal()}, {0x00AB, 0x00AB, QU.ordinal()}, {0x00AD, 0x00AD, BA.ordinal()},
    {0x00B0, 0x00B0, PO.ordinal()}, {0x00B1, 0x00B1, PR.ordinal()}, {0x00B4, 0x00B4, BB.ordinal()},
    {0x00BB, 0x00BB, QU.ordinal()}, {0x00BF, 0x00BF, OP.ordinal()},
    {0x02C8, 0x02C8, BB.ordinal()}, {0x02CC, 0x02CC, BB.ordinal()}, {0x02DF, 0x02DF, BB.ordinal()},
    // 2文字にまたがる結合記号は、つなぎ（GL）として扱われる
    {0x035C, 0x0362, GL.ordinal()}, {0x037E, 0x037E, IS.ordinal()}, {0x0589, 0x0589, IS.ordinal()},
    // アラビア文字の数の記号・句読点
    {0x0600, 0x0605, AL.ordinal()}, {0x0609, 0x060B, PO.ordinal()}, {0x060C, 0x060D, IS.ordinal()},
    {0x061B, 0x061B, EX.ordinal()}, {0x061D, 0x061F, EX.ordinal()}, {0x066A, 0x066A, PO.ordinal()},
    {0x06D4, 0x06D4, EX.ordinal()}, {0x06DD, 0x06DD, AL.ordinal()}, {0x0E5A, 0x0E5B, BA.ordinal()},
    {0x1100, 0x115F, JL.ordinal()}, {0x1160, 0x11A7, JV.ordinal()}, {0x11A8, 0x11FF, JT.ordinal()},
    // 一般の句読点（U+2000〜U+206F）：空白類・ダッシュ・引用符・リーダ・書式の制御文字
    {0x2000, 0x2006, BA.ordinal()}, {0x2007, 0x2007, GL.ordinal()}, {0x2008, 0x200A, BA.ordinal()},
    {0x200B, 0x200B, ZW.ordinal()}, {0x200C, 0x200C, CM.ordinal()}, {0x200D, 0x200D, ZWJ.ordinal()},
    {0x200E, 0x200F, CM.ordinal()}, {0x2010, 0x2010, BA.ordinal()}, {0x2011, 0x2011, GL.ordinal()},
    {0x2012, 0x2013, BA.ordinal()}, {0x2014, 0x2014, B2.ordinal()}, {0x2015, 0x2017, AL.ordinal()},
    {0x2018, 0x2019, QU.ordinal()}, {0x201A, 0x201A, OP.ordinal()}, {0x201B, 0x201D, QU.ordinal()},
    {0x201E, 0x201E, OP.ordinal()}, {0x201F, 0x201F, QU.ordinal()}, {0x2020, 0x2023, AL.ordinal()},
    {0x2024, 0x2026, IN.ordinal()}, {0x2027, 0x2027, BA.ordinal()}, {0x202A, 0x202E, CM.ordinal()},
    {0x202F, 0x202F, GL.ordinal()}, {0x2030, 0x2037, PO.ordinal()}, {0x2038, 0x2038, AL.ordinal()},
    {0x2039, 0x203A, QU.ordinal()}, {0x203B, 0x203B, AL.ordinal()}, {0x203C, 0x203D, NS.ordinal()},
    {0x203E, 0x2043, AL.ordinal()}, {0x2044, 0x2044, IS.ordinal()}, {0x2045, 0x2045, OP.ordinal()},
    {0x2046, 0x2046, CL.ordinal()}, {0x2047, 0x2049, NS.ordinal()}, {0x204A, 0x2055, AL.ordinal()},
    {0x2056, 0x2056, BA.ordinal()}, {0x2057, 0x2057, PO.ordinal()}, {0x2058, 0x205B, BA.ordinal()},
    {0x205C, 0x205C, AL.ordinal()}, {0x205D, 0x205F, BA.ordinal()}, {0x2060, 0x2060, WJ.ordinal()},
    {0x2061, 0x2064, AL.ordinal()}, {0x2066, 0x206F, CM.ordinal()},
    // 通貨記号：ほとんどは数の前（PR）。数の後ろに書くものだけ PO
    {0x20A0, 0x20A6, PR.ordinal()}, {0x20A7, 0x20A7, PO.ordinal()}, {0x20A8, 0x20B5, PR.ordinal()},
    {0x20B6, 0x20B6, PO.ordinal()}, {0x20B7, 0x20BA, PR.ordinal()}, {0x20BB, 0x20BB, PO.ordinal()},
    {0x20BC, 0x20BD, PR.ordinal()}, {0x20BE, 0x20BE, PO.ordinal()}, {0x20BF, 0x20BF, PR.ordinal()},
    {0x20C0, 0x20C0, PO.ordinal()}, {0x20C1, 0x20CF, PR.ordinal()},
    {0x2103, 0x2103, PO.ordinal()}, {0x2109, 0x2109, PO.ordinal()}, {0x2116, 0x2116, PR.ordinal()},
    {0x2212, 0x2213, PR.ordinal()}, {0x22EF, 0x22EF, IN.ordinal()}, {0x231A, 0x231B, ID.ordinal()},
    {0x2329, 0x2329, OP.ordinal()}, {0x232A, 0x232A, CL.ordinal()}, {0x23F0, 0x23F3, ID.ordinal()},
    {0x2600, 0x2603, ID.ordinal()}, {0x2614, 0x2615, ID.ordinal()}, {0x2618, 0x2618, ID.ordinal()}, {0x261A, 0x261F, ID.ordinal()},
    {0x2639, 0x263B, ID.ordinal()}, {0x2668, 0x2668, ID.ordinal()}, {0x267F, 0x267F, ID.ordinal()},
    {0x26BD, 0x26C8, ID.ordinal()}, {0x26CD, 0x26CD, ID.ordinal()}, {0x26CF, 0x26D1, ID.ordinal()},
    {0x26D3, 0x26D4, ID.ordinal()}, {0x26D8, 0x26D9, ID.ordinal()}, {0x26DC, 0x26DC, ID.ordinal()},
    {0x26DF, 0x26E1, ID.ordinal()}, {0x26EA, 0x26EA, ID.ordinal()}, {0x26F1, 0x26F5, ID.ordinal()},
    {0x26F7, 0x26FA, ID.ordinal()}, {0x26FD, 0x2704, ID.ordinal()}, {0x2708, 0x270D, ID.ordinal()},
    {0x275B, 0x2760, QU.ordinal()}, {0x2762, 0x2763, EX.ordinal()}, {0x2764, 0x2764, ID.ordinal()},
    {0x2800, 0x2800, BA.ordinal()},
    // 補助の句読点（U+2E00〜U+2E5D）
    {0x2E00, 0x2E01, QU.ordinal()}, {0x2E06, 0x2E08, QU.ordinal()}, {0x2E0B, 0x2E0B, QU.ordinal()},
    {0x2E0E, 0x2E15, BA.ordinal()}, {0x2E18, 0x2E18, OP.ordinal()}, {0x2E19, 0x2E19, BA.ordinal()},
    {0x2E1A, 0x2E1A, AL.ordinal()}, {0x2E2A, 0x2E2D, BA.ordinal()}, {0x2E2E, 0x2E2E, EX.ordinal()},
    {0x2E30, 0x2E31, BA.ordinal()}, {0x2E33, 0x2E34, BA.ordinal()}, {0x2E3A, 0x2E3B, B2.ordinal()},
    {0x2E3C, 0x2E3E, BA.ordinal()}, {0x2E41, 0x2E41, BA.ordinal()}, {0x2E43, 0x2E4A, BA.ordinal()},
    {0x2E4C, 0x2E4C, BA.ordinal()}, {0x2E4E, 0x2E4F, BA.ordinal()}, {0x2E53, 0x2E54, EX.ordinal()},
    {0x2E56, 0x2E56, CP.ordinal()}, {0x2E58, 0x2E58, CP.ordinal()}, {0x2E5A, 0x2E5A, CP.ordinal()},
    {0x2E5C, 0x2E5C, CP.ordinal()},
    {0x2E80, 0x2FFF, ID.ordinal()},
    // CJK の記号と句読点（U+3000〜U+303F）
    {0x3000, 0x3000, BA.ordinal()}, {0x3001, 0x3002, CL.ordinal()}, {0x3003, 0x3004, ID.ordinal()},
    {0x3005, 0x3005, NS.ordinal()}, {0x3006, 0x3007, ID.ordinal()}, {0x3008, 0x3008, OP.ordinal()},
    {0x3009, 0x3009, CL.ordinal()}, {0x300A, 0x300A, OP.ordinal()}, {0x300B, 0x300B, CL.ordinal()},
    {0x300C, 0x300C, OP.ordinal()}, {0x300D, 0x300D, CL.ordinal()}, {0x300E, 0x300E, OP.ordinal()},
    {0x300F, 0x300F, CL.ordinal()}, {0x3010, 0x3010, OP.ordinal()}, {0x3011, 0x3011, CL.ordinal()},
    {0x3012, 0x3013, ID.ordinal()}, {0x3014, 0x3014, OP.ordinal()}, {0x3015, 0x3015, CL.ordinal()},
    {0x3016, 0x3016, OP.ordinal()}, {0x3017, 0x3017, CL.ordinal()}, {0x3018, 0x3018, OP.ordinal()},
    {0x3019, 0x3019, CL.ordinal()}, {0x301A, 0x301A, OP.ordinal()}, {0x301B, 0x301B, CL.ordinal()},
    {0x301C, 0x301C, NS.ordinal()}, {0x301D, 0x301D, OP.ordinal()}, {0x301E, 0x301F, CL.ordinal()},
    {0x3020, 0x3029, ID.ordinal()}, {0x302A, 0x302F, CM.ordinal()}, {0x3030, 0x3034, ID.ordinal()},
    {0x3035, 0x3035, CM.ordinal()}, {0x3036, 0x303A, ID.ordinal()}, {0x303B, 0x303C, NS.ordinal()},
    {0x303D, 0x303F, ID.ordinal()},
    // 平仮名・片仮名。小書きの仮名と長音符は CJ（ここでは NS）、濁点・半濁点と繰り返し記号は NS
    {0x3041, 0x3041, NS.ordinal()}, {0x3042, 0x3042, ID.ordinal()}, {0x3043, 0x3043, NS.ordinal()},
    {0x3044, 0x3044, ID.ordinal()}, {0x3045, 0x3045, NS.ordinal()}, {0x3046, 0x3046, ID.ordinal()},
    {0x3047, 0x3047, NS.ordinal()}, {0x3048, 0x3048, ID.ordinal()}, {0x3049, 0x3049, NS.ordinal()},
    {0x304A, 0x3062, ID.ordinal()}, {0x3063, 0x3063, NS.ordinal()}, {0x3064, 0x3082, ID.ordinal()},
    {0x3083, 0x3083, NS.ordinal()}, {0x3084, 0x3084, ID.ordinal()}, {0x3085, 0x3085, NS.ordinal()},
    {0x3086, 0x3086, ID.ordinal()}, {0x3087, 0x3087, NS.ordinal()}, {0x3088, 0x308D, ID.ordinal()},
    {0x308E, 0x308E, NS.ordinal()}, {0x308F, 0x3094, ID.ordinal()}, {0x3095, 0x3096, NS.ordinal()},
    {0x3099, 0x309A, CM.ordinal()}, {0x309B, 0x309E, NS.ordinal()}, {0x309F, 0x309F, ID.ordinal()},
    {0x30A0, 0x30A1, NS.ordinal()}, {0x30A2, 0x30A2, ID.ordinal()}, {0x30A3, 0x30A3, NS.ordinal()},
    {0x30A4, 0x30A4, ID.ordinal()}, {0x30A5, 0x30A5, NS.ordinal()}, {0x30A6, 0x30A6, ID.ordinal()},
    {0x30A7, 0x30A7, NS.ordinal()}, {0x30A8, 0x30A8, ID.ordinal()}, {0x30A9, 0x30A9, NS.ordinal()},
    {0x30AA, 0x30C2, ID.ordinal()}, {0x30C3, 0x30C3, NS.ordinal()}, {0x30C4, 0x30E2, ID.ordinal()},
    {0x30E3, 0x30E3, NS.ordinal()}, {0x30E4, 0x30E4, ID.ordinal()}, {0x30E5, 0x30E5, NS.ordinal()},
    {0x30E6, 0x30E6, ID.ordinal()}, {0x30E7, 0x30E7, NS.ordinal()}, {0x30E8, 0x30ED, ID.ordinal()},
    {0x30EE, 0x30EE, NS.ordinal()}, {0x30EF, 0x30F4, ID.ordinal()}, {0x30F5, 0x30F6, NS.ordinal()},
    {0x30F7, 0x30FA, ID.ordinal()}, {0x30FB, 0x30FE, NS.ordinal()}, {0x30FF, 0x30FF, ID.ordinal()},
    {0x3100, 0x31EF, ID.ordinal()}, {0x31F0, 0x31FF, NS.ordinal()}, {0x3200, 0x3247, ID.ordinal()},
    {0x3248, 0x324F, AL.ordinal()}, {0x3250, 0x33FF, ID.ordinal()},
    {0x3400, 0x4DBF, ID.ordinal()}, {0x4DC0, 0x4DFF, AL.ordinal()}, {0x4E00, 0x9FFF, ID.ordinal()},
    {0xA000, 0xA014, ID.ordinal()}, {0xA015, 0xA015, NS.ordinal()}, {0xA016, 0xA4CF, ID.ordinal()},
    {0xA960, 0xA97C, JL.ordinal()}, {0xAC00, 0xD7A3, H2.ordinal()}, {0xD7B0, 0xD7C6, JV.ordinal()},
    {0xD7CB, 0xD7FB, JT.ordinal()}, {0xF900, 0xFAFF, ID.ordinal()}, {0xFE00, 0xFE0F, CM.ordinal()},
    // 縦書き用の形と CJK 互換の形。縦書きの読点・コロン（U+FE10・U+FE13）は LineBreak.txt では IS だが、
    // Chrome は後ろの英字との間で区切るので、横書きの「、」「：」と同じ CL・NS にする
    {0xFE10, 0xFE12, CL.ordinal()}, {0xFE13, 0xFE14, NS.ordinal()},
    {0xFE15, 0xFE16, EX.ordinal()}, {0xFE17, 0xFE17, OP.ordinal()}, {0xFE18, 0xFE18, CL.ordinal()},
    {0xFE19, 0xFE19, IN.ordinal()}, {0xFE20, 0xFE2F, CM.ordinal()}, {0xFE30, 0xFE34, ID.ordinal()},
    {0xFE35, 0xFE35, OP.ordinal()}, {0xFE36, 0xFE36, CL.ordinal()}, {0xFE37, 0xFE37, OP.ordinal()},
    {0xFE38, 0xFE38, CL.ordinal()}, {0xFE39, 0xFE39, OP.ordinal()}, {0xFE3A, 0xFE3A, CL.ordinal()},
    {0xFE3B, 0xFE3B, OP.ordinal()}, {0xFE3C, 0xFE3C, CL.ordinal()}, {0xFE3D, 0xFE3D, OP.ordinal()},
    {0xFE3E, 0xFE3E, CL.ordinal()}, {0xFE3F, 0xFE3F, OP.ordinal()}, {0xFE40, 0xFE40, CL.ordinal()},
    {0xFE41, 0xFE41, OP.ordinal()}, {0xFE42, 0xFE42, CL.ordinal()}, {0xFE43, 0xFE43, OP.ordinal()},
    {0xFE44, 0xFE44, CL.ordinal()}, {0xFE45, 0xFE46, ID.ordinal()}, {0xFE47, 0xFE47, OP.ordinal()},
    {0xFE48, 0xFE48, CL.ordinal()}, {0xFE49, 0xFE4F, ID.ordinal()}, {0xFE50, 0xFE50, CL.ordinal()},
    {0xFE51, 0xFE51, ID.ordinal()}, {0xFE52, 0xFE52, CL.ordinal()}, {0xFE54, 0xFE55, NS.ordinal()},
    {0xFE56, 0xFE57, EX.ordinal()}, {0xFE58, 0xFE58, ID.ordinal()}, {0xFE59, 0xFE59, OP.ordinal()},
    {0xFE5A, 0xFE5A, CL.ordinal()}, {0xFE5B, 0xFE5B, OP.ordinal()}, {0xFE5C, 0xFE5C, CL.ordinal()},
    {0xFE5D, 0xFE5D, OP.ordinal()}, {0xFE5E, 0xFE5E, CL.ordinal()}, {0xFE5F, 0xFE68, ID.ordinal()},
    {0xFE69, 0xFE69, PR.ordinal()}, {0xFE6A, 0xFE6A, PO.ordinal()}, {0xFE6B, 0xFE6B, ID.ordinal()},
    {0xFEFF, 0xFEFF, WJ.ordinal()},
    // 全角と半角の形（U+FF00〜U+FFEF）。全角の英数字は漢字と同じく ID
    {0xFF01, 0xFF01, EX.ordinal()}, {0xFF02, 0xFF03, ID.ordinal()}, {0xFF04, 0xFF04, PR.ordinal()},
    {0xFF05, 0xFF05, PO.ordinal()}, {0xFF06, 0xFF07, ID.ordinal()}, {0xFF08, 0xFF08, OP.ordinal()},
    {0xFF09, 0xFF09, CL.ordinal()}, {0xFF0A, 0xFF0B, ID.ordinal()}, {0xFF0C, 0xFF0C, CL.ordinal()},
    {0xFF0D, 0xFF0D, ID.ordinal()}, {0xFF0E, 0xFF0E, CL.ordinal()}, {0xFF0F, 0xFF19, ID.ordinal()},
    {0xFF1A, 0xFF1B, NS.ordinal()}, {0xFF1C, 0xFF1E, ID.ordinal()}, {0xFF1F, 0xFF1F, EX.ordinal()},
    {0xFF20, 0xFF3A, ID.ordinal()}, {0xFF3B, 0xFF3B, OP.ordinal()}, {0xFF3C, 0xFF3C, ID.ordinal()},
    {0xFF3D, 0xFF3D, CL.ordinal()}, {0xFF3E, 0xFF5A, ID.ordinal()}, {0xFF5B, 0xFF5B, OP.ordinal()},
    {0xFF5C, 0xFF5C, ID.ordinal()}, {0xFF5D, 0xFF5D, CL.ordinal()}, {0xFF5E, 0xFF5E, ID.ordinal()},
    {0xFF5F, 0xFF5F, OP.ordinal()}, {0xFF60, 0xFF61, CL.ordinal()}, {0xFF62, 0xFF62, OP.ordinal()},
    {0xFF63, 0xFF64, CL.ordinal()}, {0xFF65, 0xFF65, NS.ordinal()}, {0xFF66, 0xFF66, ID.ordinal()},
    {0xFF67, 0xFF70, NS.ordinal()}, {0xFF71, 0xFF9D, ID.ordinal()}, {0xFF9E, 0xFF9F, NS.ordinal()},
    {0xFFA0, 0xFFDC, ID.ordinal()}, {0xFFE0, 0xFFE0, PO.ordinal()}, {0xFFE1, 0xFFE1, PR.ordinal()},
    {0xFFE2, 0xFFE4, ID.ordinal()}, {0xFFE5, 0xFFE6, PR.ordinal()}, {0xFFE8, 0xFFEE, AL.ordinal()},
    {0xFFF9, 0xFFFB, CM.ordinal()}, {0xFFFC, 0xFFFC, CB.ordinal()},
    // 絵文字。肌の色を変える文字（EM）は前の絵文字と区切らない
    // 絵文字の範囲にも、絵文字として表示しない記号（AL）が混ざっている
    {0x1F000, 0x1F0FF, ID.ordinal()}, {0x1F1E6, 0x1F1FF, RI.ordinal()}, {0x1F200, 0x1F39B, ID.ordinal()},
    {0x1F39C, 0x1F39D, AL.ordinal()}, {0x1F39E, 0x1F3B4, ID.ordinal()}, {0x1F3B5, 0x1F3B6, AL.ordinal()},
    {0x1F3B7, 0x1F3BB, ID.ordinal()}, {0x1F3BC, 0x1F3BC, AL.ordinal()}, {0x1F3BD, 0x1F3FA, ID.ordinal()},
    {0x1F3FB, 0x1F3FF, EM.ordinal()}, {0x1F400, 0x1F49F, ID.ordinal()}, {0x1F4A0, 0x1F4A0, AL.ordinal()},
    {0x1F4A1, 0x1F4A1, ID.ordinal()}, {0x1F4A2, 0x1F4A2, AL.ordinal()}, {0x1F4A3, 0x1F4A3, ID.ordinal()},
    {0x1F4A4, 0x1F4A4, AL.ordinal()}, {0x1F4A5, 0x1F4AE, ID.ordinal()}, {0x1F4AF, 0x1F4AF, AL.ordinal()},
    {0x1F4B0, 0x1F4B0, ID.ordinal()}, {0x1F4B1, 0x1F4B2, AL.ordinal()}, {0x1F4B3, 0x1F4FF, ID.ordinal()},
    {0x1F500, 0x1F506, AL.ordinal()}, {0x1F507, 0x1F516, ID.ordinal()}, {0x1F517, 0x1F524, AL.ordinal()},
    {0x1F525, 0x1F531, ID.ordinal()}, {0x1F532, 0x1F549, AL.ordinal()}, {0x1F54A, 0x1F5D3, ID.ordinal()},
    {0x1F5D4, 0x1F5DB, AL.ordinal()}, {0x1F5DC, 0x1F5F3, ID.ordinal()}, {0x1F5F4, 0x1F5F9, AL.ordinal()},
    {0x1F5FA, 0x1F64F, ID.ordinal()}, {0x1F676, 0x1F678, QU.ordinal()}, {0x1F679, 0x1F67B, NS.ordinal()},
    {0x1F680, 0x1F6FF, ID.ordinal()}, {0x1F774, 0x1F776, ID.ordinal()}, {0x1F77B, 0x1F77F, ID.ordinal()},
    {0x1F7D5, 0x1F7D9, ID.ordinal()}, {0x1F7E0, 0x1F7EB, ID.ordinal()}, {0x1F7F0, 0x1F7F0, ID.ordinal()},
    {0x1F900, 0x1F90B, AL.ordinal()}, {0x1F90C, 0x1F9FF, ID.ordinal()}, {0x1FA00, 0x1FA57, AL.ordinal()},
    {0x1FA58, 0x1FAFF, ID.ordinal()}, {0x20000, 0x3FFFD, ID.ordinal()},
    {0xE0001, 0xE0001, CM.ordinal()}, {0xE0020, 0xE007F, CM.ordinal()}, {0xE0100, 0xE01EF, CM.ordinal()},
  };

  /** 肌の色を変えられる絵文字（Emoji_Modifier_Base）。{始まり, 終わり}。表の ID の範囲の中にある。 */
  private static final int[][] EMOJI_MODIFIER_BASES = {
    {0x261D, 0x261D}, {0x26F9, 0x26F9}, {0x270A, 0x270D}, {0x1F385, 0x1F385}, {0x1F3C2, 0x1F3C4},
    {0x1F3C7, 0x1F3C7}, {0x1F3CA, 0x1F3CC}, {0x1F442, 0x1F443}, {0x1F446, 0x1F450}, {0x1F466, 0x1F478},
    {0x1F47C, 0x1F47C}, {0x1F481, 0x1F483}, {0x1F485, 0x1F487}, {0x1F48F, 0x1F48F}, {0x1F491, 0x1F491},
    {0x1F4AA, 0x1F4AA}, {0x1F574, 0x1F575}, {0x1F57A, 0x1F57A}, {0x1F590, 0x1F590}, {0x1F595, 0x1F596},
    {0x1F645, 0x1F647}, {0x1F64B, 0x1F64F}, {0x1F6A3, 0x1F6A3}, {0x1F6B4, 0x1F6B6}, {0x1F6C0, 0x1F6C0},
    {0x1F6CC, 0x1F6CC}, {0x1F90C, 0x1F90C}, {0x1F90F, 0x1F90F}, {0x1F918, 0x1F91F}, {0x1F926, 0x1F926},
    {0x1F930, 0x1F939}, {0x1F93C, 0x1F93E}, {0x1F977, 0x1F977}, {0x1F9B5, 0x1F9B6}, {0x1F9B8, 0x1F9B9},
    {0x1F9BB, 0x1F9BB}, {0x1F9CD, 0x1F9CF}, {0x1F9D1, 0x1F9DD}, {0x1FAC3, 0x1FAC5}, {0x1FAF0, 0x1FAF8},
  };

  private static final LineBreakClass[] VALUES = values();
  private static final int HANGUL_SYLLABLES_FIRST = 0xAC00;
  /** ハングルの音節は、初声と中声ごとに終声（なしを含む）の 28 通りが並ぶ。 */
  private static final int HANGUL_FINALS = 28;

  /** 文字の種類。表にない文字は、一般カテゴリから決める。 */
  static LineBreakClass of(int codePoint) {
    LineBreakClass type = lookUp(codePoint);
    if (type == H2 && (codePoint - HANGUL_SYLLABLES_FIRST) % HANGUL_FINALS != 0) {
      return H3;
    }
    if (type == ID && isEmojiModifierBase(codePoint)) {
      return EB;
    }
    return type;
  }

  private static boolean isEmojiModifierBase(int codePoint) {
    for (int[] range : EMOJI_MODIFIER_BASES) {
      if (codePoint >= range[0] && codePoint <= range[1]) {
        return true;
      }
    }
    return false;
  }

  private static LineBreakClass lookUp(int codePoint) {
    int low = 0;
    int high = RANGES.length - 1;
    while (low <= high) {
      int middle = (low + high) >>> 1;
      int[] range = RANGES[middle];
      if (codePoint < range[0]) {
        high = middle - 1;
      } else if (codePoint > range[1]) {
        low = middle + 1;
      } else {
        return VALUES[range[2]];
      }
    }
    return byCategory(codePoint);
  }

  /** LineBreak.txt の既定（一般カテゴリごとの多くの文字の種類）に合わせる。 */
  private static LineBreakClass byCategory(int codePoint) {
    return switch (Character.getType(codePoint)) {
      case Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK, Character.FORMAT -> CM;
      case Character.DECIMAL_DIGIT_NUMBER -> NU;
      case Character.START_PUNCTUATION -> OP;
      case Character.END_PUNCTUATION -> CL;
      case Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION -> QU;
      case Character.DASH_PUNCTUATION, Character.SPACE_SEPARATOR -> BA;
      case Character.CURRENCY_SYMBOL -> PR;
      default -> AL;
    };
  }

  /**
   * 東アジアの幅が全角・半角（East_Asian_Width が F・W・H）の文字。引用符や括弧の前後で区切るかを、
   * 隣が東アジアの文字かどうかで変える規則（UAX #14 の LB19a・LB30）に使う。
   */
  static boolean isEastAsian(int codePoint) {
    return (codePoint >= 0x1100 && codePoint <= 0x115F)
        || (codePoint >= 0x231A && codePoint <= 0x231B)
        || (codePoint >= 0x2329 && codePoint <= 0x232A)
        || (codePoint >= 0x2E80 && codePoint <= 0x303E)
        || (codePoint >= 0x3041 && codePoint <= 0x33FF)
        || (codePoint >= 0x3400 && codePoint <= 0x4DBF)
        || (codePoint >= 0x4E00 && codePoint <= 0x9FFF)
        || (codePoint >= 0xA000 && codePoint <= 0xA4CF)
        || (codePoint >= 0xA960 && codePoint <= 0xA97C)
        || (codePoint >= 0xAC00 && codePoint <= 0xD7A3)
        || (codePoint >= 0xF900 && codePoint <= 0xFAFF)
        || (codePoint >= 0xFE10 && codePoint <= 0xFE19)
        || (codePoint >= 0xFE30 && codePoint <= 0xFE6F)
        || (codePoint >= 0xFF00 && codePoint <= 0xFFEE)
        || (codePoint >= 0x1F300 && codePoint <= 0x1F64F)
        || (codePoint >= 0x1F900 && codePoint <= 0x1F9FF)
        || (codePoint >= 0x20000 && codePoint <= 0x3FFFD);
  }
}
