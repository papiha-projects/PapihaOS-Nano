package com.papihaos.nano;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.StatFs;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private SharedPreferences prefs;
    private NanoTheme theme;
    private NanoLockScreen lockScreen;
    private NanoBuiltInApps builtInApps;

    private boolean editMode = false;
    private boolean isLocked = true;
    private int currentPage = 0;

    private TextView clockView;
    private TextView dateView;
    private TextView trayBarView;
    private final Handler clockHandler = new Handler();

    private MediaPlayer mediaPlayer;
    private String playingTrackName = "";

    private static class TileItem {
        String id;
        String title;
        String subtitle;
        String pkgName;
        boolean isSystem;

        TileItem(String id, String title, String subtitle, String pkgName, boolean isSystem) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.pkgName = pkgName;
            this.isSystem = isSystem;
        }
    }

    private final List<TileItem> tiles = new ArrayList<TileItem>();

    private final Runnable clockRunnable = new Runnable() {
        @Override
        public void run() {
            updateClock();
            clockHandler.postDelayed(this, 1000);
        }
    };

    private final BroadcastReceiver powerReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                isLocked = true;
                showLockScreen();
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                if (isLocked) {
                    showLockScreen();
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN
        );
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        );

        prefs = getSharedPreferences("papihaos_nano_prefs", MODE_PRIVATE);
        theme = new NanoTheme(this);
        lockScreen = new NanoLockScreen(this, theme);
        builtInApps = new NanoBuiltInApps(this, theme);

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(powerReceiver, filter);

        loadTiles();
        showLockScreen();
        clockHandler.post(clockRunnable);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) {
            try {
                sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        clockHandler.removeCallbacks(clockRunnable);
        builtInApps.cleanup();
        try {
            unregisterReceiver(powerReceiver);
        } catch (Exception ignored) {
        }
        if (mediaPlayer != null) {
            try {
                mediaPlayer.release();
            } catch (Exception ignored) {
            }
            mediaPlayer = null;
        }
    }

    private void showLockScreen() {
        builtInApps.cleanup();
        isLocked = true;
        setContentView(lockScreen.buildLockView(new Runnable() {
            @Override
            public void run() {
                isLocked = false;
                buildMainScreen();
            }
        }));
    }

    private void loadTiles() {
        tiles.clear();
        String saved = prefs.getString("tiles_data", null);
        if (saved == null) {
            tiles.add(new TileItem("phone", "ТЕЛЕФОН", "Вызовы и набор", null, true));
            tiles.add(new TileItem("sms", "СООБЩЕНИЯ", "Свои SMS", null, true));
            tiles.add(new TileItem("oddmarket", "ODDMARKET", "Магазин игр", "ru.oddmarket.app", true));
            tiles.add(new TileItem("apps", "ПРИЛОЖЕНИЯ", "Все программы", null, true));
            tiles.add(new TileItem("media", "МЕДИАПЛЕЕР", "Музыка и файлы", null, true));
            tiles.add(new TileItem("camera", "КАМЕРА", "Своя камера", null, true));
            tiles.add(new TileItem("gallery", "ГАЛЕРЕЯ", "Свои снимки", null, true));
            tiles.add(new TileItem("notes", "ЗАМЕТКИ", "Блокнот", null, true));
            tiles.add(new TileItem("calc", "КАЛЬКУЛЯТОР", "Расчёты", null, true));
            tiles.add(new TileItem("calendar", "КАЛЕНДАРЬ", "Дата и месяц", null, true));
            tiles.add(new TileItem("files", "ФАЙЛЫ", "Память и SD", null, true));
            tiles.add(new TileItem("settings", "НАСТРОЙКИ", "Система и темы", null, true));
            saveTiles();
        } else {
            String[] rows = saved.split(";;");
            for (String row : rows) {
                if (row.trim().isEmpty()) continue;
                String[] parts = row.split("\\|", -1);
                if (parts.length >= 5) {
                    tiles.add(new TileItem(
                            parts[0],
                            parts[1],
                            parts[2],
                            parts[3].isEmpty() ? null : parts[3],
                            "1".equals(parts[4])
                    ));
                }
            }
        }
    }

    private void saveTiles() {
        StringBuilder sb = new StringBuilder();
        for (TileItem t : tiles) {
            sb.append(t.id).append("|")
                    .append(t.title).append("|")
                    .append(t.subtitle).append("|")
                    .append(t.pkgName == null ? "" : t.pkgName).append("|")
                    .append(t.isSystem ? "1" : "0").append(";;");
        }
        prefs.edit().putString("tiles_data", sb.toString()).commit();
    }

    private void buildMainScreen() {
        builtInApps.cleanup();
        int pageSize = 6;
        int totalPages = Math.max(1, (int) Math.ceil(tiles.size() / (double) pageSize));
        if (currentPage >= totalPages) currentPage = totalPages - 1;
        if (currentPage < 0) currentPage = 0;

        LinearLayout rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(theme.bgColor);
        rootLayout.setPadding(theme.dp(this, 8), theme.dp(this, 4), theme.dp(this, 8), theme.dp(this, 6));

        // Заметный верхний трей шторки
        trayBarView = new TextView(this);
        trayBarView.setText("▼ ШТОРКА  •  АКБ: " + getBatteryPercent() + "%  •  NANO ▼");
        trayBarView.setTextColor(theme.bgColor);
        trayBarView.setBackgroundColor(theme.fgColor);
        trayBarView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        trayBarView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        trayBarView.setGravity(Gravity.CENTER);
        trayBarView.setPadding(0, theme.dp(this, 3), 0, theme.dp(this, 3));
        LinearLayout.LayoutParams trayLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trayLp.bottomMargin = theme.dp(this, 6);
        trayBarView.setLayoutParams(trayLp);
        trayBarView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openQuickShade();
            }
        });
        rootLayout.addView(trayBarView);

        // Верхняя панель с часами и кнопкой Правка
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(theme.dp(this, 2), 0, theme.dp(this, 2), theme.dp(this, 6));

        LinearLayout clockBox = new LinearLayout(this);
        clockBox.setOrientation(LinearLayout.VERTICAL);
        clockBox.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        clockView = new TextView(this);
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        clockView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        clockView.setTextColor(theme.fgColor);

        dateView = new TextView(this);
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        dateView.setTextColor(theme.fgColor);

        clockBox.addView(clockView);
        clockBox.addView(dateView);

        TextView editBtn = theme.button(this, editMode ? "ГОТОВО" : "ПРАВКА", editMode);
        editBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        editBtn.setPadding(theme.dp(this, 8), theme.dp(this, 5), theme.dp(this, 8), theme.dp(this, 5));
        editBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editMode = !editMode;
                buildMainScreen();
            }
        });

        header.addView(clockBox);
        header.addView(editBtn);
        rootLayout.addView(header);

        // Сетка плиток 2x3 текущей страницы
        LinearLayout gridBox = new LinearLayout(this);
        gridBox.setOrientation(LinearLayout.VERTICAL);
        gridBox.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        int startIdx = currentPage * pageSize;
        int endIdx = Math.min(tiles.size(), startIdx + pageSize);

        for (int i = startIdx; i < endIdx; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            rlp.bottomMargin = theme.dp(this, 6);
            row.setLayoutParams(rlp);

            row.addView(createTileView(tiles.get(i), i, true));
            if (i + 1 < endIdx) {
                row.addView(createTileView(tiles.get(i + 1), i + 1, false));
            } else {
                View spacer = new View(this);
                spacer.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                row.addView(spacer);
            }
            gridBox.addView(row);
        }

        if (editMode) {
            TextView addBtn = theme.button(this, "+ ДОБАВИТЬ ПЛИТКУ", true);
            addBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            addBtn.setPadding(theme.dp(this, 6), theme.dp(this, 8), theme.dp(this, 6), theme.dp(this, 8));
            addBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showAddAppDialog(-1);
                }
            });
            gridBox.addView(addBtn);
        }

        rootLayout.addView(gridBox);

        // Нижняя панель навигации страниц (точки и стрелки)
        LinearLayout pagerBar = new LinearLayout(this);
        pagerBar.setOrientation(LinearLayout.HORIZONTAL);
        pagerBar.setGravity(Gravity.CENTER);
        pagerBar.setPadding(0, theme.dp(this, 2), 0, 0);

        TextView prevBtn = theme.button(this, "◀", false);
        prevBtn.setPadding(theme.dp(this, 10), theme.dp(this, 3), theme.dp(this, 10), theme.dp(this, 3));
        prevBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPage > 0) {
                    currentPage--;
                    buildMainScreen();
                }
            }
        });

        TextView dots = new TextView(this);
        StringBuilder dotStr = new StringBuilder();
        for (int p = 0; p < totalPages; p++) {
            dotStr.append(p == currentPage ? " ● " : " ○ ");
        }
        dots.setText(dotStr.toString());
        dots.setTextColor(theme.fgColor);
        dots.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        dots.setPadding(theme.dp(this, 8), 0, theme.dp(this, 8), 0);

        TextView nextBtn = theme.button(this, "▶", false);
        nextBtn.setPadding(theme.dp(this, 10), theme.dp(this, 3), theme.dp(this, 10), theme.dp(this, 3));
        nextBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int maxP = Math.max(1, (int) Math.ceil(tiles.size() / 6.0));
                if (currentPage < maxP - 1) {
                    currentPage++;
                    buildMainScreen();
                }
            }
        });

        pagerBar.addView(prevBtn);
        pagerBar.addView(dots);
        pagerBar.addView(nextBtn);
        rootLayout.addView(pagerBar);

        // Свайп-жесты: сверху вниз = Шторка, влево/вправо = Страницы
        rootLayout.setOnTouchListener(new View.OnTouchListener() {
            float downX = 0, downY = 0;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = event.getX();
                    downY = event.getY();
                } else if (event.getAction() == MotionEvent.ACTION_UP) {
                    float dx = event.getX() - downX;
                    float dy = event.getY() - downY;
                    if (Math.abs(dy) > Math.abs(dx) && dy > theme.dp(MainActivity.this, 45) && downY < theme.dp(MainActivity.this, 90)) {
                        openQuickShade();
                        return true;
                    } else if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > theme.dp(MainActivity.this, 45)) {
                        int maxP = Math.max(1, (int) Math.ceil(tiles.size() / 6.0));
                        if (dx < 0 && currentPage < maxP - 1) {
                            currentPage++;
                            buildMainScreen();
                            return true;
                        } else if (dx > 0 && currentPage > 0) {
                            currentPage--;
                            buildMainScreen();
                            return true;
                        }
                    }
                }
                return false;
            }
        });

        setContentView(rootLayout);
        updateClock();
    }

    private View createTileView(final TileItem item, final int index, boolean isLeft) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(theme.dp(this, 8), theme.dp(this, 6), theme.dp(this, 8), theme.dp(this, 6));
        card.setBackgroundDrawable(theme.card(this, false));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (isLeft) lp.rightMargin = theme.dp(this, 3);
        else lp.leftMargin = theme.dp(this, 3);
        card.setLayoutParams(lp);

        TextView title = new TextView(this);
        title.setText(editMode ? "[✎] " + item.title : item.title);
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);

        TextView sub = new TextView(this);
        sub.setText(editMode ? "Заменить / удалить" : item.subtitle);
        sub.setTextColor(theme.fgColor);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);

        card.addView(title);
        card.addView(sub);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (editMode) showTileEditMenu(index);
                else handleTileClick(item);
            }
        });

        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                editMode = !editMode;
                buildMainScreen();
                return true;
            }
        });

        return card;
    }

    private void showTileEditMenu(final int index) {
        String[] options = new String[]{"Заменить на другое приложение", "Удалить плитку"};
        new AlertDialog.Builder(this)
                .setTitle("Плитка: " + tiles.get(index).title)
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            showAddAppDialog(index);
                        } else if (which == 1) {
                            tiles.remove(index);
                            saveTiles();
                            buildMainScreen();
                        }
                    }
                }).show();
    }

    private void showAddAppDialog(final int replaceIndex) {
        final PackageManager pm = getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        final List<ResolveInfo> appList = pm.queryIntentActivities(mainIntent, 0);

        final List<String> names = new ArrayList<String>();
        final List<String> pkgs = new ArrayList<String>();
        for (ResolveInfo ri : appList) {
            String pkg = ri.activityInfo.packageName;
            if (!pkg.equals(getPackageName())) {
                names.add(ri.loadLabel(pm).toString());
                pkgs.add(pkg);
            }
        }

        if (names.isEmpty()) {
            Toast.makeText(this, "Нет сторонних приложений", Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle(replaceIndex >= 0 ? "Заменить на..." : "Добавить на рабочий стол")
                .setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        TileItem newItem = new TileItem(
                                "app_" + System.currentTimeMillis(),
                                names.get(which).toUpperCase(),
                                "Приложение",
                                pkgs.get(which),
                                false
                        );
                        if (replaceIndex >= 0) tiles.set(replaceIndex, newItem);
                        else tiles.add(newItem);
                        saveTiles();
                        buildMainScreen();
                    }
                }).show();
    }

    private void handleTileClick(TileItem item) {
        try {
            if (!item.isSystem && item.pkgName != null) {
                Intent launch = getPackageManager().getLaunchIntentForPackage(item.pkgName);
                if (launch != null) startActivity(launch);
                return;
            }
            if ("phone".equals(item.id)) {
                openDialerScreen();
            } else if ("sms".equals(item.id)) {
                setContentView(builtInApps.buildSmsView(new Runnable() {
                    @Override
                    public void run() {
                        buildMainScreen();
                    }
                }));
            } else if ("oddmarket".equals(item.id)) {
                Intent odd = getPackageManager().getLaunchIntentForPackage("ru.oddmarket.app");
                if (odd != null) startActivity(odd);
                else Toast.makeText(this, "OddMarket не установлен в системе", Toast.LENGTH_SHORT).show();
            } else if ("apps".equals(item.id)) {
                openAllAppsScreen();
            } else if ("media".equals(item.id)) {
                openFilesAndPlayerScreen(Environment.getExternalStorageDirectory(), true);
            } else if ("camera".equals(item.id)) {
                setContentView(builtInApps.buildCameraView(new Runnable() {
                    @Override
                    public void run() {
                        buildMainScreen();
                    }
                }));
            } else if ("gallery".equals(item.id)) {
                setContentView(builtInApps.buildGalleryView(new Runnable() {
                    @Override
                    public void run() {
                        buildMainScreen();
                    }
                }));
            } else if ("notes".equals(item.id)) {
                openNotesScreen();
            } else if ("calc".equals(item.id)) {
                openCalculatorScreen();
            } else if ("calendar".equals(item.id)) {
                openCalendarScreen();
            } else if ("files".equals(item.id)) {
                openFilesAndPlayerScreen(Environment.getExternalStorageDirectory(), false);
            } else if ("settings".equals(item.id)) {
                openSettingsScreen();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Ошибка модуля: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    // Встроенный Телефон с прямым вызовом ACTION_CALL и кнопкой <<
    private void openDialerScreen() {
        LinearLayout layout = createSubScreen("ТЕЛЕФОН");
        final StringBuilder num = new StringBuilder();

        final TextView screen = new TextView(this);
        screen.setText("");
        screen.setHint("Введите номер...");
        screen.setHintTextColor(theme.fgColor);
        screen.setTextColor(theme.fgColor);
        screen.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        screen.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        screen.setGravity(Gravity.CENTER);
        screen.setPadding(theme.dp(this, 8), theme.dp(this, 10), theme.dp(this, 8), theme.dp(this, 10));
        screen.setBackgroundDrawable(theme.card(this, false));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = theme.dp(this, 6);
        screen.setLayoutParams(slp);
        layout.addView(screen);

        String[][] pad = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"*", "0", "#"}
        };

        for (String[] r : pad) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            rlp.bottomMargin = theme.dp(this, 4);
            row.setLayoutParams(rlp);

            for (final String digit : r) {
                TextView btn = theme.button(this, digit, false);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                blp.leftMargin = theme.dp(this, 2);
                blp.rightMargin = theme.dp(this, 2);
                btn.setLayoutParams(blp);
                btn.setPadding(0, 0, 0, 0);
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        num.append(digit);
                        screen.setText(num.toString());
                    }
                });
                row.addView(btn);
            }
            layout.addView(row);
        }

        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView callBtn = theme.button(this, "ПОЗВОНИТЬ", true);
        callBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        callBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (num.length() > 0) {
                    try {
                        Intent call = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num.toString())));
                        startActivity(call);
                    } catch (Exception e) {
                        startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num.toString()))));
                    }
                }
            }
        });

        TextView delBtn = theme.button(this, "<<", false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dlp.leftMargin = theme.dp(this, 6);
        delBtn.setLayoutParams(dlp);
        delBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (num.length() > 0) {
                    num.deleteCharAt(num.length() - 1);
                    screen.setText(num.toString());
                }
            }
        });

        bottomRow.addView(callBtn);
        bottomRow.addView(delBtn);
        layout.addView(bottomRow);
        setContentView(layout);
    }

    // Встроенный Калькулятор
    private void openCalculatorScreen() {
        LinearLayout layout = createSubScreen("КАЛЬКУЛЯТОР");
        final TextView display = new TextView(this);
        display.setText("0");
        display.setTextColor(theme.fgColor);
        display.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        display.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        display.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        display.setPadding(theme.dp(this, 10), theme.dp(this, 12), theme.dp(this, 10), theme.dp(this, 12));
        display.setBackgroundDrawable(theme.card(this, false));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.bottomMargin = theme.dp(this, 8);
        display.setLayoutParams(dlp);
        layout.addView(display);

        final double[] firstVal = {0};
        final String[] pendingOp = {""};
        final boolean[] clearNext = {true};

        String[][] btns = {
                {"7", "8", "9", "/"},
                {"4", "5", "6", "*"},
                {"1", "2", "3", "-"},
                {"C", "0", "=", "+"}
        };

        for (String[] r : btns) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            rlp.bottomMargin = theme.dp(this, 4);
            row.setLayoutParams(rlp);

            for (final String k : r) {
                boolean isOp = "/".equals(k) || "*".equals(k) || "-".equals(k) || "+".equals(k) || "=".equals(k);
                TextView b = theme.button(this, k, isOp);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                blp.leftMargin = theme.dp(this, 2);
                blp.rightMargin = theme.dp(this, 2);
                b.setLayoutParams(blp);
                b.setPadding(0, 0, 0, 0);

                b.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if ("C".equals(k)) {
                            display.setText("0");
                            firstVal[0] = 0;
                            pendingOp[0] = "";
                            clearNext[0] = true;
                        } else if ("+".equals(k) || "-".equals(k) || "*".equals(k) || "/".equals(k)) {
                            firstVal[0] = Double.parseDouble(display.getText().toString());
                            pendingOp[0] = k;
                            clearNext[0] = true;
                        } else if ("=".equals(k)) {
                            if (!pendingOp[0].isEmpty()) {
                                double second = Double.parseDouble(display.getText().toString());
                                double res = firstVal[0];
                                if ("+".equals(pendingOp[0])) res += second;
                                else if ("-".equals(pendingOp[0])) res -= second;
                                else if ("*".equals(pendingOp[0])) res *= second;
                                else if ("/".equals(pendingOp[0])) res = (second != 0) ? (res / second) : 0;
                                if (res == (long) res) display.setText(String.valueOf((long) res));
                                else display.setText(String.valueOf(res));
                                pendingOp[0] = "";
                                clearNext[0] = true;
                            }
                        } else {
                            if (clearNext[0] || "0".equals(display.getText().toString())) {
                                display.setText(k);
                                clearNext[0] = false;
                            } else {
                                display.setText(display.getText().toString() + k);
                            }
                        }
                    }
                });
                row.addView(b);
            }
            layout.addView(row);
        }
        setContentView(layout);
    }

    // Встроенный Календарь
    private void openCalendarScreen() {
        final Calendar cal = Calendar.getInstance();
        renderCalendarMonth(cal);
    }

    private void renderCalendarMonth(final Calendar cal) {
        LinearLayout layout = createSubScreen("КАЛЕНДАРЬ");

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(0, 0, 0, theme.dp(this, 8));

        TextView prev = theme.button(this, "<", false);
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cal.add(Calendar.MONTH, -1);
                renderCalendarMonth(cal);
            }
        });

        TextView monthLabel = new TextView(this);
        monthLabel.setText(new SimpleDateFormat("LLLL yyyy", new Locale("ru")).format(cal.getTime()).toUpperCase());
        monthLabel.setTextColor(theme.fgColor);
        monthLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        monthLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        monthLabel.setGravity(Gravity.CENTER);
        monthLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView next = theme.button(this, ">", false);
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cal.add(Calendar.MONTH, 1);
                renderCalendarMonth(cal);
            }
        });

        nav.addView(prev);
        nav.addView(monthLabel);
        nav.addView(next);
        layout.addView(nav);

        String[] weekDays = {"ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС"};
        LinearLayout weekRow = new LinearLayout(this);
        weekRow.setOrientation(LinearLayout.HORIZONTAL);
        for (String wd : weekDays) {
            TextView tv = new TextView(this);
            tv.setText(wd);
            tv.setTextColor(theme.fgColor);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            tv.setGravity(Gravity.CENTER);
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            weekRow.addView(tv);
        }
        layout.addView(weekRow);

        Calendar temp = (Calendar) cal.clone();
        temp.set(Calendar.DAY_OF_MONTH, 1);
        int firstDow = temp.get(Calendar.DAY_OF_WEEK) - 2;
        if (firstDow < 0) firstDow = 6;
        int daysInMonth = temp.getActualMaximum(Calendar.DAY_OF_MONTH);
        Calendar today = Calendar.getInstance();

        int dayCounter = 1;
        for (int r = 0; r < 6; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            for (int c = 0; c < 7; c++) {
                TextView cell = new TextView(this);
                cell.setGravity(Gravity.CENTER);
                cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                clp.setMargins(2, 2, 2, 2);
                cell.setLayoutParams(clp);

                int idx = r * 7 + c;
                if (idx >= firstDow && dayCounter <= daysInMonth) {
                    boolean isToday = (dayCounter == today.get(Calendar.DAY_OF_MONTH)
                            && cal.get(Calendar.MONTH) == today.get(Calendar.MONTH)
                            && cal.get(Calendar.YEAR) == today.get(Calendar.YEAR));
                    cell.setText(String.valueOf(dayCounter));
                    cell.setTextColor(isToday ? theme.bgColor : theme.fgColor);
                    cell.setBackgroundDrawable(theme.card(this, isToday));
                    dayCounter++;
                }
                row.addView(cell);
            }
            layout.addView(row);
        }
        setContentView(layout);
    }

    // Встроенные Заметки
    private void openNotesScreen() {
        LinearLayout layout = createSubScreen("ЗАМЕТКИ");
        final EditText editor = new EditText(this);
        editor.setText(prefs.getString("nano_note", "PapihaOS Nano — мои заметки..."));
        editor.setTextColor(theme.fgColor);
        editor.setBackgroundDrawable(theme.card(this, false));
        editor.setPadding(theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10));
        editor.setGravity(Gravity.TOP);
        editor.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView saveBtn = theme.button(this, "СОХРАНИТЬ ЗАМЕТКУ", true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = theme.dp(this, 8);
        saveBtn.setLayoutParams(slp);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit().putString("nano_note", editor.getText().toString()).commit();
                Toast.makeText(MainActivity.this, "Сохранено!", Toast.LENGTH_SHORT).show();
            }
        });

        layout.addView(editor);
        layout.addView(saveBtn);
        setContentView(layout);
    }

    // Встроенный Медиаплеер и Файловый менеджер (/sdcard)
    private void openFilesAndPlayerScreen(final File dir, final boolean audioOnly) {
        LinearLayout layout = createSubScreen(audioOnly ? "МЕДИАПЛЕЕР" : "ФАЙЛЫ SD");

        if (mediaPlayer != null && mediaPlayer.isPlaying()) {
            TextView stopBtn = theme.button(this, "■ ОСТАНОВИТЬ: " + playingTrackName, true);
            LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stlp.bottomMargin = theme.dp(this, 6);
            stopBtn.setLayoutParams(stlp);
            stopBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mediaPlayer.stop();
                    mediaPlayer.release();
                    mediaPlayer = null;
                    openFilesAndPlayerScreen(dir, audioOnly);
                }
            });
            layout.addView(stopBtn);
        }

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        if (dir.getParentFile() != null && !dir.equals(Environment.getExternalStorageDirectory())) {
            TextView up = makeMenuRow(".. (На уровень выше)");
            up.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openFilesAndPlayerScreen(dir.getParentFile(), audioOnly);
                }
            });
            list.addView(up);
        }

        File[] files = dir.listFiles();
        if (files != null) {
            for (final File f : files) {
                String name = f.getName();
                boolean isAudio = name.toLowerCase().endsWith(".mp3")
                        || name.toLowerCase().endsWith(".wav")
                        || name.toLowerCase().endsWith(".ogg");
                if (audioOnly && !f.isDirectory() && !isAudio) continue;

                TextView row = makeMenuRow((f.isDirectory() ? "[ПАПКА] " : "") + name);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (f.isDirectory()) {
                            openFilesAndPlayerScreen(f, audioOnly);
                        } else if (f.getName().toLowerCase().endsWith(".mp3")
                                || f.getName().toLowerCase().endsWith(".wav")
                                || f.getName().toLowerCase().endsWith(".ogg")) {
                            playAudioFile(f, dir, audioOnly);
                        } else {
                            Toast.makeText(MainActivity.this,
                                    f.getName() + " (" + (f.length() / 1024) + " КБ)", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
                list.addView(row);
            }
        }

        scroll.addView(list);
        layout.addView(scroll);
        setContentView(layout);
    }

    private void playAudioFile(File file, File currentDir, boolean audioOnly) {
        try {
            if (mediaPlayer != null) {
                mediaPlayer.release();
            }
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(file.getAbsolutePath());
            mediaPlayer.prepare();
            mediaPlayer.start();
            playingTrackName = file.getName();
            openFilesAndPlayerScreen(currentDir, audioOnly);
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось воспроизвести: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    // Все приложения
    private void openAllAppsScreen() {
        LinearLayout layout = createSubScreen("ВСЕ ПРИЛОЖЕНИЯ");
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        final PackageManager pm = getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(mainIntent, 0);

        for (final ResolveInfo ri : apps) {
            final String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            TextView row = makeMenuRow(ri.loadLabel(pm).toString());
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent i = pm.getLaunchIntentForPackage(pkg);
                    if (i != null) startActivity(i);
                }
            });
            list.addView(row);
        }
        scroll.addView(list);
        layout.addView(scroll);
        setContentView(layout);
    }

    // Полноценная Шторка с ползунками яркости/громкости и тумблерами
    private void openQuickShade() {
        LinearLayout layout = createSubScreen("ШТОРКА УПРАВЛЕНИЯ");
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        final WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        final TextView wifiBtn = makeMenuRow("WI-FI: " + (wifi != null && wifi.isWifiEnabled() ? "ВКЛ" : "ВЫКЛ"));
        wifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (wifi != null) {
                    wifi.setWifiEnabled(!wifi.isWifiEnabled());
                    openQuickShade();
                }
            }
        });

        final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        TextView btBtn = makeMenuRow("BLUETOOTH: " + (bt != null && bt.isEnabled() ? "ВКЛ" : "ВЫКЛ"));
        btBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt != null) {
                    if (bt.isEnabled()) bt.disable();
                    else bt.enable();
                    openQuickShade();
                }
            }
        });

        TextView dataBtn = makeMenuRow("ПЕРЕДАЧА ДАННЫХ (SIM)");
        dataBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS));
            }
        });

        list.addView(wifiBtn);
        list.addView(btBtn);
        list.addView(dataBtn);

        // Ползунок яркости
        list.addView(makeSliderLabel("ЯРКОСТЬ ЭКРАНА"));
        SeekBar brightSeek = new SeekBar(this);
        brightSeek.setMax(100);
        brightSeek.setProgress(80);
        brightSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = Math.max(0.05f, progress / 100f);
                getWindow().setAttributes(lp);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        list.addView(brightSeek);

        // Ползунки громкости (Медиа, Уведомления, Будильник)
        final AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        list.addView(makeVolumeSlider(am, AudioManager.STREAM_MUSIC, "ГРОМКОСТЬ МЕДИА"));
        list.addView(makeVolumeSlider(am, AudioManager.STREAM_NOTIFICATION, "ГРОМКОСТЬ УВЕДОМЛЕНИЙ"));
        list.addView(makeVolumeSlider(am, AudioManager.STREAM_ALARM, "ГРОМКОСТЬ БУДИЛЬНИКА"));

        TextView lockNowBtn = theme.button(this, "ЗАБЛОКИРОВАТЬ ЭКРАН", true);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = theme.dp(this, 10);
        lockNowBtn.setLayoutParams(llp);
        lockNowBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLockScreen();
            }
        });
        list.addView(lockNowBtn);

        scroll.addView(list);
        layout.addView(scroll);
        setContentView(layout);
    }

    private TextView makeSliderLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(theme.fgColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setPadding(0, theme.dp(this, 6), 0, theme.dp(this, 2));
        return tv;
    }

    private View makeVolumeSlider(final AudioManager am, final int stream, String title) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(makeSliderLabel(title));

        SeekBar sb = new SeekBar(this);
        sb.setMax(am.getStreamMaxVolume(stream));
        sb.setProgress(am.getStreamVolume(stream));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                am.setStreamVolume(stream, progress, 0);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        box.addView(sb);
        return box;
    }

    // Настройки Nano (со своими менеджерами Wi-Fi, Bluetooth, Сбросом и Блокировкой)
    private void openSettingsScreen() {
        LinearLayout layout = createSubScreen("НАСТРОЙКИ NANO");
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        TextView lockCfgBtn = makeMenuRow("БЛОКИРОВКА ЭКРАНА (PIN / КЛЮЧ / ПАРОЛЬ)");
        lockCfgBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setContentView(lockScreen.buildSettingsView(
                        new Runnable() {
                            @Override
                            public void run() {
                                openSettingsScreen();
                            }
                        },
                        new Runnable() {
                            @Override
                            public void run() {
                                showLockScreen();
                            }
                        }
                ));
            }
        });

        TextView themesBtn = makeMenuRow("ТЕМЫ И ЦВЕТА ОФОРМЛЕНИЯ");
        themesBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                theme.showThemeDialog(MainActivity.this, new Runnable() {
                    @Override
                    public void run() {
                        openSettingsScreen();
                    }
                });
            }
        });

        TextView wifiBtn = makeMenuRow("WI-FI СЕТИ (МЕНЕДЖЕР NANO)");
        wifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setContentView(builtInApps.buildWifiManagerView(new Runnable() {
                    @Override
                    public void run() {
                        openSettingsScreen();
                    }
                }));
            }
        });

        TextView btBtn = makeMenuRow("BLUETOOTH (МЕНЕДЖЕР NANO)");
        btBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setContentView(builtInApps.buildBluetoothManagerView(new Runnable() {
                    @Override
                    public void run() {
                        openSettingsScreen();
                    }
                }));
            }
        });

        TextView aboutBtn = makeMenuRow("ОБ УСТРОЙСТВЕ (ПОЛНАЯ ИНФА)");
        aboutBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openAboutDeviceScreen();
            }
        });

        TextView resetBtn = makeMenuRow("СБРОС НАСТРОЕК");
        resetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setContentView(builtInApps.buildResetView(
                        new Runnable() {
                            @Override
                            public void run() {
                                openSettingsScreen();
                            }
                        },
                        new Runnable() {
                            @Override
                            public void run() {
                                theme = new NanoTheme(MainActivity.this);
                                loadTiles();
                                buildMainScreen();
                            }
                        }
                ));
            }
        });

        TextView bootAndroidBtn = theme.button(this, "BOOT ANDROID (AOSP LAUNCHER)", true);
        bootAndroidBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launchStockAndroidLauncher();
            }
        });

        list.addView(lockCfgBtn);
        list.addView(themesBtn);
        list.addView(wifiBtn);
        list.addView(btBtn);
        list.addView(aboutBtn);
        list.addView(resetBtn);
        list.addView(bootAndroidBtn);
        scroll.addView(list);
        layout.addView(scroll);
        setContentView(layout);
    }

    private void openAboutDeviceScreen() {
        LinearLayout layout = createSubScreen("ОБ УСТРОЙСТВЕ");
        ScrollView scroll = new ScrollView(this);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);

        StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
        long totalStorage = ((long) stat.getBlockCount() * (long) stat.getBlockSize()) / (1024 * 1024);
        long freeStorage = ((long) stat.getAvailableBlocks() * (long) stat.getBlockSize()) / (1024 * 1024);

        String info =
                "ОБОЛОЧКА: PapihaOS Nano v1.0\n" +
                        "МОДЕЛЬ: " + Build.MANUFACTURER + " " + Build.MODEL + "\n" +
                        "УСТРОЙСТВО / ПЛАТА: " + Build.DEVICE + " / " + Build.BOARD + "\n" +
                        "ПРОЦЕССОР (ABI): " + Build.CPU_ABI + "\n" +
                        "ЖЕЛЕЗО: " + Build.HARDWARE + "\n" +
                        "ВЕРСИЯ ANDROID: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n" +
                        "НОМЕР СБОРКИ: " + Build.DISPLAY + "\n" +
                        "ЯДРО LINUX: " + System.getProperty("os.version") + "\n" +
                        "ЭКРАН: " + dm.widthPixels + "x" + dm.heightPixels + " (" + dm.densityDpi + " dpi)\n" +
                        "СВОБОДНО ОЗУ: " + (mi.availMem / (1024 * 1024)) + " МБ\n" +
                        "ПАМЯТЬ DATA: " + freeStorage + " МБ свободно / " + totalStorage + " МБ всего";

        TextView tv = new TextView(this);
        tv.setText(info);
        tv.setTextColor(theme.fgColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setPadding(theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10), theme.dp(this, 10));
        tv.setBackgroundDrawable(theme.card(this, false));

        scroll.addView(tv);
        layout.addView(scroll);
        setContentView(layout);
    }

    private void launchStockAndroidLauncher() {
        PackageManager pm = getPackageManager();
        Intent homeIntent = new Intent(Intent.ACTION_MAIN);
        homeIntent.addCategory(Intent.CATEGORY_HOME);
        List<ResolveInfo> list = pm.queryIntentActivities(homeIntent, 0);
        for (ResolveInfo ri : list) {
            if (!ri.activityInfo.packageName.equals(getPackageName())) {
                Intent launch = new Intent(Intent.ACTION_MAIN);
                launch.addCategory(Intent.CATEGORY_HOME);
                launch.setComponent(new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name));
                startActivity(launch);
                return;
            }
        }
        Toast.makeText(this, "Другой AOSP Launcher не найден в системе", Toast.LENGTH_SHORT).show();
    }

    private LinearLayout createSubScreen(String titleText) {
        builtInApps.cleanup();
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
                buildMainScreen();
            }
        });

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = theme.dp(this, 10);
        title.setLayoutParams(tlp);

        top.addView(back);
        top.addView(title);
        layout.addView(top);
        return layout;
    }

    private TextView makeMenuRow(String text) {
        TextView tv = theme.button(this, text, false);
        tv.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = theme.dp(this, 6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private int getBatteryPercent() {
        try {
            Intent intent = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent != null) {
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (level >= 0 && scale > 0) return (level * 100) / scale;
            }
        } catch (Exception ignored) {
        }
        return 100;
    }

    private void updateClock() {
        if (clockView != null && dateView != null && !isLocked) {
            Date now = new Date();
            clockView.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(now));
            dateView.setText(new SimpleDateFormat("EEE, d MMM", new Locale("ru")).format(now).toUpperCase());
        }
        if (trayBarView != null && !isLocked) {
            trayBarView.setText("▼ ШТОРКА  •  АКБ: " + getBatteryPercent() + "%  •  NANO ▼");
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (!isLocked) {
                buildMainScreen();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
