package com.example.fitsync.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.fitsync.R;
import com.example.fitsync.theme.AppSkin;

/**
 * Modern biometric face scanner overlay featuring a portrait-oriented face oval aperture,
 * glowing accent rings, and precision corner brackets.
 */
public class FaceOverlayView extends View {

    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mainRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bracketPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path holePath = new Path();
    private final RectF ovalRect = new RectF();
    private final RectF outerGlowRect = new RectF();
    private final Path bracketPath = new Path();

    private float cx, cy, rx, ry;

    public FaceOverlayView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        float density = getResources().getDisplayMetrics().density;

        // Dark dim backdrop outside the face oval
        dimPaint.setColor(0xD8050507);

        // Main yellow ring around face oval
        mainRingPaint.setStyle(Paint.Style.STROKE);
        mainRingPaint.setStrokeWidth(3.5f * density);
        int yellow = AppSkin.color(context, R.color.fs_yellow);
        mainRingPaint.setColor(yellow);

        // Outer translucent glow ring
        outerGlowPaint.setStyle(Paint.Style.STROKE);
        outerGlowPaint.setStrokeWidth(2f * density);
        outerGlowPaint.setColor(0x38FFD60A); // 22% yellow glow

        // Biometric corner bracket / frame accents
        bracketPaint.setStyle(Paint.Style.STROKE);
        bracketPaint.setStrokeWidth(5f * density);
        bracketPaint.setStrokeCap(Paint.Cap.ROUND);
        bracketPaint.setColor(yellow);

        // Center alignment tick marks
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeWidth(2f * density);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        tickPaint.setColor(0xAAFFD60A);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;

        cx = w / 2f;
        cy = h * 0.38f;

        // Face portrait oval dimensions (78% width, 1.30 height ratio)
        rx = w * 0.39f;
        ry = rx * 1.30f;

        float density = getResources().getDisplayMetrics().density;
        float glowOffset = 10f * density;

        ovalRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
        outerGlowRect.set(cx - rx - glowOffset, cy - ry - glowOffset, cx + rx + glowOffset, cy + ry + glowOffset);

        holePath.reset();
        holePath.setFillType(Path.FillType.EVEN_ODD);
        holePath.addRect(0, 0, w, h, Path.Direction.CW);
        holePath.addOval(ovalRect, Path.Direction.CW);

        // Build corner bracket arc accents
        bracketPath.reset();
        float sweepAngle = 26f;
        // Top-Left
        bracketPath.addArc(ovalRect, 225f - sweepAngle / 2f, sweepAngle);
        // Top-Right
        bracketPath.addArc(ovalRect, 315f - sweepAngle / 2f, sweepAngle);
        // Bottom-Right
        bracketPath.addArc(ovalRect, 45f - sweepAngle / 2f, sweepAngle);
        // Bottom-Left
        bracketPath.addArc(ovalRect, 135f - sweepAngle / 2f, sweepAngle);
    }

    @Override
    protected void onDraw(@androidx.annotation.NonNull Canvas canvas) {
        if (cx <= 0 || cy <= 0) return;

        // Draw dark mask with oval cutout
        canvas.drawPath(holePath, dimPaint);

        // Draw outer translucent glow
        canvas.drawOval(outerGlowRect, outerGlowPaint);

        // Draw main oval ring
        canvas.drawOval(ovalRect, mainRingPaint);

        // Draw biometric corner arc accents
        canvas.drawPath(bracketPath, bracketPaint);

        // Draw subtle cardinal alignment ticks (Top, Bottom, Left, Right)
        float density = getResources().getDisplayMetrics().density;
        float tickLen = 8f * density;
        // Top
        canvas.drawLine(cx, cy - ry - tickLen, cx, cy - ry + tickLen, tickPaint);
        // Bottom
        canvas.drawLine(cx, cy + ry - tickLen, cx, cy + ry + tickLen, tickPaint);
        // Left
        canvas.drawLine(cx - rx - tickLen, cy, cx - rx + tickLen, cy, tickPaint);
        // Right
        canvas.drawLine(cx + rx - tickLen, cy, cx + rx + tickLen, cy, tickPaint);
    }
}
