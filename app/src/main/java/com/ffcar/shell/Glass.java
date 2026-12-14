package com.ffcar.shell;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 液态玻璃渲染器（API 24 可用，不依赖 API 31 的 RenderEffect）。
 *
 * 三步：
 *   1. 把整屏"底图"缩小到 1/4 做两次盒式模糊，再放大 —— 等价于大半径高斯，但便宜得多
 *   2. 用 drawBitmapMesh 把网格顶点按圆角矩形 SDF 向内位移，
 *      边缘带位移最大、中心为 0 —— 这一步就是"折射"，直线会被掰弯
 *   3. 染色 + 竖向提亮 + 边缘高光 + 右下内阴影 —— 玻璃的质感
 *
 * 一块玻璃的数据全在 Panel 里，屏上一般只有 1~4 块，成本很低。
 */
public final class Glass {

    /** 网格分段数。16x16 已经足够平滑，再高只会更慢 */
    private static final int MESH = 16;

    private static final Paint BLUR_PAINT = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final Paint MESH_PAINT = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final Paint FILL_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path TMP_PATH = new Path();
    private static final RectF TMP_RECT = new RectF();
    private static float[] VERTS = new float[(MESH + 1) * (MESH + 1) * 2];

    private Glass() {
    }

    /** 一块玻璃面板 */
    public static final class Panel {
        public float left, top, right, bottom;
        public float radius = 24f;
        /** 边缘折射带宽度 */
        public float bezel = 20f;
        /** 玻璃厚度，决定最大位移量 */
        public float thickness = 44f;
        /** 染色 */
        public int tint = Color.WHITE;
        /** 0~1 */
        public float tintAlpha = 0.26f;
        /** 高光强度 */
        public float specular = 0.62f;
        /** 是否画外圈亮边 */
        public boolean rim = true;

        public Panel(float l, float t, float r, float b) {
            left = l;
            top = t;
            right = r;
            bottom = b;
        }

        public Panel radius(float v) {
            radius = v;
            return this;
        }

        public Panel tint(int color, float alpha) {
            tint = color;
            tintAlpha = alpha;
            return this;
        }

        public Panel depth(float bezel, float thickness) {
            this.bezel = bezel;
            this.thickness = thickness;
            return this;
        }

        float cx() {
            return (left + right) * 0.5f;
        }

        float cy() {
            return (top + bottom) * 0.5f;
        }

        float halfW() {
            return (right - left) * 0.5f;
        }

        float halfH() {
            return (bottom - top) * 0.5f;
        }
    }

    // ------------------------------------------------------------ 模糊 --

    /**
     * 全屏模糊。必须先缩到 1/4 再做盒式模糊，否则 800x480 上会很卡。
     */
    public static Bitmap blur(Bitmap src) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w < 8 || h < 8) return src;

        int dw = Math.max(8, w / 4);
        int dh = Math.max(8, h / 4);

        Bitmap small = Bitmap.createScaledBitmap(src, dw, dh, true);
        int[] px = new int[dw * dh];
        small.getPixels(px, 0, dw, 0, 0, dw, dh);

        int r = 3;                      // 1/4 尺寸下的半径，等效全尺寸 12
        boxBlur(px, dw, dh, r);
        boxBlur(px, dw, dh, r);         // 两次 ≈ 高斯

        small.setPixels(px, 0, dw, 0, 0, dw, dh);
        Bitmap out = Bitmap.createScaledBitmap(small, w, h, true);
        if (out != small) small.recycle();
        return out;
    }

    /** 盒式模糊：横向 + 纵向分别做前缀和，O(n) */
    private static void boxBlur(int[] px, int w, int h, int radius) {
        if (radius < 1) return;
        int[] tmp = new int[Math.max(w, h)];
        int div = radius * 2 + 1;

        // 横向
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -radius; i <= radius; i++) {
                int c = px[row + clamp(i, 0, w - 1)];
                sa += (c >>> 24) & 0xFF;
                sr += (c >> 16) & 0xFF;
                sg += (c >> 8) & 0xFF;
                sb += c & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                px[row + x] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int add = px[row + clamp(x + radius + 1, 0, w - 1)];
                int sub = px[row + clamp(x - radius, 0, w - 1)];
                sa += ((add >>> 24) & 0xFF) - ((sub >>> 24) & 0xFF);
                sr += ((add >> 16) & 0xFF) - ((sub >> 16) & 0xFF);
                sg += ((add >> 8) & 0xFF) - ((sub >> 8) & 0xFF);
                sb += (add & 0xFF) - (sub & 0xFF);
            }
        }

        // 纵向
        for (int x = 0; x < w; x++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -radius; i <= radius; i++) {
                int c = px[clamp(i, 0, h - 1) * w + x];
                sa += (c >>> 24) & 0xFF;
                sr += (c >> 16) & 0xFF;
                sg += (c >> 8) & 0xFF;
                sb += c & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                tmp[y] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int add = px[clamp(y + radius + 1, 0, h - 1) * w + x];
                int sub = px[clamp(y - radius, 0, h - 1) * w + x];
                sa += ((add >>> 24) & 0xFF) - ((sub >>> 24) & 0xFF);
                sr += ((add >> 16) & 0xFF) - ((sub >> 16) & 0xFF);
                sg += ((add >> 8) & 0xFF) - ((sub >> 8) & 0xFF);
                sb += (add & 0xFF) - (sub & 0xFF);
            }
            for (int y = 0; y < h; y++) px[y * w + x] = tmp[y];
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    // ---------------------------------------------------------- 画一块玻璃 --

    /**
     * @param blurred 已经模糊好的全屏底图（和 canvas 同尺寸）
     */
    public static void draw(Canvas canvas, Bitmap blurred, Panel p) {
        if (blurred != null) buildMesh(blurred, p);

        TMP_PATH.reset();
        TMP_RECT.set(p.left, p.top, p.right, p.bottom);
        TMP_PATH.addRoundRect(TMP_RECT, p.radius, p.radius, Path.Direction.CW);

        int save = canvas.save();
        canvas.clipPath(TMP_PATH);

        if (blurred != null) {
            // 1) 折射后的背景
            canvas.drawBitmapMesh(blurred, MESH, MESH, VERTS, 0, null, 0, MESH_PAINT);
        } else {
            // 背景抓不到（比如视频画在 SurfaceView 上）：只能退化成纯色玻璃，
            // 但高光/内阴影/描边照旧，观感仍然是玻璃而不是色块。
            FILL_PAINT.reset();
            FILL_PAINT.setAntiAlias(true);
            FILL_PAINT.setColor(p.tint);
            FILL_PAINT.setAlpha(Math.max(0xB0, Math.round(p.tintAlpha * 255)));
            canvas.drawRect(TMP_RECT, FILL_PAINT);
        }

        // 2) 染色
        if (p.tintAlpha > 0.001f) {
            FILL_PAINT.reset();
            FILL_PAINT.setAntiAlias(true);
            FILL_PAINT.setColor(p.tint);
            FILL_PAINT.setAlpha(Math.round(p.tintAlpha * 255));
            canvas.drawRect(TMP_RECT, FILL_PAINT);
        }

        // 3) 竖向提亮：上亮下暗，做出"玻璃被光从上面打亮"的观感
        FILL_PAINT.reset();
        FILL_PAINT.setAntiAlias(true);
        FILL_PAINT.setShader(new LinearGradient(0, p.top, 0, p.bottom,
                new int[]{0x22FFFFFF, 0x0AFFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(TMP_RECT, FILL_PAINT);
        FILL_PAINT.setShader(null);

        // 4) 左下方向的暗角（内阴影），让玻璃有厚度
        FILL_PAINT.reset();
        FILL_PAINT.setAntiAlias(true);
        FILL_PAINT.setShader(new LinearGradient(p.left, p.bottom, p.right, p.top,
                new int[]{0x14000000, 0x00000000}, new float[]{0f, 0.55f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(TMP_RECT, FILL_PAINT);
        FILL_PAINT.setShader(null);

        canvas.restoreToCount(save);

        // 5) 外圈亮边：左上亮、右下几乎看不见
        if (p.rim) {
            FILL_PAINT.reset();
            FILL_PAINT.setAntiAlias(true);
            FILL_PAINT.setStyle(Paint.Style.STROKE);
            FILL_PAINT.setStrokeWidth(Math.max(1f, Ui.u(1.6f)));
            FILL_PAINT.setShader(new LinearGradient(p.left, p.top, p.right, p.bottom,
                    new int[]{0xB3FFFFFF, 0x66FFFFFF, 0x1AFFFFFF, 0x08FFFFFF},
                    new float[]{0f, 0.30f, 0.70f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(TMP_RECT, p.radius, p.radius, FILL_PAINT);
            FILL_PAINT.setShader(null);
            FILL_PAINT.setStyle(Paint.Style.FILL);
        }
    }

    /** 按 SDF 算每个网格顶点的位移（只在面板边缘带内有位移） */
    private static void buildMesh(Bitmap blurred, Panel p) {
        int bw = blurred.getWidth();
        int bh = blurred.getHeight();
        int k = 0;
        float cx = p.cx(), cy = p.cy();
        float hx = Math.max(1f, p.halfW()), hy = Math.max(1f, p.halfH());
        float bezel = Math.max(1f, p.bezel);
        float maxShift = p.thickness * 0.75f;

        for (int j = 0; j <= MESH; j++) {
            float y = (float) j / MESH * bh;
            for (int i = 0; i <= MESH; i++) {
                float x = (float) i / MESH * bw;
                float dx = 0f, dy = 0f;

                float lx = x - cx, ly = y - cy;
                float d = sdRoundRect(lx, ly, hx, hy, p.radius);

                // 只在"面板内且靠近边缘"的位置位移
                if (d < 0f) {
                    float inward = -d;
                    if (inward < bezel) {
                        float t = 1f - inward / bezel;
                        float shift = maxShift * t * t;

                        float gx = lx / hx, gy = ly / hy;
                        float gl = (float) Math.hypot(gx, gy);
                        if (gl < 1e-4f) {
                            gx = 0f;
                            gy = -1f;
                        } else {
                            gx /= gl;
                            gy /= gl;
                        }
                        // 目标点向内收 -> 视觉上等于向外取样 = 边缘被"吸"进来
                        dx = -gx * shift;
                        dy = -gy * shift;
                    }
                }

                VERTS[k++] = x + dx;
                VERTS[k++] = y + dy;
            }
        }
    }

    /** 圆角矩形有符号距离场（和桌面版着色器同一套） */
    private static float sdRoundRect(float px, float py, float hx, float hy, float r) {
        float qx = Math.abs(px) - hx + r;
        float qy = Math.abs(py) - hy + r;
        float outside = (float) Math.hypot(Math.max(qx, 0f), Math.max(qy, 0f));
        float inside = Math.min(Math.max(qx, qy), 0f);
        return outside + inside - r;
    }

    /** 圆角矩形路径（给外部画 clip 用） */
    public static void path(Path out, RectF r, float radius) {
        out.reset();
        out.addRoundRect(r, radius, radius, Path.Direction.CW);
    }
}
