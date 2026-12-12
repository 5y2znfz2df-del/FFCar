package com.ffcar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import java.util.List;

/**
 * 整屏合成器。
 *
 * 每帧的流程：
 *   1. 把当前界面的"底"画进一张 Bitmap（壁纸 + 玻璃背后的内容）
 *   2. 需要的话把这张底图模糊一次（静态界面只模糊一次，缓存起来）
 *   3. 底图画到屏幕，然后把每块玻璃从模糊图里取样画上去
 *   4. 最后画前景（图标、文字）—— 所以文字永远是清晰的
 */
public class CarView extends View {

    private static CarView INSTANCE;

    private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Screen.Host host;

    private Screen screen;
    private Bitmap base;
    private Canvas baseCanvas;
    private Bitmap blurred;
    private boolean blurDirty = true;

    public CarView(Context ctx, Screen.Host host) {
        super(ctx);
        this.host = host;
        setLayerType(View.LAYER_TYPE_NONE, null);
        INSTANCE = this;
    }

    public CarView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        this.host = null;
    }

    public static void requestFrame() {
        final CarView v = INSTANCE;
        if (v != null) {
            v.postInvalidate();
        }
    }

    public void setScreen(Screen s) {
        screen = s;
        blurDirty = true;
        if (getWidth() > 0) s.layout(getWidth(), getHeight());
        invalidate();
    }

    public Screen screen() {
        return screen;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        Ui.set(w, h);
        if (base != null) base.recycle();
        base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        baseCanvas = new Canvas(base);
        if (blurred != null) {
            blurred.recycle();
            blurred = null;
        }
        blurDirty = true;
        if (screen != null) screen.layout(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (screen == null || base == null) {
            c.drawColor(0xFF101418);
            return;
        }
        int w = getWidth();
        int h = getHeight();

        // 1) 底图
        base.eraseColor(0);
        screen.drawBase(baseCanvas, w, h);

        // 2) 模糊（静态界面只做一次）
        List<Glass.Panel> panels = screen.panels(w, h);
        if (!panels.isEmpty() && (blurred == null || blurDirty || screen.animated())) {
            Bitmap b = Glass.blur(base);
            if (blurred != null && blurred != b) blurred.recycle();
            blurred = b;
            blurDirty = false;
        }

        // 3) 底图 + 玻璃
        c.drawBitmap(base, 0, 0, blit);
        if (!panels.isEmpty() && blurred != null) {
            for (Glass.Panel p : panels) {
                Glass.draw(c, blurred, p);
            }
        }

        // 4) 前景
        screen.drawFront(c, w, h);
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        if (screen == null) return false;
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                screen.onTouch(e.getX(), e.getY());
                break;
            case android.view.MotionEvent.ACTION_MOVE:
                if (screen instanceof MapScreen) {
                    screen.onTouch(e.getX(), e.getY());
                }
                break;
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                if (screen instanceof MapScreen) {
                    ((MapScreen) screen).endDrag();
                }
                break;
            default:
                break;
        }
        return true;
    }
}
