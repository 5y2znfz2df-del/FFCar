package com.ffcar.shell;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * FFCar 的车机外壳（液态玻璃）。
 *
 * 三种模式：
 *   SHELL  —— 壁纸 + 玻璃侧边栏 + 应用网格（CarPlay 那种主页）
 *   CHROME —— 只画侧边栏，底下是 CarPlay 视频画面（SurfaceView 抓不到，所以玻璃退化成纯色 + 高光）
 *   OFF    —— 什么都不画，让原工程的设置页/日志页露出来
 *
 * 抽屉：点侧边栏底部的点阵，玻璃面板从左边滑出（260ms ease-out），里面是功能列表。
 */
public class ShellView extends View {

    public interface Host {
        /** 点「CarPlay」：开始会话 / 回到画面 */
        void onCarPlay();

        /** 点「停止」 */
        void onStop();

        /** 点「设置」 */
        void onSettings();

        /** 点「棒子模式」 */
        void onDongle();

        /** 底部状态文案 */
        String statusText();

        /** 会话是否在进行中 */
        boolean sessionActive();
    }

    public static final int MODE_SHELL = 0;
    public static final int MODE_CHROME = 1;
    public static final int MODE_OFF = 2;

    private static final long SHEET_MS = 260;

    private final Host host;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private int mode = MODE_SHELL;

    private Bitmap blurredWall;
    private int bw, bh;

    /** 抽屉动画 0..1 */
    private float sheet;
    private float sheetFrom, sheetTo;
    private long sheetStart;

    /** 按下的项 */
    private int pressedItem = -1;
    private boolean pressingDrawer;

    /** 网格布局 */
    private float iconSize;
    private final float[] cellX = new float[ITEMS.length];
    private float gridY;
    private float labelPx;

    private static final class Item {
        final int icon;
        final String label;
        final int action;

        Item(int icon, String label, int action) {
            this.icon = icon;
            this.label = label;
            this.action = action;
        }
    }

    private static final int A_CARPLAY = 0;
    private static final int A_SETTINGS = 1;
    private static final int A_DONGLE = 2;
    private static final int A_STOP = 3;
    private static final int A_ABOUT = 4;

    private static final Item[] ITEMS = {
            new Item(Icons.CAR, "CarPlay", A_CARPLAY),
            new Item(Icons.SETTINGS, "设置", A_SETTINGS),
            new Item(Icons.RADIO, "棒子模式", A_DONGLE),
            new Item(Icons.NEWS, "关于", A_ABOUT),
            new Item(Icons.STOP, "停止", A_STOP),
    };

    public ShellView(Context ctx, Host host) {
        super(ctx);
        this.host = host;
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        shadow.setColor(0x66000000);
        shadow.setTextAlign(Paint.Align.CENTER);
    }

    public void setMode(int m) {
        if (mode == m) return;
        mode = m;
        pressedItem = -1;
        invalidate();
    }

    public int mode() {
        return mode;
    }

    // ------------------------------------------------------------ 布局 --

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        Ui.set(w, h);
        if (blurredWall != null) {
            blurredWall.recycle();
            blurredWall = null;
        }
        bw = 0;
        bh = 0;
        layoutGrid(w, h);
    }

    private void layoutGrid(int w, int h) {
        float left = Ui.sidebarW() + Ui.u(10f);
        float right = w - Ui.u(10f);
        float cellW = (right - left) / ITEMS.length;
        labelPx = h * 0.036f;
        iconSize = Math.min(cellW * 0.72f, h * 0.26f);
        // 一行放正中偏上
        gridY = h * 0.42f;
        for (int i = 0; i < ITEMS.length; i++) {
            cellX[i] = left + cellW * (i + 0.5f);
        }
    }

    // ------------------------------------------------------------ 绘制 --

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w == 0) return;

        if (iconSize == 0f) layoutGrid(w, h);

        // 抽屉动画推进
        if (sheetStart != 0) {
            float t = (SystemClock.uptimeMillis() - sheetStart) / (float) SHEET_MS;
            if (t >= 1f) {
                sheet = sheetTo;
                sheetStart = 0;
            } else {
                float e = 1f - (float) Math.pow(1f - t, 3f);
                sheet = sheetFrom + (sheetTo - sheetFrom) * e;
                postInvalidateOnAnimation();
            }
        }

        Bitmap blur = null;
        if (mode == MODE_SHELL) {
            Wallpaper.draw(c, w, h);
            blur = wallpaperBlur(w, h);
        } else if (mode == MODE_CHROME && sheet > 0.01f) {
            // 视频画面上开抽屉：压一层暗，保证能读
            paint.reset();
            paint.setColor((int) (0x66 * sheet) << 24);
            c.drawRect(0, 0, w, h, paint);
        }

        if (mode == MODE_OFF) {
            return;
        }

        // 侧边栏
        boolean overVideo = (mode == MODE_CHROME);
        Glass.Panel sb = overVideo
                ? new Glass.Panel(0, 0, Ui.sidebarW(), h).radius(0f)
                    .tint(0xFF10100F, 0.62f).depth(Ui.u(18f), Ui.u(30f))
                : new Glass.Panel(0, 0, Ui.sidebarW(), h).radius(0f)
                    .tint(0xFFFFFFFF, 0.26f).depth(Ui.u(18f), Ui.u(34f));
        Glass.draw(c, blur, sb);
        drawSidebar(c, w, h, blur == null);

        if (mode == MODE_SHELL) {
            drawGrid(c, w, h);
        }

        if (sheet > 0.01f) {
            drawSheet(c, w, h);
        }
    }

    private Bitmap wallpaperBlur(int w, int h) {
        if (blurredWall != null && bw == w && bh == h) return blurredWall;
        if (blurredWall != null) blurredWall.recycle();
        Bitmap wall = Wallpaper.get(w, h);
        blurredWall = Glass.blur(wall);
        bw = w;
        bh = h;
        return blurredWall;
    }

    private void drawSidebar(Canvas c, int w, int h, boolean overVideo) {
        float sbw = Ui.sidebarW();
        float left = Ui.u(9f);
        float lh = h * 0.048f;

        // 时间
        String t = new SimpleDateFormat("H:mm", Locale.getDefault()).format(new Date());
        text.setTextAlign(Paint.Align.LEFT);
        text.setTextSize(lh);
        text.setColor(Color.WHITE);
        shadow.setTextAlign(Paint.Align.LEFT);
        shadow.setTextSize(lh);
        c.drawText(t, left + Ui.u(0.8f), h * 0.058f + Ui.u(0.8f), shadow);
        c.drawText(t, left, h * 0.058f, text);

        // 信号 + 5G + 电池
        float by = h * 0.105f;
        float unit = h * 0.010f;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(Color.WHITE);
        for (int i = 0; i < 4; i++) {
            float bwd = unit * 0.9f;
            float bhd = unit * (1f + i * 0.75f);
            float x = left + i * (bwd + unit * 0.45f);
            c.drawRoundRect(new RectF(x, by - bhd, x + bwd, by), bwd * 0.4f, bwd * 0.4f, paint);
        }
        text.setTextSize(h * 0.026f);
        text.setColor(0xCCFFFFFF);
        c.drawText("5G", left + unit * 6.2f, by, text);

        // 两个快捷图标：CarPlay / 设置
        float mini = Math.min(h * 0.082f, sbw * 0.52f);
        float mx = left + mini * 0.5f;
        Icons.draw(c, Icons.CAR, mx, h * 0.30f, mini);
        Icons.draw(c, Icons.SETTINGS, mx, h * 0.45f, mini);

        // 抽屉点阵
        float gy = h - Ui.u(9f) - h * 0.030f;
        float gx = left + h * 0.018f;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(overVideo ? 0xCCFFFFFF : 0xE6FFFFFF);
        float dot = Math.max(1.4f, h * 0.0035f);
        float step = h * 0.0125f;
        for (int r = 0; r < 3; r++) {
            for (int col = 0; col < 3; col++) {
                c.drawCircle(gx + (col - 1) * step, gy + (r - 1) * step, dot, paint);
            }
        }

        // 右边缘一道淡光，和内容区分开
        paint.reset();
        paint.setAntiAlias(true);
        paint.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0x33FFFFFF, 0x14FFFFFF, 0x33FFFFFF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        paint.setStrokeWidth(Math.max(1f, Ui.u(1f)));
        c.drawLine(sbw - 1f, 0, sbw - 1f, h, paint);
        paint.setShader(null);
    }

    private void drawGrid(Canvas c, int w, int h) {
        for (int i = 0; i < ITEMS.length; i++) {
            float cx = cellX[i];
            float cy = gridY;
            boolean pressed = (i == pressedItem);

            Icons.draw(c, ITEMS[i].icon, cx, cy, pressed ? iconSize * 0.93f : iconSize);

            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(labelPx);
            text.setColor(Color.WHITE);
            shadow.setTextAlign(Paint.Align.CENTER);
            shadow.setTextSize(labelPx);
            float ly = cy + iconSize * 0.5f + labelPx * 1.55f;
            c.drawText(ITEMS[i].label, cx + Ui.u(0.7f), ly + Ui.u(0.7f), shadow);
            c.drawText(ITEMS[i].label, cx, ly, text);

            if (pressed) {
                paint.reset();
                paint.setAntiAlias(true);
                paint.setColor(0x22000000);
                float r = iconSize * 0.5f;
                rect.set(cx - r, cy - r, cx + r, cy + r);
                c.drawRoundRect(rect, iconSize * 0.205f, iconSize * 0.205f, paint);
            }
        }

        // 底部状态
        String st = host == null ? "" : host.statusText();
        if (st != null && st.length() > 0) {
            text.setTextSize(h * 0.026f);
            text.setColor(0xCCFFFFFF);
            c.drawText(st, Ui.sidebarW() + (w - Ui.sidebarW()) * 0.5f, h * 0.80f, text);
        }
    }

    /** 从左边滑出的玻璃抽屉 */
    private void drawSheet(Canvas c, int w, int h) {
        float pw = Math.min(Ui.u(280f), (w - Ui.sidebarW()) * 0.52f);
        float x = (Ui.sidebarW() + Ui.u(8f)) * (1f - sheet) + Ui.sidebarW() * 0.0f;
        x = -(pw) + (Ui.sidebarW() + Ui.u(8f) + pw) * sheet;

        Glass.Panel p = new Glass.Panel(x, Ui.u(10f), x + pw, h - Ui.u(10f))
                .radius(Ui.u(20f))
                .tint(0xFFFFFFFF, 0.42f)
                .depth(Ui.u(16f), Ui.u(30f));
        Glass.draw(c, null, p);

        float rowH = Math.min(Ui.u(52f), (h - Ui.u(40f)) / ITEMS.length);
        float top = Ui.u(10f) + Ui.u(16f);
        for (int i = 0; i < ITEMS.length; i++) {
            float cy = top + rowH * (i + 0.5f);
            float ix = x + Ui.u(24f);
            Icons.draw(c, ITEMS[i].icon, ix, cy, rowH * 0.52f);

            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(h * 0.030f);
            text.setColor(0xFF1C1C1E);
            c.drawText(ITEMS[i].label, ix + rowH * 0.36f, cy + Ui.u(6f), text);
        }
        text.setTextAlign(Paint.Align.CENTER);
    }

    // ------------------------------------------------------------ 触摸 --

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mode == MODE_OFF) return false;
        float x = e.getX();
        float y = e.getY();
        int h = getHeight();
        float sbw = Ui.sidebarW();

        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            // 抽屉已经开着：先判断抽屉里的项，再判断外面（关闭）
            if (sheet > 0.5f) {
                float pw = Math.min(Ui.u(280f), (getWidth() - sbw) * 0.52f);
                float x0 = sbw + Ui.u(8f);
                if (x >= x0 && x <= x0 + pw) {
                    float rowH = Math.min(Ui.u(52f), (h - Ui.u(40f)) / ITEMS.length);
                    int idx = (int) ((y - Ui.u(26f)) / rowH);
                    if (idx >= 0 && idx < ITEMS.length) {
                        closeSheet();
                        fire(ITEMS[idx].action);
                        return true;
                    }
                }
                closeSheet();
                return true;
            }

            if (x < sbw) {
                // 侧边栏：抽屉点阵 / CarPlay / 设置
                float gy = h - Ui.u(9f) - h * 0.030f;
                if (y > gy - h * 0.05f) {
                    openSheet();
                    return true;
                }
                float mini = Math.min(h * 0.082f, sbw * 0.52f);
                if (Math.abs(y - h * 0.30f) < mini * 0.7f) {
                    fire(A_CARPLAY);
                    return true;
                }
                if (Math.abs(y - h * 0.45f) < mini * 0.7f) {
                    fire(A_SETTINGS);
                    return true;
                }
                return true; // 侧边栏吞掉，不传给视频
            }

            if (mode == MODE_SHELL) {
                for (int i = 0; i < ITEMS.length; i++) {
                    if (Math.abs(x - cellX[i]) < iconSize * 0.72f
                            && Math.abs(y - gridY) < iconSize * 0.72f) {
                        pressedItem = i;
                        invalidate();
                        return true;
                    }
                }
            }
            // 其余放行，交给下面的 TouchOverlay（CarPlay 触摸要用）
            return false;
        }

        if (e.getActionMasked() == MotionEvent.ACTION_UP
                || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            if (pressedItem >= 0) {
                int i = pressedItem;
                pressedItem = -1;
                invalidate();
                if (e.getActionMasked() == MotionEvent.ACTION_UP) fire(ITEMS[i].action);
                return true;
            }
        }
        return mode == MODE_CHROME && x < sbw;
    }

    private void fire(int action) {
        if (host == null) return;
        switch (action) {
            case A_CARPLAY: host.onCarPlay(); break;
            case A_SETTINGS: host.onSettings(); break;
            case A_DONGLE: host.onDongle(); break;
            case A_STOP: host.onStop(); break;
            default:
                android.widget.Toast.makeText(getContext(),
                        host.statusText(), android.widget.Toast.LENGTH_SHORT).show();
                break;
        }
    }

    private void openSheet() {
        sheetFrom = sheet;
        sheetTo = 1f;
        sheetStart = SystemClock.uptimeMillis();
        invalidate();
    }

    private void closeSheet() {
        sheetFrom = sheet;
        sheetTo = 0f;
        sheetStart = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override
    public boolean isInEditMode() {
        return false;
    }
}
