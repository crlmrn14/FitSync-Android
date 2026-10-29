package com.example.fitsync.theme;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/** The page behind every screen: colour, gradient, stripes, a built-in pattern or the uploaded picture. */
final class SkinBackground extends Drawable {

    static final String IMAGE_FILE = "skin_bg.jpg";

    private final AppTheme t;
    private final float density;
    private final File imageFile;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Bitmap bitmap;
    private boolean triedBitmap;

    SkinBackground(Context context, AppTheme theme) {
        this.t = theme;
        this.density = context.getResources().getDisplayMetrics().density;
        this.imageFile = new File(context.getFilesDir(), IMAGE_FILE);
    }

    @Override
    public void draw(@NonNull Canvas c) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float w = b.width(), h = b.height();
        switch (t.bg) {
            case "gradient":
                drawGradient(c, b, w, h);
                break;
            case "stripes":
                drawStripes(c, b, w, h);
                break;
            case "image":
                drawImage(c, b, w, h);
                break;
            default:
                c.drawColor(t.page);
        }
    }

    /** CSS linear-gradient(160deg, page, 30% secondary mixed into page). */
    private void drawGradient(Canvas c, Rect b, float w, float h) {
        double a = Math.toRadians(160);
        float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
        float len = Math.abs(w * dx) + Math.abs(h * dy);
        float cx = b.left + w / 2, cy = b.top + h / 2;
        paint.setShader(new LinearGradient(cx - dx * len / 2, cy - dy * len / 2, cx + dx * len / 2, cy + dy * len / 2,
                t.page, AppTheme.mix(t.page, t.sec, 0.30f), Shader.TileMode.CLAMP));
        c.drawRect(b, paint);
        paint.setShader(null);
    }

    /** CSS repeating-linear-gradient(-24deg, page 0 26px, page+9% accent 26px 32px). */
    private void drawStripes(Canvas c, Rect b, float w, float h) {
        c.drawColor(t.page);
        double a = Math.toRadians(-24);
        float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);   // direction of the gradient line
        float nx = -dy, ny = dx;                                     // along a stripe
        float len = Math.abs(w * dx) + Math.abs(h * dy);
        float cx = b.left + w / 2, cy = b.top + h / 2;
        float sx = cx - dx * len / 2, sy = cy - dy * len / 2;
        float big = w + h, period = 32 * density, solid = 26 * density;
        paint.setColor(AppTheme.mix(t.page, t.acc, 0.09f));
        Path p = new Path();
        for (float s = solid; s < len; s += period) {
            float e = s + (period - solid);
            p.reset();
            p.moveTo(sx + dx * s + nx * big, sy + dy * s + ny * big);
            p.lineTo(sx + dx * s - nx * big, sy + dy * s - ny * big);
            p.lineTo(sx + dx * e - nx * big, sy + dy * e - ny * big);
            p.lineTo(sx + dx * e + nx * big, sy + dy * e + ny * big);
            p.close();
            c.drawPath(p, paint);
        }
    }

    private void drawImage(Canvas c, Rect b, float w, float h) {
        if (!t.gal.isEmpty()) {
            drawGallery(c, b, w, h);
        } else {
            Bitmap bm = bitmap();
            if (bm == null) {
                c.drawColor(t.page);
                return;
            }
            // centre-crop: fill the screen, keep the picture's proportions
            float s = Math.max(w / bm.getWidth(), h / bm.getHeight());
            float sw = bm.getWidth() * s, sh = bm.getHeight() * s;
            float l = b.left + (w - sw) / 2, tp = b.top + (h - sh) / 2;
            c.drawBitmap(bm, null, new android.graphics.RectF(l, tp, l + sw, tp + sh), paint);
        }
        int alpha = Math.round(t.dim * 2.55f);                      // the page colour covers the picture
        c.drawColor((t.page & 0x00FFFFFF) | (alpha << 24));
    }

    @Nullable
    private Bitmap bitmap() {
        if (!triedBitmap) {
            triedBitmap = true;
            if (imageFile.isFile()) bitmap = BitmapFactory.decodeFile(imageFile.getAbsolutePath());
        }
        return bitmap;
    }

    /** The five built-in pictures of the admin editor, drawn in code. */
    private void drawGallery(Canvas c, Rect b, float w, float h) {
        switch (t.gal) {
            case "dusk":
                paint.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                        new int[]{0xFF1B1030, 0xFF4A1D5E, 0xFFC2483A}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(b, paint);
                paint.setShader(null);
                break;
            case "steel": {
                double a = Math.toRadians(160);
                float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
                float len = Math.abs(w * dx) + Math.abs(h * dy);
                float cx = b.left + w / 2, cy = b.top + h / 2;
                paint.setShader(new LinearGradient(cx - dx * len / 2, cy - dy * len / 2, cx + dx * len / 2, cy + dy * len / 2,
                        new int[]{0xFF0E1A26, 0xFF1F3A52, 0xFF5B7F9B}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(b, paint);
                paint.setShader(null);
                break;
            }
            case "mat": {
                c.drawColor(0xFF2C2E32);
                paint.setColor(0x4D000000);
                float step = 9 * density;
                for (float y = step / 2; y < h; y += step)
                    for (float x = step / 2; x < w; x += step) c.drawCircle(b.left + x, b.top + y, 1.2f * density, paint);
                break;
            }
            case "plate": {
                c.drawColor(0xFF3B4148);
                paint.setColor(0x14FFFFFF);
                paint.setStrokeWidth(2 * density);
                float step = 9 * density * 1.4142f;
                for (float k = -h; k < w + h; k += step) {
                    c.drawLine(b.left + k, b.top, b.left + k + h, b.top + h, paint);
                    c.drawLine(b.left + k + h, b.top, b.left + k, b.top + h, paint);
                }
                break;
            }
            case "chalk": {
                c.drawColor(0xFF202226);
                blob(c, b.left + w * 0.20f, b.top + h * 0.30f, Math.max(w, h) * 0.10f, 0x26FFFFFF);
                blob(c, b.left + w * 0.75f, b.top + h * 0.60f, Math.max(w, h) * 0.14f, 0x1FFFFFFF);
                break;
            }
            default:
                c.drawColor(t.page);
        }
    }

    private void blob(Canvas c, float x, float y, float r, int color) {
        paint.setShader(new RadialGradient(x, y, r, new int[]{color, color, Color.TRANSPARENT},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(@Nullable ColorFilter colorFilter) { paint.setColorFilter(colorFilter); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
