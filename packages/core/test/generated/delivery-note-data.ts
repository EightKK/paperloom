// npm run generate-types が、帳票定義「納品書」（deliveryNote 第1版）の inputs から作った型。手で直さない。

/** 「納品書」の印字データ（1件）。 */
export interface DeliveryNoteData {
  readonly values: DeliveryNoteValues;
  readonly lists: DeliveryNoteLists;
}

/** 1枚に1つずつある項目。 */
export interface DeliveryNoteValues {
  /** 納品先・必須 */
  readonly customerName: string;
  /** 発行元・必須 */
  readonly companyName: string;
  /** 部署 */
  readonly department?: string | null;
  /** 拠点 */
  readonly companyLocation?: string | null;
  /** 納品番号・必須 */
  readonly deliveryNo: string;
  /** 納品日・必須・YYYY-MM-DD */
  readonly deliveryDate: string;
  /** 出荷拠点 */
  readonly shippingSite?: string | null;
  /** 備考 */
  readonly note?: string | null;
}

/** 明細などの一覧。 */
export interface DeliveryNoteLists {
  /** 出荷明細 */
  readonly lines?: readonly DeliveryNoteLinesRow[];
}

/** 出荷明細の1行。 */
export interface DeliveryNoteLinesRow {
  /** 行 */
  readonly line?: number | null;
  /** 品目コード・必須 */
  readonly itemCode: string;
  /** 品名 */
  readonly itemName?: string | null;
  /** 製造ロット */
  readonly lotNumber?: string | null;
  /** 数量・必須 */
  readonly quantity: number;
  /** 単位 */
  readonly unit?: string | null;
}
