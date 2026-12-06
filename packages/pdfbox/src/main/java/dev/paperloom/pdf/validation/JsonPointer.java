package dev.paperloom.pdf.validation;

/** JSON Pointer（RFC 6901）を組み立てる。 */
final class JsonPointer {

  private JsonPointer() {}

  static String append(String path, Object segment) {
    return path + "/" + String.valueOf(segment).replace("~", "~0").replace("/", "~1");
  }
}
