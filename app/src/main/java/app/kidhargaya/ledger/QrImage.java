package app.kidhargaya.ledger;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.EncodeHintType;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.google.zxing.qrcode.QRCodeWriter;
import com.journeyapps.barcodescanner.BarcodeEncoder;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;

final class QrImage {
    private static final int MAX_EDGE = 2048;

    private QrImage() {}

    static void saveToGallery(ContentResolver resolver, String payload) throws IOException {
        if (Build.VERSION.SDK_INT < 29) throw new IOException("Use the document picker to save this image.");
        ContentValues image = new ContentValues();
        image.put(MediaStore.Images.Media.DISPLAY_NAME, "Gullak-UPI-" + System.currentTimeMillis() + ".png");
        image.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        image.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Gullak");
        image.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, image);
        if (uri == null) throw new IOException("Could not create the QR image.");
        boolean saved = false;
        try {
            write(resolver, uri, payload);
            image.clear();
            image.put(MediaStore.Images.Media.IS_PENDING, 0);
            if (resolver.update(uri, image, null, null) != 1) throw new IOException("Could not publish the QR image.");
            saved = true;
        } finally {
            if (!saved) resolver.delete(uri, null, null);
        }
    }

    static void write(ContentResolver resolver, Uri uri, String payload) throws IOException {
        Bitmap bitmap;
        try {
            bitmap = new BarcodeEncoder().createBitmap(encode(payload));
        } catch (WriterException invalid) {
            throw new IOException("Could not encode the original payment QR.", invalid);
        }
        try (OutputStream stream = resolver.openOutputStream(uri)) {
            if (stream == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                throw new IOException("Could not write the QR image.");
            }
        } finally {
            bitmap.recycle();
        }
    }

    static BitMatrix encode(String payload) throws WriterException {
        var hints = Collections.singletonMap(EncodeHintType.CHARACTER_SET, "UTF-8");
        return new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 640, 640, hints);
    }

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
