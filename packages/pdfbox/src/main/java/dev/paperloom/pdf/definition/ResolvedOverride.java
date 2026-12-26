package dev.paperloom.pdf.definition;

/**
 * 派生定義で変えた、部品の属性1つ（core の ResolvedOverride と同じ）。
 *
 * @param componentId 変えた部品の id。共通部品の中の部品では、使う場所の id が前に付く（例：issuer_logo）
 * @param path 変えた部品の場所。重ねた後の帳票定義での JSON Pointer
 * @param attribute 変えた属性の名前（src・fontPt など）
 * @param before 基の帳票定義の値。書いていない（既定値を使う）ときは null
 * @param after 変えた後の値
 */
public record ResolvedOverride(String componentId, String path, String attribute, Object before, Object after) {}
