package dev.paperloom.pdf;

import java.util.UUID;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;

/**
 * PDF のパスワードと、印刷・複製・編集の制限。AES 256 ビットで暗号化する。
 *
 * <pre>{@code
 * PdfProtection protection = PdfProtection.builder()
 *     .userPassword("1234")      // 開くときのパスワード（省略すると誰でも開ける）
 *     .allowCopying(false)       // 文字の複製を禁止する
 *     .build();
 * }</pre>
 *
 * <p>制限は、PDF を開くソフトが守ることで働く（守らないソフトもある）。制限を外せる権限者のパスワード
 * （ownerPassword）を省略すると、推測できない値を作って使う（誰も制限を外せない）。
 */
public final class PdfProtection {

  private final String ownerPassword;
  private final String userPassword;
  private final boolean printing;
  private final boolean copying;
  private final boolean editing;

  private PdfProtection(Builder builder) {
    this.ownerPassword = builder.ownerPassword;
    this.userPassword = builder.userPassword;
    this.printing = builder.printing;
    this.copying = builder.copying;
    this.editing = builder.editing;
  }

  public static Builder builder() {
    return new Builder();
  }

  /** 開くときのパスワード。空なら誰でも開ける。 */
  public String userPassword() {
    return userPassword;
  }

  public boolean allowsPrinting() {
    return printing;
  }

  public boolean allowsCopying() {
    return copying;
  }

  public boolean allowsEditing() {
    return editing;
  }

  /** PDFBox の暗号化の指定にする。 */
  StandardProtectionPolicy toPolicy() {
    AccessPermission permission = new AccessPermission();
    permission.setCanPrint(printing);
    permission.setCanPrintFaithful(printing);
    permission.setCanExtractContent(copying);
    permission.setCanExtractForAccessibility(true);
    permission.setCanModify(editing);
    permission.setCanModifyAnnotations(editing);
    permission.setCanFillInForm(editing);
    permission.setCanAssembleDocument(editing);
    String owner = ownerPassword.isEmpty() ? UUID.randomUUID().toString() : ownerPassword;
    StandardProtectionPolicy policy = new StandardProtectionPolicy(owner, userPassword, permission);
    policy.setEncryptionKeyLength(256);
    return policy;
  }

  /** PdfProtection を組み立てる。省略すると、パスワードなしで印刷・複製・編集のすべてを許す。 */
  public static final class Builder {

    private String ownerPassword = "";
    private String userPassword = "";
    private boolean printing = true;
    private boolean copying = true;
    private boolean editing = true;

    private Builder() {}

    /** 制限を外せる権限者のパスワード。 */
    public Builder ownerPassword(String password) {
      this.ownerPassword = password == null ? "" : password;
      return this;
    }

    /** 開くときのパスワード。 */
    public Builder userPassword(String password) {
      this.userPassword = password == null ? "" : password;
      return this;
    }

    /** 印刷を許すか。 */
    public Builder allowPrinting(boolean allowed) {
      this.printing = allowed;
      return this;
    }

    /** 文字や画像の複製（コピー）を許すか。 */
    public Builder allowCopying(boolean allowed) {
      this.copying = allowed;
      return this;
    }

    /** ページの追加・削除や注釈などの編集を許すか。 */
    public Builder allowEditing(boolean allowed) {
      this.editing = allowed;
      return this;
    }

    public PdfProtection build() {
      return new PdfProtection(this);
    }
  }
}
