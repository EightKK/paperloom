package example.businessapp.labels.business;

import java.time.LocalDate;

/** 製造ロット。expiresOn は期限のある品目だけ。 */
public record Lot(String lotNo, String itemCode, LocalDate manufacturedOn, LocalDate expiresOn) {}
