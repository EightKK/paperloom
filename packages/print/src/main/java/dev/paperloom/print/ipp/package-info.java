/**
 * IPP（RFC 8010 の符号化と、RFC 8011 の操作）で印刷のジョブを送る仕組み。{@link dev.paperloom.print.IppPrinter} の中身。
 *
 * <p>ライブラリの中で使うもので、公開 API ではない（別のパッケージの {@code IppPrinter} などから呼ぶために public にしている）。
 * 版を上げるときに、断りなく変えることがある。アプリは {@link dev.paperloom.print.NetworkPrinter} を使う。
 *
 * <p>符号化と HTTP の送受信（{@link dev.paperloom.print.ipp.IppEncoder}・{@link dev.paperloom.print.ipp.IppDecoder}・
 * {@link dev.paperloom.print.ipp.IppTransport}）は印刷の指定を知らず、指定を属性に直すのは
 * {@link dev.paperloom.print.ipp.IppRequests}、応答を結果に直すのは {@link dev.paperloom.print.ipp.IppResults} だけが行う。
 * どれも RFC と PWG の仕様から書いたもので、ほかのソフト（CUPS など）のコードは使っていない。
 */
package dev.paperloom.print.ipp;
