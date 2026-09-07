package com.experimental.glyphgiftoy.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import com.experimental.glyphgiftoy.GlyphMatrixShape;

/**
 * Live-preview widget: renders a 13x13 frame the way the physical Glyph
 * Matrix actually shows it — a circle of 137 LEDs, each row centered inside
 * the grid, per GlyphMatrixShape — rather than a full 169-cell square. The
 * previous plain-square rendering was misleading: it showed pixels in the
 * 32 corner cells that don't exist as real LEDs on the (4a) Pro, so the
 * in-app preview never matched what actually lit up on the back of the phone.
 */
public class PixelMatrixView extends View {
    private static final int GRID_SIZE = GlyphMatrixShape.SIZE;
    private Bitmap currentFrame;
    private Paint pixelPaint;
    private Paint backgroundPaint;
    private Path clipPath;
    private RectF pixelRect;

    public PixelMatrixView(Context context) {
        super(context);
        init();
    }

    public PixelMatrixView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        pixelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        backgroundPaint.setColor(Color.parseColor("#0A0A0A"));
        clipPath = new Path();
        pixelRect = new RectF();
    }

    public void setFrame(Bitmap bitmap) {
        this.currentFrame = bitmap;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        clipPath.reset();
        float size = Math.min(w, h);
        float radius = size / 2f;
        float cx = w / 2f;
        float cy = h / 2f;
        // The matrix silhouette is circular, so clip to a circle rather
        // than a rounded square — matches the actual hardware shape.
        clipPath.addCircle(cx, cy, radius, Path.Direction.CW);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int width = getWidth();
        int height = getHeight();
        float size = Math.min(width, height);
        float left = (width - size) / 2f;
        float top = (height - size) / 2f;

        canvas.save();
        canvas.clipPath(clipPath);
        canvas.drawRect(left, top, left + size, top + size, backgroundPaint);

        if (currentFrame != null) {
            float cellSize = size / GRID_SIZE;
            float pixelGap = cellSize * 0.15f;
            float actualPixelSize = cellSize - pixelGap;
            float cornerRadius = actualPixelSize * 0.2f;

            float offsetX = (width - size) / 2f;
            float offsetY = (height - size) / 2f;

            for (int y = 0; y < GRID_SIZE; y++) {
                for (int x = 0; x < GRID_SIZE; x++) {
                    // Skip cells that aren't real LEDs at all, rather than
                    // just drawing them dark — there is nothing there.
                    if (!GlyphMatrixShape.isActive(x, y)) continue;

                    int color = currentFrame.getPixel(x, y);
                    if (Color.alpha(color) > 0 && (Color.red(color) > 20 || Color.green(color) > 20 || Color.blue(color) > 20)) {
                        pixelPaint.setColor(color);
                        
                        float pLeft = offsetX + x * cellSize + pixelGap / 2f;
                        float pTop = offsetY + y * cellSize + pixelGap / 2f;
                        pixelRect.set(pLeft, pTop, pLeft + actualPixelSize, pTop + actualPixelSize);
                        
                        canvas.drawRoundRect(pixelRect, cornerRadius, cornerRadius, pixelPaint);
                    }
                }
            }
        }
        canvas.restore();
    }
}