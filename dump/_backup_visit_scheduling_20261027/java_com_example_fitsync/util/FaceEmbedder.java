package com.example.fitsync.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetector;

import org.tensorflow.lite.Interpreter;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

/**
 * Turns a face into a short list of numbers (an "embedding") with a MobileFaceNet TFLite model, and
 * compares two of them. ML Kit only FINDS faces; this class is what makes recognition possible.
 *
 * The bundled model (Qualcomm AI Hub MobileFaceNet) is NOT a plain one-input model:
 *   inputs : img1, img2 -> each [1, 3, 112, 112]  (NCHW, RGB, floats in 0..1; mean/std are done inside the model)
 *   output : embeddings -> [2, 128]               (row 0 belongs to img1, row 1 to img2)
 * So we feed the same face to both inputs and keep row 0.
 * Everything here is slow: call it from a background thread only.
 */
public final class FaceEmbedder {

    public static final String MODEL_FILE = "mobile_face_net.tflite";

    private final Interpreter interpreter;
    private final int size, outDim;

    public FaceEmbedder(Context context) throws Exception {
        ByteBuffer model;
        try (InputStream in = context.getAssets().open(MODEL_FILE)) {
            byte[] bytes = new byte[in.available()];
            int read = 0;
            while (read < bytes.length) {
                int n = in.read(bytes, read, bytes.length - read);
                if (n < 0) break;
                read += n;
            }
            model = ByteBuffer.allocateDirect(bytes.length).order(ByteOrder.nativeOrder());
            model.put(bytes);
            model.rewind();
        }
        interpreter = new Interpreter(model);
        int[] in = interpreter.getInputTensor(0).shape();     // [1, 3, 112, 112]  (channels first)
        size = in[3];
        int[] out = interpreter.getOutputTensor(0).shape();   // [2, 128]
        outDim = out[out.length - 1];
    }

    /** Embedding (length-1 vector) of an already cropped face. */
    public synchronized float[] embed(Bitmap faceCrop) {
        Bitmap scaled = Bitmap.createScaledBitmap(faceCrop, size, size, true);
        int[] pixels = new int[size * size];
        scaled.getPixels(pixels, 0, size, 0, 0, size, size);

        // NCHW float buffer: all R values, then all G, then all B, each scaled to 0..1
        ByteBuffer img1 = ByteBuffer.allocateDirect(4 * 3 * size * size).order(ByteOrder.nativeOrder());
        FloatBuffer f = img1.asFloatBuffer();
        for (int shift = 16; shift >= 0; shift -= 8) {
            for (int p : pixels) f.put(((p >> shift) & 0xFF) / 255f);
        }
        img1.rewind();
        ByteBuffer img2 = ByteBuffer.allocateDirect(img1.capacity()).order(ByteOrder.nativeOrder());
        img2.put(img1);
        img1.rewind();
        img2.rewind();

        float[][] out = new float[2][outDim];
        Object[] inputs = {img1, img2};
        Map<Integer, Object> outputs = new HashMap<>();
        outputs.put(0, out);
        interpreter.runForMultipleInputsOutputs(inputs, outputs);

        float[] e = out[0].clone();
        double sum = 0;
        for (float v : e) sum += v * v;
        float norm = (float) Math.sqrt(sum);
        if (norm > 0) for (int i = 0; i < e.length; i++) e[i] /= norm;
        return e;
    }

    /** Crops the face box with a little margin, clamped to the picture. */
    public static Bitmap crop(Bitmap src, Rect box) {
        int mx = (int) (box.width() * 0.15f), my = (int) (box.height() * 0.15f);
        int l = Math.max(0, box.left - mx), t = Math.max(0, box.top - my);
        int r = Math.min(src.getWidth(), box.right + mx), b = Math.min(src.getHeight(), box.bottom + my);
        if (r - l < 10 || b - t < 10) return null;
        return Bitmap.createBitmap(src, l, t, r - l, b - t);
    }

    /** Embedding of the ONE face in a photo (the saved profile picture); null if none or more than one. */
    public float[] embedPhoto(FaceDetector detector, Bitmap photo) {
        try {
            List<Face> faces = Tasks.await(detector.process(InputImage.fromBitmap(photo, 0)));
            if (faces.size() != 1) return null;
            Bitmap crop = crop(photo, faces.get(0).getBoundingBox());
            return crop == null ? null : embed(crop);
        } catch (Exception e) {
            return null;
        }
    }

    /** Cosine similarity of two length-1 embeddings: 1 = identical, around 0 = different people. */
    public static float similarity(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return -1f;
        float dot = 0;
        for (int i = 0; i < a.length; i++) dot += a[i] * b[i];
        return dot;
    }

    public void close() {
        interpreter.close();
    }
}
