package dev.paperloom.print.ipp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpResponse.BodySubscriber;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

/**
 * HTTP の応答の本文を、上限までだけ読む。上限を超えたら読むのをやめ、{@link ResponseTooLargeException} で終える。
 * JDK の BodySubscribers.ofByteArray は上限なく読むので、壊れた相手や悪意のある相手にメモリーを使い切られないようにする。
 *
 * <p>受け取るたびに状態が変わるが、HTTP クライアントは呼び出しを1つずつ順に行う（Flow の取り決め）ので、同期は要らない。
 */
final class BoundedBodySubscriber implements BodySubscriber<byte[]> {

  /** 本文が上限を超えた。 */
  static final class ResponseTooLargeException extends IOException {

    private static final long serialVersionUID = 1L;

    ResponseTooLargeException(int limitBytes) {
      super("応答が " + limitBytes + " バイトを超えています");
    }
  }

  private final int limitBytes;
  private final CompletableFuture<byte[]> body = new CompletableFuture<>();
  private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
  private Flow.Subscription subscription;

  BoundedBodySubscriber(int limitBytes) {
    this.limitBytes = limitBytes;
  }

  @Override
  public void onSubscribe(Flow.Subscription subscription) {
    this.subscription = subscription;
    subscription.request(Long.MAX_VALUE);
  }

  @Override
  public void onNext(List<ByteBuffer> items) {
    if (body.isDone()) {
      return;
    }
    for (ByteBuffer item : items) {
      if (item.remaining() > limitBytes - buffer.size()) {
        subscription.cancel();
        body.completeExceptionally(new ResponseTooLargeException(limitBytes));
        return;
      }
      byte[] chunk = new byte[item.remaining()];
      item.get(chunk);
      buffer.writeBytes(chunk);
    }
  }

  @Override
  public void onError(Throwable error) {
    body.completeExceptionally(error);
  }

  @Override
  public void onComplete() {
    body.complete(buffer.toByteArray());
  }

  @Override
  public CompletionStage<byte[]> getBody() {
    return body;
  }
}
