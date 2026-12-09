package app.kidhargaya.ledger;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;

final class QrImage {
    private static final int MAX_EDGE = 2048;

    private QrImage() {}

    static String read(ContentResolver resolver, Uri uri) throws IOException, ReaderException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream stream = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(stream, null, options);
        }
        if (options.outWidth < 1 || options.outHeight < 1) {
            throw new IOException("Android could not read the selected image.");
        }
        int largest = Math.max(options.outWidth, options.outHeight);
        options.inSampleSize = 1;
        while (largest / options.inSampleSize > MAX_EDGE) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap;
        try (InputStream stream = resolver.openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(stream, null, options);
        }
        if (bitmap == null) throw new IOException("Android could not read the selected image.");
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels;
        try {
            if (width > MAX_EDGE + 1 || height > MAX_EDGE + 1) throw new IOException("The image is too large.");
            pixels = new int[width * height];
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        } finally {
            bitmap.recycle();
        }
        for (int i = 0; i < pixels.length; i++) {
            if ((pixels[i] >>> 24) == 0) pixels[i] = 0xffffffff;
        }
        return decode(width, height, pixels);
    }

    static String decode(int width, int height, int[] pixels) throws ReaderException {
        RGBLuminanceSource source = new RGBLuminanceSource(width, height, pixels);
        QRCodeReader reader = new QRCodeReader();
        var hints = Collections.singletonMap(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        try {
            return reader.decode(new BinaryBitmap(new HybridBinarizer(source)), hints).getText();
        } catch (ReaderException unreadable) {
            return reader.decode(new BinaryBitmap(new HybridBinarizer(source.invert())), hints).getText();
        }
    }
}
