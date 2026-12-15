package app.kidhargaya.ledger;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;

import java.util.Arrays;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class QrImageTest {
    @Test public void exportedQrPreservesEverythingTheScannerRead() throws Exception {
        String payload = "upi://pay?pa=demo@bank&pn=नमस्ते&cu=INR&sign=Ab%2BC%3D";
        var qr = QrImage.encode(payload);
        int width = qr.getWidth();
        int height = qr.getHeight();
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                pixels[y * width + x] = qr.get(x, y) ? 0xff000000 : 0xffffffff;
            }
        }
        assertEquals(payload, QrImage.decode(width, height, pixels));
    }

    @Test public void findsThePaymentQrInsideLightAndDarkScreenshots() throws Exception {
        String payload = "upi://pay?pa=demo@ybl&pn=Demo%20Shop&am=261.80&cu=INR";
        var qr = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 250, 250);
        for (boolean dark : new boolean[]{false, true}) {
            int width = 720;
            int height = 1280;
            int foreground = dark ? 0xfffaf5ff : 0xff40124e;
            int background = dark ? 0xff140e19 : 0xfffff6ff;
            int[] screenshot = new int[width * height];
            Arrays.fill(screenshot, background);
            for (int y = 0; y < qr.getHeight(); y++) {
                for (int x = 0; x < qr.getWidth(); x++) {
                    if (qr.get(x, y)) screenshot[(y + 740) * width + x + 231] = foreground;
                }
            }
            assertEquals(payload, QrImage.decode(width, height, screenshot));
        }
    }
}
