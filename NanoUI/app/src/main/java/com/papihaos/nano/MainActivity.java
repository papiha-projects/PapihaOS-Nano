package com.papihaos.nano;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.hardware.Camera;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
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
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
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
                    "sys_camera|КАМЕРА\n" +
                    "sys_gallery|ГАЛЕРЕЯ\n" +
                    "sys_recorder|ДИКТОФОН\n" +
                    "sys_player|ПЛЕЕР\n" +
                    "sys_files|ФАЙЛЫ\n" +
                    "sys_calc|КАЛЬКУЛЯТОР\n" +
                    "sys_cal|КАЛЕНДАРЬ\n" +
                    "sys_notes|ЗАМЕТКИ";

    private NanoTheme theme;
    private NanoLockScreen lockScreen;
    private NanoBuiltInApps builtInApps;
    private SharedPreferences prefs;

    private FrameLayout rootContainer;
    private LinearLayout homeLayout;
    private TextView trayClockView;
    private TextView pageIndicatorView;
    private FrameLayout pageHost;

    private View lockOverlayView = null;
    private View shadeView = null;
    private View activeSubScreen = null;

    private final List<TileItem> tiles = new ArrayList<TileItem>();
    private int currentPage = 0;
    private boolean editMode = false;

    private float swipeStartX = 0f;
    private float swipeStartY = 0f;
    private int swipeMode = 0; // 0 = нет, 1 = страницы, 2 = шторка

    private Camera torchCamera = null;
    private boolean torchOn = false;
    private MediaPlayer activePlayer = null;

    private final Handler uiHandler = new Handler();
    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            updateTrayStatus();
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN |
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD |
                        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                WindowManager.LayoutParams.FLAG_FULLSCREEN |
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD |
                        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        );

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        theme = new NanoTheme(this);
        lockScreen = new NanoLockScreen(this, theme);
        builtInApps = new NanoBuiltInApps(this, theme);

        rootContainer = new FrameLayout(this);
        rootContainer.setBackgroundColor(theme.bgColor);
        setContentView(rootContainer);

        loadTiles();
        buildHomeLayout();
        rootContainer.addView(homeLayout);

        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenOffReceiver, filter);

        uiHandler.post(clockTicker);
        showLockScreen();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacks(clockTicker);
        try {
            unregisterReceiver(screenOffReceiver);
        } catch (Exception ignored) {
        }
        if (builtInApps != null) {
            builtInApps.cleanup();
        }
        releaseTorch();
        stopAudio();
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
        if (lockOverlayView == null && shadeView == null && activeSubScreen == null) {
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
                        renderCurrentPage();
                    } else if (dx > theme.dp(this, 35) && currentPage > 0) {
                        currentPage--;
                        renderCurrentPage();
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
            if (lockOverlayView != null) {
                return true;
            }
            if (shadeView != null) {
                closeShade();
                return true;
            }
            if (activeSubScreen != null) {
                closeSubScreen();
                return true;
            }
            if (editMode) {
                editMode = false;
                renderCurrentPage();
                return true;
            }
            if (currentPage != 0) {
                currentPage = 0;
                renderCurrentPage();
                return true;
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (lockOverlayView == null) {
                if (shadeView == null) openShade();
                else closeShade();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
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
        pageIndicatorView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        pageIndicatorView.setTypeface(Typeface.DEFAULT_BOLD);
        pageIndicatorView.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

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

        TextView editToggleBtn = theme.button(this, "РЕД.", false);
        editToggleBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        editToggleBtn.setPadding(theme.dp(this, 8), theme.dp(this, 5), theme.dp(this, 8), theme.dp(this, 5));
        editToggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editMode = !editMode;
                renderCurrentPage();
            }
        });

        bottomBar.addView(pageIndicatorView);
        bottomBar.addView(addTileBtn);
        bottomBar.addView(editToggleBtn);
        homeLayout.addView(bottomBar);

        updateTrayStatus();
        renderCurrentPage();
    }

    private void renderCurrentPage() {
        if (pageHost == null) return;
        pageHost.removeAllViews();

        int pageSize = 6;
        int totalPages = Math.max(1, (int) Math.ceil(tiles.size() / (double) pageSize));
        if (currentPage >= totalPages) currentPage = totalPages - 1;
        if (currentPage < 0) currentPage = 0;

        if (pageIndicatorView != null) {
            String suffix = editMode ? "  •  РЕЖИМ РЕД." : "";
            pageIndicatorView.setText("СТР. " + (currentPage + 1) + " / " + totalPages + suffix);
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
                    String btnLabel = editMode ? ("✎ " + item.label) : item.label;
                    TextView tileBtn = theme.button(this, btnLabel, editMode);
                    tileBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    tileBtn.setLayoutParams(clp);
                    tileBtn.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (editMode) {
                                showTileEditDialog(idx);
                            } else {
                                handleTileClick(item);
                            }
                        }
                    });
                    tileBtn.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override
                        public boolean onLongClick(View v) {
                            showTileEditDialog(idx);
                            return true;
                        }
                    });
                    row.addView(tileBtn);
                } else {
                    View emptySlot = new View(this);
                    emptySlot.setLayoutParams(clp);
                    row.addView(emptySlot);
                }
            }
            grid.addView(row);
        }

        pageHost.addView(grid);
    }

    private void updateTrayStatus() {
        if (trayClockView == null) return;
        String timeStr = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        int batPercent = 100;
        try {
            Intent batIntent = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (batIntent != null) {
                int level = batIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = batIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (level >= 0 && scale > 0) {
                    batPercent = (level * 100) / scale;
                }
            }
        } catch (Exception ignored) {
        }
        trayClockView.setText("PAPIHAOS NANO  •  " + timeStr + "  •  " + batPercent + "%");
    }

    private void showLockScreen() {
        if (lockOverlayView != null || lockScreen == null || rootContainer == null) return;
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
            openSubScreen(builtInApps.buildSmsView(onBack));
        } else if ("sys_apps".equals(id)) {
            openUserAppsDrawer();
        } else if ("sys_market".equals(id)) {
            launchOddMarket();
        } else if ("sys_settings".equals(id)) {
            openNanoSettings();
        } else if ("sys_camera".equals(id)) {
            openSubScreen(builtInApps.buildCameraView(onBack));
        } else if ("sys_gallery".equals(id)) {
            openSubScreen(builtInApps.buildGalleryView(onBack));
        } else if ("sys_recorder".equals(id)) {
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
        LinearLayout layout = makeSubPageHeader("ТЕЛЕФОН");
        final StringBuilder number = new StringBuilder();

        LinearLayout displayRow = new LinearLayout(this);
        displayRow.setOrientation(LinearLayout.HORIZONTAL);
        displayRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.bottomMargin = theme.dp(this, 8);
        displayRow.setLayoutParams(dlp);

        final TextView numberView = new TextView(this);
        numberView.setHint("Введите номер");
        numberView.setTextColor(theme.fgColor);
        numberView.setHintTextColor(theme.fgColor);
        numberView.setBackgroundDrawable(theme.card(this, false));
        numberView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        numberView.setTypeface(Typeface.DEFAULT_BOLD);
        numberView.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        numberView.setPadding(theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10));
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

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = theme.dp(this, 8);
        controls.setLayoutParams(clp);

        final TextView pauseBtn = theme.button(this, "ПАУЗА / ПУСК", false);
        pauseBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (activePlayer != null) {
                    if (activePlayer.isPlaying()) {
                        activePlayer.pause();
                        pauseBtn.setText("ПРОДОЛЖИТЬ");
                    } else {
                        activePlayer.start();
                        pauseBtn.setText("ПАУЗА");
                    }
                }
            }
        });

        TextView stopBtn = theme.button(this, "СТОП", true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        slp.leftMargin = theme.dp(this, 6);
        stopBtn.setLayoutParams(slp);
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopAudio();
                nowPlaying.setText("Остановлено");
                pauseBtn.setText("ПАУЗА / ПУСК");
            }
        });

        controls.addView(pauseBtn);
        controls.addView(stopBtn);
        layout.addView(controls);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        List<File> tracks = new ArrayList<File>();
        collectAudioFiles(Environment.getExternalStorageDirectory(), tracks, 0);

        if (tracks.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Аудиофайлы (.mp3, .wav, .ogg) не найдены.");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        } else {
            for (final File f : tracks) {
                TextView row = theme.button(this, f.getName(), false);
                row.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = theme.dp(this, 5);
                row.setLayoutParams(rlp);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        stopAudio();
                        try {
                            activePlayer = new MediaPlayer();
                            activePlayer.setDataSource(f.getAbsolutePath());
                            activePlayer.prepare();
                            activePlayer.start();
                            nowPlaying.setText("Играет: " + f.getName());
                            pauseBtn.setText("ПАУЗА");
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Ошибка воспроизведения", Toast.LENGTH_SHORT).show();
                        }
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
        if (depth > 3 || dir == null || !dir.exists() || out.size() > 100) return;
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
        final File targetDir = (dir != null && dir.exists()) ? dir : Environment.getExternalStorageDirectory();
        LinearLayout layout = makeSubPageHeader("ФАЙЛЫ");

        TextView pathTv = new TextView(this);
        pathTv.setText(targetDir != null ? targetDir.getAbsolutePath() : "/sdcard");
        pathTv.setTextColor(theme.fgColor);
        pathTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        pathTv.setPadding(0, 0, 0, theme.dp(this, 6));
        layout.addView(pathTv);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        final File parent = (targetDir != null) ? targetDir.getParentFile() : null;
        if (parent != null && parent.canRead()) {
            TextView upBtn = theme.button(this, "⬆ .. (НА УРОВЕНЬ ВЫШЕ)", false);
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
                String prefix = f.isDirectory() ? "📁 " : "📄 ";
                TextView row = theme.button(this, prefix + f.getName(), false);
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
                list.addView(row);
            }
        }

        scroll.addView(list);
        layout.addView(scroll);
        openSubScreen(layout);
    }

    private void openNotesApp() {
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
                TextView openBtn = theme.button(this, "📝 " + displayTitle, false);
                openBtn.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                openBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                openBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openNoteEditor(notesDir, noteFile);
                    }
                });

                TextView delBtn = theme.button(this, "Х", true);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.leftMargin = theme.dp(this, 6);
                delBtn.setLayoutParams(dlp);
                delBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        noteFile.delete();
                        openNotesApp();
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
        LinearLayout layout = makeSubPageHeader(existingFile != null ? "РЕДАКТОР ЗАМЕТКИ" : "НОВАЯ ЗАМЕТКА");

        final EditText titleInput = new EditText(this);
        titleInput.setHint("Заголовок...");
        titleInput.setTextColor(theme.fgColor);
        titleInput.setHintTextColor(theme.fgColor);
        titleInput.setBackgroundDrawable(theme.card(this, false));
        titleInput.setPadding(theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = theme.dp(this, 6);
        titleInput.setLayoutParams(tlp);

        final EditText bodyInput = new EditText(this);
        bodyInput.setHint("Текст заметки...");
        bodyInput.setTextColor(theme.fgColor);
        bodyInput.setHintTextColor(theme.fgColor);
        bodyInput.setGravity(Gravity.TOP | Gravity.LEFT);
        bodyInput.setBackgroundDrawable(theme.card(this, false));
        bodyInput.setPadding(theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8), theme.dp(this, 8));
        bodyInput.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        if (existingFile != null) {
            titleInput.setText(existingFile.getName().replace(".txt", ""));
            try {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(existingFile), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line).append("\n");
                }
                br.close();
                bodyInput.setText(sb.toString().trim());
            } catch (Exception ignored) {
            }
        }

        TextView saveBtn = theme.button(this, "СОХРАНИТЬ ЗАМЕТКУ", true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = theme.dp(this, 8);
        saveBtn.setLayoutParams(slp);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String rawTitle = titleInput.getText().toString().trim();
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
                    fos.write(bodyInput.getText().toString().getBytes("UTF-8"));
                    fos.close();
                    Toast.makeText(MainActivity.this, "Сохранено!", Toast.LENGTH_SHORT).show();
                    openNotesApp();
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Ошибка сохранения: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        });

        layout.addView(titleInput);
        layout.addView(bodyInput);
        layout.addView(saveBtn);
        openSubScreen(layout);
    }

    private void openCalculatorApp() {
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
                            try { firstVal[0] = Double.parseDouble(cur); } catch (Exception ignored) { firstVal[0] = 0; }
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

        addSettingsButton(list, "ТЕМЫ И ЦВЕТА ОФОРМЛЕНИЯ (HEX)", new View.OnClickListener() {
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

        addSettingsButton(list, "СБРОС НАСТРОЕК PAPIHAOS NANO", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSubScreen();
                openSubScreen(builtInApps.buildResetView(onBackToSettings, new Runnable() {
                    @Override
                    public void run() {
                        prefs.edit().clear().commit();
                        theme = new NanoTheme(MainActivity.this);
                        lockScreen = new NanoLockScreen(MainActivity.this, theme);
                        builtInApps = new NanoBuiltInApps(MainActivity.this, theme);
                        loadTiles();
                        applyThemeColors();
                        closeSubScreen();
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
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(Uri.fromFile(f), "application/vnd.android.package-archive");
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } else if (name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png")) {
            closeSubScreen();
            LinearLayout view = makeSubPageHeader(f.getName());
            ImageView iv = new ImageView(this);
            iv.setImageURI(Uri.fromFile(f));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            view.addView(iv);
            openSubScreen(view);
        } else if (name.endsWith(".mp3") || name.endsWith(".wav") || name.endsWith(".3gp") || name.endsWith(".ogg")) {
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
                while ((line = br.readLine()) != null) sb.append(line).append("\n");
                br.close();

                closeSubScreen();
                LinearLayout viewer = makeSubPageHeader(f.getName());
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
        LinearLayout overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setBackgroundColor(theme.bgColor);
        overlay.setPadding(theme.dp(this, 12), theme.dp(this, 10), theme.dp(this, 12), theme.dp(this, 10));

        TextView head = new TextView(this);
        head.setText("БЫСТРАЯ ПАНЕЛЬ PAPIHAOS NANO");
        head.setTextColor(theme.fgColor);
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setGravity(Gravity.CENTER);
        head.setPadding(0, 0, 0, theme.dp(this, 10));
        overlay.addView(head);

        LinearLayout toggles = new LinearLayout(this);
        toggles.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = theme.dp(this, 12);
        toggles.setLayoutParams(tlp);

        final WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        final TextView wifiBtn = theme.button(this, (wm != null && wm.isWifiEnabled()) ? "WI-FI: ВКЛ" : "WI-FI: ВЫКЛ", wm != null && wm.isWifiEnabled());
        wifiBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        wifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (wm != null) {
                    boolean next = !wm.isWifiEnabled();
                    wm.setWifiEnabled(next);
                    wifiBtn.setText(next ? "WI-FI: ВКЛ" : "WI-FI: ВЫКЛ");
                    wifiBtn.setBackgroundDrawable(theme.card(MainActivity.this, next));
                    wifiBtn.setTextColor(next ? theme.bgColor : theme.fgColor);
                }
            }
        });

        final TextView torchBtn = theme.button(this, torchOn ? "ФОНАРЬ: ВКЛ" : "ФОНАРЬ: ВЫКЛ", torchOn);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        flp.leftMargin = theme.dp(this, 6);
        torchBtn.setLayoutParams(flp);
        torchBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleTorch();
                torchBtn.setText(torchOn ? "ФОНАРЬ: ВКЛ" : "ФОНАРЬ: ВЫКЛ");
                torchBtn.setBackgroundDrawable(theme.card(MainActivity.this, torchOn));
                torchBtn.setTextColor(torchOn ? theme.bgColor : theme.fgColor);
            }
        });

        toggles.addView(wifiBtn);
        toggles.addView(torchBtn);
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
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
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
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        overlay.addView(volSeek);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
        overlay.addView(spacer);

        TextView lockNowBtn = theme.button(this, "ЗАБЛОКИРОВАТЬ ЭКРАН", false);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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

        shadeView = overlay;
        rootContainer.addView(shadeView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void closeShade() {
        if (shadeView != null) {
            rootContainer.removeView(shadeView);
            shadeView = null;
        }
    }

    private void openSubScreen(View view) {
        closeSubScreen();
        activeSubScreen = view;
        rootContainer.addView(activeSubScreen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void closeSubScreen() {
        if (builtInApps != null) {
            builtInApps.cleanup();
        }
        stopAudio();
        if (activeSubScreen != null) {
            rootContainer.removeView(activeSubScreen);
            activeSubScreen = null;
        }
    }

    private LinearLayout makeSubPageHeader(String titleText) {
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
                closeSubScreen();
            }
        });

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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
        prefs.edit().putString(KEY_TILES, sb.toString()).commit();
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
                            final EditText input = new EditText(MainActivity.this);
                            input.setText(item.label);
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Новое название")
                                    .setView(input)
                                    .setPositiveButton("ОК", new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface d, int w) {
                                            String txt = input.getText().toString().trim().toUpperCase();
                                            if (!txt.isEmpty()) {
                                                item.label = txt;
                                                saveTiles();
                                                renderCurrentPage();
                                            }
                                        }
                                    }).show();
                        } else if (which == 1 && idx > 0) {
                            Collections.swap(tiles, idx, idx - 1);
                            saveTiles();
                            renderCurrentPage();
                        } else if (which == 2 && idx < tiles.size() - 1) {
                            Collections.swap(tiles, idx, idx + 1);
                            saveTiles();
                            renderCurrentPage();
                        } else if (which == 3) {
                            tiles.remove(idx);
                            saveTiles();
                            renderCurrentPage();
                        }
                    }
                }).show();
    }

    private void showAddTileDialog() {
        final List<ResolveInfo> userApps = NanoBootLauncher.getUserAppsOnly(this);
        final PackageManager pm = getPackageManager();
        final List<String> names = new ArrayList<String>();
        final List<String> ids = new ArrayList<String>();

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
                        renderCurrentPage();
                    }
                }).show();
    }

    private void toggleTorch() {
        try {
            if (!torchOn) {
                torchCamera = Camera.open();
                Camera.Parameters p = torchCamera.getParameters();
                p.setFlashMode(Camera.Parameters.FLASH_MODE_TORCH);
                torchCamera.setParameters(p);
                torchCamera.startPreview();
                torchOn = true;
            } else {
                releaseTorch();
            }
        } catch (Exception e) {
            releaseTorch();
            Toast.makeText(this, "Вспышка недоступна", Toast.LENGTH_SHORT).show();
        }
    }

    private void releaseTorch() {
        try {
            if (torchCamera != null) {
                torchCamera.stopPreview();
                torchCamera.release();
                torchCamera = null;
            }
        } catch (Exception ignored) {
        }
        torchOn = false;
    }

    private void stopAudio() {
        try {
            if (activePlayer != null) {
                activePlayer.stop();
                activePlayer.release();
                activePlayer = null;
            }
        } catch (Exception ignored) {
        }
    }
}