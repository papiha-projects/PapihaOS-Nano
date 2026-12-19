package com.papihaos.nano;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.Animation;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.TranslateAnimation;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final String PREFS_NAME = "papihaos_nano_prefs";
    private static final String KEY_TILES = "nano_tiles_v4";

    private static final String DEFAULT_TILES =
            "sys_phone|ТЕЛЕФОН\n" +
                    "sys_sms|СООБЩЕНИЯ\n" +
                    "sys_apps|ПРИЛОЖЕНИЯ\n" +
                    "sys_market|ODDMARKET\n" +
                    "sys_settings|НАСТРОЙКИ\n" +
                    "sys_clock|ЧАСЫ\n" +
                    "sys_camera|КАМЕРА\n" +
                    "sys_gallery|ГАЛЕРЕЯ\n" +
                    "sys_recorder|ДИКТОФОН\n" +
                    "sys_player|ПЛЕЕР\n" +
                    "sys_files|ФАЙЛЫ\n" +
                    "sys_calc|КАЛЬКУЛЯТОР\n" +
                    "sys_cal|КАЛЕНДАРЬ\n" +
                    "sys_notes|ЗАМЕТКИ";

    private interface NanoInputListener {
        void onSubmit(String text);
    }

    private NanoTheme theme;
    private NanoLockScreen lockScreen;
    private NanoBuiltInApps builtInApps;
    private NanoClock nanoClock;
    private NanoSetup setupWizard;
    private SharedPreferences prefs;

    private FrameLayout rootContainer;
    private LinearLayout homeLayout;
    private TextView trayClockView;
    private TextView pageIndicatorView;
    private FrameLayout pageHost;

    private View lockOverlayView = null;
    private View setupOverlayView = null;
    private View shadeView = null;
    private View activeSubScreen = null;
    private View alarmOverlayView = null;
    private NanoBuiltInApps.NanoKeyboard activeSubKeyboard = null;
    private Dialog activeMainDialog = null;

    private final List<TileItem> tiles = new ArrayList<TileItem>();
    private String lastLoadedTilesRaw = "";
    private int currentPage = 0;
    private boolean editMode = false;

    private float swipeStartX = 0f;
    private float swipeStartY = 0f;
    private int swipeMode = 0; // 0 = нет, 1 = страницы, 2 = шторка

    private MediaPlayer activePlayer = null;

    private final Handler uiHandler = new Handler();
    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            updateTrayStatus();
            checkAndHandleClockTrigger(null);
            uiHandler.postDelayed(this, 10000);
        }
    };

    private final BroadcastReceiver screenOffReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                showLockScreen();
            }
        }
    };

    private static class TileItem {
        String id;
        String label;

        TileItem(String id, String label) {
            this.id = id;
            this.label = label;
        }
    }

    // Векторные монохромные иконки на Canvas (чётко на Android 2.3.5)
    private static class TileIconView extends View {
        private final String tileId;
        private final int color;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();

        TileIconView(Context ctx, String tileId, int color) {
            super(ctx);
            this.tileId = tileId;
            this.color = color;
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float s = Math.min(w, h);
            float cx = w / 2f;
            float cy = h / 2f;
            float stroke = Math.max(2f, s * 0.085f);

            paint.setColor(color);
            paint.setStrokeWidth(stroke);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);

            float p = s * 0.16f;
            float left = cx - s / 2f + p;
            float top = cy - s / 2f + p;
            float right = cx + s / 2f - p;
            float bottom = cy + s / 2f - p;

            if ("sys_phone".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                rect.set(left + s * 0.12f, top, right - s * 0.12f, bottom);
                c.drawRoundRect(rect, s * 0.08f, s * 0.08f, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, bottom - s * 0.11f, stroke * 0.65f, paint);
                paint.setStyle(Paint.Style.STROKE);
                c.drawLine(left + s * 0.22f, top + s * 0.16f, right - s * 0.22f, top + s * 0.16f, paint);
            } else if ("sys_sms".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                float bubbleBottom = bottom - s * 0.14f;
                rect.set(left, top + s * 0.04f, right, bubbleBottom);
                c.drawRoundRect(rect, s * 0.1f, s * 0.1f, paint);
                path.reset();
                path.moveTo(left + s * 0.16f, bubbleBottom);
                path.lineTo(left + s * 0.12f, bottom);
                path.lineTo(left + s * 0.34f, bubbleBottom);
                c.drawPath(path, paint);
                c.drawLine(left + s * 0.14f, top + s * 0.23f, right - s * 0.14f, top + s * 0.23f, paint);
                c.drawLine(left + s * 0.14f, top + s * 0.37f, right - s * 0.26f, top + s * 0.37f, paint);
            } else if ("sys_apps".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                float gap = s * 0.1f;
                float box = (right - left - gap) / 2f;
                rect.set(left, top, left + box, top + box);
                c.drawRoundRect(rect, s * 0.05f, s * 0.05f, paint);
                rect.set(left + box + gap, top, right, top + box);
                c.drawRoundRect(rect, s * 0.05f, s * 0.05f, paint);
                rect.set(left, top + box + gap, left + box, bottom);
                c.drawRoundRect(rect, s * 0.05f, s * 0.05f, paint);
                paint.setStyle(Paint.Style.FILL);
                rect.set(left + box + gap, top + box + gap, right, bottom);
                c.drawRoundRect(rect, s * 0.05f, s * 0.05f, paint);
            } else if ("sys_market".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                float bagTop = top + s * 0.22f;
                rect.set(left + s * 0.04f, bagTop, right - s * 0.04f, bottom);
                c.drawRoundRect(rect, s * 0.07f, s * 0.07f, paint);
                rect.set(cx - s * 0.16f, top, cx + s * 0.16f, bagTop + s * 0.18f);
                c.drawArc(rect, 180f, 180f, false, paint);
            } else if ("sys_settings".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                float y1 = top + s * 0.12f;
                float y2 = cy;
                float y3 = bottom - s * 0.12f;
                c.drawLine(left, y1, right, y1, paint);
                c.drawLine(left, y2, right, y2, paint);
                c.drawLine(left, y3, right, y3, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(left + (right - left) * 0.30f, y1, stroke * 1.15f, paint);
                c.drawCircle(left + (right - left) * 0.72f, y2, stroke * 1.15f, paint);
                c.drawCircle(left + (right - left) * 0.42f, y3, stroke * 1.15f, paint);
            } else if ("sys_clock".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                float r = Math.min(right - left, bottom - top) / 2f;
                c.drawCircle(cx, cy, r, paint);
                c.drawLine(cx, cy, cx, cy - r * 0.56f, paint);
                c.drawLine(cx, cy, cx + r * 0.42f, cy + r * 0.16f, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, stroke * 0.65f, paint);
            } else if ("sys_camera".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                float bodyTop = top + s * 0.14f;
                rect.set(left, bodyTop, right, bottom - s * 0.04f);
                c.drawRoundRect(rect, s * 0.08f, s * 0.08f, paint);
                c.drawLine(cx - s * 0.12f, top + s * 0.04f, cx + s * 0.12f, top + s * 0.04f, paint);
                c.drawCircle(cx, (bodyTop + bottom - s * 0.04f) / 2f, s * 0.15f, paint);
            } else if ("sys_gallery".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                rect.set(left, top + s * 0.04f, right, bottom - s * 0.04f);
                c.drawRoundRect(rect, s * 0.06f, s * 0.06f, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(left + s * 0.18f, top + s * 0.22f, stroke * 0.8f, paint);
                paint.setStyle(Paint.Style.STROKE);
                path.reset();
                path.moveTo(left + s * 0.06f, bottom - s * 0.1f);
                path.lineTo(left + s * 0.28f, cy + s * 0.02f);
                path.lineTo(cx, bottom - s * 0.16f);
                path.lineTo(right - s * 0.22f, cy - s * 0.04f);
                path.lineTo(right - s * 0.06f, bottom - s * 0.1f);
                c.drawPath(path, paint);
            } else if ("sys_recorder".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                rect.set(cx - s * 0.12f, top, cx + s * 0.12f, cy + s * 0.1f);
                c.drawRoundRect(rect, s * 0.12f, s * 0.12f, paint);
                rect.set(cx - s * 0.24f, cy - s * 0.16f, cx + s * 0.24f, cy + s * 0.22f);
                c.drawArc(rect, 0f, 180f, false, paint);
                c.drawLine(cx, cy + s * 0.22f, cx, bottom, paint);
                c.drawLine(cx - s * 0.16f, bottom, cx + s * 0.16f, bottom, paint);
            } else if ("sys_player".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                float r = s * 0.1f;
                c.drawLine(left + s * 0.2f, bottom - s * 0.12f, left + s * 0.2f, top + s * 0.1f, paint);
                c.drawLine(right - s * 0.06f, bottom - s * 0.2f, right - s * 0.06f, top + s * 0.02f, paint);
                c.drawLine(left + s * 0.2f, top + s * 0.1f, right - s * 0.06f, top + s * 0.02f, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(left + s * 0.11f, bottom - s * 0.1f, r, paint);
                c.drawCircle(right - s * 0.15f, bottom - s * 0.18f, r, paint);
            } else if ("sys_files".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                path.reset();
                path.moveTo(left, top + s * 0.08f);
                path.lineTo(left + s * 0.28f, top + s * 0.08f);
                path.lineTo(left + s * 0.36f, top + s * 0.18f);
                path.lineTo(right, top + s * 0.18f);
                path.lineTo(right, bottom - s * 0.04f);
                path.lineTo(left, bottom - s * 0.04f);
                path.close();
                c.drawPath(path, paint);
            } else if ("sys_calc".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                rect.set(left, top, right, bottom);
                c.drawRoundRect(rect, s * 0.08f, s * 0.08f, paint);
                c.drawLine(cx, top + s * 0.08f, cx, bottom - s * 0.08f, paint);
                c.drawLine(left + s * 0.08f, cy, right - s * 0.08f, cy, paint);
                float q = s * 0.07f;
                c.drawLine(cx - s * 0.17f - q, cy - s * 0.17f, cx - s * 0.17f + q, cy - s * 0.17f, paint);
                c.drawLine(cx - s * 0.17f, cy - s * 0.17f - q, cx - s * 0.17f, cy - s * 0.17f + q, paint);
                c.drawLine(cx + s * 0.17f - q, cy - s * 0.17f, cx + s * 0.17f + q, cy - s * 0.17f, paint);
                c.drawLine(cx - s * 0.17f - q, cy + s * 0.17f - q, cx - s * 0.17f + q, cy + s * 0.17f + q, paint);
                c.drawLine(cx - s * 0.17f + q, cy + s * 0.17f - q, cx - s * 0.17f - q, cy + s * 0.17f + q, paint);
                c.drawLine(cx + s * 0.17f - q, cy + s * 0.13f, cx + s * 0.17f + q, cy + s * 0.13f, paint);
                c.drawLine(cx + s * 0.17f - q, cy + s * 0.21f, cx + s * 0.17f + q, cy + s * 0.21f, paint);
            } else if ("sys_cal".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                rect.set(left, top + s * 0.1f, right, bottom);
                c.drawRoundRect(rect, s * 0.07f, s * 0.07f, paint);
                c.drawLine(left, top + s * 0.28f, right, top + s * 0.28f, paint);
                c.drawLine(left + s * 0.2f, top, left + s * 0.2f, top + s * 0.16f, paint);
                c.drawLine(right - s * 0.2f, top, right - s * 0.2f, top + s * 0.16f, paint);
                paint.setStyle(Paint.Style.FILL);
                for (int r = 0; r < 2; r++) {
                    for (int col = 0; col < 3; col++) {
                        float dx = left + s * (0.16f + col * 0.18f);
                        float dy = top + s * (0.43f + r * 0.15f);
                        c.drawCircle(dx, dy, stroke * 0.55f, paint);
                    }
                }
            } else if ("sys_notes".equals(tileId)) {
                paint.setStyle(Paint.Style.STROKE);
                rect.set(left + s * 0.06f, top, right - s * 0.06f, bottom);
                c.drawRoundRect(rect, s * 0.06f, s * 0.06f, paint);
                c.drawLine(left + s * 0.18f, top + s * 0.22f, right - s * 0.18f, top + s * 0.22f, paint);
                c.drawLine(left + s * 0.18f, cy, right - s * 0.18f, cy, paint);
                c.drawLine(left + s * 0.18f, bottom - s * 0.2f, right - s * 0.28f, bottom - s * 0.2f, paint);
            } else {
                // Иконка Play — для NotPipe и сторонних приложений
                paint.setStyle(Paint.Style.STROKE);
                rect.set(left + s * 0.04f, top + s * 0.04f, right - s * 0.04f, bottom - s * 0.04f);
                c.drawRoundRect(rect, s * 0.14f, s * 0.14f, paint);
                path.reset();
                path.moveTo(cx - s * 0.1f, cy - s * 0.14f);
                path.lineTo(cx + s * 0.16f, cy);
                path.lineTo(cx - s * 0.1f, cy + s * 0.14f);
                path.close();
                paint.setStyle(Paint.Style.FILL);
                c.drawPath(path, paint);
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        theme = new NanoTheme(this);
        lockScreen = new NanoLockScreen(this, theme);
        builtInApps = new NanoBuiltInApps(this, theme);
        nanoClock = new NanoClock(this, theme);
        setupWizard = new NanoSetup(this, theme, lockScreen, builtInApps);

        // Убираем FLAG_SHOW_WHEN_LOCKED и отключаем системный экран блокировки Android
        lockScreen.applyWindowFlags(this);
        lockScreen.disableSystemKeyguard();

        rootContainer = new FrameLayout(this);
        rootContainer.setBackgroundColor(theme.bgColor);
        setContentView(rootContainer);

        loadTiles();
        buildHomeLayout();
        rootContainer.addView(homeLayout);

        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenOffReceiver, filter);

        uiHandler.post(clockTicker);

        if (!NanoSetup.isSetupDone(this)) {
            showSetupWizard();
        } else {
            showLockScreen();
        }

        // Проверяем сработавший будильник/таймер и перепланируем остальные
        checkAndHandleClockTrigger(getIntent());
        nanoClock.rescheduleAllAlarms();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        checkAndHandleClockTrigger(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        if (lockScreen != null) {
            lockScreen.applyWindowFlags(this);
            lockScreen.disableSystemKeyguard();
        }
        if (setupWizard != null && setupOverlayView != null) {
            setupWizard.onHostResume();
        } else if (prefs != null) {
            String currentRaw = prefs.getString(KEY_TILES, DEFAULT_TILES);
            if (!currentRaw.equals(lastLoadedTilesRaw)) {
                loadTiles();
                renderCurrentPage(0);
            }
        }
        checkAndHandleClockTrigger(getIntent());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacksAndMessages(null);
        dismissActiveMainDialog();
        try {
            unregisterReceiver(screenOffReceiver);
        } catch (Exception ignored) {
        }
        if (setupWizard != null) {
            setupWizard.cleanup();
        }
        if (builtInApps != null) {
            builtInApps.cleanup();
        }
        if (nanoClock != null) {
            nanoClock.cleanupAll();
        }
        stopAudio();
        if (lockScreen != null) {
            lockScreen.reenableSystemKeyguard();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().setFlags(
                    WindowManager.LayoutParams.FLAG_FULLSCREEN,
                    WindowManager.LayoutParams.FLAG_FULLSCREEN
            );
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (alarmOverlayView == null && lockOverlayView == null && setupOverlayView == null
                && shadeView == null && activeSubScreen == null) {
            int action = ev.getAction();
            if (action == MotionEvent.ACTION_DOWN) {
                swipeStartX = ev.getX();
                swipeStartY = ev.getY();
                swipeMode = 0;
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dx = ev.getX() - swipeStartX;
                float dy = ev.getY() - swipeStartY;
                if (swipeMode == 0) {
                    if (Math.abs(dx) > theme.dp(this, 32) && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                        swipeMode = 1;
                        MotionEvent cancel = MotionEvent.obtain(ev);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                    } else if (dy > theme.dp(this, 36) && Math.abs(dy) > Math.abs(dx) * 1.4f) {
                        swipeMode = 2;
                        MotionEvent cancel = MotionEvent.obtain(ev);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                    }
                }
            } else if (action == MotionEvent.ACTION_UP) {
                if (swipeMode == 1) {
                    float dx = ev.getX() - swipeStartX;
                    int totalPages = Math.max(1, (int) Math.ceil(tiles.size() / 6.0));
                    if (dx < -theme.dp(this, 35) && currentPage < totalPages - 1) {
                        currentPage++;
                        renderCurrentPage(1);
                    } else if (dx > theme.dp(this, 35) && currentPage > 0) {
                        currentPage--;
                        renderCurrentPage(-1);
                    }
                    swipeMode = 0;
                    return true;
                } else if (swipeMode == 2) {
                    float dy = ev.getY() - swipeStartY;
                    if (dy > theme.dp(this, 45)) {
                        openShade();
                    }
                    swipeMode = 0;
                    return true;
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (alarmOverlayView != null) {
                return true;
            }
            if (activeMainDialog != null && activeMainDialog.isShowing()) {
                activeMainDialog.dismiss();
                return true;
            }
            if (lockOverlayView != null) {
                return true;
            }
            if (setupOverlayView != null) {
                if (setupWizard != null) setupWizard.handleBack();
                return true;
            }
            if (shadeView != null) {
                closeShade();
                return true;
            }
            if (activeSubScreen != null) {
                if (nanoClock != null && nanoClock.handleBack()) {
                    return true;
                }
                if (activeSubKeyboard != null && activeSubKeyboard.isVisible()) {
                    activeSubKeyboard.hide();
                    return true;
                }
                if (builtInApps != null && builtInApps.hideKeyboardIfVisible()) {
                    return true;
                }
                closeSubScreen();
                return true;
            }
            if (editMode) {
                editMode = false;
                renderCurrentPage(0);
                return true;
            }
            if (currentPage != 0) {
                currentPage = 0;
                renderCurrentPage(-1);
                return true;
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (alarmOverlayView == null && lockOverlayView == null && setupOverlayView == null) {
                if (shadeView == null) openShade();
                else closeShade();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void checkAndHandleClockTrigger(Intent intent) {
        if (nanoClock == null) return;
        NanoClock.TriggerEvent ev = null;
        if (intent != null) {
            ev = nanoClock.consumeTriggerIntent(intent);
        }
        if (ev == null) {
            ev = nanoClock.checkDueTriggers();
        }
        if (ev != null) {
            showAlarmAlert(ev);
        }
    }

    private void showAlarmAlert(NanoClock.TriggerEvent ev) {
        if (ev == null || nanoClock == null || rootContainer == null) return;
        if (alarmOverlayView != null) {
            rootContainer.removeView(alarmOverlayView);
            alarmOverlayView = null;
        }
        dismissActiveMainDialog();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        alarmOverlayView = nanoClock.buildAlarmAlertView(ev, new Runnable() {
            @Override
            public void run() {
                closeAlarmAlert();
            }
        });
        rootContainer.addView(alarmOverlayView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        alarmOverlayView.bringToFront();
    }

    private void closeAlarmAlert() {
        if (alarmOverlayView != null && rootContainer != null) {
            rootContainer.removeView(alarmOverlayView);
            alarmOverlayView = null;
        }
        if (nanoClock != null) {
            nanoClock.stopRinging();
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void dismissActiveMainDialog() {
        if (activeMainDialog != null) {
            try {
                if (activeMainDialog.isShowing()) activeMainDialog.dismiss();
            } catch (Exception ignored) {
            }
            activeMainDialog = null;
        }
    }

    private int getHintColor() {
        return Color.argb(145, Color.red(theme.fgColor), Color.green(theme.fgColor), Color.blue(theme.fgColor));
    }

    // Полноэкранный диалог ввода текста со встроенной клавиатурой Nano (без вызова стоковой)
    private void showNanoInputDialog(String titleText,
                                     String hintText,
                                     String initialText,
                                     final NanoInputListener onSubmit) {
        dismissActiveMainDialog();
        final NanoBuiltInApps.NanoKeyboard[] kbRef = new NanoBuiltInApps.NanoKeyboard[1];
        final Dialog dialog = new Dialog(this) {
            @Override
            public void onBackPressed() {
                if (kbRef[0] != null && kbRef[0].isVisible()) {
                    kbRef[0].hide();
                    return;
                }
                super.onBackPressed();
            }
        };
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(theme.bgColor));
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                if (activeMainDialog == dialog) {
                    activeMainDialog = null;
                }
            }
        });
        activeMainDialog = dialog;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 6));

        TextView cancelBtn = theme.button(this, "< ОТМЕНА", false);
        cancelBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        cancelBtn.setPadding(theme.dp(this, 8), theme.dp(this, 6), theme.dp(this, 8), theme.dp(this, 6));
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = theme.dp(this, 8);
        title.setLayoutParams(tlp);

        top.addView(cancelBtn);
        top.addView(title);
        root.addView(top);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 8));

        final EditText input = new EditText(this);
        input.setHint(hintText);
        input.setTextColor(theme.fgColor);
        input.setHintTextColor(getHintColor());
        input.setBackgroundDrawable(theme.card(this, false));
        input.setPadding(theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.bottomMargin = theme.dp(this, 10);
        input.setLayoutParams(ilp);
        form.addView(input);

        final Runnable confirmAction = new Runnable() {
            @Override
            public void run() {
                String value = (input.getText() != null) ? input.getText().toString() : "";
                dialog.dismiss();
                if (onSubmit != null) onSubmit.onSubmit(value);
            }
        };

        TextView okBtn = theme.button(this, "СОХРАНИТЬ", true);
        okBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmAction.run();
            }
        });
        form.addView(okBtn);

        scroll.addView(form);
        root.addView(scroll);

        final NanoBuiltInApps.NanoKeyboard kb = new NanoBuiltInApps.NanoKeyboard(this, theme);
        kbRef[0] = kb;
        kb.setOnOkListener(confirmAction);
        NanoBuiltInApps.suppressStockKeyboard(this, input, initialText, false, false, new Runnable() {
            @Override
            public void run() {
                kb.attachTarget(input, NanoBuiltInApps.NanoKeyboard.MODE_RU);
                kb.show();
            }
        });

        root.addView(kb.getView());
        kb.attachTarget(input, NanoBuiltInApps.NanoKeyboard.MODE_RU);

        dialog.setContentView(root);
        if (win != null) {
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.show();
    }

    private void buildHomeLayout() {
        homeLayout = new LinearLayout(this);
        homeLayout.setOrientation(LinearLayout.VERTICAL);
        homeLayout.setBackgroundColor(theme.bgColor);
        homeLayout.setPadding(theme.dp(this, 8), theme.dp(this, 6), theme.dp(this, 8), theme.dp(this, 6));
        homeLayout.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout topTray = new LinearLayout(this);
        topTray.setOrientation(LinearLayout.HORIZONTAL);
        topTray.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = theme.dp(this, 6);
        topTray.setLayoutParams(tlp);

        trayClockView = new TextView(this);
        trayClockView.setTextColor(theme.fgColor);
        trayClockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        trayClockView.setTypeface(Typeface.DEFAULT_BOLD);
        trayClockView.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        trayClockView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openShade();
            }
        });

        TextView shadeBtn = theme.button(this, "≡", false);
        shadeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        shadeBtn.setPadding(theme.dp(this, 10), theme.dp(this, 4), theme.dp(this, 10), theme.dp(this, 4));
        shadeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openShade();
            }
        });

        topTray.addView(trayClockView);
        topTray.addView(shadeBtn);
        homeLayout.addView(topTray);

        pageHost = new FrameLayout(this);
        pageHost.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        homeLayout.addView(pageHost);

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = theme.dp(this, 6);
        bottomBar.setLayoutParams(blp);

        pageIndicatorView = new TextView(this);
        pageIndicatorView.setTextColor(theme.fgColor);
        pageIndicatorView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        pageIndicatorView.setTypeface(Typeface.DEFAULT_BOLD);
        pageIndicatorView.setPadding(theme.dp(this, 2), theme.dp(this, 4), theme.dp(this, 2), theme.dp(this, 4));
        pageIndicatorView.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pageIndicatorView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int totalPages = Math.max(1, (int) Math.ceil(tiles.size() / 6.0));
                if (totalPages > 1) {
                    currentPage = (currentPage + 1) % totalPages;
                    renderCurrentPage(1);
                }
            }
        });

        TextView addTileBtn = theme.button(this, "+ ПЛИТКА", false);
        addTileBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        addTileBtn.setPadding(theme.dp(this, 8), theme.dp(this, 5), theme.dp(this, 8), theme.dp(this, 5));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.rightMargin = theme.dp(this, 6);
        addTileBtn.setLayoutParams(alp);
        addTileBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddTileDialog();
            }
        });

        TextView editToggleBtn = theme.button(this, "РЕД.", editMode);
        editToggleBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        editToggleBtn.setPadding(theme.dp(this, 8), theme.dp(this, 5), theme.dp(this, 8), theme.dp(this, 5));
        editToggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editMode = !editMode;
                ((TextView) v).setBackgroundDrawable(theme.card(MainActivity.this, editMode));
                ((TextView) v).setTextColor(editMode ? theme.bgColor : theme.fgColor);
                renderCurrentPage(0);
            }
        });

        bottomBar.addView(pageIndicatorView);
        bottomBar.addView(addTileBtn);
        bottomBar.addView(editToggleBtn);
        homeLayout.addView(bottomBar);

        updateTrayStatus();
        renderCurrentPage(0);
    }

    private void renderCurrentPage() {
        renderCurrentPage(0);
    }

    private void renderCurrentPage(int animDir) {
        if (pageHost == null) return;
        pageHost.removeAllViews();

        int pageSize = 6;
        int totalPages = Math.max(1, (int) Math.ceil(tiles.size() / (double) pageSize));
        if (currentPage >= totalPages) currentPage = totalPages - 1;
        if (currentPage < 0) currentPage = 0;

        if (pageIndicatorView != null) {
            StringBuilder dots = new StringBuilder();
            for (int p = 0; p < totalPages; p++) {
                dots.append(p == currentPage ? "●" : "○");
                if (p < totalPages - 1) dots.append(" ");
            }
            if (editMode) dots.append("  РЕД.");
            pageIndicatorView.setText(dots.toString());
        }

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int start = currentPage * pageSize;
        int rows = 3;
        int cols = 2;

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (r < rows - 1) rlp.bottomMargin = theme.dp(this, 6);
            row.setLayoutParams(rlp);

            for (int c = 0; c < cols; c++) {
                final int idx = start + r * cols + c;
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c == 0) clp.rightMargin = theme.dp(this, 3);
                else clp.leftMargin = theme.dp(this, 3);

                if (idx < tiles.size()) {
                    final TileItem item = tiles.get(idx);
                    int contentColor = editMode ? theme.bgColor : theme.fgColor;

                    LinearLayout tileCard = new LinearLayout(this);
                    tileCard.setOrientation(LinearLayout.VERTICAL);
                    tileCard.setGravity(Gravity.CENTER);
                    tileCard.setPadding(theme.dp(this, 6), theme.dp(this, 8), theme.dp(this, 6), theme.dp(this, 8));
                    tileCard.setBackgroundDrawable(theme.card(this, editMode));
                    tileCard.setLayoutParams(clp);

                    TileIconView icon = new TileIconView(this, item.id, contentColor);
                    int iconSize = theme.dp(this, 34);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(iconSize, iconSize);
                    ilp.bottomMargin = theme.dp(this, 6);
                    icon.setLayoutParams(ilp);

                    TextView labelTv = new TextView(this);
                    labelTv.setText(editMode ? ("[РЕД] " + item.label) : item.label);
                    labelTv.setTextColor(contentColor);
                    labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                    labelTv.setTypeface(Typeface.DEFAULT_BOLD);
                    labelTv.setGravity(Gravity.CENTER);
                    labelTv.setMaxLines(2);

                    tileCard.addView(icon);
                    tileCard.addView(labelTv);

                    tileCard.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (editMode) {
                                showTileEditDialog(idx);
                            } else {
                                handleTileClick(item);
                            }
                        }
                    });
                    tileCard.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override
                        public boolean onLongClick(View v) {
                            showTileEditDialog(idx);
                            return true;
                        }
                    });
                    row.addView(tileCard);
                } else {
                    View emptySlot = new View(this);
                    emptySlot.setLayoutParams(clp);
                    row.addView(emptySlot);
                }
            }
            grid.addView(row);
        }

        pageHost.addView(grid);

        if (animDir != 0) {
            float fromX = (animDir > 0) ? 1.0f : -1.0f;
            TranslateAnimation anim = new TranslateAnimation(
                    Animation.RELATIVE_TO_SELF, fromX,
                    Animation.RELATIVE_TO_SELF, 0.0f,
                    Animation.RELATIVE_TO_SELF, 0.0f,
                    Animation.RELATIVE_TO_SELF, 0.0f
            );
            anim.setDuration(180);
            anim.setInterpolator(new DecelerateInterpolator());
            grid.startAnimation(anim);
        }
    }

    private int getBatteryPercent() {
        try {
            Intent batIntent = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (batIntent != null) {
                int level = batIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = batIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (level >= 0 && scale > 0) {
                    return (level * 100) / scale;
                }
            }
        } catch (Exception ignored) {
        }
        return 100;
    }

    private long getFreeRamMb() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                return mi.availMem / (1024L * 1024L);
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private String getWifiStatusText(WifiManager wm) {
        if (wm == null || !wm.isWifiEnabled()) return "выключен";
        try {
            WifiInfo info = wm.getConnectionInfo();
            if (info != null && info.getSSID() != null) {
                String ssid = info.getSSID().replace("\"", "").trim();
                if (!ssid.isEmpty() && !"<unknown ssid>".equalsIgnoreCase(ssid) && !"0x".equalsIgnoreCase(ssid)) {
                    return ssid;
                }
            }
        } catch (Exception ignored) {
        }
        return "включён (нет сети)";
    }

    private void updateTrayStatus() {
        if (trayClockView == null) return;
        String timeStr = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        trayClockView.setText("PAPIHAOS NANO  •  " + timeStr + "  •  " + getBatteryPercent() + "%");
    }

    private void showSetupWizard() {
        if (setupOverlayView != null || setupWizard == null || rootContainer == null) return;
        dismissActiveMainDialog();
        closeShade();
        closeSubScreen();
        if (lockOverlayView != null) {
            rootContainer.removeView(lockOverlayView);
            lockOverlayView = null;
        }
        setupOverlayView = setupWizard.buildSetupView(new Runnable() {
            @Override
            public void run() {
                if (setupOverlayView != null) {
                    rootContainer.removeView(setupOverlayView);
                    setupOverlayView = null;
                }
                loadTiles();
                currentPage = 0;
                applyThemeColors();
                updateTrayStatus();
            }
        });
        rootContainer.addView(setupOverlayView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (alarmOverlayView != null) {
            alarmOverlayView.bringToFront();
        }
    }

    private void showLockScreen() {
        if (lockOverlayView != null || setupOverlayView != null || lockScreen == null || rootContainer == null) return;
        lockOverlayView = lockScreen.buildLockView(new Runnable() {
            @Override
            public void run() {
                if (lockOverlayView != null) {
                    rootContainer.removeView(lockOverlayView);
                    lockOverlayView = null;
                    updateTrayStatus();
                }
            }
        });
        rootContainer.addView(lockOverlayView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (alarmOverlayView != null) {
            alarmOverlayView.bringToFront();
        }
    }

    private void applyThemeColors() {
        if (rootContainer == null) return;
        rootContainer.setBackgroundColor(theme.bgColor);
        if (homeLayout != null) {
            rootContainer.removeView(homeLayout);
        }
        buildHomeLayout();
        rootContainer.addView(homeLayout, 0);
    }

    private void handleTileClick(TileItem item) {
        String id = item.id;
        Runnable onBack = new Runnable() {
            @Override
            public void run() {
                closeSubScreen();
            }
        };

        if ("sys_phone".equals(id)) {
            openPhoneApp();
        } else if ("sys_sms".equals(id)) {
            closeSubScreen();
            openSubScreen(builtInApps.buildSmsView(onBack));
        } else if ("sys_apps".equals(id)) {
            openUserAppsDrawer();
        } else if ("sys_market".equals(id)) {
            launchOddMarket();
        } else if ("sys_settings".equals(id)) {
            openNanoSettings();
        } else if ("sys_clock".equals(id)) {
            closeSubScreen();
            openSubScreen(nanoClock.buildClockView(onBack));
        } else if ("sys_camera".equals(id)) {
            closeSubScreen();
            openSubScreen(builtInApps.buildCameraView(onBack));
        } else if ("sys_gallery".equals(id)) {
            closeSubScreen();
            openSubScreen(builtInApps.buildGalleryView(onBack));
        } else if ("sys_recorder".equals(id)) {
            closeSubScreen();
            openSubScreen(builtInApps.buildRecorderView(onBack));
        } else if ("sys_player".equals(id)) {
            openMusicPlayerApp();
        } else if ("sys_files".equals(id)) {
            openFileManager(Environment.getExternalStorageDirectory());
        } else if ("sys_calc".equals(id)) {
            openCalculatorApp();
        } else if ("sys_cal".equals(id)) {
            openCalendarApp();
        } else if ("sys_notes".equals(id)) {
            openNotesApp();
        } else if ("sys_browser".equals(id)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("http://ya.ru")));
            } catch (Exception e) {
                Toast.makeText(this, "Браузер не найден", Toast.LENGTH_SHORT).show();
            }
        } else {
            try {
                Intent launch = getPackageManager().getLaunchIntentForPackage(id);
                if (launch != null) startActivity(launch);
                else Toast.makeText(this, "Приложение не установлено", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Ошибка запуска", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void openPhoneApp() {
        openPhoneApp("");
    }

    private void openPhoneApp(String presetNumber) {
        closeSubScreen();
        LinearLayout layout = makeSubPageHeader("ТЕЛЕФОН");
        final StringBuilder number = new StringBuilder(presetNumber != null ? presetNumber : "");

        LinearLayout displayRow = new LinearLayout(this);
        displayRow.setOrientation(LinearLayout.HORIZONTAL);
        displayRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.bottomMargin = theme.dp(this, 6);
        displayRow.setLayoutParams(dlp);

        final TextView numberView = new TextView(this);
        numberView.setHint("Введите номер");
        numberView.setTextColor(theme.fgColor);
        numberView.setHintTextColor(getHintColor());
        numberView.setBackgroundDrawable(theme.card(this, false));
        numberView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        numberView.setTypeface(Typeface.DEFAULT_BOLD);
        numberView.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        numberView.setPadding(theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10));
        numberView.setText(number.toString());
        numberView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView delBtn = theme.button(this, "<", false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        blp.leftMargin = theme.dp(this, 6);
        delBtn.setLayoutParams(blp);
        delBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (number.length() > 0) {
                    number.deleteCharAt(number.length() - 1);
                    numberView.setText(number.toString());
                }
            }
        });
        delBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                number.setLength(0);
                numberView.setText("");
                return true;
            }
        });

        displayRow.addView(numberView);
        displayRow.addView(delBtn);
        layout.addView(displayRow);

        LinearLayout contactsRow = new LinearLayout(this);
        contactsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ctlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctlp.bottomMargin = theme.dp(this, 6);
        contactsRow.setLayoutParams(ctlp);

        TextView contactsBtn = theme.button(this, "КОНТАКТЫ", false);
        contactsBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        contactsBtn.setPadding(theme.dp(this, 6), theme.dp(this, 7), theme.dp(this, 6), theme.dp(this, 7));
        LinearLayout.LayoutParams cbtnLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f);
        cbtnLp.rightMargin = theme.dp(this, 5);
        contactsBtn.setLayoutParams(cbtnLp);
        contactsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String currentNum = number.toString();
                closeSubScreen();
                openSubScreen(builtInApps.buildContactsView(
                        new Runnable() {
                            @Override
                            public void run() {
                                openPhoneApp(currentNum);
                            }
                        },
                        new NanoBuiltInApps.ContactPickListener() {
                            @Override
                            public void onContactPicked(String name, String phone) {
                                Toast.makeText(MainActivity.this, name, Toast.LENGTH_SHORT).show();
                                openPhoneApp(phone);
                            }
                        }
                ));
            }
        });

        TextView newContactBtn = theme.button(this, "+ КОНТАКТ", true);
        newContactBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        newContactBtn.setPadding(theme.dp(this, 6), theme.dp(this, 7), theme.dp(this, 6), theme.dp(this, 7));
        newContactBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        newContactBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                builtInApps.showCreateContactDialog(number.toString().trim(), null);
            }
        });

        contactsRow.addView(contactsBtn);
        contactsRow.addView(newContactBtn);
        layout.addView(contactsRow);

        String[][] keys = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"*", "0", "#"}};
        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        for (String[] rowKeys : keys) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            rlp.bottomMargin = theme.dp(this, 4);
            r.setLayoutParams(rlp);

            for (final String k : rowKeys) {
                TextView btn = theme.button(this, k, false);
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                klp.leftMargin = theme.dp(this, 2);
                klp.rightMargin = theme.dp(this, 2);
                btn.setLayoutParams(klp);
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        number.append(k);
                        numberView.setText(number.toString());
                    }
                });
                if ("0".equals(k)) {
                    btn.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override
                        public boolean onLongClick(View v) {
                            number.append("+");
                            numberView.setText(number.toString());
                            return true;
                        }
                    });
                }
                r.addView(btn);
            }
            pad.addView(r);
        }
        layout.addView(pad);

        TextView callBtn = theme.button(this, "ПОЗВОНИТЬ", true);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = theme.dp(this, 6);
        callBtn.setLayoutParams(clp);
        callBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String num = number.toString().trim();
                if (num.isEmpty()) {
                    Toast.makeText(MainActivity.this, "Введите номер", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num))));
                } catch (Exception e) {
                    try {
                        startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num))));
                    } catch (Exception ex) {
                        Toast.makeText(MainActivity.this, "Вызов недоступен", Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });
        layout.addView(callBtn);
        openSubScreen(layout);
    }

    private void openMusicPlayerApp() {
        closeSubScreen();
        LinearLayout layout = makeSubPageHeader("АУДИОПЛЕЕР");

        final TextView nowPlaying = new TextView(this);
        nowPlaying.setText("Выберите трек из списка");
        nowPlaying.setTextColor(theme.fgColor);
        nowPlaying.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        nowPlaying.setTypeface(Typeface.DEFAULT_BOLD);
        nowPlaying.setBackgroundDrawable(theme.card(this, false));
        nowPlaying.setPadding(theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.bottomMargin = theme.dp(this, 6);
        nowPlaying.setLayoutParams(nlp);
        layout.addView(nowPlaying);

        final List<File> tracks = new ArrayList<File>();
        collectAudioFiles(Environment.getExternalStorageDirectory(), tracks, 0);
        Collections.sort(tracks, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });

        final int[] currentIdx = {-1};

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = theme.dp(this, 8);
        controls.setLayoutParams(clp);

        TextView prevBtn = theme.button(this, "|<", false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        plp.rightMargin = theme.dp(this, 4);
        prevBtn.setLayoutParams(plp);

        final TextView pauseBtn = theme.button(this, ">", false);
        LinearLayout.LayoutParams pplp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f);
        pplp.rightMargin = theme.dp(this, 4);
        pauseBtn.setLayoutParams(pplp);

        TextView nextBtn = theme.button(this, ">|", false);
        LinearLayout.LayoutParams nxtlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nxtlp.rightMargin = theme.dp(this, 4);
        nextBtn.setLayoutParams(nxtlp);

        TextView stopBtn = theme.button(this, "■", true);
        stopBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Runnable[] playCurrentRef = new Runnable[1];
        playCurrentRef[0] = new Runnable() {
            @Override
            public void run() {
                if (tracks.isEmpty() || currentIdx[0] < 0 || currentIdx[0] >= tracks.size()) return;
                final File f = tracks.get(currentIdx[0]);
                stopAudio();
                try {
                    final MediaPlayer mp = new MediaPlayer();
                    activePlayer = mp;
                    mp.setDataSource(f.getAbsolutePath());
                    mp.prepare();
                    mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                        @Override
                        public void onCompletion(MediaPlayer finished) {
                            if (activePlayer == finished) {
                                if (tracks.size() > 1) {
                                    currentIdx[0] = (currentIdx[0] + 1) % tracks.size();
                                    playCurrentRef[0].run();
                                } else {
                                    stopAudio();
                                    nowPlaying.setText("Трек завершён");
                                    pauseBtn.setText(">");
                                }
                            }
                        }
                    });
                    mp.start();
                    nowPlaying.setText((currentIdx[0] + 1) + "/" + tracks.size() + " • " + f.getName());
                    pauseBtn.setText("||");
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Ошибка воспроизведения", Toast.LENGTH_SHORT).show();
                }
            }
        };

        prevBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (tracks.isEmpty()) return;
                currentIdx[0] = (currentIdx[0] <= 0) ? (tracks.size() - 1) : (currentIdx[0] - 1);
                playCurrentRef[0].run();
            }
        });

        pauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (activePlayer != null) {
                    if (activePlayer.isPlaying()) {
                        activePlayer.pause();
                        pauseBtn.setText(">");
                    } else {
                        activePlayer.start();
                        pauseBtn.setText("||");
                    }
                } else if (!tracks.isEmpty()) {
                    if (currentIdx[0] < 0) currentIdx[0] = 0;
                    playCurrentRef[0].run();
                }
            }
        });

        nextBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (tracks.isEmpty()) return;
                currentIdx[0] = (currentIdx[0] + 1) % tracks.size();
                playCurrentRef[0].run();
            }
        });

        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopAudio();
                nowPlaying.setText("Остановлено");
                pauseBtn.setText(">");
            }
        });

        controls.addView(prevBtn);
        controls.addView(pauseBtn);
        controls.addView(nextBtn);
        controls.addView(stopBtn);
        layout.addView(controls);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        if (tracks.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Аудиофайлы (.mp3, .wav, .ogg) не найдены.");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        } else {
            for (int i = 0; i < tracks.size(); i++) {
                final int trackPos = i;
                final File f = tracks.get(i);
                TextView row = theme.button(this, (i + 1) + ". " + f.getName(), false);
                row.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = theme.dp(this, 5);
                row.setLayoutParams(rlp);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        currentIdx[0] = trackPos;
                        playCurrentRef[0].run();
                    }
                });
                list.addView(row);
            }
        }
        scroll.addView(list);
        layout.addView(scroll);
        openSubScreen(layout);
    }

    private void collectAudioFiles(File dir, List<File> out, int depth) {
        if (depth > 3 || dir == null || !dir.exists() || out.size() > 120) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory() && !f.getName().startsWith(".")) {
                collectAudioFiles(f, out, depth + 1);
            } else {
                String n = f.getName().toLowerCase();
                if (n.endsWith(".mp3") || n.endsWith(".wav") || n.endsWith(".ogg") || n.endsWith(".m4a")) {
                    out.add(f);
                }
            }
        }
    }

    private void openFileManager(final File dir) {
        closeSubScreen();
        final File targetDir = (dir != null && dir.exists()) ? dir : Environment.getExternalStorageDirectory();
        LinearLayout layout = makeSubPageHeader("ФАЙЛЫ");

        LinearLayout pathBar = new LinearLayout(this);
        pathBar.setOrientation(LinearLayout.HORIZONTAL);
        pathBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pblp.bottomMargin = theme.dp(this, 6);
        pathBar.setLayoutParams(pblp);

        TextView pathTv = new TextView(this);
        pathTv.setText(targetDir != null ? targetDir.getAbsolutePath() : "/sdcard");
        pathTv.setTextColor(theme.fgColor);
        pathTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        pathTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView mkDirBtn = theme.button(this, "+ ПАПКА", true);
        mkDirBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        mkDirBtn.setPadding(theme.dp(this, 7), theme.dp(this, 5), theme.dp(this, 7), theme.dp(this, 5));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.leftMargin = theme.dp(this, 6);
        mkDirBtn.setLayoutParams(mlp);
        mkDirBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showCreateFolderDialog(targetDir);
            }
        });

        pathBar.addView(pathTv);
        pathBar.addView(mkDirBtn);
        layout.addView(pathBar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        final File parent = (targetDir != null) ? targetDir.getParentFile() : null;
        if (parent != null && parent.canRead()) {
            TextView upBtn = theme.button(this, "↑ .. (НА УРОВЕНЬ ВЫШЕ)", false);
            upBtn.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ulp.bottomMargin = theme.dp(this, 6);
            upBtn.setLayoutParams(ulp);
            upBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openFileManager(parent);
                }
            });
            list.addView(upBtn);
        }

        File[] rawFiles = (targetDir != null) ? targetDir.listFiles() : null;
        if (rawFiles == null || rawFiles.length == 0) {
            TextView empty = new TextView(this);
            empty.setText("Папка пуста или недоступна.");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        } else {
            List<File> items = new ArrayList<File>(Arrays.asList(rawFiles));
            Collections.sort(items, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    if (a.isDirectory() && !b.isDirectory()) return -1;
                    if (!a.isDirectory() && b.isDirectory()) return 1;
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });

            for (final File f : items) {
                String label = f.isDirectory() ? ("[D] " + f.getName() + "/") : f.getName();
                TextView row = theme.button(this, label, false);
                row.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = theme.dp(this, 5);
                row.setLayoutParams(rlp);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (f.isDirectory()) {
                            openFileManager(f);
                        } else {
                            openFileSmart(f, targetDir);
                        }
                    }
                });
                row.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        showFileOptionsDialog(f, targetDir);
                        return true;
                    }
                });
                list.addView(row);
            }
        }

        scroll.addView(list);
        layout.addView(scroll);
        openSubScreen(layout);
    }

    private void showCreateFolderDialog(final File targetDir) {
        showNanoInputDialog("НОВАЯ ПАПКА", "Имя папки...", "", new NanoInputListener() {
            @Override
            public void onSubmit(String text) {
                String name = text.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
                if (name.isEmpty()) return;
                File newDir = new File(targetDir, name);
                if (newDir.mkdirs()) {
                    Toast.makeText(MainActivity.this, "Папка создана", Toast.LENGTH_SHORT).show();
                    openFileManager(targetDir);
                } else {
                    Toast.makeText(MainActivity.this, "Не удалось создать папку", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void showFileOptionsDialog(final File f, final File parentDir) {
        String[] opts = new String[]{"Открыть", "Переименовать", "Удалить", "Свойства"};
        new AlertDialog.Builder(this)
                .setTitle(f.getName())
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            if (f.isDirectory()) openFileManager(f);
                            else openFileSmart(f, parentDir);
                        } else if (which == 1) {
                            showNanoInputDialog("НОВОЕ ИМЯ", "Имя файла или папки...", f.getName(), new NanoInputListener() {
                                @Override
                                public void onSubmit(String text) {
                                    String newName = text.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
                                    if (newName.isEmpty() || newName.equals(f.getName())) return;
                                    File dest = new File(parentDir, newName);
                                    if (f.renameTo(dest)) {
                                        Toast.makeText(MainActivity.this, "Переименовано", Toast.LENGTH_SHORT).show();
                                        openFileManager(parentDir);
                                    } else {
                                        Toast.makeText(MainActivity.this, "Ошибка переименования", Toast.LENGTH_SHORT).show();
                                    }
                                }
                            });
                        } else if (which == 2) {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Удаление")
                                    .setMessage("Удалить «" + f.getName() + "»?")
                                    .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface d, int w) {
                                            if (deleteRecursive(f)) {
                                                Toast.makeText(MainActivity.this, "Удалено", Toast.LENGTH_SHORT).show();
                                            } else {
                                                Toast.makeText(MainActivity.this, "Не удалось удалить", Toast.LENGTH_SHORT).show();
                                            }
                                            openFileManager(parentDir);
                                        }
                                    })
                                    .setNegativeButton("Отмена", null)
                                    .show();
                        } else if (which == 3) {
                            String kind = f.isDirectory() ? "Папка" : "Файл";
                            String sizeStr = f.isDirectory() ? "-" : (f.length() + " байт (" + (f.length() / 1024) + " КБ)");
                            String dateStr = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(new Date(f.lastModified()));
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Свойства")
                                    .setMessage("Имя: " + f.getName()
                                            + "\nТип: " + kind
                                            + "\nРазмер: " + sizeStr
                                            + "\nИзменён: " + dateStr
                                            + "\nПуть: " + f.getAbsolutePath())
                                    .setPositiveButton("ОК", null)
                                    .show();
                        }
                    }
                })
                .show();
    }

    private boolean deleteRecursive(File target) {
        if (target == null || !target.exists()) return false;
        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        return target.delete();
    }

    private void openNotesApp() {
        closeSubScreen();
        File dir = new File(Environment.getExternalStorageDirectory(), "PapihaOS/Notes");
        if (!dir.exists() && !dir.mkdirs()) {
            dir = new File(getFilesDir(), "Notes");
            if (!dir.exists()) dir.mkdirs();
        }
        final File notesDir = dir;

        LinearLayout layout = makeSubPageHeader("ЗАМЕТКИ");

        TextView newNoteBtn = theme.button(this, "+ СОЗДАТЬ ЗАМЕТКУ", true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.bottomMargin = theme.dp(this, 8);
        newNoteBtn.setLayoutParams(nlp);
        newNoteBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openNoteEditor(notesDir, null);
            }
        });
        layout.addView(newNoteBtn);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        File[] files = notesDir.listFiles();
        if (files == null || files.length == 0) {
            TextView empty = new TextView(this);
            empty.setText("Заметок пока нет. Нажмите «Создать заметку».");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        } else {
            Arrays.sort(files, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return Long.valueOf(b.lastModified()).compareTo(a.lastModified());
                }
            });

            for (final File noteFile : files) {
                if (!noteFile.isFile()) continue;
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = theme.dp(this, 6);
                row.setLayoutParams(rlp);

                String displayTitle = noteFile.getName().replace(".txt", "");
                TextView openBtn = theme.button(this, displayTitle, false);
                openBtn.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                openBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                openBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openNoteEditor(notesDir, noteFile);
                    }
                });

                TextView delBtn = theme.button(this, "×", true);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.leftMargin = theme.dp(this, 6);
                delBtn.setLayoutParams(dlp);
                delBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("Удалить заметку?")
                                .setMessage(noteFile.getName().replace(".txt", ""))
                                .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        noteFile.delete();
                                        openNotesApp();
                                    }
                                })
                                .setNegativeButton("Отмена", null)
                                .show();
                    }
                });

                row.addView(openBtn);
                row.addView(delBtn);
                list.addView(row);
            }
        }

        scroll.addView(list);
        layout.addView(scroll);
        openSubScreen(layout);
    }

    private void openNoteEditor(final File notesDir, final File existingFile) {
        closeSubScreen();
        LinearLayout layout = makeSubPageHeader(
                existingFile != null ? "РЕДАКТОР" : "НОВАЯ ЗАМЕТКА",
                new Runnable() {
                    @Override
                    public void run() {
                        openNotesApp();
                    }
                }
        );

        String initialTitle = "";
        String initialBody = "";
        if (existingFile != null) {
            initialTitle = existingFile.getName().replace(".txt", "");
            try {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(existingFile), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null && sb.length() < 65536) {
                    sb.append(line).append("\n");
                }
                br.close();
                initialBody = sb.toString().trim();
            } catch (Exception ignored) {
            }
        }

        final EditText titleInput = new EditText(this);
        titleInput.setHint("Заголовок...");
        titleInput.setTextColor(theme.fgColor);
        titleInput.setHintTextColor(getHintColor());
        titleInput.setBackgroundDrawable(theme.card(this, false));
        titleInput.setPadding(theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = theme.dp(this, 6);
        titleInput.setLayoutParams(tlp);

        final EditText bodyInput = new EditText(this);
        bodyInput.setHint("Текст заметки...");
        bodyInput.setTextColor(theme.fgColor);
        bodyInput.setHintTextColor(getHintColor());
        bodyInput.setGravity(Gravity.TOP | Gravity.LEFT);
        bodyInput.setBackgroundDrawable(theme.card(this, false));
        bodyInput.setPadding(theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8));
        bodyInput.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final NanoBuiltInApps.NanoKeyboard kb = new NanoBuiltInApps.NanoKeyboard(this, theme);
        kb.hide();
        kb.setOnOkListener(new Runnable() {
            @Override
            public void run() {
                if (titleInput.hasFocus()) {
                    kb.attachTarget(bodyInput, NanoBuiltInApps.NanoKeyboard.MODE_RU);
                } else {
                    kb.hide();
                }
            }
        });

        NanoBuiltInApps.suppressStockKeyboard(this, titleInput, initialTitle, false, false, new Runnable() {
            @Override
            public void run() {
                kb.attachTarget(titleInput, NanoBuiltInApps.NanoKeyboard.MODE_RU);
                kb.show();
            }
        });

        NanoBuiltInApps.suppressStockKeyboard(this, bodyInput, initialBody, true, false, new Runnable() {
            @Override
            public void run() {
                kb.attachTarget(bodyInput, NanoBuiltInApps.NanoKeyboard.MODE_RU);
                kb.show();
            }
        });
        bodyInput.setMaxLines(Integer.MAX_VALUE);

        TextView saveBtn = theme.button(this, "СОХРАНИТЬ ЗАМЕТКУ", true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = theme.dp(this, 6);
        saveBtn.setLayoutParams(slp);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                kb.hide();
                String rawTitle = (titleInput.getText() != null) ? titleInput.getText().toString().trim() : "";
                if (rawTitle.isEmpty()) {
                    rawTitle = "Заметка_" + new SimpleDateFormat("ddMMyy_HHmm", Locale.getDefault()).format(new Date());
                }
                String safeName = rawTitle.replaceAll("[\\\\/:*?\"<>|]", "_") + ".txt";
                try {
                    if (existingFile != null && !existingFile.getName().equals(safeName)) {
                        existingFile.delete();
                    }
                    File out = new File(notesDir, safeName);
                    FileOutputStream fos = new FileOutputStream(out);
                    String bodyStr = (bodyInput.getText() != null) ? bodyInput.getText().toString() : "";
                    fos.write(bodyStr.getBytes("UTF-8"));
                    fos.close();
                    Toast.makeText(MainActivity.this, "Сохранено!", Toast.LENGTH_SHORT).show();
                    openNotesApp();
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Ошибка сохранения: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        });

        LinearLayout.LayoutParams kblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        kblp.topMargin = theme.dp(this, 4);
        kb.getView().setLayoutParams(kblp);

        layout.addView(titleInput);
        layout.addView(bodyInput);
        layout.addView(saveBtn);
        layout.addView(kb.getView());

        activeSubKeyboard = kb;
        openSubScreen(layout);
    }

    private void openCalculatorApp() {
        closeSubScreen();
        LinearLayout layout = makeSubPageHeader("КАЛЬКУЛЯТОР");

        final TextView display = new TextView(this);
        display.setText("0");
        display.setTextColor(theme.fgColor);
        display.setBackgroundDrawable(theme.card(this, false));
        display.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        display.setTypeface(Typeface.DEFAULT_BOLD);
        display.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        display.setPadding(theme.dp(this, 12), theme.dp(this, 12), theme.dp(this, 12), theme.dp(this, 12));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.bottomMargin = theme.dp(this, 8);
        display.setLayoutParams(dlp);
        layout.addView(display);

        final double[] firstVal = {0};
        final String[] pendingOp = {""};
        final boolean[] resetOnNext = {true};

        String[][] grid = {{"7", "8", "9", "/"}, {"4", "5", "6", "*"}, {"1", "2", "3", "-"}, {"C", "0", "=", "+"}};
        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        for (String[] rowArr : grid) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            rlp.bottomMargin = theme.dp(this, 4);
            r.setLayoutParams(rlp);

            for (final String key : rowArr) {
                boolean accent = "+-*/=C".contains(key);
                TextView btn = theme.button(this, key, accent);
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                klp.leftMargin = theme.dp(this, 2);
                klp.rightMargin = theme.dp(this, 2);
                btn.setLayoutParams(klp);

                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String cur = display.getText().toString();
                        if ("C".equals(key)) {
                            display.setText("0");
                            firstVal[0] = 0;
                            pendingOp[0] = "";
                            resetOnNext[0] = true;
                        } else if ("0123456789".contains(key)) {
                            if (resetOnNext[0] || "0".equals(cur)) {
                                display.setText(key);
                                resetOnNext[0] = false;
                            } else {
                                display.setText(cur + key);
                            }
                        } else if ("+-*/".contains(key)) {
                            try {
                                firstVal[0] = Double.parseDouble(cur);
                            } catch (Exception ignored) {
                                firstVal[0] = 0;
                            }
                            pendingOp[0] = key;
                            resetOnNext[0] = true;
                        } else if ("=".equals(key) && !pendingOp[0].isEmpty()) {
                            try {
                                double secondVal = Double.parseDouble(cur);
                                double res = 0;
                                if ("+".equals(pendingOp[0])) res = firstVal[0] + secondVal;
                                else if ("-".equals(pendingOp[0])) res = firstVal[0] - secondVal;
                                else if ("*".equals(pendingOp[0])) res = firstVal[0] * secondVal;
                                else if ("/".equals(pendingOp[0])) {
                                    if (secondVal == 0) {
                                        display.setText("ОШИБКА");
                                        pendingOp[0] = "";
                                        resetOnNext[0] = true;
                                        return;
                                    }
                                    res = firstVal[0] / secondVal;
                                }
                                display.setText((res == (long) res) ? String.valueOf((long) res) : String.valueOf(res));
                            } catch (Exception ignored) {
                                display.setText("0");
                            }
                            pendingOp[0] = "";
                            resetOnNext[0] = true;
                        }
                    }
                });
                r.addView(btn);
            }
            pad.addView(r);
        }
        layout.addView(pad);
        openSubScreen(layout);
    }

    private void openCalendarApp() {
        closeSubScreen();
        LinearLayout layout = makeSubPageHeader("КАЛЕНДАРЬ");

        Calendar cal = Calendar.getInstance();
        int today = cal.get(Calendar.DAY_OF_MONTH);
        String monthTitle = new SimpleDateFormat("LLLL yyyy", new Locale("ru")).format(cal.getTime()).toUpperCase();

        TextView header = new TextView(this);
        header.setText(monthTitle + " | СЕГОДНЯ: " + today);
        header.setTextColor(theme.fgColor);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 0, 0, theme.dp(this, 8));
        layout.addView(header);

        String[] weekDays = {"ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС"};
        LinearLayout weekRow = new LinearLayout(this);
        weekRow.setOrientation(LinearLayout.HORIZONTAL);
        for (String wd : weekDays) {
            TextView wv = new TextView(this);
            wv.setText(wd);
            wv.setTextColor(theme.fgColor);
            wv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            wv.setTypeface(Typeface.DEFAULT_BOLD);
            wv.setGravity(Gravity.CENTER);
            wv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            weekRow.addView(wv);
        }
        layout.addView(weekRow);

        cal.set(Calendar.DAY_OF_MONTH, 1);
        int firstDow = cal.get(Calendar.DAY_OF_WEEK);
        int offset = (firstDow == Calendar.SUNDAY) ? 6 : (firstDow - Calendar.MONDAY);
        int maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH);

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        int dayCounter = 1;
        for (int r = 0; r < 6; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            for (int c = 0; c < 7; c++) {
                int cellIndex = r * 7 + c;
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                clp.setMargins(theme.dp(this, 1), theme.dp(this, 1), theme.dp(this, 1), theme.dp(this, 1));

                if (cellIndex >= offset && dayCounter <= maxDays) {
                    boolean isToday = (dayCounter == today);
                    TextView dayBtn = theme.button(this, String.valueOf(dayCounter), isToday);
                    dayBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    dayBtn.setPadding(0, 0, 0, 0);
                    dayBtn.setLayoutParams(clp);
                    row.addView(dayBtn);
                    dayCounter++;
                } else {
                    View empty = new View(this);
                    empty.setLayoutParams(clp);
                    row.addView(empty);
                }
            }
            grid.addView(row);
        }
        layout.addView(grid);
        openSubScreen(layout);
    }

    private void launchOddMarket() {
        try {
            PackageManager pm = getPackageManager();
            List<ResolveInfo> all = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
            for (ResolveInfo ri : all) {
                String pkg = ri.activityInfo.packageName.toLowerCase();
                String lbl = ri.loadLabel(pm).toString().toLowerCase();
                if (pkg.contains("oddmarket") || lbl.contains("oddmarket")) {
                    Intent i = pm.getLaunchIntentForPackage(ri.activityInfo.packageName);
                    if (i != null) {
                        startActivity(i);
                        return;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        Toast.makeText(this, "OddMarket пока не установлен в системе", Toast.LENGTH_SHORT).show();
    }

    private void openUserAppsDrawer() {
        closeSubScreen();
        LinearLayout layout = makeSubPageHeader("МОИ ПРИЛОЖЕНИЯ");
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        List<ResolveInfo> userApps = NanoBootLauncher.getUserAppsOnly(this);
        PackageManager pm = getPackageManager();

        if (userApps.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Нет установленных пользовательских приложений.\n\nСистемный софт перенесён в режим\n«BOOT ANDROID» (в Настройках).");
            empty.setTextColor(theme.fgColor);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(theme.dp(this, 10), theme.dp(this, 30), theme.dp(this, 10), theme.dp(this, 20));
            list.addView(empty);
        } else {
            for (final ResolveInfo ri : userApps) {
                final String pkg = ri.activityInfo.packageName;
                final String label = ri.loadLabel(pm).toString();

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = theme.dp(this, 6);
                row.setLayoutParams(rlp);

                TextView openBtn = theme.button(this, label.toUpperCase(), false);
                openBtn.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                openBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                openBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
                        if (i != null) startActivity(i);
                    }
                });

                TextView delBtn = theme.button(this, "УДАЛ.", true);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.leftMargin = theme.dp(this, 6);
                delBtn.setLayoutParams(dlp);
                delBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent uninst = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg));
                        startActivity(uninst);
                        closeSubScreen();
                    }
                });

                row.addView(openBtn);
                row.addView(delBtn);
                list.addView(row);
            }
        }

        scroll.addView(list);
        layout.addView(scroll);
        openSubScreen(layout);
    }

    private void openNanoSettings() {
        closeSubScreen();
        LinearLayout layout = makeSubPageHeader("НАСТРОЙКИ NANO");
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        final Runnable onBackToSettings = new Runnable() {
            @Override
            public void run() {
                closeSubScreen();
                openNanoSettings();
            }
        };

        addSettingsButton(list, "БЛОКИРОВКА ЭКРАНА (ПАРОЛЬ / PIN / КЛЮЧ)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSubScreen();
                openSubScreen(lockScreen.buildSettingsView(onBackToSettings, new Runnable() {
                    @Override
                    public void run() {
                        closeSubScreen();
                        showLockScreen();
                    }
                }));
            }
        });

        addSettingsButton(list, "ТЕМЫ И ЦВЕТА ОФОРМЛЕНИЯ (HEX / ПРЕСЕТЫ)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                theme.showThemeDialog(MainActivity.this, new Runnable() {
                    @Override
                    public void run() {
                        applyThemeColors();
                        closeSubScreen();
                        openNanoSettings();
                    }
                });
            }
        });

        addSettingsButton(list, "WI-FI МЕНЕДЖЕР (СЕТИ)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSubScreen();
                openSubScreen(builtInApps.buildWifiManagerView(onBackToSettings));
            }
        });

        addSettingsButton(list, "BLUETOOTH МЕНЕДЖЕР (УСТРОЙСТВА)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSubScreen();
                openSubScreen(builtInApps.buildBluetoothManagerView(onBackToSettings));
            }
        });

        addSettingsButton(list, "BOOT ANDROID (КЛАССИЧЕСКИЙ AOSP РЕЖИМ)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSubScreen();
                openSubScreen(NanoBootLauncher.buildClassicLauncherView(
                        MainActivity.this,
                        theme,
                        onBackToSettings
                ));
            }
        });

        addSettingsButton(list, "СИСТЕМНЫЕ НАСТРОЙКИ ANDROID", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Не удалось открыть", Toast.LENGTH_SHORT).show();
                }
            }
        });

        addSettingsButton(list, "МАСТЕР ПЕРВОНАЧАЛЬНОЙ НАСТРОЙКИ", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSetupWizard();
            }
        });

        addSettingsButton(list, "СБРОС НАСТРОЕК PAPIHAOS NANO", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSubScreen();
                openSubScreen(builtInApps.buildResetView(onBackToSettings, new Runnable() {
                    @Override
                    public void run() {
                        dismissActiveMainDialog();
                        if (builtInApps != null) builtInApps.cleanup();
                        if (nanoClock != null) nanoClock.cleanupAll();
                        closeAlarmAlert();
                        prefs.edit().clear().commit();
                        theme = new NanoTheme(MainActivity.this);
                        lockScreen = new NanoLockScreen(MainActivity.this, theme);
                        builtInApps = new NanoBuiltInApps(MainActivity.this, theme);
                        nanoClock = new NanoClock(MainActivity.this, theme);
                        setupWizard = new NanoSetup(MainActivity.this, theme, lockScreen, builtInApps);
                        lockScreen.applyWindowFlags(MainActivity.this);
                        lockScreen.disableSystemKeyguard();
                        editMode = false;
                        loadTiles();
                        currentPage = 0;
                        applyThemeColors();
                        closeSubScreen();
                        showSetupWizard();
                    }
                }));
            }
        });

        scroll.addView(list);
        layout.addView(scroll);
        openSubScreen(layout);
    }

    private void addSettingsButton(LinearLayout list, String title, View.OnClickListener l) {
        TextView btn = theme.button(this, title, false);
        btn.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = theme.dp(this, 8);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(l);
        list.addView(btn);
    }

    private void openFileSmart(final File f, final File parentDir) {
        String name = f.getName().toLowerCase();
        if (name.endsWith(".apk")) {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(Uri.fromFile(f), "application/vnd.android.package-archive");
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(this, "Не удалось открыть APK", Toast.LENGTH_SHORT).show();
            }
        } else if (name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png")) {
            closeSubScreen();
            openSubScreen(builtInApps.buildSingleImageViewer(f, new Runnable() {
                @Override
                public void run() {
                    openFileManager(parentDir);
                }
            }));
        } else if (name.endsWith(".mp3") || name.endsWith(".wav") || name.endsWith(".3gp") || name.endsWith(".ogg") || name.endsWith(".m4a")) {
            stopAudio();
            try {
                activePlayer = new MediaPlayer();
                activePlayer.setDataSource(f.getAbsolutePath());
                activePlayer.prepare();
                activePlayer.start();
                Toast.makeText(this, "Играет: " + f.getName(), Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Ошибка воспроизведения", Toast.LENGTH_SHORT).show();
            }
        } else if (name.endsWith(".txt") || name.endsWith(".log") || name.endsWith(".json") || name.endsWith(".sh") || name.endsWith(".xml")) {
            try {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                boolean truncated = false;
                while ((line = br.readLine()) != null) {
                    if (sb.length() + line.length() > 65536) {
                        truncated = true;
                        break;
                    }
                    sb.append(line).append("\n");
                }
                br.close();
                if (truncated) {
                    sb.append("\n... (файл обрезан до 64 КБ для экономии ОЗУ)");
                }

                closeSubScreen();
                LinearLayout viewer = makeSubPageHeader(f.getName(), new Runnable() {
                    @Override
                    public void run() {
                        openFileManager(parentDir);
                    }
                });
                ScrollView sv = new ScrollView(this);
                TextView tv = new TextView(this);
                tv.setText(sb.toString());
                tv.setTextColor(theme.fgColor);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                sv.addView(tv);
                viewer.addView(sv);
                openSubScreen(viewer);
            } catch (Exception e) {
                Toast.makeText(this, "Не удалось прочитать файл", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, f.getName() + " (" + (f.length() / 1024) + " КБ)", Toast.LENGTH_SHORT).show();
        }
    }

    private void openShade() {
        if (shadeView != null) return;

        ScrollView scrollWrapper = new ScrollView(this);
        scrollWrapper.setFillViewport(true);
        scrollWrapper.setBackgroundColor(theme.bgColor);

        LinearLayout overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setBackgroundColor(theme.bgColor);
        overlay.setPadding(theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10));

        TextView head = new TextView(this);
        head.setText("БЫСТРАЯ ПАНЕЛЬ PAPIHAOS NANO");
        head.setTextColor(theme.fgColor);
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setGravity(Gravity.CENTER);
        head.setPadding(0, 0, 0, theme.dp(this, 8));
        overlay.addView(head);

        final WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();

        final TextView sysInfo = new TextView(this);
        sysInfo.setTextColor(theme.fgColor);
        sysInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sysInfo.setBackgroundDrawable(theme.card(this, false));
        sysInfo.setPadding(theme.dp(this, 8), theme.dp(this, 7), theme.dp(this, 8), theme.dp(this, 7));
        LinearLayout.LayoutParams silp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        silp.bottomMargin = theme.dp(this, 10);
        sysInfo.setLayoutParams(silp);

        final Runnable refreshSysInfo = new Runnable() {
            @Override
            public void run() {
                long freeRam = getFreeRamMb();
                String ramLine = (freeRam >= 0) ? (freeRam + " МБ") : "н/д";
                sysInfo.setText("Wi-Fi: " + getWifiStatusText(wm)
                        + "\nОЗУ свободно: " + ramLine + "  •  Заряд: " + getBatteryPercent() + "%");
            }
        };
        refreshSysInfo.run();
        overlay.addView(sysInfo);

        // Два переключателя: WI-FI и BT (кнопка фонарика убрана, у Digma нет вспышки)
        LinearLayout toggles = new LinearLayout(this);
        toggles.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = theme.dp(this, 12);
        toggles.setLayoutParams(tlp);

        boolean wifiOn = (wm != null && wm.isWifiEnabled());
        final TextView wifiBtn = theme.button(this, wifiOn ? "WI-FI: ВКЛ" : "WI-FI: ВЫКЛ", wifiOn);
        wifiBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        wifiBtn.setPadding(theme.dp(this, 6), theme.dp(this, 10), theme.dp(this, 6), theme.dp(this, 10));
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wlp.rightMargin = theme.dp(this, 6);
        wifiBtn.setLayoutParams(wlp);
        wifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (wm != null) {
                    boolean next = !wm.isWifiEnabled();
                    wm.setWifiEnabled(next);
                    wifiBtn.setText(next ? "WI-FI: ВКЛ" : "WI-FI: ВЫКЛ");
                    wifiBtn.setBackgroundDrawable(theme.card(MainActivity.this, next));
                    wifiBtn.setTextColor(next ? theme.bgColor : theme.fgColor);
                    uiHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (shadeView != null) refreshSysInfo.run();
                        }
                    }, 1500);
                }
            }
        });

        boolean btOn = (bt != null && bt.isEnabled());
        final TextView btBtn = theme.button(this, bt == null ? "BT: НЕТ" : (btOn ? "BT: ВКЛ" : "BT: ВЫКЛ"), btOn);
        btBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btBtn.setPadding(theme.dp(this, 6), theme.dp(this, 10), theme.dp(this, 6), theme.dp(this, 10));
        btBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt == null) {
                    Toast.makeText(MainActivity.this, "Bluetooth недоступен", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (bt.isEnabled()) {
                    bt.disable();
                    btBtn.setText("BT: ВЫКЛ...");
                } else {
                    bt.enable();
                    btBtn.setText("BT: ВКЛ...");
                }
                uiHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (shadeView != null) {
                            boolean nowOn = bt.isEnabled();
                            btBtn.setText(nowOn ? "BT: ВКЛ" : "BT: ВЫКЛ");
                            btBtn.setBackgroundDrawable(theme.card(MainActivity.this, nowOn));
                            btBtn.setTextColor(nowOn ? theme.bgColor : theme.fgColor);
                        }
                    }
                }, 1200);
            }
        });

        toggles.addView(wifiBtn);
        toggles.addView(btBtn);
        overlay.addView(toggles);

        TextView brightLabel = new TextView(this);
        brightLabel.setText("ЯРКОСТЬ ЭКРАНА");
        brightLabel.setTextColor(theme.fgColor);
        brightLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        brightLabel.setTypeface(Typeface.DEFAULT_BOLD);
        overlay.addView(brightLabel);

        SeekBar brightSeek = new SeekBar(this);
        brightSeek.setMax(255);
        int curB = 150;
        try {
            curB = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS);
        } catch (Exception ignored) {
        }
        brightSeek.setProgress(curB);
        brightSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    int val = Math.max(15, progress);
                    try {
                        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, val);
                    } catch (Exception ignored) {
                    }
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = val / 255f;
                    getWindow().setAttributes(lp);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        overlay.addView(brightSeek);

        TextView volLabel = new TextView(this);
        volLabel.setText("ГРОМКОСТЬ ЗВУКА");
        volLabel.setTextColor(theme.fgColor);
        volLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        volLabel.setTypeface(Typeface.DEFAULT_BOLD);
        volLabel.setPadding(0, theme.dp(this, 8), 0, 0);
        overlay.addView(volLabel);

        final AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        SeekBar volSeek = new SeekBar(this);
        if (am != null) {
            volSeek.setMax(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            volSeek.setProgress(am.getStreamVolume(AudioManager.STREAM_MUSIC));
        }
        volSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && am != null) {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        overlay.addView(volSeek);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
        overlay.addView(spacer);

        TextView lockNowBtn = theme.button(this, "ЗАБЛОКИРОВАТЬ ЭКРАН", false);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = theme.dp(this, 10);
        llp.bottomMargin = theme.dp(this, 8);
        lockNowBtn.setLayoutParams(llp);
        lockNowBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeShade();
                showLockScreen();
            }
        });
        overlay.addView(lockNowBtn);

        TextView closeBtn = theme.button(this, "ЗАКРЫТЬ ШТОРКУ", true);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeShade();
            }
        });
        overlay.addView(closeBtn);

        scrollWrapper.addView(overlay);
        shadeView = scrollWrapper;
        rootContainer.addView(shadeView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (alarmOverlayView != null) {
            alarmOverlayView.bringToFront();
        }
    }

    private void closeShade() {
        if (shadeView != null) {
            rootContainer.removeView(shadeView);
            shadeView = null;
        }
    }

    private void openSubScreen(View view) {
        if (activeSubScreen != null) {
            rootContainer.removeView(activeSubScreen);
            activeSubScreen = null;
        }
        stopAudio();
        activeSubScreen = view;
        rootContainer.addView(activeSubScreen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (alarmOverlayView != null) {
            alarmOverlayView.bringToFront();
        }
    }

    private void closeSubScreen() {
        activeSubKeyboard = null;
        dismissActiveMainDialog();
        if (builtInApps != null) {
            builtInApps.cleanup();
        }
        if (nanoClock != null) {
            nanoClock.cleanup();
        }
        stopAudio();
        if (activeSubScreen != null) {
            rootContainer.removeView(activeSubScreen);
            activeSubScreen = null;
        }
    }

    private LinearLayout makeSubPageHeader(String titleText) {
        return makeSubPageHeader(titleText, null);
    }

    private LinearLayout makeSubPageHeader(String titleText, final Runnable onBackAction) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(theme.bgColor);
        layout.setPadding(theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 8));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, theme.dp(this, 8));

        TextView back = theme.button(this, "< НАЗАД", false);
        back.setPadding(theme.dp(this, 8), theme.dp(this, 6), theme.dp(this, 8), theme.dp(this, 6));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onBackAction != null) onBackAction.run();
                else closeSubScreen();
            }
        });

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = theme.dp(this, 10);
        title.setLayoutParams(tlp);

        top.addView(back);
        top.addView(title);
        layout.addView(top);
        return layout;
    }

    private void loadTiles() {
        tiles.clear();
        String raw = prefs.getString(KEY_TILES, DEFAULT_TILES);
        lastLoadedTilesRaw = raw;
        for (String line : raw.split("\n")) {
            if (TextUtils.isEmpty(line.trim())) continue;
            String[] parts = line.split("\\|", -1);
            if (parts.length >= 2) {
                tiles.add(new TileItem(parts[0], parts[1]));
            }
        }
    }

    private void saveTiles() {
        StringBuilder sb = new StringBuilder();
        for (TileItem t : tiles) {
            sb.append(t.id).append("|").append(t.label).append("\n");
        }
        String raw = sb.toString();
        lastLoadedTilesRaw = raw;
        prefs.edit().putString(KEY_TILES, raw).commit();
    }

    private void showTileEditDialog(final int idx) {
        final TileItem item = tiles.get(idx);
        String[] opts = new String[]{"Переименовать", "Передвинуть влево / вверх", "Передвинуть вправо / вниз", "Удалить плитку"};
        new AlertDialog.Builder(this)
                .setTitle(item.label)
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            showNanoInputDialog("НОВОЕ НАЗВАНИЕ", "Название плитки...", item.label, new NanoInputListener() {
                                @Override
                                public void onSubmit(String text) {
                                    String txt = text.trim().toUpperCase();
                                    if (!txt.isEmpty()) {
                                        item.label = txt;
                                        saveTiles();
                                        renderCurrentPage(0);
                                    }
                                }
                            });
                        } else if (which == 1 && idx > 0) {
                            Collections.swap(tiles, idx, idx - 1);
                            saveTiles();
                            renderCurrentPage(0);
                        } else if (which == 2 && idx < tiles.size() - 1) {
                            Collections.swap(tiles, idx, idx + 1);
                            saveTiles();
                            renderCurrentPage(0);
                        } else if (which == 3) {
                            tiles.remove(idx);
                            saveTiles();
                            renderCurrentPage(0);
                        }
                    }
                }).show();
    }

    private void showAddTileDialog() {
        final List<ResolveInfo> userApps = NanoBootLauncher.getUserAppsOnly(this);
        final PackageManager pm = getPackageManager();
        final List<String> names = new ArrayList<String>();
        final List<String> ids = new ArrayList<String>();

        names.add("[ВСТРОЕННОЕ] ЧАСЫ");
        ids.add("sys_clock");
        names.add("[ВСТРОЕННОЕ] ODDMARKET");
        ids.add("sys_market");
        names.add("[ВСТРОЕННОЕ] ДИКТОФОН");
        ids.add("sys_recorder");
        names.add("[ВСТРОЕННОЕ] КАЛЬКУЛЯТОР");
        ids.add("sys_calc");
        names.add("[ВСТРОЕННОЕ] КАЛЕНДАРЬ");
        ids.add("sys_cal");
        names.add("[ВСТРОЕННОЕ] ЗАМЕТКИ");
        ids.add("sys_notes");

        for (ResolveInfo ri : userApps) {
            names.add(ri.loadLabel(pm).toString().toUpperCase());
            ids.add(ri.activityInfo.packageName);
        }

        new AlertDialog.Builder(this)
                .setTitle("Добавить плитку на экран")
                .setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String label = names.get(which).replace("[ВСТРОЕННОЕ] ", "");
                        tiles.add(new TileItem(ids.get(which), label));
                        saveTiles();
                        renderCurrentPage(0);
                    }
                }).show();
    }

    private void stopAudio() {
        try {
            if (activePlayer != null) {
                activePlayer.setOnCompletionListener(null);
                activePlayer.stop();
                activePlayer.release();
                activePlayer = null;
            }
        } catch (Exception ignored) {
        }
    }
}