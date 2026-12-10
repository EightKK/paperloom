package example.businessapp.printing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import example.businessapp.forms.PdfRenderer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * IPP のプリンタへ送る API の確認。テストの中に最小限の IPP の模擬（Print-Job に、ジョブの番号と状態を入れた成功を
 * 返すだけ）を立て、API がジョブの番号と状態を返すことと、要求に「拡大・縮小しない」と部数が入ることを確かめる。
 *
 * <p>要求と応答は、IPP の符号（RFC 8010）をこのテストの中で直に組み立てて比べる。アプリが使うライブラリの読み書きを
 * 通さないので、ライブラリの側の誤りに引きずられない。
 */
@SpringBootTest(properties = "business-app.simulation-interval-ms=600000")
@AutoConfigureMockMvc
class IppPrintingApiTest {

  private static final int JOB_ID = 42;
  /** job-state の processing。 */
  private static final int JOB_STATE_PROCESSING = 5;

  private static final BlockingQueue<byte[]> RECEIVED = new LinkedBlockingQueue<>();
  private static final HttpServer OFFICE = startFakeIppPrinter();

  @TempDir static Path workDir;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("business-app.work-dir", () -> workDir.toString());
    registry.add("business-app.printers[0].name", () -> "office");
    registry.add("business-app.printers[0].uri",
        () -> "ipp://127.0.0.1:" + OFFICE.getAddress().getPort() + "/ipp/print");
  }

  @AfterAll
  static void stopPrinter() {
    OFFICE.stop(0);
  }

  /** Print-Job を受け取ったら本文を記録し、受け取った要求の番号で、ジョブの番号と状態を入れた成功を返す。 */
  private static HttpServer startFakeIppPrinter() {
    try {
      HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
      server.createContext("/", (HttpExchange exchange) -> {
        try (exchange; InputStream in = exchange.getRequestBody()) {
          byte[] request = in.readAllBytes();
          RECEIVED.add(request);
          ByteArrayOutputStream response = new ByteArrayOutputStream();
          response.write(new byte[] {2, 0, 0, 0}); // 版 2.0、successful-ok
          response.write(request, 4, 4); // request-id は要求と同じ
          response.write(0x01); // operation-attributes
          response.write(attribute(0x47, "attributes-charset", "utf-8".getBytes(StandardCharsets.US_ASCII)));
          response.write(attribute(0x48, "attributes-natural-language", "ja".getBytes(StandardCharsets.US_ASCII)));
          response.write(0x02); // job-attributes
          response.write(attribute(0x21, "job-id", integer(JOB_ID)));
          response.write(attribute(0x23, "job-state", integer(JOB_STATE_PROCESSING)));
          response.write(0x03); // end-of-attributes
          exchange.getResponseHeaders().set("Content-Type", "application/ipp");
          exchange.sendResponseHeaders(200, response.size());
          try (OutputStream out = exchange.getResponseBody()) {
            response.writeTo(out);
          }
        }
      });
      server.start();
      return server;
    } catch (IOException error) {
      throw new IllegalStateException("模擬の IPP のプリンタを起動できません", error);
    }
  }

  /** 1つの値の属性の符号（値の種類・名前の長さ・名前・値の長さ・値）。 */
  private static byte[] attribute(int tag, String name, byte[] value) {
    byte[] nameBytes = name.getBytes(StandardCharsets.US_ASCII);
    return ByteBuffer.allocate(1 + 2 + nameBytes.length + 2 + value.length).put((byte) tag)
        .putShort((short) nameBytes.length).put(nameBytes).putShort((short) value.length).put(value).array();
  }

  private static byte[] integer(int value) {
    return ByteBuffer.allocate(4).putInt(value).array();
  }

  private static boolean contains(byte[] data, byte[] part) {
    for (int start = 0; start + part.length <= data.length; start++) {
      if (Arrays.equals(data, start, start + part.length, part, 0, part.length)) {
        return true;
      }
    }
    return false;
  }

  @Autowired MockMvcTester mvc;
  @Autowired PdfRenderer renderer;

  @BeforeEach
  void prepare() {
    assumeTrue(renderer.unavailableReason().isEmpty(), "書体がそろっていないので省略");
    RECEIVED.clear();
  }

  private byte[] received() throws InterruptedException {
    byte[] request = RECEIVED.poll(5, TimeUnit.SECONDS);
    assertThat(request).as("模擬の IPP のプリンタが受け取った要求").isNotNull();
    assertThat(request[3]).as("Print-Job").isEqualTo((byte) 0x02);
    return request;
  }

  @Test
  void IPP_ではジョブの番号と状態を返し_拡大縮小しない指定と部数を送る() throws InterruptedException {
    MvcTestResult result =
        mvc.post().uri("/api/samples/print?form=deliveryNote&dataset=short&printer=office&copies=2").exchange();
    assertThat(result).hasStatusOk().bodyJson().extractingPath("$.jobId").isEqualTo(JOB_ID);
    assertThat(result).bodyJson().extractingPath("$.jobState").isEqualTo("PROCESSING");

    byte[] request = received();
    assertThat(contains(request, attribute(0x44, "print-scaling", "none".getBytes(StandardCharsets.US_ASCII))))
        .as("print-scaling = none").isTrue();
    assertThat(contains(request, attribute(0x21, "copies", integer(2)))).as("copies = 2").isTrue();
  }

  @Test
  void 部数を求めなければ部数は送らない() throws InterruptedException {
    assertThat(mvc.post().uri("/api/samples/print?form=deliveryNote&dataset=short&printer=office")).hasStatusOk();
    assertThat(contains(received(), "copies".getBytes(StandardCharsets.US_ASCII))).isFalse();
  }
}
