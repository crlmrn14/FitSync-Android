package com.example.fitsync.util;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * Prepares a profile picture for upload: fixes the camera rotation, shrinks it to
 * 640 px on the long side and saves it as a small JPEG (kept under ~250 KB because it is stored
 * inside the Firestore user document). The face check-in on the admin website needs an upright
 * picture, otherwise it finds "No face".
 * Call from a background thread (it reads and compresses a full-size photo).
 */
public final class PhotoUtils {

    private static final int MAX_SIDE = 640;
    private static final int MAX_BYTES = 250 * 1024;
    private static final int START_QUALITY = 85;
    private static final int MIN_QUALITY = 45;

    private PhotoUtils() { }

    /** Returns the JPEG bytes, or null if the picture could not be read. */
    public static byte[] toJpeg(ContentResolver resolver, Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = resolver.openInputStream(uri)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2;

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            Bitmap bitmap;
            try (InputStream in = resolver.openInputStream(uri)) {
                if (in == null) return null;
                bitmap = BitmapFactory.decodeStream(in, null, options);
            }
            if (bitmap == null) return null;

            int rotation = readRotation(resolver, uri);
            float scale = Math.min(1f, (float) MAX_SIDE / Math.max(bitmap.getWidth(), bitmap.getHeight()));
            if (rotation != 0 || scale < 1f) {
                Matrix matrix = new Matrix();
                if (scale < 1f) matrix.postScale(scale, scale);
                if (rotation != 0) matrix.postRotate(rotation);
                Bitmap fixed = Bitmap.createBitmap(bitmap, 0, 0,
                        bitmap.getWidth(), bitmap.getHeight(), matrix, true);
                if (fixed != bitmap) bitmap.recycle();
                bitmap = fixed;
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int quality = START_QUALITY; quality >= MIN_QUALITY; quality -= 10) {
                out.reset();
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out);
                if (out.size() <= MAX_BYTES) break;
            }
            bitmap.recycle();
            return out.size() <= MAX_BYTES ? out.toByteArray() : null;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /** Degrees the picture must be turned to stand upright (0 if unknown). */
    private static int readRotation(ContentResolver resolver, Uri uri) {
        if (Build.VERSION.SDK_INT < 24) return 0;   // ExifInterface(InputStream) needs API 24
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) return 0;
            int orientation = new ExifInterface(in).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:  return 90;
                case ExifInterface.ORIENTATION_ROTATE_180: return 180;
                case ExifInterface.ORIENTATION_ROTATE_270: return 270;
                default: return 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }
}
