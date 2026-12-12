package com.ffcar;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.ffcar.airplay.AirPlayReceiver;
import com.ffcar.core.DongleConfig;
import com.ffcar.core.Proto;
import com.ffcar.media.AudioPlayer;
import com.ffcar.media.VideoDecoder;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;
import java.util.Map;

/**
 * FFCar 主界面：USB 接上 CarPlay 棒子 -> 真会话 -> 全屏放手机画面。
 * 没有棒子时显示引导和日志，方便排查。
 */
public class MainActivity extends Activity implements Session.Ui, AirPlayReceiver.Listener {

    private static final String TAG = "FFCar";
    static final String ACTION_USB_PERMISSION = "com.ffcar.USB_PERMISSION";

    private FrameLayout root;
    private FrameLayout videoLayer;
    private SurfaceView surfaceView;
    private TouchOverlay touchOverlay;
    private LinearLayout statusPanel;
    private LinearLayout controlBar;
    private TextView stateView;
    private TextView logView;
    private TextView phoneView;

    Session session;
    private UsbManager usbManager;
    private PendingIntent permissionIntent;
    private DongleConfig config;
    private SharedPreferences prefs;

    boolean surfaceReady;
    private int videoW;
    private int videoH;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Deque<String> logLines = new ArrayDeque<>();
    private boolean nightMode;

    // 直连模式（无线 CarPlay 接收端，不需要棒子）
    private AirPlayReceiver airplay;
    private VideoDecoder airplayVideo;
    private AudioPlayer airplayAudio;
    private boolean airplayMode;

    private final UsbReceiver usbReceiver = new UsbReceiver(this);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("ffcar", MODE_PRIVATE);
        config = loadConfig();
        nightMode = config.nightMode;

        buildUi();
        applyImmersive();

        usbManager = (UsbManager) getSystemService(Context.USB_SERVICE);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        Intent permIntent = new Intent(ACTION_USB_PERMISSION).setPackage(getPackageName());
        permissionIntent = PendingIntent.getBroadcast(this, 0, permIntent, flags);

        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_USB_PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(usbReceiver, filter);
        }

        requestMicIfNeeded();
        scanForDongle();
        log("FFCar 1.0.0 · 需要 CarPlay 棒子（CarlinKit / AutoKit，VID 0x1314）");
    }

    /* ---------------- UI ---------------- */

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);

        videoLayer = new FrameLayout(this);
        root.addView(videoLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        surfaceView = new SurfaceView(this);
        videoLayer.addView(surfaceView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        touchOverlay = new TouchOverlay(this);
        touchOverlay.setHandler((action, nx, ny) -> {
            if (session != null) {
                session.touch(action, nx, ny);
            }
        });
        videoLayer.addView(touchOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        surfaceView.getHolder().addCallback(new SurfaceCallback(this));

        statusPanel = buildStatusPanel();
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(dp(360), dp(320));
        sp.gravity = Gravity.CENTER;
        root.addView(statusPanel, sp);

        controlBar = buildControlBar();
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        cp.bottomMargin = dp(10);
        root.addView(controlBar, cp);
        controlBar.setVisibility(View.VISIBLE);
    }

    private LinearLayout buildStatusPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.panel);
        panel.setPadding(dp(18), dp(16), dp(18), dp(16));

        TextView title = new TextView(this);
        title.setText("FFCar");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Android 车机上的 CarPlay 接收端");
        sub.setTextColor(0xFF9AA0A6);
        sub.setTextSize(11);
        panel.addView(sub);

        stateView = new TextView(this);
        stateView.setText("等待设备…");
        stateView.setTextColor(0xFF7FD1AE);
        stateView.setTextSize(13);
        stateView.setPadding(0, dp(10), 0, dp(6));
        panel.addView(stateView);

        phoneView = new TextView(this);
        phoneView.setText("手机：未连接");
        phoneView.setTextColor(0xFFBBBBBB);
        phoneView.setTextSize(11);
        panel.addView(phoneView);

        ScrollView scroll = new ScrollView(this);
        logView = new TextView(this);
        logView.setTextColor(0xFF8A8F98);
        logView.setTextSize(10);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setPadding(0, dp(8), 0, 0);
        scroll.addView(logView);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        panel.addView(scroll, lp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, 0);
        row.addView(chip("重连", () -> scanForDongle()));
        row.addView(chip("直连模式", () -> toggleAirplay()));
        row.addView(chip("设置", () -> showSettings()));
        panel.addView(row);
        return panel;
    }

    private LinearLayout buildControlBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundResource(R.drawable.panel);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));

        bar.addView(chip("主页", () -> command(Proto.CMD_HOME)));
        bar.addView(chip("Siri", () -> command(Proto.CMD_SIRI)));
        bar.addView(chip("返回", () -> command(Proto.CMD_BACK)));
        bar.addView(chip("播放", () -> command(Proto.CMD_PLAY_OR_PAUSE)));
        bar.addView(chip("上一首", () -> command(Proto.CMD_PREV)));
        bar.addView(chip("下一首", () -> command(Proto.CMD_NEXT)));
        bar.addView(chip("夜间", () -> toggleNight()));
        bar.addView(chip("设置", () -> showSettings()));
        return bar;
    }

    private TextView chip(String label, Runnable action) {
        TextView v = new TextView(this);
        v.setText(label);
        v.setTextColor(Color.WHITE);
        v.setTextSize(12);
        v.setGravity(Gravity.CENTER);
        v.setBackgroundResource(R.drawable.chip);
        v.setPadding(dp(12), dp(7), dp(12), dp(7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(6);
        v.setLayoutParams(lp);
        v.setOnClickListener(x -> action.run());
        return v;
    }

    private void applyImmersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    /* ---------------- USB ---------------- */

    boolean isDongle(UsbDevice dev) {
        if (dev.getVendorId() == 0x1314) {
            return true;
        }
        if (dev.getInterfaceCount() > 0
                && dev.getInterface(0).getInterfaceClass() == UsbConstants.USB_CLASS_VENDOR_SPEC) {
            return true;
        }
        String name = dev.getProductName();
        return name != null && (name.contains("CarPlay") || name.contains("AutoBox") || name.contains("U2W"));
    }

    private void scanForDongle() {
        if (usbManager == null) {
            return;
        }
        Map<String, UsbDevice> devices = usbManager.getDeviceList();
        log("扫描 USB：共 " + devices.size() + " 个设备");
        for (UsbDevice dev : devices.values()) {
            log("  · " + dev.getDeviceName() + " vid=0x" + Integer.toHexString(dev.getVendorId())
                    + " pid=0x" + Integer.toHexString(dev.getProductId()));
            if (isDongle(dev)) {
                tryConnect(dev);
                return;
            }
        }
        setState("等棒子插上：接上 USB 后自动开始");
    }

    void tryConnect(UsbDevice dev) {
        if (usbManager.hasPermission(dev)) {
            connect(dev);
        } else {
            setState("请求 USB 权限…");
            usbManager.requestPermission(dev, permissionIntent);
        }
    }

    void connect(UsbDevice dev) {
        setState("连接中：" + dev.getDeviceName());
        if (session != null) {
            session.stop();
            session = null;
        }
        Session s = new Session(this, this);
        if (surfaceReady) {
            s.attachSurface(surfaceView.getHolder().getSurface());
        }
        if (s.start(dev, config)) {
            session = s;
            log("会话已发起 " + config.width + "x" + config.height + "@" + config.fps);
        } else {
            log("打开失败，检查是否被别的车机 App 占着 USB");
            setState("打开失败：USB 被占用？");
        }
    }

    void teardown(String reason) {
        if (session != null) {
            session.stop();
            session = null;
        }
        setState(reason);
        statusPanel.setVisibility(View.VISIBLE);
        log(reason);
    }

    /* ---------------- Session.Ui ---------------- */

    @Override
    public void onState(String state) {
        setState(state);
    }

    @Override
    public void onLog(String line) {
        log(line);
    }

    @Override
    public void onVideoSize(int width, int height) {
        videoW = width;
        videoH = height;
        layoutVideo();
        statusPanel.setVisibility(View.GONE);
    }

    @Override
    public void onPhoneConnected(String phone) {
        phoneView.setText("手机：" + phone);
    }

    @Override
    public void onSessionEnd(String reason) {
        setState(reason);
        statusPanel.setVisibility(View.VISIBLE);
    }

    private void layoutVideo() {
        if (videoW <= 0 || videoH <= 0) {
            return;
        }
        root.post(() -> {
            int rw = root.getWidth();
            int rh = root.getHeight();
            if (rw == 0 || rh == 0) {
                return;
            }
            float scale = Math.min((float) rw / videoW, (float) rh / videoH);
            int w = Math.round(videoW * scale);
            int h = Math.round(videoH * scale);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
            lp.gravity = Gravity.CENTER;
            videoLayer.setLayoutParams(lp);
        });
    }

    /* ---------------- 指令 ---------------- */

    private void command(int cmd) {
        if (session == null) {
            toast("还没有连接棒子");
            return;
        }
        session.command(cmd);
    }

    private void toggleNight() {
        nightMode = !nightMode;
        command(nightMode ? Proto.CMD_NIGHT_ON : Proto.CMD_NIGHT_OFF);
        config.nightMode = nightMode;
        saveConfig();
        toast(nightMode ? "夜间模式开" : "夜间模式关");
    }

    /* ---------------- 设置 ---------------- */

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(12));

        EditText w = numberField(box, "宽度", config.width);
        EditText h = numberField(box, "高度", config.height);
        EditText fps = numberField(box, "帧率", config.fps);
        EditText dpi = numberField(box, "DPI", config.dpi);

        new AlertDialog.Builder(this)
                .setTitle("画面参数")
                .setView(box)
                .setPositiveButton("保存并重连", (d, which) -> {
                    config.width = parse(w, config.width);
                    config.height = parse(h, config.height);
                    config.fps = parse(fps, config.fps);
                    config.dpi = parse(dpi, config.dpi);
                    config.sanitize();
                    saveConfig();
                    toast("已保存，重插棒子生效");
                    scanForDongle();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private EditText numberField(LinearLayout parent, String label, int value) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(0xFF666666);
        t.setTextSize(11);
        parent.addView(t);
        EditText e = new EditText(this);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        e.setText(String.valueOf(value));
        e.setTextSize(14);
        parent.addView(e);
        return e;
    }

    private static int parse(EditText e, int fallback) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (Exception ex) {
            return fallback;
        }
    }

    private DongleConfig loadConfig() {
        DongleConfig c = new DongleConfig();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int longSide = Math.max(dm.widthPixels, dm.heightPixels);
        int shortSide = Math.min(dm.widthPixels, dm.heightPixels);
        c.width = Math.min(longSide, 1920);
        c.height = Math.min(shortSide, 1080);
        c.width = prefs.getInt("w", c.width);
        c.height = prefs.getInt("h", c.height);
        c.fps = prefs.getInt("fps", 30);
        c.dpi = prefs.getInt("dpi", 160);
        c.nightMode = prefs.getBoolean("night", false);
        c.micFromBox = prefs.getBoolean("boxMic", false);
        c.sanitize();
        return c;
    }

    private void saveConfig() {
        prefs.edit()
                .putInt("w", config.width)
                .putInt("h", config.height)
                .putInt("fps", config.fps)
                .putInt("dpi", config.dpi)
                .putBoolean("night", config.nightMode)
                .putBoolean("boxMic", config.micFromBox)
                .apply();
    }

    /* ---------------- 杂项 ---------------- */

    private void requestMicIfNeeded() {
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 1001);
        }
    }

    /* ---------------- 直连模式 ---------------- */

    private void toggleAirplay() {
        if (airplayMode) {
            stopAirplay();
            toast("已退出直连模式");
        } else {
            startAirplay();
        }
    }

    /** 引擎包名：DiPlay / xcertplay（GPLv3，见 receiver/DiPlay 子模块）。 */
    private static final String ENGINE_PKG = "com.shilapi.xcertplay";

    /** 装了引擎就直接把会话交给它——这才是真正免棒子的那条腿。 */
    private boolean launchEngine() {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage(ENGINE_PKG);
            if (intent == null) {
                log("没有检测到 DiPlay 引擎（" + ENGINE_PKG + "）");
                return false;
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            log("已启动 DiPlay 引擎");
            return true;
        } catch (Exception e) {
            log("启动引擎失败：" + e.getMessage());
            return false;
        }
    }
    private void startAirplay() {
        if (airplayMode) {
            return;
        }
        if (launchEngine()) {
            setState("已交给 DiPlay 引擎（免棒子）");
            return;
        }
        if (session != null) {
            session.stop();
            session = null;
        }
        statusPanel.setVisibility(View.VISIBLE);
        airplay = new AirPlayReceiver(this, this, deviceId(), "FFCar");
        airplayMode = true;
        airplay.start(7000);
        setState("直连模式：等 iPhone 连接");
    }

    private void stopAirplay() {
        airplayMode = false;
        if (airplay != null) {
            airplay.stop();
            airplay = null;
        }
        if (airplayVideo != null) {
            airplayVideo.shutdown();
            airplayVideo = null;
        }
        if (airplayAudio != null) {
            airplayAudio.release();
        }
        setState("已停止直连");
    }

    /** AirPlay 的 deviceID 一般是 MAC；Android 6+ 读不到，就用一次生成、长期保存的伪地址。 */
    private String deviceId() {
        String id = prefs.getString("apDeviceId", null);
        if (id != null) {
            return id;
        }
        Random random = new Random();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) {
                sb.append(':');
            }
            sb.append(String.format("%02X", random.nextInt(256)));
        }
        id = sb.toString();
        prefs.edit().putString("apDeviceId", id).apply();
        return id;
    }

    /* ---------------- AirPlayReceiver.Listener ---------------- */

    @Override
    public void onVideoConfig(int width, int height) {
        if (airplayVideo != null) {
            airplayVideo.setVideoSize(width, height);
        }
        layoutVideo();
    }

    @Override
    public void onNal(byte[] annexB) {
        if (!airplayMode) {
            return;
        }
        if (airplayVideo == null && surfaceReady) {
            airplayVideo = new VideoDecoder();
            airplayVideo.setSurface(surfaceView.getHolder().getSurface());
            airplayVideo.setVideoSize(1280, 720);
            airplayVideo.setFps(30);
            statusPanel.setVisibility(View.GONE);
            setState("画面开始解码");
        }
        if (airplayVideo != null) {
            airplayVideo.feed(annexB);
        }
    }

    @Override
    public void onAudio(byte[] pcm, int sampleRate, int channels) {
        if (!airplayMode) {
            return;
        }
        if (airplayAudio == null) {
            airplayAudio = new AudioPlayer();
        }
        airplayAudio.writeRaw(pcm, sampleRate, channels);
    }
    void setState(String s) {
        if (stateView != null) {
            stateView.setText(s);
        }
        Log.i(TAG, "state: " + s);
    }

    void log(String line) {
        Log.i(TAG, line);
        main.post(() -> {
            logLines.addLast(line);
            while (logLines.size() > 60) {
                logLines.removeFirst();
            }
            if (logView != null) {
                StringBuilder sb = new StringBuilder();
                for (String l : logLines) {
                    sb.append(l).append('\n');
                }
                logView.setText(sb.toString());
            }
        });
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(usbReceiver);
        } catch (Exception ignored) {
        }
        if (session != null) {
            session.stop();
            session = null;
        }
        stopAirplay();
        super.onDestroy();
    }
}
