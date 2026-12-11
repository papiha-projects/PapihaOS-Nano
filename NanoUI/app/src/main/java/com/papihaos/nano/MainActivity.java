package com.papihaos.nano;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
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
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private NanoTheme theme;
    private NanoLockScreen lockScreen;
    private NanoBuiltInApps builtInApps;
    private SharedPreferences prefs;

    private FrameLayout rootFrame;
    private LinearLayout homeContainer;
    private TextView trayBar;
    private LinearLayout pagesContainer;
    private TextView pageIndicator;
    private FrameLayout appOverlay;
    private FrameLayout shadeOverlay;
    private FrameLayout lockOverlay;

    private int currentPage = 0;
    private int totalPages = 1;
    private boolean isEditMode = false;
    private boolean isLockVisible = false;
    private final List<TileItem> tiles = new ArrayList<TileItem>();

    private float touchStartX = 0f;
    private float touchStartY = 0f;
    private boolean isSwipingPage = false;

    private MediaPlayer mediaPlayer;
    private BroadcastReceiver powerReceiver;

    private static class TileItem {
        String title;
        String actionType;
        String payload;

        TileItem(String title, String actionType, String payload) {
            this.title = title;
            this.actionType = actionType;
            this.payload = payload;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN |
                        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD,
                WindowManager.LayoutParams.FLAG_FULLSCREEN |
                        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        );

        theme = new NanoTheme(this);
        lockScreen = new NanoLockScreen(this, theme);
        builtInApps = new NanoBuiltInApps(this, theme);
        prefs = getSharedPreferences("papihaos_nano_prefs", MODE_PRIVATE);

        loadTiles();
        buildRootUI();
        applyThemeColors();
        buildPages();
        registerPowerReceiver();
    }

    private void registerPowerReceiver() {
        powerReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String act = intent.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(act) || Intent.ACTION_SCREEN_ON.equals(act)) {
                    showLockScreen();
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(powerReceiver, filter);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (powerReceiver != null) {
            try {
                unregisterReceiver(powerReceiver);
            } catch (Exception ignored) {}
        }
        if (builtInApps != null) builtInApps.cleanup();
        if (mediaPlayer != null) {
            try {
                mediaPlayer.release();
            } catch (Exception ignored) {}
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
            updateTrayStatus();
        }
    }

    private void loadTiles() {
        tiles.clear();
        String saved = prefs.getString("tiles_v2", null);
        if (saved == null || saved.trim().isEmpty()) {
            tiles.add(new TileItem("ТЕЛЕФОН", "BUILTIN", "PHONE"));
            tiles.add(new TileItem("СООБЩЕНИЯ", "BUILTIN", "SMS"));
            tiles.add(new TileItem("КАМЕРА", "BUILTIN", "CAMERA"));
            tiles.add(new TileItem("ГАЛЕРЕЯ", "BUILTIN", "GALLERY"));
            tiles.add(new TileItem("ДИКТОФОН", "BUILTIN", "RECORDER"));
            tiles.add(new TileItem("НАСТРОЙКИ", "BUILTIN", "SETTINGS"));

            tiles.add(new TileItem("ФАЙЛЫ", "BUILTIN", "FILES"));
            tiles.add(new TileItem("ЗАМЕТКИ", "BUILTIN", "NOTES"));
            tiles.add(new TileItem("КАЛЬКУЛЯТОР", "BUILTIN", "CALC"));
            tiles.add(new TileItem("КАЛЕНДАРЬ", "BUILTIN", "CALENDAR"));
            tiles.add(new TileItem("ПЛЕЕР", "BUILTIN", "MUSIC"));
            tiles.add(new TileItem("BOOT ANDROID", "BUILTIN", "BOOT_ANDROID"));
            saveTiles();
        } else {
            String[] rows = saved.split(";;");
            for (String row : rows) {
                if (row.trim().isEmpty()) continue;
                String[] parts = row.split("\\|", -1);
                if (parts.length >= 3) {
                    tiles.add(new TileItem(parts[0], parts[1], parts[2]));
                }
            }
        }
    }

    private void saveTiles() {
        StringBuilder sb = new StringBuilder();
        for (TileItem t : tiles) {
            sb.append(t.title.replace("|", " ").replace(";;", " "))
                    .append("|").append(t.actionType)
                    .append("|").append(t.payload).append(";;");
        }
        prefs.edit().putString("tiles_v2", sb.toString()).commit();
    }

    private void buildRootUI() {
        rootFrame = new FrameLayout(this);

        homeContainer = new LinearLayout(this);
        homeContainer.setOrientation(LinearLayout.VERTICAL);

        trayBar = new TextView(this);
        trayBar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        trayBar.setTypeface(Typeface.DEFAULT_BOLD);
        trayBar.setGravity(Gravity.CENTER);
        trayBar.setPadding(theme.dp(this, 6), theme.dp(this, 6), theme.dp(this, 6), theme.dp(this, 6));
        trayBar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openShade();
            }
        });
        homeContainer.addView(trayBar);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(theme.dp(this, 10), theme.dp(this, 6), theme.dp(this, 10), theme.dp(this, 4));

        TextView brand = new TextView(this);
        brand.setText("PAPIHAOS NANO");
        brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView editBtn = theme.button(this, "ПРАВКА", false);
        editBtn.setPadding(theme.dp(this, 8), theme.dp(this, 4), theme.dp(this, 8), theme.dp(this, 4));
        editBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                isEditMode = !isEditMode;
                editBtn.setText(isEditMode ? "ГОТОВО" : "ПРАВКА");
                buildPages();
            }
        });

        header.addView(brand);
        header.addView(editBtn);
        homeContainer.addView(header);

        pagesContainer = new LinearLayout(this);
        pagesContainer.setOrientation(LinearLayout.VERTICAL);
        pagesContainer.setPadding(theme.dp(this, 8), theme.dp(this, 4), theme.dp(this, 8), theme.dp(this, 4));
        pagesContainer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        homeContainer.addView(pagesContainer);

        pageIndicator = new TextView(this);
        pageIndicator.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        pageIndicator.setTypeface(Typeface.DEFAULT_BOLD);
        pageIndicator.setGravity(Gravity.CENTER);
        pageIndicator.setPadding(0, theme.dp(this, 2), 0, theme.dp(this, 6));
        homeContainer.addView(pageIndicator);

        appOverlay = new FrameLayout(this);
        appOverlay.setVisibility(View.GONE);

        shadeOverlay = new FrameLayout(this);
        shadeOverlay.setVisibility(View.GONE);

        lockOverlay = new FrameLayout(this);
        lockOverlay.setVisibility(View.GONE);

        rootFrame.addView(homeContainer);
        rootFrame.addView(appOverlay);
        rootFrame.addView(shadeOverlay);
        rootFrame.addView(lockOverlay);

        setContentView(rootFrame);
        updateTrayStatus();
    }

    private void updateTrayStatus() {
        if (trayBar == null) return;
        int bat = 100;
        try {
            Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int s = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (l >= 0 && s > 0) bat = (l * 100) / s;
            }
        } catch (Exception ignored) {}
        String time = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        trayBar.setText("▼  " + time + "  •  ШТОРКА  •  АКБ " + bat + "%  ▼");
    }

    private void applyThemeColors() {
        rootFrame.setBackgroundColor(theme.bgColor);
        homeContainer.setBackgroundColor(theme.bgColor);
        trayBar.setBackgroundColor(theme.fgColor);
        trayBar.setTextColor(theme.bgColor);
        pageIndicator.setTextColor(theme.fgColor);

        LinearLayout header = (LinearLayout) homeContainer.getChildAt(1);
        TextView brand = (TextView) header.getChildAt(0);
        brand.setTextColor(theme.fgColor);
        TextView editBtn = (TextView) header.getChildAt(1);
        editBtn.setTextColor(theme.fgColor);
        editBtn.setBackgroundDrawable(theme.card(this, false));
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (lockOverlay.getVisibility() == View.VISIBLE ||
                shadeOverlay.getVisibility() == View.VISIBLE ||
                appOverlay.getVisibility() == View.VISIBLE) {
            return super.dispatchTouchEvent(ev);
        }

        int action = ev.getAction();
        if (action == MotionEvent.ACTION_DOWN) {
            touchStartX = ev.getX();
            touchStartY = ev.getY();
            isSwipingPage = false;
        } else if (action == MotionEvent.ACTION_MOVE) {
            float dx = ev.getX() - touchStartX;
            float dy = ev.getY() - touchStartY;
            if (Math.abs(dx) > theme.dp(this, 32) && Math.abs(dx) > Math.abs(dy)) {
                isSwipingPage = true;
            }
        } else if (action == MotionEvent.ACTION_UP) {
            float dx = ev.getX() - touchStartX;
            float dy = ev.getY() - touchStartY;

            if (touchStartY < theme.dp(this, 45) && dy > theme.dp(this, 35)) {
                openShade();
                return true;
            }

            if (isSwipingPage || (Math.abs(dx) > theme.dp(this, 40) && Math.abs(dx) > Math.abs(dy))) {
                if (dx < 0 && currentPage < totalPages - 1) {
                    currentPage++;
                    buildPages();
                } else if (dx > 0 && currentPage > 0) {
                    currentPage--;
                    buildPages();
                }
                isSwipingPage = false;
                return true;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void buildPages() {
        pagesContainer.removeAllViews();
        int perPage = 6;
        int countWithAdd = isEditMode ? tiles.size() + 1 : tiles.size();
        totalPages = Math.max(1, (int) Math.ceil(countWithAdd / (double) perPage));
        if (currentPage >= totalPages) currentPage = totalPages - 1;

        int start = currentPage * perPage;
        int end = Math.min(start + perPage, countWithAdd);

        for (int rowIdx = 0; rowIdx < 3; rowIdx++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            rlp.bottomMargin = theme.dp(this, 6);
            row.setLayoutParams(rlp);

            for (int colIdx = 0; colIdx < 2; colIdx++) {
                final int idx = start + rowIdx * 2 + colIdx;
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                clp.leftMargin = theme.dp(this, 3);
                clp.rightMargin = theme.dp(this, 3);

                if (idx < tiles.size()) {
                    final TileItem item = tiles.get(idx);
                    String label = isEditMode ? ("[✕] " + item.title) : item.title;
                    TextView btn = theme.button(this, label, false);
                    btn.setLayoutParams(clp);
                    btn.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (isEditMode) {
                                tiles.remove(idx);
                                saveTiles();
                                buildPages();
                            } else {
                                launchTile(item);
                            }
                        }
                    });
                    row.addView(btn);
                } else if (isEditMode && idx == tiles.size()) {
                    TextView addBtn = theme.button(this, "+ ДОБАВИТЬ", true);
                    addBtn.setLayoutParams(clp);
                    addBtn.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showAddTileDialog();
                        }
                    });
                    row.addView(addBtn);
                } else {
                    View empty = new View(this);
                    empty.setLayoutParams(clp);
                    row.addView(empty);
                }
            }
            pagesContainer.addView(row);
        }

        StringBuilder dots = new StringBuilder();
        for (int i = 0; i < totalPages; i++) {
            dots.append(i == currentPage ? " ● " : " ○ ");
        }
        pageIndicator.setText("СТР. " + (currentPage + 1) + "/" + totalPages + "   " + dots.toString().trim());
    }

    private void showAddTileDialog() {
        final String[] presets = new String[]{
                "ДИКТОФОН (Запись звука)",
                "ТЕЛЕФОН (Набор номера)",
                "СООБЩЕНИЯ (SMS)",
                "КАМЕРА NANO",
                "ГАЛЕРЕЯ NANO",
                "ФАЙЛЫ (/sdcard)",
                "ЗАМЕТКИ (.txt)",
                "КАЛЬКУЛЯТОР",
                "КАЛЕНДАРЬ",
                "МЕДИАПЛЕЕР",
                "НАСТРОЙКИ NANO",
                "BOOT ANDROID (Обычный лаунчер)"
        };
        new AlertDialog.Builder(this)
                .setTitle("Добавить плитку")
                .setItems(presets, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) tiles.add(new TileItem("ДИКТОФОН", "BUILTIN", "RECORDER"));
                        else if (which == 1) tiles.add(new TileItem("ТЕЛЕФОН", "BUILTIN", "PHONE"));
                        else if (which == 2) tiles.add(new TileItem("СООБЩЕНИЯ", "BUILTIN", "SMS"));
                        else if (which == 3) tiles.add(new TileItem("КАМЕРА", "BUILTIN", "CAMERA"));
                        else if (which == 4) tiles.add(new TileItem("ГАЛЕРЕЯ", "BUILTIN", "GALLERY"));
                        else if (which == 5) tiles.add(new TileItem("ФАЙЛЫ", "BUILTIN", "FILES"));
                        else if (which == 6) tiles.add(new TileItem("ЗАМЕТКИ", "BUILTIN", "NOTES"));
                        else if (which == 7) tiles.add(new TileItem("КАЛЬКУЛЯТОР", "BUILTIN", "CALC"));
                        else if (which == 8) tiles.add(new TileItem("КАЛЕНДАРЬ", "BUILTIN", "CALENDAR"));
                        else if (which == 9) tiles.add(new TileItem("ПЛЕЕР", "BUILTIN", "MUSIC"));
                        else if (which == 10) tiles.add(new TileItem("НАСТРОЙКИ", "BUILTIN", "SETTINGS"));
                        else if (which == 11) tiles.add(new TileItem("BOOT ANDROID", "BUILTIN", "BOOT_ANDROID"));
                        saveTiles();
                        buildPages();
                    }
                }).show();
    }

    private void launchTile(TileItem item) {
        if ("BUILTIN".equals(item.actionType)) {
            String p = item.payload;
            Runnable backToHome = new Runnable() {
                @Override
                public void run() {
                    closeOverlay();
                }
            };

            if ("PHONE".equals(p)) openScreen(buildPhoneView(backToHome));
            else if ("SMS".equals(p)) openScreen(builtInApps.buildSmsView(backToHome));
            else if ("CAMERA".equals(p)) openScreen(builtInApps.buildCameraView(backToHome));
            else if ("GALLERY".equals(p)) openScreen(builtInApps.buildGalleryView(backToHome));
            else if ("RECORDER".equals(p)) openScreen(builtInApps.buildRecorderView(backToHome));
            else if ("FILES".equals(p)) openScreen(buildFilesView(Environment.getExternalStorageDirectory(), backToHome));
            else if ("NOTES".equals(p)) openScreen(buildNotesView(backToHome));
            else if ("CALC".equals(p)) openScreen(buildCalcView(backToHome));
            else if ("CALENDAR".equals(p)) openScreen(buildCalendarView(backToHome));
            else if ("MUSIC".equals(p)) openScreen(buildMusicView(backToHome));
            else if ("SETTINGS".equals(p)) openScreen(buildSettingsView(backToHome));
            else if ("BOOT_ANDROID".equals(p)) bootStockAndroid();
        }
    }

    private void openScreen(View v) {
        appOverlay.removeAllViews();
        appOverlay.addView(v);
        appOverlay.setVisibility(View.VISIBLE);
    }

    private void closeOverlay() {
        builtInApps.cleanup();
        appOverlay.setVisibility(View.GONE);
        appOverlay.removeAllViews();
        applyThemeColors();
        buildPages();
    }

    private void showLockScreen() {
        isLockVisible = true;
        lockOverlay.removeAllViews();
        lockOverlay.addView(lockScreen.buildLockView(new Runnable() {
            @Override
            public void run() {
                isLockVisible = false;
                lockOverlay.setVisibility(View.GONE);
                lockOverlay.removeAllViews();
            }
        }));
        lockOverlay.setVisibility(View.VISIBLE);
    }

    private void bootStockAndroid() {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_HOME);
            i.setPackage("com.android.launcher");
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Стандартный лаунчер не найден", Toast.LENGTH_SHORT).show();
        }
    }

    // ШТОРКА БЫСТРЫХ НАСТРОЕК
    private void openShade() {
        updateTrayStatus();
        shadeOverlay.removeAllViews();

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(theme.bgColor);
        panel.setPadding(theme.dp(this, 12), theme.dp(this, 10), theme.dp(this, 12), theme.dp(this, 10));

        TextView head = new TextView(this);
        head.setText("БЫСТРАЯ ПАНЕЛЬ PAPIHAOS NANO");
        head.setTextColor(theme.fgColor);
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setGravity(Gravity.CENTER);
        head.setPadding(0, 0, 0, theme.dp(this, 8));
        panel.addView(head);

        final WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1lp.bottomMargin = theme.dp(this, 6);
        row1.setLayoutParams(r1lp);

        final TextView wifiBtn = theme.button(this, "WI-FI: " + (wifi != null && wifi.isWifiEnabled() ? "ВКЛ" : "ВЫКЛ"),
                wifi != null && wifi.isWifiEnabled());
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1.rightMargin = theme.dp(this, 4);
        wifiBtn.setLayoutParams(b1);
        wifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (wifi != null) {
                    boolean next = !wifi.isWifiEnabled();
                    wifi.setWifiEnabled(next);
                    wifiBtn.setText("WI-FI: " + (next ? "ВКЛ" : "ВЫКЛ"));
                    wifiBtn.setBackgroundDrawable(theme.card(MainActivity.this, next));
                    wifiBtn.setTextColor(next ? theme.bgColor : theme.fgColor);
                }
            }
        });

        final TextView btBtn = theme.button(this, "BT: " + (bt != null && bt.isEnabled() ? "ВКЛ" : "ВЫКЛ"),
                bt != null && bt.isEnabled());
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b2.leftMargin = theme.dp(this, 4);
        btBtn.setLayoutParams(b2);
        btBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt != null) {
                    boolean next = !bt.isEnabled();
                    if (next) bt.enable();
                    else bt.disable();
                    btBtn.setText("BT: " + (next ? "ВКЛ" : "ВЫКЛ"));
                    btBtn.setBackgroundDrawable(theme.card(MainActivity.this, next));
                    btBtn.setTextColor(next ? theme.bgColor : theme.fgColor);
                }
            }
        });

        row1.addView(wifiBtn);
        row1.addView(btBtn);
        panel.addView(row1);

        TextView brightLbl = new TextView(this);
        brightLbl.setText("ЯРКОСТЬ ЭКРАНА:");
        brightLbl.setTextColor(theme.fgColor);
        brightLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        brightLbl.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(brightLbl);

        SeekBar brightBar = new SeekBar(this);
        brightBar.setMax(255);
        try {
            brightBar.setProgress(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS));
        } catch (Exception e) {
            brightBar.setProgress(150);
        }
        brightBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int val = Math.max(15, progress);
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = val / 255f;
                getWindow().setAttributes(lp);
                try {
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, val);
                } catch (Exception ignored) {}
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        panel.addView(brightBar);

        TextView volLbl = new TextView(this);
        volLbl.setText("ГРОМКОСТЬ ЗВУКА:");
        volLbl.setTextColor(theme.fgColor);
        volLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        volLbl.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(volLbl);

        final AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        SeekBar volBar = new SeekBar(this);
        if (am != null) {
            volBar.setMax(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            volBar.setProgress(am.getStreamVolume(AudioManager.STREAM_MUSIC));
        }
        volBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (am != null) {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0);
                    am.setStreamVolume(AudioManager.STREAM_RING, progress, 0);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        panel.addView(volBar);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
        panel.addView(spacer);

        TextView lockNowBtn = theme.button(this, "ЗАБЛОКИРОВАТЬ ЭКРАН", false);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.bottomMargin = theme.dp(this, 8);
        lockNowBtn.setLayoutParams(llp);
        lockNowBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shadeOverlay.setVisibility(View.GONE);
                showLockScreen();
            }
        });
        panel.addView(lockNowBtn);

        TextView closeBtn = theme.button(this, "▲  ЗАКРЫТЬ ШТОРКУ", true);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shadeOverlay.setVisibility(View.GONE);
            }
        });
        panel.addView(closeBtn);

        shadeOverlay.addView(panel);
        shadeOverlay.setVisibility(View.VISIBLE);
    }

    // ТЕЛЕФОН
    private View buildPhoneView(final Runnable onBack) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(theme.bgColor);
        layout.setPadding(theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 8));

        TextView back = theme.button(this, "< НАЗАД", false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBack.run();
            }
        });
        layout.addView(back);

        final StringBuilder num = new StringBuilder();
        final TextView screen = new TextView(this);
        screen.setText("НАБЕРИТЕ НОМЕР");
        screen.setTextColor(theme.fgColor);
        screen.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        screen.setTypeface(Typeface.DEFAULT_BOLD);
        screen.setGravity(Gravity.CENTER);
        screen.setPadding(theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10));
        screen.setBackgroundDrawable(theme.card(this, false));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = theme.dp(this, 8);
        slp.bottomMargin = theme.dp(this, 8);
        screen.setLayoutParams(slp);
        layout.addView(screen);

        String[][] rows = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"*", "0", "#"}
        };
        for (String[] r : rows) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            llp.bottomMargin = theme.dp(this, 4);
            line.setLayoutParams(llp);

            for (final String d : r) {
                TextView btn = theme.button(this, d, false);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                blp.leftMargin = theme.dp(this, 2);
                blp.rightMargin = theme.dp(this, 2);
                btn.setLayoutParams(blp);
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        num.append(d);
                        screen.setText(num.toString());
                    }
                });
                line.addView(btn);
            }
            layout.addView(line);
        }

        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView callBtn = theme.button(this, "ПОЗВОНИТЬ", true);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f);
        clp.rightMargin = theme.dp(this, 4);
        callBtn.setLayoutParams(clp);
        callBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String target = num.toString().trim();
                if (target.isEmpty()) return;
                try {
                    Intent call = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(target)));
                    startActivity(call);
                } catch (Exception e) {
                    startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(target))));
                }
            }
        });

        TextView delBtn = theme.button(this, "<<", false);
        delBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        delBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (num.length() > 0) {
                    num.deleteCharAt(num.length() - 1);
                    screen.setText(num.length() == 0 ? "НАБЕРИТЕ НОМЕР" : num.toString());
                }
            }
        });

        bottomRow.addView(callBtn);
        bottomRow.addView(delBtn);
        layout.addView(bottomRow);
        return layout;
    }

    // ФАЙЛОВЫЙ МЕНЕДЖЕР
    private View buildFilesView(final File dir, final Runnable onBack) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(theme.bgColor);
        layout.setPadding(theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 8));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = theme.button(this, "< НАЗАД", false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                File parent = dir.getParentFile();
                if (parent != null && !dir.equals(Environment.getExternalStorageDirectory())) {
                    openScreen(buildFilesView(parent, onBack));
                } else {
                    onBack.run();
                }
            }
        });

        TextView path = new TextView(this);
        path.setText(" " + dir.getName());
        path.setTextColor(theme.fgColor);
        path.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        path.setTypeface(Typeface.DEFAULT_BOLD);

        top.addView(back);
        top.addView(path);
        layout.addView(top);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, theme.dp(this, 8), 0, 0);

        File[] files = dir.listFiles();
        if (files == null || files.length == 0) {
            TextView empty = new TextView(this);
            empty.setText("Папка пуста");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        } else {
            for (final File f : files) {
                String prefix = f.isDirectory() ? "[ПАПКА] " : "📄 ";
                TextView row = theme.button(this, prefix + f.getName(), false);
                row.setGravity(Gravity.LEFT);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = theme.dp(this, 5);
                row.setLayoutParams(lp);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (f.isDirectory()) {
                            openScreen(buildFilesView(f, onBack));
                        } else {
                            openFileAction(f, onBack);
                        }
                    }
                });
                list.addView(row);
            }
        }

        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    private void openFileAction(File f, Runnable onBack) {
        String name = f.getName().toLowerCase();
        try {
            if (name.endsWith(".apk")) {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(Uri.fromFile(f), "application/vnd.android.package-archive");
                startActivity(i);
            } else if (name.endsWith(".txt") || name.endsWith(".log") || name.endsWith(".json") || name.endsWith(".sh") || name.endsWith(".ini")) {
                String content = readTextFile(f);
                new AlertDialog.Builder(this)
                        .setTitle(f.getName())
                        .setMessage(content)
                        .setPositiveButton("Закрыть", null)
                        .show();
            } else if (name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png")) {
                openScreen(builtInApps.buildGalleryView(onBack));
            } else if (name.endsWith(".mp3") || name.endsWith(".wav") || name.endsWith(".ogg") || name.endsWith(".3gp")) {
                playAudioFile(f);
            } else {
                Toast.makeText(this, "Файл: " + f.getName() + " (" + (f.length() / 1024) + " КБ)", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось открыть: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private String readTextFile(File f) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null && sb.length() < 4000) {
            sb.append(line).append("\n");
        }
        br.close();
        return sb.toString();
    }

    // ЗАМЕТКИ (С ЭКСПОРТОМ И ИМПОРТОМ .TXT)
    private View buildNotesView(final Runnable onBack) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(theme.bgColor);
        layout.setPadding(theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 8));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = theme.button(this, "< НАЗАД", false);
        back.setPadding(theme.dp(this, 8), theme.dp(this, 6), theme.dp(this, 8), theme.dp(this, 6));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBack.run();
            }
        });

        final EditText editor = new EditText(this);
        editor.setText(prefs.getString("saved_note", ""));
        editor.setHint("Введите текст заметки...");
        editor.setTextColor(theme.fgColor);
        editor.setBackgroundDrawable(theme.card(this, false));
        editor.setGravity(Gravity.TOP | Gravity.LEFT);
        editor.setPadding(theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8));

        TextView exportBtn = theme.button(this, "В .TXT", false);
        exportBtn.setPadding(theme.dp(this, 8), theme.dp(this, 6), theme.dp(this, 8), theme.dp(this, 6));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.leftMargin = theme.dp(this, 6);
        exportBtn.setLayoutParams(elp);
        exportBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exportNoteToTxt(editor.getText().toString());
            }
        });

        TextView importBtn = theme.button(this, "ОТКР. TXT", false);
        importBtn.setPadding(theme.dp(this, 8), theme.dp(this, 6), theme.dp(this, 8), theme.dp(this, 6));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.leftMargin = theme.dp(this, 6);
        importBtn.setLayoutParams(ilp);
        importBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                importTxtToNote(editor);
            }
        });

        top.addView(back);
        top.addView(exportBtn);
        top.addView(importBtn);
        layout.addView(top);

        LinearLayout.LayoutParams edLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        edLp.topMargin = theme.dp(this, 8);
        edLp.bottomMargin = theme.dp(this, 8);
        editor.setLayoutParams(edLp);
        layout.addView(editor);

        TextView saveBtn = theme.button(this, "СОХРАНИТЬ ЗАМЕТКУ", true);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit().putString("saved_note", editor.getText().toString()).commit();
                Toast.makeText(MainActivity.this, "Заметка сохранена!", Toast.LENGTH_SHORT).show();
            }
        });
        layout.addView(saveBtn);

        return layout;
    }

    private void exportNoteToTxt(final String text) {
        final EditText nameInput = new EditText(this);
        nameInput.setText("note_" + new SimpleDateFormat("ddMMyy_HHmm", Locale.getDefault()).format(new Date()) + ".txt");
        new AlertDialog.Builder(this)
                .setTitle("Сохранить в /sdcard/PapihaOS/Notes/")
                .setView(nameInput)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            File dir = new File(Environment.getExternalStorageDirectory(), "PapihaOS/Notes");
                            if (!dir.exists()) dir.mkdirs();
                            String fn = nameInput.getText().toString().trim();
                            if (!fn.endsWith(".txt")) fn += ".txt";
                            File out = new File(dir, fn);
                            FileOutputStream fos = new FileOutputStream(out);
                            fos.write(text.getBytes("UTF-8"));
                            fos.close();
                            Toast.makeText(MainActivity.this, "Сохранено: " + out.getName(), Toast.LENGTH_SHORT).show();
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Ошибка: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void importTxtToNote(final EditText editor) {
        final List<File> txtFiles = new ArrayList<File>();
        collectTxtFiles(new File(Environment.getExternalStorageDirectory(), "PapihaOS/Notes"), txtFiles);
        collectTxtFiles(Environment.getExternalStorageDirectory(), txtFiles);

        if (txtFiles.isEmpty()) {
            Toast.makeText(this, "Текстовые файлы (.txt) не найдены", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[txtFiles.size()];
        for (int i = 0; i < txtFiles.size(); i++) names[i] = txtFiles.get(i).getName();

        new AlertDialog.Builder(this)
                .setTitle("Выберите .txt файл")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            editor.setText(readTextFile(txtFiles.get(which)));
                            Toast.makeText(MainActivity.this, "Файл загружен!", Toast.LENGTH_SHORT).show();
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Ошибка чтения", Toast.LENGTH_SHORT).show();
                        }
                    }
                }).show();
    }

    private void collectTxtFiles(File dir, List<File> out) {
        if (dir == null || !dir.exists() || out.size() >= 25) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f.isFile() && f.getName().toLowerCase().endsWith(".txt")) out.add(f);
        }
    }

    // КАЛЬКУЛЯТОР
    private View buildCalcView(final Runnable onBack) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(theme.bgColor);
        layout.setPadding(theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 8));

        TextView back = theme.button(this, "< НАЗАД", false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBack.run();
            }
        });
        layout.addView(back);

        final TextView display = new TextView(this);
        display.setText("0");
        display.setTextColor(theme.fgColor);
        display.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        display.setTypeface(Typeface.DEFAULT_BOLD);
        display.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        display.setPadding(theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10));
        display.setBackgroundDrawable(theme.card(this, false));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = theme.dp(this, 8);
        dlp.bottomMargin = theme.dp(this, 8);
        display.setLayoutParams(dlp);
        layout.addView(display);

        final double[] first = {0};
        final String[] op = {""};
        final boolean[] resetNext = {false};

        String[][] btns = {
                {"7", "8", "9", "/"},
                {"4", "5", "6", "*"},
                {"1", "2", "3", "-"},
                {"C", "0", "=", "+"}
        };
        for (String[] row : btns) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            llp.bottomMargin = theme.dp(this, 4);
            line.setLayoutParams(llp);

            for (final String k : row) {
                TextView b = theme.button(this, k, "=".equals(k));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                blp.leftMargin = theme.dp(this, 2);
                blp.rightMargin = theme.dp(this, 2);
                b.setLayoutParams(blp);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String cur = display.getText().toString();
                        if ("C".equals(k)) {
                            display.setText("0");
                            first[0] = 0;
                            op[0] = "";
                        } else if ("+".equals(k) || "-".equals(k) || "*".equals(k) || "/".equals(k)) {
                            first[0] = Double.parseDouble(cur);
                            op[0] = k;
                            resetNext[0] = true;
                        } else if ("=".equals(k)) {
                            if (op[0].isEmpty()) return;
                            double second = Double.parseDouble(cur);
                            double res = 0;
                            if ("+".equals(op[0])) res = first[0] + second;
                            else if ("-".equals(op[0])) res = first[0] - second;
                            else if ("*".equals(op[0])) res = first[0] * second;
                            else if ("/".equals(op[0])) res = second == 0 ? 0 : first[0] / second;
                            display.setText(res == (long) res ? String.valueOf((long) res) : String.valueOf(res));
                            op[0] = "";
                            resetNext[0] = true;
                        } else {
                            if ("0".equals(cur) || resetNext[0]) {
                                display.setText(k);
                                resetNext[0] = false;
                            } else {
                                display.setText(cur + k);
                            }
                        }
                    }
                });
                line.addView(b);
            }
            layout.addView(line);
        }
        return layout;
    }

    // КАЛЕНДАРЬ
    private View buildCalendarView(final Runnable onBack) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(theme.bgColor);
        layout.setPadding(theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 8));

        TextView back = theme.button(this, "< НАЗАД", false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBack.run();
            }
        });
        layout.addView(back);

        Calendar cal = Calendar.getInstance();
        TextView title = new TextView(this);
        title.setText(new SimpleDateFormat("LLLL yyyy", new Locale("ru")).format(cal.getTime()).toUpperCase());
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, theme.dp(this, 10), 0, theme.dp(this, 10));
        layout.addView(title);

        int today = cal.get(Calendar.DAY_OF_MONTH);
        int maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH);

        int day = 1;
        for (int r = 0; r < 5; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            rlp.bottomMargin = theme.dp(this, 4);
            row.setLayoutParams(rlp);

            for (int c = 0; c < 7; c++) {
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                clp.leftMargin = theme.dp(this, 2);
                clp.rightMargin = theme.dp(this, 2);
                if (day <= maxDays) {
                    TextView dView = theme.button(this, String.valueOf(day), day == today);
                    dView.setPadding(0, 0, 0, 0);
                    dView.setLayoutParams(clp);
                    row.addView(dView);
                    day++;
                } else {
                    View empty = new View(this);
                    empty.setLayoutParams(clp);
                    row.addView(empty);
                }
            }
            layout.addView(row);
        }
        return layout;
    }

    // МЕДИАПЛЕЕР
    private View buildMusicView(final Runnable onBack) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(theme.bgColor);
        layout.setPadding(theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 8));

        TextView back = theme.button(this, "< НАЗАД", false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBack.run();
            }
        });
        layout.addView(back);

        TextView stopBtn = theme.button(this, "■ ОСТАНОВИТЬ ВОСПРОИЗВЕДЕНИЕ", true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = theme.dp(this, 8);
        slp.bottomMargin = theme.dp(this, 8);
        stopBtn.setLayoutParams(slp);
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mediaPlayer != null) {
                    try {
                        mediaPlayer.stop();
                        mediaPlayer.release();
                    } catch (Exception ignored) {}
                    mediaPlayer = null;
                    Toast.makeText(MainActivity.this, "Воспроизведение остановлено", Toast.LENGTH_SHORT).show();
                }
            }
        });
        layout.addView(stopBtn);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        List<File> tracks = new ArrayList<File>();
        collectAudio(new File(Environment.getExternalStorageDirectory(), "PapihaOS/Records"), tracks);
        collectAudio(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), tracks);
        collectAudio(Environment.getExternalStorageDirectory(), tracks);

        if (tracks.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Аудиофайлы не найдены на SD-карте");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        } else {
            for (final File f : tracks) {
                TextView row = theme.button(this, "♪ " + f.getName(), false);
                row.setGravity(Gravity.LEFT);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = theme.dp(this, 6);
                row.setLayoutParams(lp);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        playAudioFile(f);
                    }
                });
                list.addView(row);
            }
        }

        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    private void collectAudio(File dir, List<File> out) {
        if (dir == null || !dir.exists() || out.size() >= 30) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f.isFile()) {
                String n = f.getName().toLowerCase();
                if (n.endsWith(".mp3") || n.endsWith(".wav") || n.endsWith(".ogg") || n.endsWith(".3gp")) {
                    out.add(f);
                }
            }
        }
    }

    private void playAudioFile(File f) {
        try {
            if (mediaPlayer != null) {
                mediaPlayer.stop();
                mediaPlayer.release();
            }
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(f.getAbsolutePath());
            mediaPlayer.prepare();
            mediaPlayer.start();
            Toast.makeText(this, "Играет: " + f.getName(), Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Ошибка аудио: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    // НАСТРОЙКИ NANO
    private View buildSettingsView(final Runnable onBack) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(theme.bgColor);
        layout.setPadding(theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 8));

        TextView back = theme.button(this, "< НАЗАД", false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBack.run();
            }
        });
        layout.addView(back);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, theme.dp(this, 8), 0, 0);

        addSettingButton(list, "WI-FI СЕТИ (NANO)", new Runnable() {
            @Override public void run() { openScreen(builtInApps.buildWifiManagerView(onBack)); }
        });
        addSettingButton(list, "BLUETOOTH (NANO)", new Runnable() {
            @Override public void run() { openScreen(builtInApps.buildBluetoothManagerView(onBack)); }
        });
        addSettingButton(list, "БЛОКИРОВКА ЭКРАНА", new Runnable() {
            @Override public void run() {
                openScreen(lockScreen.buildSettingsView(onBack, new Runnable() {
                    @Override public void run() { showLockScreen(); }
                }));
            }
        });
        addSettingButton(list, "ТЕМЫ И ЦВЕТА (HEX)", new Runnable() {
            @Override public void run() {
                theme.showThemeDialog(MainActivity.this, new Runnable() {
                    @Override public void run() { applyThemeColors(); }
                });
            }
        });
        addSettingButton(list, "СБРОС НАСТРОЕК", new Runnable() {
            @Override public void run() {
                openScreen(builtInApps.buildResetView(onBack, new Runnable() {
                    @Override public void run() { applyThemeColors(); buildPages(); }
                }));
            }
        });

        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    private void addSettingButton(LinearLayout parent, String title, final Runnable action) {
        TextView btn = theme.button(this, title, false);
        btn.setGravity(Gravity.LEFT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = theme.dp(this, 8);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });
        parent.addView(btn);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (lockOverlay.getVisibility() == View.VISIBLE) return true;
            if (shadeOverlay.getVisibility() == View.VISIBLE) {
                shadeOverlay.setVisibility(View.GONE);
                return true;
            }
            if (appOverlay.getVisibility() == View.VISIBLE) {
                closeOverlay();
                return true;
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
