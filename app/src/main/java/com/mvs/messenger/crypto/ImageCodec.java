package com.mvs.messenger.crypto;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Turns a picked image into a compact Base64 string and back.
 *
 * Why images travel inside the message rather than through a separate upload:
 * the existing pipeline already encrypts an opaque string end to end. Reusing it
 * means photos inherit the same AES-256-GCM protection with no new endpoint,
 * no new key handling and no window where an unencrypted blob sits on the server.
 *
 * The trade-off is size. Base64 inflates payloads by roughly a third, so images
 * are downscaled and recompressed until they fit comfortably inside the 4 MB
 * WebSocket frame limit. A production system would stream encrypted blobs to
 * object storage and send only a reference.
 */
public final class ImageCodec {

    /** Longest edge after downscaling. Plenty for a phone screen. */
    private static final int MAX_DIMENSION = 1280;

    /** Ceiling for the Base64 payload, leaving headroom inside the frame limit. */
    private static final int MAX_BASE64_CHARS = 900_000;

    private static final int[] QUALITY_LADDER = {80, 65, 50, 35};

    private ImageCodec() {
    }

    public static class TooLargeException extends IOException {
        public TooLargeException(String message) {
            super(message);
        }
    }

    /**
     * Reads the image, downscales it, compresses to JPEG and Base64 encodes it.
     * Quality steps down until the payload fits.
     */
    public static String encodeToBase64(ContentResolver resolver, Uri uri) throws IOException {
        Bitmap bitmap = decodeDownscaled(resolver, uri);
        if (bitmap == null) {
            throw new IOException("Could not decode the selected image");
        }

        try {
            for (int quality : QUALITY_LADDER) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out);

                String encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
                if (encoded.length() <= MAX_BASE64_CHARS) {
                    return encoded;
                }
            }
            throw new TooLargeException("Image still too large at lowest quality");
        } finally {
            bitmap.recycle();
        }
    }

    public static Bitmap decodeFromBase64(String base64) {
        try {
            byte[] bytes = Base64.decode(base64, Base64.NO_WRAP);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Two-pass decode: first read only the header to learn the dimensions, then
     * decode with a power-of-two sample size. This avoids allocating a full-size
     * bitmap for a 12-megapixel photo, which is a common source of OutOfMemoryError.
     */
    private static Bitmap decodeDownscaled(ContentResolver resolver, Uri uri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;

        try (InputStream in = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }

        int longestEdge = Math.max(bounds.outWidth, bounds.outHeight);
        int sampleSize = 1;
        while (longestEdge / sampleSize > MAX_DIMENSION) {
            sampleSize *= 2;
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize;

        try (InputStream in = resolver.openInputStream(uri)) {
            return BitmapFactory.decodeStream(in, null, options);
        }
    }
}
