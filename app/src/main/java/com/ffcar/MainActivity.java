package com.ffcar;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.ffcar.airplay.AirPlayReceiver;
import com.ffcar.core.DongleConfig;
import com.ffcar.core.Proto;
import com.ffcar.media.AudioPlayer;
import com.ffcar.media.VideoDecoder;
import com.ffcar.shell.ShellView;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Random;

/**
 * FFCar 主界面（三页，仿 DiPlay 的产品结构）：
 *
 *   首页   自检 + 「开始 CarPlay」
 *   会话   全屏 CarPlay 画面 + 浮动控制条
 *   设置   分辨率 / 帧率 / DPI / 夜间 / 麦克风 / 棒子模式
 *
 * 默认走**直连模式**：不插任何硬件，自己起 AirPlay 接收端，等 iPhone 连。
 * 棒子模式保留：插上 CarlinKit/AutoKit 就走 USB 协议。
 */
public class MainActivity extends Activity
        implements Session.Ui, AirPlayReceiver.Listener, ShellView.Host {

    private static final String TAG = "FFCar";
    static final String ACTION_USB_PERMISSION = "com.ffcar.USB_PERMISSION";

    private static final int PANE_HOME = 0;
    private static final int PANE_SESSION = 1;
    private static final int PANE_SETTINGS = 2;

    private FrameLayout root;
    private LinearLayout homePane;
    private FrameLayout sessionPane;
    private LinearLayout settingsPane;

    private FrameLayout videoLayer;
    private SurfaceView surfaceView;
    private TouchOverlay touchOverlay;
    private LinearLayout waitingCard;
    private LinearLayout controlBar;

    private TextView stateText;
    private TextView logView;
    private TextView[] lamps = new TextView[4];
    private TextView phoneText;

    private int pane = PANE_HOME;

    /** 液态玻璃外壳：壁纸 + 侧边栏 + 应用网格 + 抽屉动画 */
    private ShellView shell;
    /** 最近一次状态文案，外壳底部要显示 */
    private String lastState = "";

    Session session;
    private AirPlayReceiver airplay;
    private VideoDecoder airplayVideo;
    private AudioPlayer airplayAudio;
    private boolean directMode;

    private UsbManager usbManager;
    private PendingIntent permissionIntent;
    private DongleConfig config;
    private SharedPreferences prefs;

    boolean surfaceReady;
    private int videoW;
    private int videoH;
    private boolean nightMode;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Deque<String> logLines = new ArrayDeque<>();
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
        Intent permIntent = new Intent(ACTION_USB_PERMISSION).setPackage(getPackageName());
        permissionIntent = PendingIntent.getBroadcast(this, 0,
                permIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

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
        log("FFCar 1.2.0 · 直连模式（免棒子）");
        refreshLamps();
    }

    /* ==================== UI ==================== */

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF07070A);
        setContentView(root);

        buildHomePane();
        buildSessionPane();
        buildSettingsPane();

        root.addView(homePane);
        root.addView(sessionPane);
        root.addView(settingsPane);
        sessionPane.setVisibility(View.GONE);
        settingsPane.setVisibility(View.GONE);

        // 外壳放最上层：它自己决定什么时候遮住下面（SHELL 遮满 / CHROME 只画侧边栏 / OFF 全放行）
        shell = new ShellView(this, this);
        root.addView(shell, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        syncShell();
    }

    private void buildHomePane() {
        homePane = new LinearLayout(this);
        homePane.setOrientation(LinearLayout.VERTICAL);
        homePane.setPadding(dp(28), dp(22), dp(28), dp(18));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("FFCar");
        title.setTextColor(Color.WHITE);
        title.setTextSize(26);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        header.addView(title);

        TextView badge = new TextView(this);
        badge.setText("  免棒子");
        badge.setTextColor(0xFF7FD1AE);
        badge.setTextSize(11);
        header.addView(badge);

        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView ver = new TextView(this);
        ver.setText("v1.2.0");
        ver.setTextColor(0xFF5B5F66);
        ver.setTextSize(11);
        header.addView(ver);
        homePane.addView(header);

        TextView sub = new TextView(this);
        sub.setText("Android 车机上的 CarPlay 接收端 · iPhone 走 Wi-Fi 直连，不插任何硬件");
        sub.setTextColor(0xFF8A8F98);
        sub.setTextSize(12);
        sub.setPadding(0, dp(6), 0, dp(18));
        homePane.addView(sub);

        // 四个状态灯
        LinearLayout lampsRow = new LinearLayout(this);
        lampsRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] names = {"麦克风", "认证材料", "USB", "iPhone"};
        for (int i = 0; i < names.length; i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.setBackgroundResource(R.drawable.chip);
            cell.setPadding(dp(10), dp(6), dp(12), dp(6));

            TextView dot = new TextView(this);
            dot.setText("●");
            dot.setTextSize(9);
            dot.setTextColor(0xFF3A3D42);
            cell.addView(dot);
            lamps[i] = dot;

            TextView label = new TextView(this);
            label.setText("  " + names[i]);
            label.setTextColor(0xFFB9BDC4);
            label.setTextSize(11);
            cell.addView(label);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(8);
            lampsRow.addView(cell, lp);
        }
        homePane.addView(lampsRow);

        // 主卡
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.panel);
        card.setPadding(dp(22), dp(20), dp(22), dp(20));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        cardLp.topMargin = dp(18);
        homePane.addView(card, cardLp);

        TextView big = new TextView(this);
        big.setText("CarPlay");
        big.setTextColor(Color.WHITE);
        big.setTextSize(40);
        big.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        card.addView(big);

        stateText = new TextView(this);
        stateText.setText("就绪 · 点下面开始，iPhone 在「设置 → 通用 → CarPlay」里选 FFCar");
        stateText.setTextColor(0xFF9AA0A6);
        stateText.setTextSize(12);
        stateText.setPadding(0, dp(8), 0, dp(14));
        card.addView(stateText);

        TextView start = bigButton("开始 CarPlay", 0xFF7FD1AE);
        start.setOnClickListener(v -> startSession());
        card.addView(start, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        LinearLayout hint = new LinearLayout(this);
        hint.setOrientation(LinearLayout.VERTICAL);
        hint.setPadding(0, dp(14), 0, 0);
        card.addView(hint);
        String[] steps = {
                "1  车机开 Wi-Fi 热点（或与 iPhone 连同一个路由）",
                "2  iPhone 蓝牙与本机配对",
                "3  iPhone → 设置 → 通用 → CarPlay → 选「FFCar」",
        };
        for (String s : steps) {
            TextView t = new TextView(this);
            t.setText(s);
            t.setTextColor(0xFF6F747C);
            t.setTextSize(11);
            t.setPadding(0, dp(2), 0, dp(2));
            hint.addView(t);
        }

        // 底部工具条
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setPadding(0, dp(12), 0, 0);
        tools.addView(chip("设置", v -> showPane(PANE_SETTINGS)));
        tools.addView(chip("日志", v -> toggleLog()));
        tools.addView(chip("棒子模式", v -> startDongleFlow()));
        homePane.addView(tools);
    }

    private void buildSessionPane() {
        sessionPane = new FrameLayout(this);
        sessionPane.setBackgroundColor(Color.BLACK);

        videoLayer = new FrameLayout(this);
        sessionPane.addView(videoLayer, new FrameLayout.LayoutParams(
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

        waitingCard = buildWaitingCard();
        FrameLayout.LayoutParams wcLp = new FrameLayout.LayoutParams(dp(380), dp(300));
        wcLp.gravity = Gravity.CENTER;
        sessionPane.addView(waitingCard, wcLp);

        controlBar = buildControlBar();
        FrameLayout.LayoutParams cbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        cbLp.bottomMargin = dp(10);
        sessionPane.addView(controlBar, cbLp);

        logView = new TextView(this);
        logView.setTextColor(0xFF8A8F98);
        logView.setTextSize(9);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setPadding(dp(12), dp(12), dp(12), dp(12));
        logView.setVisibility(View.GONE);
        FrameLayout.LayoutParams lgLp = new FrameLayout.LayoutParams(dp(420), dp(220));
        lgLp.gravity = Gravity.TOP | Gravity.START;
        lgLp.topMargin = dp(10);
        lgLp.leftMargin = dp(10);
        sessionPane.addView(logView, lgLp);
    }

    private LinearLayout buildWaitingCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.panel);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));

        TextView t = new TextView(this);
        t.setText("等待 iPhone");
        t.setTextColor(Color.WHITE);
        t.setTextSize(18);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(t);

        phoneText = new TextView(this);
        phoneText.setText("设备名 FFCar · 端口 7000 · Bonjour 已广播");
        phoneText.setTextColor(0xFF8A8F98);
        phoneText.setTextSize(11);
        phoneText.setPadding(0, dp(6), 0, 0);
        card.addView(phoneText);

        TextView hint = new TextView(this);
        hint.setText("iPhone 连上来后这里会自动开始；若停在 FairPlay，说明缺认证材料。");
        hint.setTextColor(0xFF6F747C);
        hint.setTextSize(11);
        hint.setPadding(0, dp(10), 0, dp(10));
        card.addView(hint);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(chip("返回首页", v -> showPane(PANE_HOME)));
        row.addView(chip("停止", v -> stopSession()));
        card.addView(row);
        return card;
    }

    private LinearLayout buildControlBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundResource(R.drawable.panel);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));
        bar.addView(chip("主页", v -> command(Proto.CMD_HOME)));
        bar.addView(chip("Siri", v -> command(Proto.CMD_SIRI)));
        bar.addView(chip("返回", v -> command(Proto.CMD_BACK)));
        bar.addView(chip("播放", v -> command(Proto.CMD_PLAY_OR_PAUSE)));
        bar.addView(chip("夜间", v -> toggleNight()));
        bar.addView(chip("退出", v -> stopSession()));
        return bar;
    }

    private void buildSettingsPane() {
        settingsPane = new LinearLayout(this);
        settingsPane.setOrientation(LinearLayout.VERTICAL);
        settingsPane.setPadding(dp(28), dp(22), dp(28), dp(18));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("设置");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        header.addView(title);
        View sp = new View(this);
        header.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        header.addView(chip("返回", v -> showPane(PANE_HOME)));
        settingsPane.addView(header);

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(14), 0, 0);
        scroll.addView(box);
        settingsPane.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final EditText w = field(box, "画面宽度", String.valueOf(config.width));
        final EditText h = field(box, "画面高度", String.valueOf(config.height));
        final EditText fps = field(box, "帧率", String.valueOf(config.fps));
        final EditText dpi = field(box, "DPI", String.valueOf(config.dpi));

        final Switch night = toggle(box, "夜间模式", config.nightMode);
        final Switch boxMic = toggle(box, "用棒子麦克风", config.micFromBox);

        TextView save = bigButton("保存", 0xFF7FD1AE);
        save.setOnClickListener(v -> {
            config.width = parseInt(w, config.width);
            config.height = parseInt(h, config.height);
            config.fps = parseInt(fps, config.fps);
            config.dpi = parseInt(dpi, config.dpi);
            config.nightMode = night.isChecked();
            config.micFromBox = boxMic.isChecked();
            config.sanitize();
            saveConfig();
            toast("已保存");
            showPane(PANE_HOME);
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        slp.topMargin = dp(16);
        box.addView(save, slp);

        TextView about = new TextView(this);
        about.setText("\nFFCar 不附带任何 Apple 认证材料。没有材料时，直连模式会在 FairPlay 认证阶段停下——"
                + "这是 Apple 的 MFi/FairPlay 决定的，不是软件能绕过的。\n");
        about.setTextColor(0xFF5B5F66);
        about.setTextSize(11);
        box.addView(about);
    }

    private EditText field(LinearLayout parent, String label, String value) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(0xFF6F747C);
        t.setTextSize(11);
        t.setPadding(0, dp(8), 0, 0);
        parent.addView(t);
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextSize(15);
        e.setTextColor(Color.WHITE);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        parent.addView(e);
        return e;
    }

    private Switch toggle(LinearLayout parent, String label, boolean value) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(13);
        s.setTextColor(0xFFD5D8DD);
        s.setChecked(value);
        s.setPadding(0, dp(8), 0, dp(8));
        parent.addView(s);
        return s;
    }

    private TextView bigButton(String label, int accent) {
        TextView v = new TextView(this);
        v.setText(label);
        v.setTextColor(0xFF06110D);
        v.setTextSize(15);
        v.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(accent);
        bg.setCornerRadius(dp(16));
        v.setBackground(bg);
        return v;
    }

    private TextView chip(String label, View.OnClickListener l) {
        TextView v = new TextView(this);
        v.setText(label);
        v.setTextColor(Color.WHITE);
        v.setTextSize(12);
        v.setGravity(Gravity.CENTER);
        v.setBackgroundResource(R.drawable.chip);
        v.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(7);
        v.setLayoutParams(lp);
        v.setOnClickListener(l);
        return v;
    }

    private void showPane(int which) {
        pane = which;
        homePane.setVisibility(which == PANE_HOME ? View.VISIBLE : View.GONE);
        sessionPane.setVisibility(which == PANE_SESSION ? View.VISIBLE : View.GONE);
        settingsPane.setVisibility(which == PANE_SETTINGS ? View.VISIBLE : View.GONE);
        syncShell();
    }

    /**
     * 让玻璃外壳跟着当前 pane 切换形态。
     *   SESSION  → 只留侧边栏（底下的 SurfaceView 是 CarPlay 画面）
     *   SETTINGS → 整个外壳让开，露出原工程的设置页
     *   HOME     → 铺满，外壳就是主页
     */
    private void syncShell() {
        if (shell == null) return;
        if (pane == PANE_SESSION) {
            shell.setMode(ShellView.MODE_CHROME);
        } else if (pane == PANE_SETTINGS) {
            shell.setMode(ShellView.MODE_OFF);
        } else {
            shell.setMode(ShellView.MODE_SHELL);
        }
    }

    /* ==================== 玻璃外壳回调 ==================== */

    @Override
    public void onCarPlay() {
        if (pane == PANE_SESSION) return;
        startSession();
        syncShell();
    }

    @Override
    public void onStop() {
        stopSession();
    }

    @Override
    public void onSettings() {
        showPane(PANE_SETTINGS);
    }

    @Override
    public void onDongle() {
        startDongleFlow();
        syncShell();
    }

    @Override
    public String statusText() {
        if (pane == PANE_SESSION) {
            return lastState != null && lastState.length() > 0 ? lastState : "CarPlay 会话中";
        }
        return "未连接 · 点 CarPlay 开始";
    }

    @Override
    public boolean sessionActive() {
        return pane == PANE_SESSION;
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

    /* ==================== 会话 ==================== */

    /**
     * DiPlay v0.2.22 的真实身份：applicationId 是 com.shihab.diplay，
     * 但入口 Activity 在 com.shilapi.xcertplay 包里 —— 只按包名查是查不到的。
     */
    private static final String[][] ENGINES = {
            {"com.shihab.diplay", "com.shilapi.xcertplay.DiPlayActivity"},
            {"com.shihab.diplay", null},
            {"com.shilapi.xcertplay", "com.shilapi.xcertplay.DiPlayActivity"},
            {"com.shilapi.xcertplay", null},
    };

    private boolean launchEngine() {
        for (String[] engine : ENGINES) {
            try {
                Intent intent;
                if (engine[1] != null) {
                    intent = new Intent();
                    intent.setComponent(new android.content.ComponentName(engine[0], engine[1]));
                } else {
                    intent = getPackageManager().getLaunchIntentForPackage(engine[0]);
                }
                if (intent == null) {
                    continue;
                }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                log("已拉起 DiPlay 引擎：" + engine[0]);
                return true;
            } catch (Exception ignored) {
            }
        }
        log("未装 DiPlay 引擎（com.shihab.diplay），走内置直连骨架");
        return false;
    }

    /** 直连：优先交给 DiPlay 引擎；没装才用内置 AirPlay 骨架。 */
    private void startSession() {
        if (directMode) {
            showPane(PANE_SESSION);
            return;
        }
        if (launchEngine()) {
            setState("已交给 DiPlay 引擎（无需棒子）");
            return;
        }
        if (session != null) {
            session.stop();
            session = null;
        }
        airplay = new AirPlayReceiver(this, this, deviceId(), "FFCar");
        directMode = true;
        showPane(PANE_SESSION);
        waitingCard.setVisibility(View.VISIBLE);
        airplay.start(7000);
        refreshLamps();
    }

    private void startDongleFlow() {
        if (directMode) {
            stopSession();
        }
        showPane(PANE_SESSION);
        waitingCard.setVisibility(View.VISIBLE);
        scanForDongle();
    }

    private void stopSession() {
        if (airplay != null) {
            airplay.stop();
            airplay = null;
        }
        directMode = false;
        if (airplayVideo != null) {
            airplayVideo.shutdown();
            airplayVideo = null;
        }
        if (airplayAudio != null) {
            airplayAudio.release();
        }
        if (session != null) {
            session.stop();
            session = null;
        }
        showPane(PANE_HOME);
        refreshLamps();
    }

    private void command(int cmd) {
        if (session == null) {
            toast("棒子模式才有这个键");
            return;
        }
        session.command(cmd);
    }

    private void toggleNight() {
        nightMode = !nightMode;
        config.nightMode = nightMode;
        saveConfig();
        command(nightMode ? Proto.CMD_NIGHT_ON : Proto.CMD_NIGHT_OFF);
        toast(nightMode ? "夜间模式开" : "夜间模式关");
    }

    /* ==================== 权限 / 状态灯 ==================== */

    private void refreshLamps() {
        boolean mic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        boolean auth = airplay != null && airplay.hasAuthMaterial();
        boolean usb = usbManager != null && !usbManager.getDeviceList().isEmpty();
        boolean phone = session != null || (directMode && videoW > 0);
        setLamp(0, mic);
        setLamp(1, auth);
        setLamp(2, usb);
        setLamp(3, phone);
    }

    private void setLamp(int index, boolean on) {
        if (lamps[index] == null) {
            return;
        }
        lamps[index].setTextColor(on ? 0xFF7FD1AE : 0xFF3A3D42);
    }

    private void requestMicIfNeeded() {
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 1001);
        }
    }

    /* ==================== 棒子模式 ==================== */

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

    void scanForDongle() {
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
        setState("没找到棒子 · 也可以直接用免棒子模式（返回首页点「开始 CarPlay」）");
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
            directMode = false;
            log("会话已发起 " + config.width + "x" + config.height + "@" + config.fps);
        } else {
            setState("打开失败：USB 被别的车机 App 占着？");
        }
        refreshLamps();
    }

    void teardown(String reason) {
        if (session != null) {
            session.stop();
            session = null;
        }
        setState(reason);
        refreshLamps();
    }

    /* ==================== 回调 ==================== */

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
        waitingCard.setVisibility(View.GONE);
        layoutVideo();
    }

    @Override
    public void onPhoneConnected(String phone) {
        if (phoneText != null) {
            phoneText.setText("手机：" + phone);
        }
        refreshLamps();
    }

    @Override
    public void onSessionEnd(String reason) {
        setState(reason);
        waitingCard.setVisibility(View.VISIBLE);
        refreshLamps();
    }

    @Override
    public void onVideoConfig(int width, int height) {
        videoW = width;
        videoH = height;
        if (airplayVideo != null) {
            airplayVideo.setVideoSize(width, height);
        }
        layoutVideo();
    }

    @Override
    public void onNal(byte[] annexB) {
        if (airplayVideo == null && surfaceReady) {
            waitingCard.setVisibility(View.GONE);
            airplayVideo = new VideoDecoder();
            airplayVideo.setSurface(surfaceView.getHolder().getSurface());
            airplayVideo.setVideoSize(1280, 720);
            airplayVideo.setFps(30);
        }
        if (airplayVideo != null) {
            airplayVideo.feed(annexB);
        }
    }

    @Override
    public void onAudio(byte[] pcm, int sampleRate, int channels) {
        if (airplayAudio == null) {
            airplayAudio = new AudioPlayer();
        }
        airplayAudio.writeRaw(pcm, sampleRate, channels);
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
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    Math.round(videoW * scale), Math.round(videoH * scale));
            lp.gravity = Gravity.CENTER;
            videoLayer.setLayoutParams(lp);
        });
    }

    /* ==================== 杂项 ==================== */

    void setState(String s) {
        lastState = s;
        if (stateText != null) {
            stateText.setText(s);
        }
        if (shell != null) shell.invalidate();
        Log.i(TAG, "state: " + s);
    }

    void log(String line) {
        Log.i(TAG, line);
        main.post(() -> {
            logLines.addLast(line);
            while (logLines.size() > 80) {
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

    private void toggleLog() {
        if (logView == null) {
            return;
        }
        boolean show = logView.getVisibility() != View.VISIBLE;
        logView.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            showPane(PANE_SESSION);
        }
    }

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

    private DongleConfig loadConfig() {
        DongleConfig c = new DongleConfig();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        c.width = Math.min(Math.max(dm.widthPixels, dm.heightPixels), 1920);
        c.height = Math.min(Math.min(dm.widthPixels, dm.heightPixels), 1080);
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

    private static int parseInt(EditText e, int fallback) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (Exception ex) {
            return fallback;
        }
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
        stopSession();
        super.onDestroy();
    }
}
