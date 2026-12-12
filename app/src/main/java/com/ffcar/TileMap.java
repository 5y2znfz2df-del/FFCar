package com.ffcar;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.LruCache;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 轻量地图：OpenStreetMap 瓦片 + 墨卡托投影 + 拖拽平移。
 *
 * 为什么不用高德/百度 SDK：它们要 appkey（绑定包名+签名），我这边没法给你生成；
 * 而且 SDK 体积好几 MB。OSM 瓦片不需要 key，装完就能看。
 * 想换高德的话，只要把 draw() 里的瓦片换成高德的瓦片源 + 改一下坐标系偏移即可。
 */
public final class TileMap {

    /**
     * 瓦片源。默认用高德（国内能直连、免 key）。
     *
     * 换成 OSM 的话把下一行改成：https://tile.openstreetmap.org/{z}/{x}/{y}.png
     * 但 OSM 在国内经常连不上，仅当备选。
     */
    private static final String TILE_URL =
            "https://webrd0%d.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=%d&y=%d&z=%d";
    /** 高德用 GCJ-02（火星坐标），传入的 WGS-84 要先转换，否则整体偏移几百米 */
    private static final boolean GCJ = true;
    private static final String UA = "FFCar/0.1 (open source CarPlay UI clone; +https://github.com)";
    private static final int TILE = 256;

    private final int zoom = 14;   // 12 太远，14 能看清街区
    /** 中心点经纬度（默认旧金山，和参考图一致） */
    /** 中心点经纬度（WGS-84）。默认北京天安门附近 —— 高德只覆盖中国，坐标必须在国内 */
    private double lat = 39.9087;
    private double lon = 116.3975;

    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(64) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return 1;
        }
    };
    private final Set<String> inFlight = new HashSet<String>();
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect(0, 0, TILE, TILE);
    private long lastLog;

    public TileMap() {
    }

    // ------------------------------------------------------------ 投影 --

    /** 供绘制用的经纬度（高德要 GCJ-02） */
    private double[] geo() {
        return GCJ ? wgs84ToGcj02(lat, lon) : new double[]{lat, lon};
    }

    private double worldX() {
        return (geo()[1] + 180.0) / 360.0 * (1 << zoom);
    }

    private double worldY() {
        double r = Math.toRadians(geo()[0]);
        return (1.0 - Math.log(Math.tan(r) + 1.0 / Math.cos(r)) / Math.PI) / 2.0 * (1 << zoom);
    }

    // ------------------------------------------------ WGS-84 -> GCJ-02 --
    // 国内地图（高德/腾讯/百度）都用加密坐标，直接拿 GPS 坐标去请求会整体偏几百米。
    // 这段是公开的标准转换算法。
    private static final double PI = 3.1415926535897932384626;
    private static final double AA = 6378245.0;
    private static final double EE = 0.00669342162296594323;

    private static boolean outOfChina(double la, double lo) {
        return lo < 72.004 || lo > 137.8347 || la < 0.8293 || la > 55.8271;
    }

    private static double tLat(double x, double y) {
        double r = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y
                + 0.2 * Math.sqrt(Math.abs(x));
        r += (20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0 / 3.0;
        r += (20.0 * Math.sin(y * PI) + 40.0 * Math.sin(y / 3.0 * PI)) * 2.0 / 3.0;
        r += (160.0 * Math.sin(y / 12.0 * PI) + 320 * Math.sin(y * PI / 30.0)) * 2.0 / 3.0;
        return r;
    }

    private static double tLon(double x, double y) {
        double r = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y
                + 0.1 * Math.sqrt(Math.abs(x));
        r += (20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0 / 3.0;
        r += (20.0 * Math.sin(x * PI) + 40.0 * Math.sin(x / 3.0 * PI)) * 2.0 / 3.0;
        r += (150.0 * Math.sin(x / 12.0 * PI) + 300.0 * Math.sin(x / 30.0 * PI)) * 2.0 / 3.0;
        return r;
    }

    private static double[] wgs84ToGcj02(double la, double lo) {
        if (outOfChina(la, lo)) return new double[]{la, lo};
        double dLat = tLat(lo - 105.0, la - 35.0);
        double dLon = tLon(lo - 105.0, la - 35.0);
        double radLat = la / 180.0 * PI;
        double magic = Math.sin(radLat);
        magic = 1 - EE * magic * magic;
        double sqrtMagic = Math.sqrt(magic);
        dLat = (dLat * 180.0) / ((AA * (1 - EE)) / (magic * sqrtMagic) * PI);
        dLon = (dLon * 180.0) / (AA / sqrtMagic * Math.cos(radLat) * PI);
        return new double[]{la + dLat, lo + dLon};
    }

    /** 屏幕像素位移 -> 移动经纬度 */
    public void panBy(float dxPx, float dyPx) {
        double cx = worldX() - dxPx / TILE;
        double cy = worldY() - dyPx / TILE;
        lon = cx / (1 << zoom) * 360.0 - 180.0;
        double n = Math.PI - 2.0 * Math.PI * cy / (1 << zoom);
        lat = Math.toDegrees(Math.atan(Math.sinh(n)));
        // 纬度夹住，别翻到极区（墨卡托会爆）
        if (lat > 85) lat = 85;
        if (lat < -85) lat = -85;
    }

    public void centerOn(double latitude, double longitude) {
        lat = latitude;
        lon = longitude;
    }

    // ------------------------------------------------------------ 绘制 --

    public void draw(Canvas c, Rect view) {
        int w = view.width();
        int h = view.height();
        double cx = worldX() * TILE;
        double cy = worldY() * TILE;
        double ox = cx - w / 2.0;
        double oy = cy - h / 2.0;

        int tx0 = (int) Math.floor(ox / TILE);
        int ty0 = (int) Math.floor(oy / TILE);
        int tx1 = (int) Math.floor((ox + w) / TILE);
        int ty1 = (int) Math.floor((oy + h) / TILE);
        int max = (1 << zoom) - 1;
        if ((System.currentTimeMillis() / 2000) != lastLog) {
            lastLog = System.currentTimeMillis() / 2000;
            android.util.Log.i("FFCar", "draw zoom=" + zoom + " center px=" + (long) cx + "," + (long) cy
                    + " tx=[" + tx0 + ".." + tx1 + "] ty=[" + ty0 + ".." + ty1 + "]"
                    + " cache=" + cache.size() + " geo=" + geo()[0] + "," + geo()[1]);
        }

        c.save();
        c.clipRect(view);

        // 离线降级：先铺一层程序化路网。
        // 瓦片一到就会被盖在上面；没网的时候至少不是一块灰板。
        drawFallbackGrid(c, view, ox, oy);

        for (int ty = ty0; ty <= ty1; ty++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                int wx = ((tx % (max + 1)) + (max + 1)) % (max + 1);
                int wy = Math.max(0, Math.min(max, ty));
                float left = (float) (view.left + tx * TILE - ox);
                float top = (float) (view.top + ty * TILE - oy);

                Bitmap b = cache.get(key(wx, wy));
                if (b != null) {
                    src.set(0, 0, TILE, TILE);
                    c.drawBitmap(b, src, new Rect((int) left, (int) top,
                            (int) left + TILE, (int) top + TILE), paint);
                } else {
                    // 没下载好就啥也不画 —— 下面那层程序化路网已经在等着了。
                    // （早先这里会铺一块纯色占位，结果把路网整个盖住了）
                    request(wx, wy);
                }
            }
        }
        c.restore();
    }

    /**
     * 程序化路网：所有线都按"世界坐标"对齐，所以拖动时是连续的，
     * 不会像逐瓦片画那样在边界处断开。
     */
    private void drawFallbackGrid(Canvas c, Rect view, double ox, double oy) {
        final float sp = 96f;           // 街区间距
        final float major = 480f;       // 主干道间距

        c.drawColor(0xFFE9EFF3);

        // 绿地（大块矩形，藏在瓦片下，只在没网时可见）
        landRect.set(0, 0, 1, 1);
        gridPaint.reset();
        gridPaint.setAntiAlias(false);

        // 细街
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(6f);
        gridPaint.setColor(0xFFFFFFFF);
        float x0 = (float) -(ox % sp);
        for (float x = x0 - sp; x < view.width() + sp; x += sp) {
            c.drawLine(x, 0, x, view.height(), gridPaint);
        }
        float y0 = (float) -(oy % sp);
        for (float y = y0 - sp; y < view.height() + sp; y += sp) {
            c.drawLine(0, y, view.width(), y, gridPaint);
        }

        // 主干道（粗一点、偏米色）
        gridPaint.setStrokeWidth(14f);
        gridPaint.setColor(0xFFFBEFD6);
        float x1 = (float) -(ox % major);
        for (float x = x1 - major; x < view.width() + major; x += major) {
            c.drawLine(x, 0, x, view.height(), gridPaint);
        }
        float y1 = (float) -(oy % major);
        for (float y = y1 - major; y < view.height() + major; y += major) {
            c.drawLine(0, y, view.width(), y, gridPaint);
        }

        // 一条斜的"河"，让画面不至于太规整
        gridPaint.setStrokeWidth(46f);
        gridPaint.setColor(0xFFBEDCEE);
        c.drawLine(-50, view.height() * 0.80f, view.width() + 50, view.height() * 0.42f, gridPaint);

        gridPaint.setStyle(Paint.Style.FILL);
    }

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.RectF landRect = new android.graphics.RectF();

    private String key(int x, int y) {
        return zoom + "/" + x + "/" + y;
    }

    private void request(final int x, final int y) {
        final String k = key(x, y);
        synchronized (inFlight) {
            if (inFlight.contains(k)) return;
            inFlight.add(k);
        }
        pool.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                try {
                    // 高德按 (x+y) 轮询 1~4 号子域，避免单域名被限流
                    String url = TILE_URL.contains("autonavi")
                            ? String.format(TILE_URL, (Math.abs(x + y) % 4) + 1, x, y, zoom)
                            : String.format(TILE_URL, zoom, x, y);
                    HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setRequestProperty("User-Agent", UA);
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    conn.setInstanceFollowRedirects(true);
                    InputStream in = conn.getInputStream();
                    b = BitmapFactory.decodeStream(in);
                    in.close();
                    conn.disconnect();
                } catch (Throwable ignored) {
                }
                synchronized (inFlight) {
                    inFlight.remove(k);
                }
                if (b != null) {
                    cache.put(k, b);
                    CarView.requestFrame();
                }
            }
        });
    }

    public void shutdown() {
        pool.shutdownNow();
    }
}
