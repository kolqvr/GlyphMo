package com.experimental.glyphgiftoy.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

/**
 * Editable pixel-art canvas for the CREATE tab, styled the same way as
 * PixelMatrixView (rounded-square silhouette clip, gapped rounded cells)
 * but supporting: a configurable grid resolution (not fixed at 13),
 * touch painting at a settable grayscale brightness, and drag-to-paint.
 */
public class PixelEditorView extends View {

    public interface OnPixelChangedListener {
        void onPixelChanged(int x, int y, int brightness);
    }

    private int gridSize = 13;
    private int[] pixels = new int[gridSize * gridSize]; // row-major brightness 0-255
    private int paintBrightness = 255;
    private boolean eraseMode = false;

    private Paint pixelPaint;
    private Paint backgroundPaint;
    private Paint gridLinePaint;
    private Path clipPath;
    private RectF pixelRect;
    private OnPixelChangedListener listener;

    public PixelEditorView(Context context) {
        super(context);
        init();
    }

    public PixelEditorView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        pixelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        backgroundPaint.setColor(Color.parseColor("#0A0A0A"));
        gridLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        gridLinePaint.setColor(Color.parseColor("#1A1A1A"));
        gridLinePaint.setStyle(Paint.Style.STROKE);
        gridLinePaint.setStrokeWidth(1f);
        clipPath = new Path();
        pixelRect = new RectF();
    }

    public void setOnPixelChangedListener(OnPixelChangedListener l) {
        this.listener = l;
    }

    public void setPaintBrightness(int brightness) {
        this.paintBrightness = Math.max(0, Math.min(255, brightness));
    }

    public void setEraseMode(boolean erase) {
        this.eraseMode = erase;
    }

    public int getGridSize() { return gridSize; }

    /** Resizes the grid, nearest-sampling existing content into the new resolution rather than discarding it. */
    public void setGridSize(int newSize) {
        newSize = Math.max(4, Math.min(64, newSize));
        if (newSize == gridSize) return;

        int[] newPixels = new int[newSize * newSize];
        for (int x = 0; x < newSize; x++) {
            for (int y = 0; y < newSize; y++) {
                int sx = Math.min(gridSize - 1, x * gridSize / newSize);
                int sy = Math.min(gridSize - 1, y * gridSize / newSize);
                newPixels[y * newSize + x] = pixels[sy * gridSize + sx];
            }
        }
        gridSize = newSize;
        pixels = newPixels;
        requestLayout();
        invalidate();
    }

    public int[] getPixels() {
        return pixels.clone();
    }

    public void loadPixels(int[] newPixels, int size) {
        this.gridSize = size;
        this.pixels = newPixels != null ? newPixels.clone() : new int[size * size];
        invalidate();
    }

    public void clearAll() {
        pixels = new int[gridSize * gridSize];
        invalidate();
    }

    private void setPixelAt(int gx, int gy, int brightness) {
        if (gx < 0 || gx >= gridSize || gy < 0 || gy >= gridSize) return;
        int idx = gy * gridSize + gx;
        int newVal = eraseMode ? 0 : brightness;
        if (pixels[idx] != newVal) {
            pixels[idx] = newVal;
            invalidate();
            if (listener != null) listener.onPixelChanged(gx, gy, newVal);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        clipPath.reset();
        float size = Math.min(w, h);
        float left = (w - size) / 2f;
        float top = (h - size) / 2f;
        float cornerRadius = size * 0.05f;
        clipPath.addRoundRect(left, top, left + size, top + size, cornerRadius, cornerRadius, Path.Direction.CW);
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

        float cellSize = size / gridSize;
        float pixelGap = cellSize * 0.15f;
        float actualPixelSize = cellSize - pixelGap;
        float cornerRadius = actualPixelSize * 0.2f;

        for (int y = 0; y < gridSize; y++) {
            for (int x = 0; x < gridSize; x++) {
                float pLeft = left + x * cellSize + pixelGap / 2f;
                float pTop = top + y * cellSize + pixelGap / 2f;
                pixelRect.set(pLeft, pTop, pLeft + actualPixelSize, pTop + actualPixelSize);

                int brightness = pixels[y * gridSize + x];
                if (brightness > 0) {
                    pixelPaint.setColor(Color.rgb(brightness, brightness, brightness));
                    canvas.drawRoundRect(pixelRect, cornerRadius, cornerRadius, pixelPaint);
                } else {
                    canvas.drawRoundRect(pixelRect, cornerRadius, cornerRadius, gridLinePaint);
                }
            }
        }
        canvas.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int width = getWidth();
        int height = getHeight();
        float size = Math.min(width, height);
        float left = (width - size) / 2f;
        float top = (height - size) / 2f;
        float cellSize = size / gridSize;

        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE: {
                float x = event.getX() - left;
                float y = event.getY() - top;
                int gx = (int) (x / cellSize);
                int gy = (int) (y / cellSize);
                setPixelAt(gx, gy, paintBrightness);
                return true;
            }
        }
        return super.onTouchEvent(event);
    }
}
