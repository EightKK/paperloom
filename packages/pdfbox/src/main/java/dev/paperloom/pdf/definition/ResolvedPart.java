package dev.paperloom.pdf.definition;

/**
 * 帳票に組み込んだ共通部品1つ。どの場所が、どのファイルから来たかをたどるために使う（core の ResolvedPart と同じ）。
 *
 * @param id 使う場所の id。共通部品の中で使った共通部品では、外側の名前が前に付く（例：header_address）
 * @param partId 共通部品の id
 * @param version 共通部品の版
 * @param title 共通部品の名前
 * @param file 共通部品のファイル。読み込んだ帳票定義のファイルからの相対パス
 * @param path 組み込んだ場所。展開した後の帳票定義での JSON Pointer
 * @param parentId 共通部品の中で使ったときの、外側の使う場所の id。帳票定義で使ったときは null
 */
public record ResolvedPart(
    String id, String partId, int version, String title, String file, String path, String parentId) {}
