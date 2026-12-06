package example.businessapp.labels.business;

/** 箱の中身の1行（1品目・1ロット）。 */
public record PackageLine(String itemCode, String lotNo, int quantity) {}
