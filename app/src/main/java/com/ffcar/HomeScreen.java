package com.ffcar;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 主屏：左侧栏 + 5x2 应用网格 + 页码点。
 * 照着参考图 1 的比例来：图标是圆角方块，标签在下方居中。
 */
public class HomeScreen extends Screen {

    public static final int[] APPS = {
            Icons.PHONE, Icons.MUSIC, Icons.MAPS, Icons.MESSAGES, Icons.NOW_PLAYING,
            Icons.PODCASTS, Icons.AUDIOBOOKS, Icons.NEWS, Icons.CALENDAR, Icons.SETTINGS
    };

    private static final int COLS = 5;
    private static final int ROWS = 2;

    private final Host host;
    private final List<Glass.Panel> panels = new ArrayList<Glass.Panel>();

    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    // 布局结果（layout 里算好）
    private float iconSize;
    private final float[] cellX = new float[COLS * ROWS];
    private final float[] cellY = new float[COLS * ROWS];

    public HomeScreen(Host host) {
        this.host = host;
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(Color.WHITE);
        text.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL));
        shadow.setColor(0x33000000);
        // 必须和正文同对齐，否则会画出两条错开的标签
        shadow.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    public void layout(int w, int h) {
        super.layout(w, h);
        float sb = Ui.sidebarW();
        float padX = sb + (w - sb) * 0.035f;
        float cellW = (w - padX * 2f) / COLS;
        iconSize = Math.min(cellW * 0.60f, Ui.u(94f));

        float top = Ui.u(40f);
        float rowH = (h - top - Ui.u(46f)) / ROWS;

        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int idx = r * COLS + c;
                cellX[idx] = padX + cellW * (c + 0.5f);
                // 图标中心略高于单元格中心，给标签留位置
                cellY[idx] = top + rowH * (r + 0.40f);
            }
        }

        panels.clear();
        // 侧边栏玻璃：整条竖到底，圆角只在右边
        panels.add(new Glass.Panel(0, 0, sb, h)
                .radius(0f)
                .tint(0xFFFFFFFF, 0.20f)
                .depth(Ui.u(20f), Ui.u(40f)));
    }

    @Override
    public List<Glass.Panel> panels(int w, int h) {
        return panels;
    }

    @Override
    public void drawBase(Canvas c, int w, int h) {
        Wallpaper.draw(c, w, h);
        // 侧边栏右侧一条很淡的分隔阴影，加强分区
        float sb = Ui.sidebarW();
        paint.reset();
        paint.setAntiAlias(true);
        paint.setShader(new LinearGradient(sb - Ui.u(6f), 0, sb + Ui.u(4f), 0,
                new int[]{0x14000000, 0x00000000}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(sb - Ui.u(6f), 0, sb + Ui.u(4f), h, paint);
        paint.setShader(null);
    }

    @Override
    public void drawFront(Canvas c, int w, int h) {
        drawSidebar(c, w, h);

        // 应用网格
        for (int i = 0; i < APPS.length; i++) {
            Icons.draw(c, APPS[i], cellX[i], cellY[i], iconSize);

            text.setTextSize(Ui.u(13.5f));
            shadow.setTextSize(Ui.u(13.5f));
            String name = Icons.NAMES[APPS[i]];
            float ly = cellY[i] + iconSize * 0.5f + Ui.u(21f);
            c.drawText(name, cellX[i] + Ui.u(0.8f), ly + Ui.u(0.8f), shadow);
            c.drawText(name, cellX[i], ly, text);
        }

        // 页码点（3 个，第 1 个高亮）
        float sb = Ui.sidebarW();
        float cy = h - Ui.u(17f);
        float cx = sb + (w - sb) * 0.5f;
        float gap = Ui.u(13f);
        for (int i = 0; i < 3; i++) {
            paint.reset();
            paint.setAntiAlias(true);
            paint.setColor(i == 0 ? 0xFFFFFFFF : 0x66FFFFFF);
            c.drawCircle(cx + (i - 1) * gap, cy, Ui.u(3.4f), paint);
        }
    }

    // ------------------------------------------------------------ 侧边栏 --

    private void drawSidebar(Canvas c, int w, int h) {
        float sb = Ui.sidebarW();
        float cx = sb * 0.5f;

        // 时间
        String t = new SimpleDateFormat("H:mm", Locale.getDefault()).format(new Date());
        text.setTextSize(Ui.u(19f));
        shadow.setTextSize(Ui.u(19f));
        c.drawText(t, cx + Ui.u(0.6f), Ui.u(26f) + Ui.u(0.6f), shadow);
        c.drawText(t, cx, Ui.u(26f), text);

        // 信号格 + 5G
        float bx = cx - Ui.u(17f);
        float by = Ui.u(38f);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(Color.WHITE);
        for (int i = 0; i < 4; i++) {
            float bw = Ui.u(3f);
            float bh = Ui.u(3f + i * 2.2f);
            float x = bx + i * (bw + Ui.u(1.6f));
            c.drawRoundRect(new RectF(x, by - bh, x + bw, by), bw * 0.4f, bw * 0.4f, paint);
        }
        text.setTextSize(Ui.u(10.5f));
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText("5G", bx + Ui.u(22f), by, text);
        text.setTextAlign(Paint.Align.CENTER);
        // 电池
        float btx = bx + Ui.u(38f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Ui.u(1f));
        c.drawRoundRect(new RectF(btx, by - Ui.u(5f), btx + Ui.u(14f), by + Ui.u(1f)),
                Ui.u(2f), Ui.u(2f), paint);
        paint.setStyle(Paint.Style.FILL);
        c.drawRoundRect(new RectF(btx + Ui.u(1.5f), by - Ui.u(3.5f),
                btx + Ui.u(11f), by - Ui.u(0.5f)), Ui.u(1.5f), Ui.u(1.5f), paint);

        // 最近使用的三个 App（参考图里是地图/音乐/电话）
        float miniSize = Math.min(sb * 0.52f, Ui.u(38f));
        Icons.mini(c, Icons.MAPS, cx, Ui.u(96f), miniSize);
        Icons.mini(c, Icons.MUSIC, cx, Ui.u(150f), miniSize);
        Icons.mini(c, Icons.PHONE, cx, Ui.u(204f), miniSize);

        // 底部应用抽屉图标（3x3 点阵）
        float gy = h - Ui.u(26f);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(0xE6FFFFFF);
        float dot = Math.max(1.6f, Ui.u(2.4f));
        float step = Ui.u(7.5f);
        for (int r = 0; r < 3; r++) {
            for (int col = 0; col < 3; col++) {
                c.drawCircle(cx + (col - 1) * step, gy + (r - 1) * step, dot, paint);
            }
        }
    }

    // -------------------------------------------------------------- 触摸 --

    @Override
    public boolean onTouch(float x, float y) {
        if (x < Ui.sidebarW()) {
            // 侧边栏：三个小图标 + 抽屉
            float cx = Ui.sidebarW() * 0.5f;
            if (Math.abs(y - Ui.u(96f)) < Ui.u(26f)) {
                host.open(new PlaceholderScreen(Icons.MAPS, host));
                return true;
            }
            if (Math.abs(y - Ui.u(150f)) < Ui.u(26f)) {
                host.open(new PlaceholderScreen(Icons.MUSIC, host));
                return true;
            }
            if (Math.abs(y - Ui.u(204f)) < Ui.u(26f)) {
                host.open(new PlaceholderScreen(Icons.PHONE, host));
                return true;
            }
            return true;
        }

        for (int i = 0; i < APPS.length; i++) {
            float dx = x - cellX[i];
            float dy = y - cellY[i];
            float hit = iconSize * 0.86f;
            if (Math.abs(dx) < hit && Math.abs(dy) < hit) {
                host.open(screenFor(APPS[i]));
                return true;
            }
        }
        return false;
    }

    private Screen screenFor(int type) {
        if (type == Icons.MAPS) return new MapScreen(host);
        if (type == Icons.SETTINGS) return new SettingsScreen(host);
        return new PlaceholderScreen(type, host);
    }
}
