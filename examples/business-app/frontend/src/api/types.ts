import type { FormData } from '@paperloom/core';

/**
 * サーバ（backend）の API の形。Java の record と同じ名前にしている。
 * 印字データ（FormData）はサーバが作り、画面はそれを帳票定義で描くだけにする。
 */

export interface ServerStatus {
  /** サーバで PDF を作れるか（書体があるか）。 */
  readonly pdf: boolean;
  readonly message: string;
}

// ---- プリンタへ直接送る ----

/** プリンタへの送り方。送り方で、伝えられる指定（部数など）が変わる。 */
export type PrintProtocol = 'IPP' | 'RAW' | 'LPR';

/** サーバに設定したプリンタ。URI（アドレス）はサーバが返さない。 */
export interface PrinterSummary {
  readonly name: string;
  readonly protocol: PrintProtocol;
}

/** プリンタが文書を受け取った結果。 */
export interface PrintResult {
  readonly printer: string;
  /** プリンタが付けたジョブの番号。IPP だけで分かり、Raw と LPR では null。 */
  readonly jobId: number | null;
  /** ジョブの状態（PENDING・PROCESSING など）。IPP だけで分かる。 */
  readonly jobState: string | null;
  /** プリンタが守れずに無視した指定（IPP の属性の名前）。 */
  readonly ignoredAttributes: readonly string[];
}

// ---- 製造現場 ----

export interface OperationRef {
  readonly seq: number;
  readonly name: string;
}

export type OrderStatus = 'PLANNED' | 'RUNNING' | 'DONE';

export interface OrderSummary {
  readonly orderNo: string;
  readonly itemCode: string;
  readonly itemName: string;
  readonly quantity: number;
  readonly unit: string;
  readonly lotNo: string;
  readonly dueDate: string;
  readonly priority: string;
  readonly status: OrderStatus;
  readonly completed: number;
  readonly total: number;
  /** 現在の工程（作業中か、次に着手する工程）。すべて完了なら null。 */
  readonly current: OperationRef | null;
  readonly routing: readonly OperationRef[];
}

export interface MesState {
  readonly revision: number;
  /** 実績の最終更新（YYYY-MM-DDTHH:mm）。 */
  readonly updatedAt: string;
  /** 模擬を動かしているか。 */
  readonly simulating: boolean;
  readonly orders: readonly OrderSummary[];
}

/** 画面に渡す帳票。definitionFile は帳票の置き場（/forms/）からの相対パス。 */
export interface DocumentData {
  readonly formId: string;
  readonly version: number;
  readonly title: string;
  readonly definitionFile: string;
  readonly records: FormData[];
  /** 作業指示書の工程（工程管理票と、全工程のときは null）。 */
  readonly operation: OperationRef | null;
}

/** 実績の更新の知らせ（Server-Sent Events の mes）。 */
export interface MesChange {
  readonly revision: number;
  readonly updatedAt: string;
}

// ---- 得意先ラベル ----

export interface ShipmentSummary {
  readonly shipmentNo: string;
  readonly customer: string;
  readonly shipTo: string;
  readonly shippedOn: string;
  readonly packages: number;
  /** 箱ごとに使うラベルの帳票（重なりを除く）。 */
  readonly forms: readonly string[];
  /** ラベルを作れないときの理由。 */
  readonly error: string | null;
}

export interface IssuedLabel {
  readonly packageNo: string;
  readonly formId: string;
  readonly version: number;
  readonly title: string;
  readonly printer: string;
  /** 割り当てのマスタの何行目で決まったか。 */
  readonly assignmentRow: number;
}

/** 同じ帳票を使う、続いた箱のラベル。definition は派生定義を重ねた後の帳票定義。 */
export interface LabelGroup {
  readonly formId: string;
  readonly version: number;
  readonly title: string;
  readonly definition: unknown;
  readonly records: FormData[];
}

export interface ShipmentLabels {
  readonly shipmentNo: string;
  readonly labels: readonly IssuedLabel[];
  readonly groups: readonly LabelGroup[];
  /** 印字データを作るために読んだ業務のデータ（種類ごとの回数）。 */
  readonly reads: Readonly<Record<string, number>>;
}

export interface Assignment {
  readonly customer: string;
  readonly shipTo: string | null;
  readonly itemCategory: string | null;
  readonly form: string;
  readonly version: number | null;
  readonly validFrom: string | null;
  readonly validTo: string | null;
  readonly printer: string;
  readonly note: string | null;
  readonly row: number;
}

export interface SetupProblem {
  readonly error: boolean;
  readonly where: string;
  readonly message: string;
}

export interface DataItem {
  readonly key: string;
  readonly type: string;
  readonly description: string;
}

export type SetupStage = 'INITIAL' | 'CUSTOMER_E_ADDED' | 'BROKEN_ADDED';

export interface LabelSetup {
  readonly stage: SetupStage;
  /** 最後の読み直しが、誤りのために断られたか。 */
  readonly lastReloadRefused: boolean;
  readonly forms: readonly { id: string; version: number; title: string; file: string }[];
  readonly assignments: readonly Assignment[];
  readonly valueItems: readonly DataItem[];
  readonly listItems: readonly DataItem[];
  readonly derivedItems: readonly DataItem[];
  readonly problems: readonly SetupProblem[];
}
