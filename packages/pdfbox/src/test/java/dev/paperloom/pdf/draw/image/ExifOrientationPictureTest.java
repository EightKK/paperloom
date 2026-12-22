package dev.paperloom.pdf.draw.image;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.image.ExifOrientation;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

/**
 * 写真の JPEG の EXIF の向き（Orientation）。ブラウザの img は向きを直して描くので、Java も同じ向きで描く。
 * 保存したときの 120×60 画素に、四隅を別の色で塗った JPEG を作り、向きの値を 1〜8 に変えて描いて確かめる。
 */
class ExifOrientationPictureTest {

  private static final Color RED = Color.RED;
  private static final Color GREEN = Color.GREEN;
  private static final Color BLUE = Color.BLUE;
  private static final Color YELLOW = Color.YELLOW;

  /** 向きごとの、画面に出る四隅（左上・右上・左下・右下）の色。保存した画像の四隅は 赤・緑／青・黄。 */
  private static final Color[][] EXPECTED = {
    {RED, GREEN, BLUE, YELLOW}, // 1
    {GREEN, RED, YELLOW, BLUE}, // 2 左右反転
    {YELLOW, BLUE, GREEN, RED}, // 3 180 度
    {BLUE, YELLOW, RED, GREEN}, // 4 上下反転
    {RED, BLUE, GREEN, YELLOW}, // 5 左上から右下の線で反転
    {BLUE, RED, YELLOW, GREEN}, // 6 時計回りに 90 度
    {YELLOW, GREEN, BLUE, RED}, // 7 右上から左下の線で反転
    {GREEN, YELLOW, RED, BLUE}, // 8 反時計回りに 90 度
  };

  @Test
  void 向きを読む() throws IOException {
    for (int orientation = 1; orientation <= 8; orientation++) {
      assertEquals(orientation, ExifOrientation.read(jpegWithOrientation(orientation, true)));
      assertEquals(orientation, ExifOrientation.read(jpegWithOrientation(orientation, false)));
    }
    assertEquals(1, ExifOrientation.read(jpegWithOrientation(0, true)), "向きがなければ 1");
    assertEquals(1, ExifOrientation.read(jpegWithOrientation(9, true)), "範囲外は 1");
    assertEquals(1, ExifOrientation.read(new byte[] {1, 2, 3}), "JPEG でなければ 1");
    byte[] full = jpegWithOrientation(6, true);
    for (int length = 0; length < 60; length++) {
      // 途中で切れていても例外にしない。
      ExifOrientation.read(Arrays.copyOf(full, length));
    }
  }

  @Test
  void 向き5から8は縦と横を入れ替える() throws IOException {
    for (int orientation = 1; orientation <= 8; orientation++) {
      byte[] data = jpegWithOrientation(orientation, true);
      Picture picture = new ImageStore(new PDDocument(), null, path -> data).picture("photo.jpg");
      assertNotNull(picture);
      boolean swapped = orientation >= 5;
      assertEquals(swapped ? 60 : 120, picture.width(), "向き " + orientation + " の幅");
      assertEquals(swapped ? 120 : 60, picture.height(), "向き " + orientation + " の高さ");
    }
  }

  @Test
  void 向きごとに四隅の色が画面と同じになる() throws IOException {
    for (int orientation = 1; orientation <= 8; orientation++) {
      Color[] corners = drawAndSample(jpegWithOrientation(orientation, orientation % 2 == 0));
      for (int corner = 0; corner < 4; corner++) {
        Color expected = EXPECTED[orientation - 1][corner];
        Color actual = corners[corner];
        int distance =
            Math.abs(expected.getRed() - actual.getRed())
                + Math.abs(expected.getGreen() - actual.getGreen())
                + Math.abs(expected.getBlue() - actual.getBlue());
        assertTrue(distance < 120, "向き " + orientation + " の隅 " + corner + "：期待 " + expected + "、実際 " + actual);
      }
    }
  }

  /** 画像を 0.5mm / 画素で描き、PDF を画像にして、四隅の4分の1の中心の色を返す。 */
  private static Color[] drawAndSample(byte[] data) throws IOException {
    try (PDDocument document = new PDDocument()) {
      Picture picture = new ImageStore(document, null, path -> data).picture("photo.jpg");
      assertNotNull(picture);
      double widthMm = picture.width() * 0.5;
      double heightMm = picture.height() * 0.5;
      PDPage page = new PDPage(new PDRectangle((float) (widthMm * 72 / 25.4), (float) (heightMm * 72 / 25.4)));
      document.addPage(page);
      try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
        picture.draw(new Canvas(stream, heightMm), new Rect(0, 0, widthMm, heightMm));
      }
      BufferedImage image = new PDFRenderer(document).renderImageWithDPI(0, 72);
      int w = image.getWidth();
      int h = image.getHeight();
      return new Color[] {
        new Color(image.getRGB(w / 4, h / 4)),
        new Color(image.getRGB(w * 3 / 4, h / 4)),
        new Color(image.getRGB(w / 4, h * 3 / 4)),
        new Color(image.getRGB(w * 3 / 4, h * 3 / 4)),
      };
    }
  }

  /** 保存した 120×60 画素（左上が赤、右上が緑、左下が青、右下が黄）の JPEG に、向きの EXIF を足す。0 なら足さない。 */
  private static byte[] jpegWithOrientation(int orientation, boolean littleEndian) throws IOException {
    BufferedImage image = new BufferedImage(120, 60, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = image.createGraphics();
    g.setColor(RED);
    g.fillRect(0, 0, 60, 30);
    g.setColor(GREEN);
    g.fillRect(60, 0, 60, 30);
    g.setColor(BLUE);
    g.fillRect(0, 30, 60, 30);
    g.setColor(YELLOW);
    g.fillRect(60, 30, 60, 30);
    g.dispose();
    ByteArrayOutputStream plain = new ByteArrayOutputStream();
    ImageIO.write(image, "jpeg", plain);
    byte[] jpeg = plain.toByteArray();
    if (orientation == 0) {
      return jpeg;
    }
    ByteArrayOutputStream tiff = new ByteArrayOutputStream();
    tiff.write(littleEndian ? new byte[] {'I', 'I'} : new byte[] {'M', 'M'});
    short16(tiff, littleEndian, 42);
    int32(tiff, littleEndian, 8);
    short16(tiff, littleEndian, 1); // 項目の数
    short16(tiff, littleEndian, 0x0112);
    short16(tiff, littleEndian, 3); // SHORT
    int32(tiff, littleEndian, 1);
    short16(tiff, littleEndian, orientation);
    short16(tiff, littleEndian, 0);
    int32(tiff, littleEndian, 0); // 次の IFD なし
    ByteArrayOutputStream app1 = new ByteArrayOutputStream();
    app1.write(new byte[] {'E', 'x', 'i', 'f', 0, 0});
    app1.write(tiff.toByteArray());
    int length = app1.size() + 2;
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(jpeg, 0, 2); // SOI
    out.write(0xFF);
    out.write(0xE1);
    out.write(length >> 8);
    out.write(length & 0xFF);
    out.write(app1.toByteArray());
    out.write(jpeg, 2, jpeg.length - 2);
    return out.toByteArray();
  }

  private static void short16(ByteArrayOutputStream out, boolean little, int value) {
    if (little) {
      out.write(value & 0xFF);
      out.write(value >> 8);
    } else {
      out.write(value >> 8);
      out.write(value & 0xFF);
    }
  }

  private static void int32(ByteArrayOutputStream out, boolean little, int value) {
    if (little) {
      short16(out, true, value & 0xFFFF);
      short16(out, true, value >>> 16);
    } else {
      short16(out, false, value >>> 16);
      short16(out, false, value & 0xFFFF);
    }
  }
}
