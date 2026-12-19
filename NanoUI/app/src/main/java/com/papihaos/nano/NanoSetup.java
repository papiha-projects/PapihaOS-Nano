package com.papihaos.nano;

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
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

public class NanoSetup {

    private static final String PREFS_NAME = "papihaos_nano_prefs";
    private static final String KEY_TILES = "nano_tiles_v4";
    private static final String KEY_SETUP_DONE = "setup_done_v1";

    private static final int TOTAL_STEPS = 7;
    private static final int STEP_WELCOME = 0;
    private static final int STEP_THEME = 1;
    private static final int STEP_WIFI = 2;
    private static final int STEP_LOCK = 3;
    private static final int STEP_APPS = 4;
    private static final int STEP_NOTPIPE = 5;
    private static final int STEP_FINAL = 6;

    private static final String[][] BUILTIN_APPS = {
            {"sys_phone", "ТЕЛЕФОН"},
            {"sys_sms", "СООБЩЕНИЯ"},
            {"sys_apps", "ПРИЛОЖЕНИЯ"},
            {"sys_market", "ODDMARKET"},
            {"sys_settings", "НАСТРОЙКИ"},
            {"sys_clock", "ЧАСЫ"},
            {"sys_camera", "КАМЕРА"},
            {"sys_gallery", "ГАЛЕРЕЯ"},
            {"sys_recorder", "ДИКТОФОН"},
            {"sys_player", "ПЛЕЕР"},
            {"sys_files", "ФАЙЛЫ"},
            {"sys_calc", "КАЛЬКУЛЯТОР"},
            {"sys_cal", "КАЛЕНДАРЬ"},
            {"sys_notes", "ЗАМЕТКИ"}
    };

    private final Context ctx;
    private final NanoTheme theme;
    private final NanoLockScreen lockScreen;
    private final NanoBuiltInApps builtInApps;
    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final boolean[] selectedFlags = new boolean[BUILTIN_APPS.length];
    private FrameLayout container;
    private Runnable onCompleteCallback;
    private int currentStep = STEP_WELCOME;

    private String notPipeStatusNote = "Пропущено";
    private String detectedNotPipePkg = null;
    private String lastRenderedNotPipePkg = null;
    private boolean addNotPipeShortcut = true;
    private boolean isInstallingNotPipe = false;
    private boolean waitingForInstallerResult = false;
    private String installMessage = "";

    private BroadcastReceiver packageReceiver = null;
    private boolean packageReceiverRegistered = false;
    private int notPipePollTicks = 0;

    private final Runnable notPipePollTask = new Runnable() {
        @Override
        public void run() {
            if (currentStep != STEP_NOTPIPE || container == null) return;
            String pkg = findInstalledAppByKeyword("notpipe");
            if (pkg != null) {
                onNotPipeInstalled(pkg, "Установлен");
                return;
            }
            if (waitingForInstallerResult && notPipePollTicks < 12) {
                notPipePollTicks++;
                mainHandler.postDelayed(this, 1000);
            } else {
                waitingForInstallerResult = false;
            }
        }
    };

    public NanoSetup(Context ctx, NanoTheme theme, NanoLockScreen lockScreen, NanoBuiltInApps builtInApps) {
        this.ctx = ctx;
        this.theme = theme;
        this.lockScreen = lockScreen;
        this.builtInApps = builtInApps;
        this.prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        loadInitialSelection();
    }

    public static boolean isSetupDone(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_SETUP_DONE, false);
    }

    public static void markSetupDone(Context ctx) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_SETUP_DONE, true).commit();
    }

    public static void resetSetupDone(Context ctx) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_SETUP_DONE, false).commit();
    }

    public void cleanup() {
        mainHandler.removeCallbacksAndMessages(null);
        unregisterPackageReceiver();
        if (builtInApps != null) {
            builtInApps.cleanup();
        }
    }

    // Вызывать из MainActivity.onResume() для мгновенного обновления статуса NotPipe
    public void onHostResume() {
        if (container == null || currentStep != STEP_NOTPIPE) return;
        String pkg = findInstalledAppByKeyword("notpipe");
        if (pkg != null) {
            onNotPipeInstalled(pkg, "Установлен");
        } else if (waitingForInstallerResult && !isInstallingNotPipe) {
            startNotPipePoll();
        }
    }

    public boolean handleBack() {
        if (currentStep > STEP_WELCOME) {
            goToStep(currentStep - 1);
            return true;
        }
        return true;
    }

    public View buildSetupView(final Runnable onComplete) {
        this.onCompleteCallback = onComplete;
        this.currentStep = STEP_WELCOME;
        this.isInstallingNotPipe = false;
        this.waitingForInstallerResult = false;
        this.installMessage = "";
        loadInitialSelection();

        container = new FrameLayout(ctx);
        container.setBackgroundColor(theme.bgColor);
        container.setClickable(true);

        renderStep();
        return container;
    }

    private void goToStep(int step) {
        cleanup();
        if (step < STEP_WELCOME) step = STEP_WELCOME;
        if (step >= TOTAL_STEPS) step = STEP_FINAL;
        currentStep = step;
        renderStep();
    }

    private void renderStep() {
        if (container == null) return;
        container.setBackgroundColor(theme.bgColor);
        container.removeAllViews();

        View stepView;
        if (currentStep == STEP_WELCOME) {
            stepView = buildWelcomeStep();
        } else if (currentStep == STEP_THEME) {
            stepView = buildThemeStep();
        } else if (currentStep == STEP_WIFI) {
            stepView = buildWifiStep();
        } else if (currentStep == STEP_LOCK) {
            stepView = buildLockStep();
        } else if (currentStep == STEP_APPS) {
            stepView = buildAppsStep();
        } else if (currentStep == STEP_NOTPIPE) {
            stepView = buildNotPipeStep();
        } else {
            stepView = buildFinalStep();
        }

        container.addView(stepView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private LinearLayout createStepHeaderBar() {
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 6));

        TextView brand = new TextView(ctx);
        brand.setText("PAPIHAOS NANO  •  НАСТРОЙКА");
        brand.setTextColor(theme.fgColor);
        brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setSingleLine(true);
        brand.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        StringBuilder dots = new StringBuilder();
        for (int i = 0; i < TOTAL_STEPS; i++) {
            dots.append(i == currentStep ? "●" : "○");
            if (i < TOTAL_STEPS - 1) dots.append(" ");
        }

        TextView stepTv = new TextView(ctx);
        stepTv.setText(dots.toString() + " (" + (currentStep + 1) + "/" + TOTAL_STEPS + ")");
        stepTv.setTextColor(theme.fgColor);
        stepTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        stepTv.setTypeface(Typeface.DEFAULT_BOLD);
        stepTv.setSingleLine(true);

        bar.addView(brand);
        bar.addView(stepTv);
        return bar;
    }

    private LinearLayout createNavFooter(String backText, final Runnable onBack, String nextText, final Runnable onNext) {
        LinearLayout footer = new LinearLayout(ctx);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 6), theme.dp(ctx, 10), theme.dp(ctx, 10));

        if (backText != null) {
            TextView backBtn = theme.button(ctx, backText, false);
            backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            backBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            blp.rightMargin = theme.dp(ctx, 6);
            backBtn.setLayoutParams(blp);
            backBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (onBack != null) onBack.run();
                }
            });
            footer.addView(backBtn);
        }

        TextView nextBtn = theme.button(ctx, nextText, true);
        nextBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        nextBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10));
        nextBtn.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, backText != null ? 1.2f : 1f));
        nextBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onNext != null) onNext.run();
            }
        });
        footer.addView(nextBtn);
        return footer;
    }

    // ШАГ 1: ПРИВЕТСТВИЕ
    private View buildWelcomeStep() {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

        root.addView(createStepHeaderBar());

        ScrollView scroll = new ScrollView(ctx);
        scroll.setFillViewport(true);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER);
        body.setPadding(theme.dp(ctx, 16), theme.dp(ctx, 12), theme.dp(ctx, 16), theme.dp(ctx, 12));

        TextView badge = new TextView(ctx);
        badge.setText("PAPIHAOS NANO");
        badge.setTextColor(theme.fgColor);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(0, 0, 0, theme.dp(ctx, 10));

        TextView title = new TextView(ctx);
        title.setText("Добро пожаловать в PapihaOS Nano!");
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, theme.dp(ctx, 10));

        TextView desc = new TextView(ctx);
        desc.setText("Сейчас мы быстро настроим устройство под тебя:\n\n"
                + "• Тему оформления\n"
                + "• Wi-Fi подключение\n"
                + "• Блокировку экрана\n"
                + "• Встроенные приложения рабочего стола\n"
                + "• Установку NotPipe (YouTube без VPN)");
        desc.setTextColor(theme.fgColor);
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        desc.setBackgroundDrawable(theme.card(ctx, false));
        desc.setPadding(theme.dp(ctx, 12), theme.dp(ctx, 12), theme.dp(ctx, 12), theme.dp(ctx, 12));
        desc.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        body.addView(badge);
        body.addView(title);
        body.addView(desc);

        scroll.addView(body);
        root.addView(scroll);

        root.addView(createNavFooter(null, null, "НАЧАТЬ НАСТРОЙКУ →", new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_THEME);
            }
        }));
        return root;
    }

    // ШАГ 2: ВЫБОР ТЕМЫ ОФОРМЛЕНИЯ
    private View buildThemeStep() {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

        root.addView(createStepHeaderBar());

        LinearLayout headerBox = new LinearLayout(ctx);
        headerBox.setOrientation(LinearLayout.VERTICAL);
        headerBox.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 4), theme.dp(ctx, 10), theme.dp(ctx, 6));

        TextView title = new TextView(ctx);
        title.setText("ВЫБОР ТЕМЫ ОФОРМЛЕНИЯ");
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        headerBox.addView(title);

        TextView cur = new TextView(ctx);
        cur.setText("Сейчас: " + theme.getCurrentPresetName());
        cur.setTextColor(theme.fgColor);
        cur.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        cur.setPadding(0, theme.dp(ctx, 2), 0, 0);
        headerBox.addView(cur);

        root.addView(headerBox);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 2), theme.dp(ctx, 10), theme.dp(ctx, 6));

        NanoTheme.ThemePreset[] presets = NanoTheme.getPresets();
        int currentIdx = theme.getCurrentPresetIndex();

        for (int i = 0; i < presets.length; i++) {
            final int idx = i;
            final NanoTheme.ThemePreset p = presets[i];
            boolean selected = (i == currentIdx);

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundDrawable(theme.card(ctx, selected));
            row.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 7), theme.dp(ctx, 10), theme.dp(ctx, 7));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = theme.dp(ctx, 6);
            row.setLayoutParams(rlp);

            LinearLayout swatch = theme.makePresetSwatch(ctx, p, 28);

            LinearLayout info = new LinearLayout(ctx);
            info.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ilp.leftMargin = theme.dp(ctx, 10);
            info.setLayoutParams(ilp);

            TextView nameTv = new TextView(ctx);
            nameTv.setText((selected ? "[*] " : "[ ] ") + p.name);
            nameTv.setTextColor(selected ? theme.bgColor : theme.fgColor);
            nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            nameTv.setTypeface(Typeface.DEFAULT_BOLD);

            TextView hexTv = new TextView(ctx);
            hexTv.setText("Фон: " + p.bgHex + "  •  Текст: " + p.fgHex);
            hexTv.setTextColor(selected ? theme.bgColor : theme.fgColor);
            hexTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);

            info.addView(nameTv);
            info.addView(hexTv);

            row.addView(swatch);
            row.addView(info);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    theme.applyPreset(idx);
                    renderStep();
                }
            });
            list.addView(row);
        }

        TextView customBtn = theme.button(ctx, "СВОИ ЦВЕТА (#HEX)", currentIdx == -1);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = theme.dp(ctx, 4);
        customBtn.setLayoutParams(clp);
        customBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                theme.showCustomHexDialog(ctx, new Runnable() {
                    @Override
                    public void run() {
                        renderStep();
                    }
                });
            }
        });
        list.addView(customBtn);

        scroll.addView(list);
        root.addView(scroll);

        root.addView(createNavFooter("← НАЗАД", new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_WELCOME);
            }
        }, "ДАЛЕЕ →", new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_WIFI);
            }
        }));
        return root;
    }

    // ШАГ 3: WI-FI (ИЛИ ПРОПУСК)
    private View buildWifiStep() {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

        root.addView(createStepHeaderBar());

        View wifiView = builtInApps.buildWifiManagerView(new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_THEME);
            }
        });
        wifiView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(wifiView);

        String nextLabel = isWifiConnected() ? "ДАЛЕЕ →" : "ПРОПУСТИТЬ →";
        root.addView(createNavFooter("← НАЗАД", new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_THEME);
            }
        }, nextLabel, new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_LOCK);
            }
        }));
        return root;
    }

    // ШАГ 4: БЛОКИРОВКА ЭКРАНА (ИЛИ ПРОПУСК)
    private View buildLockStep() {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

        root.addView(createStepHeaderBar());

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 6), theme.dp(ctx, 10), theme.dp(ctx, 6));

        TextView title = new TextView(ctx);
        title.setText("БЛОКИРОВКА ЭКРАНА");
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, theme.dp(ctx, 4));
        list.addView(title);

        TextView curInfo = new TextView(ctx);
        curInfo.setText("Сейчас выбрано: " + lockScreen.getModeLabel());
        curInfo.setTextColor(theme.fgColor);
        curInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        curInfo.setPadding(0, 0, 0, theme.dp(ctx, 10));
        list.addView(curInfo);

        final int mode = lockScreen.getMode();
        final Runnable refreshStep = new Runnable() {
            @Override
            public void run() {
                renderStep();
            }
        };

        addLockOption(list, (mode == NanoLockScreen.MODE_NONE ? "[*] " : "[ ] ") + "БЕЗ ЗАЩИТЫ (СВАЙП)",
                mode == NanoLockScreen.MODE_NONE, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        lockScreen.setLock(NanoLockScreen.MODE_NONE, "");
                        renderStep();
                    }
                });

        addLockOption(list, (mode == NanoLockScreen.MODE_PATTERN ? "[*] " : "[ ] ") + "ГРАФИЧЕСКИЙ КЛЮЧ (3×3)",
                mode == NanoLockScreen.MODE_PATTERN, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        lockScreen.showSetPatternDialog(refreshStep);
                    }
                });

        addLockOption(list, (mode == NanoLockScreen.MODE_PIN ? "[*] " : "[ ] ") + "ЦИФРОВОЙ PIN-КОД",
                mode == NanoLockScreen.MODE_PIN, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        lockScreen.showSetTextDialog("Задайте цифровой PIN-код", true, NanoLockScreen.MODE_PIN, refreshStep);
                    }
                });

        addLockOption(list, (mode == NanoLockScreen.MODE_PASSWORD ? "[*] " : "[ ] ") + "БУКВЕННЫЙ ПАРОЛЬ",
                mode == NanoLockScreen.MODE_PASSWORD, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        lockScreen.showSetTextDialog("Задайте буквенно-цифровой пароль", false, NanoLockScreen.MODE_PASSWORD, refreshStep);
                    }
                });

        TextView hint = new TextView(ctx);
        hint.setText("Поменять защиту можно в любой момент в «Настройках Nano».");
        hint.setTextColor(theme.fgColor);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        hint.setPadding(0, theme.dp(ctx, 4), 0, 0);
        list.addView(hint);

        scroll.addView(list);
        root.addView(scroll);

        String nextLabel = (mode == NanoLockScreen.MODE_NONE) ? "ПРОПУСТИТЬ →" : "ДАЛЕЕ →";
        root.addView(createNavFooter("← НАЗАД", new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_WIFI);
            }
        }, nextLabel, new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_APPS);
            }
        }));
        return root;
    }

    private void addLockOption(LinearLayout parent, String text, boolean active, View.OnClickListener listener) {
        TextView btn = theme.button(ctx, text, active);
        btn.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = theme.dp(ctx, 7);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(listener);
        parent.addView(btn);
    }

    // ШАГ 5: ВЫБОР ВСТРОЕННЫХ ПРИЛОЖЕНИЙ ЛАУНЧЕРА
    private View buildAppsStep() {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

        root.addView(createStepHeaderBar());

        LinearLayout headerBox = new LinearLayout(ctx);
        headerBox.setOrientation(LinearLayout.VERTICAL);
        headerBox.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 4), theme.dp(ctx, 10), theme.dp(ctx, 6));

        TextView title = new TextView(ctx);
        title.setText("ПРИЛОЖЕНИЯ НА РАБОЧЕМ СТОЛЕ");
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        headerBox.addView(title);

        TextView sub = new TextView(ctx);
        sub.setText("Выбери встроенные модули PapihaOS Nano («Настройки» обязательны):");
        sub.setTextColor(theme.fgColor);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        sub.setPadding(0, theme.dp(ctx, 2), 0, theme.dp(ctx, 6));
        headerBox.addView(sub);

        LinearLayout presetsRow = new LinearLayout(ctx);
        presetsRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView allBtn = theme.button(ctx, "ВЫБРАТЬ ВСЁ", false);
        allBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        allBtn.setPadding(theme.dp(ctx, 6), theme.dp(ctx, 6), theme.dp(ctx, 6), theme.dp(ctx, 6));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        alp.rightMargin = theme.dp(ctx, 5);
        allBtn.setLayoutParams(alp);
        allBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (int i = 0; i < selectedFlags.length; i++) selectedFlags[i] = true;
                renderStep();
            }
        });

        TextView minBtn = theme.button(ctx, "МИНИМУМ", false);
        minBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        minBtn.setPadding(theme.dp(ctx, 6), theme.dp(ctx, 6), theme.dp(ctx, 6), theme.dp(ctx, 6));
        minBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        minBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (int i = 0; i < BUILTIN_APPS.length; i++) {
                    String id = BUILTIN_APPS[i][0];
                    selectedFlags[i] = "sys_phone".equals(id)
                            || "sys_sms".equals(id)
                            || "sys_apps".equals(id)
                            || "sys_settings".equals(id)
                            || "sys_clock".equals(id);
                }
                renderStep();
            }
        });

        presetsRow.addView(allBtn);
        presetsRow.addView(minBtn);
        headerBox.addView(presetsRow);
        root.addView(headerBox);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 2), theme.dp(ctx, 10), theme.dp(ctx, 6));

        for (int i = 0; i < BUILTIN_APPS.length; i++) {
            final int idx = i;
            final String id = BUILTIN_APPS[i][0];
            final String name = BUILTIN_APPS[i][1];
            final boolean required = "sys_settings".equals(id);
            boolean checked = required || selectedFlags[i];

            String label = (checked ? "[*] " : "[ ] ") + name + (required ? " (ОБЯЗ.)" : "");
            final TextView rowBtn = theme.button(ctx, label, checked);
            rowBtn.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            rowBtn.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 9), theme.dp(ctx, 10), theme.dp(ctx, 9));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = theme.dp(ctx, 5);
            rowBtn.setLayoutParams(rlp);

            rowBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (required) {
                        Toast.makeText(ctx, "«Настройки» нужны для управления оболочкой", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    selectedFlags[idx] = !selectedFlags[idx];
                    boolean nowOn = selectedFlags[idx];
                    rowBtn.setText((nowOn ? "[*] " : "[ ] ") + name);
                    rowBtn.setBackgroundDrawable(theme.card(ctx, nowOn));
                    rowBtn.setTextColor(nowOn ? theme.bgColor : theme.fgColor);
                }
            });
            list.addView(rowBtn);
        }

        scroll.addView(list);
        root.addView(scroll);

        root.addView(createNavFooter("← НАЗАД", new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_LOCK);
            }
        }, "ДАЛЕЕ →", new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_NOTPIPE);
            }
        }));
        return root;
    }

    // ШАГ 6: NOTPIPE (ПОПЫТКА ТИХОЙ УСТАНОВКИ + ОТКАТ НА СТАНДАРТНЫЙ УСТАНОВЩИК + ЯРЛЫК)
    private View buildNotPipeStep() {
        ensurePackageReceiverRegistered();

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

        root.addView(createStepHeaderBar());

        ScrollView scroll = new ScrollView(ctx);
        scroll.setFillViewport(true);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_VERTICAL);
        body.setPadding(theme.dp(ctx, 14), theme.dp(ctx, 10), theme.dp(ctx, 14), theme.dp(ctx, 10));

        TextView title = new TextView(ctx);
        title.setText("Не хотите установить NotPipe?");
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, theme.dp(ctx, 10));
        body.addView(title);

        TextView desc = new TextView(ctx);
        desc.setText("NotPipe — лёгкий форк YouTube для старых Android-устройств.\n\n"
                + "• Работает без VPN в России\n"
                + "• Адаптирован под старое железо и малый объём ОЗУ");
        desc.setTextColor(theme.fgColor);
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        desc.setBackgroundDrawable(theme.card(ctx, false));
        desc.setPadding(theme.dp(ctx, 12), theme.dp(ctx, 12), theme.dp(ctx, 12), theme.dp(ctx, 12));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.bottomMargin = theme.dp(ctx, 12);
        desc.setLayoutParams(dlp);
        body.addView(desc);

        final String installedPkg = findInstalledAppByKeyword("notpipe");
        detectedNotPipePkg = installedPkg;
        lastRenderedNotPipePkg = installedPkg;
        final File localApk = findNotPipeApk();

        final TextView statusTv = new TextView(ctx);
        statusTv.setTextColor(theme.fgColor);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, 0, 0, theme.dp(ctx, 10));

        if (installedPkg != null) {
            waitingForInstallerResult = false;
            isInstallingNotPipe = false;
            if (addNotPipeShortcut) {
                ensureNotPipeTileInPrefs(installedPkg);
                notPipeStatusNote = "Установлен (ярлык в меню)";
                statusTv.setText("[*] NotPipe установлен! Ярлык «NOTPIPE» добавлен в главное меню.");
            } else {
                notPipeStatusNote = "Установлен (без ярлыка)";
                statusTv.setText("[*] NotPipe установлен в системе.");
            }
            body.addView(statusTv);

            TextView shortcutToggle = theme.button(
                    ctx,
                    (addNotPipeShortcut ? "[*] " : "[ ] ") + "ДОБАВИТЬ ЯРЛЫК В ГЛАВНОЕ МЕНЮ",
                    addNotPipeShortcut
            );
            shortcutToggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stlp.bottomMargin = theme.dp(ctx, 8);
            shortcutToggle.setLayoutParams(stlp);
            shortcutToggle.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    addNotPipeShortcut = !addNotPipeShortcut;
                    if (addNotPipeShortcut) {
                        ensureNotPipeTileInPrefs(installedPkg);
                    }
                    renderStep();
                }
            });
            body.addView(shortcutToggle);

            TextView openBtn = theme.button(ctx, "ОТКРЫТЬ NOTPIPE", false);
            openBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    launchPackage(installedPkg);
                }
            });
            body.addView(openBtn);
        } else if (isInstallingNotPipe) {
            statusTv.setText("... Идёт установка NotPipe, подождите...");
            body.addView(statusTv);

            TextView waitBtn = theme.button(ctx, "УСТАНОВКА...", false);
            body.addView(waitBtn);
        } else if (localApk != null) {
            String extra = (installMessage != null && !installMessage.isEmpty()) ? ("\n" + installMessage) : "";
            statusTv.setText("Найден файл: " + localApk.getName() + extra);
            body.addView(statusTv);

            TextView installBtn = theme.button(ctx, "УСТАНОВИТЬ NOTPIPE", true);
            installBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isInstallingNotPipe) return;
                    addNotPipeShortcut = true;
                    installNotPipeInBackground(localApk);
                }
            });
            body.addView(installBtn);
        } else {
            statusTv.setText("APK не найден (искали в /sdcard/PapihaOS/, Download/ и /system/preinstall/).");
            body.addView(statusTv);

            TextView findBtn = theme.button(ctx, "УСТАНОВИТЬ ПОЗЖЕ / ЧЕРЕЗ ODDMARKET", false);
            findBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    File retryApk = findNotPipeApk();
                    if (retryApk != null) {
                        addNotPipeShortcut = true;
                        installNotPipeInBackground(retryApk);
                    } else {
                        openOddMarketOrHint();
                    }
                }
            });
            body.addView(findBtn);
        }

        scroll.addView(body);
        root.addView(scroll);

        String nextLabel = (installedPkg != null) ? "ДАЛЕЕ →" : "ПРОПУСТИТЬ →";
        root.addView(createNavFooter("← НАЗАД", new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_APPS);
            }
        }, nextLabel, new Runnable() {
            @Override
            public void run() {
                String checkPkg = findInstalledAppByKeyword("notpipe");
                if (checkPkg != null) {
                    detectedNotPipePkg = checkPkg;
                    if (addNotPipeShortcut) {
                        ensureNotPipeTileInPrefs(checkPkg);
                        notPipeStatusNote = "Установлен (ярлык в меню)";
                    } else {
                        notPipeStatusNote = "Установлен";
                    }
                }
                goToStep(STEP_FINAL);
            }
        }));
        return root;
    }

    private void onNotPipeInstalled(String pkg, String sourceNote) {
        if (pkg == null) return;
        boolean stateChanged = !pkg.equals(lastRenderedNotPipePkg) || isInstallingNotPipe || waitingForInstallerResult;
        detectedNotPipePkg = pkg;
        isInstallingNotPipe = false;
        waitingForInstallerResult = false;
        installMessage = "";
        mainHandler.removeCallbacks(notPipePollTask);

        if (addNotPipeShortcut) {
            ensureNotPipeTileInPrefs(pkg);
            notPipeStatusNote = sourceNote + " (ярлык в меню)";
        } else {
            notPipeStatusNote = sourceNote;
        }

        if (stateChanged) {
            Toast.makeText(ctx, "NotPipe установлен!", Toast.LENGTH_SHORT).show();
            if (container != null && currentStep == STEP_NOTPIPE) {
                renderStep();
            }
        }
    }

    private void installNotPipeInBackground(final File apk) {
        if (apk == null || !apk.exists()) return;
        isInstallingNotPipe = true;
        waitingForInstallerResult = true;
        installMessage = "";
        notPipeStatusNote = "Идёт установка...";
        renderStep();

        final String apkPath = apk.getAbsolutePath();
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean silentOk = runPmInstallDirect(apkPath);
                if (!silentOk) {
                    silentOk = runPmInstallWithSu(apkPath);
                }

                String installedAfterSilent = null;
                if (silentOk) {
                    for (int attempt = 0; attempt < 5; attempt++) {
                        installedAfterSilent = findInstalledAppByKeyword("notpipe");
                        if (installedAfterSilent != null) break;
                        try {
                            Thread.sleep(400);
                        } catch (InterruptedException ignored) {
                            break;
                        }
                    }
                }

                final boolean finalSilentOk = silentOk;
                final String finalPkg = installedAfterSilent;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        isInstallingNotPipe = false;
                        if (finalPkg != null) {
                            onNotPipeInstalled(finalPkg, "Установлен в фоне");
                            return;
                        }
                        if (finalSilentOk) {
                            installMessage = "Фоновая установка завершена, обновляем список...";
                            if (container != null && currentStep == STEP_NOTPIPE) {
                                renderStep();
                            }
                            startNotPipePoll();
                            return;
                        }
                        installMessage = "Подтвердите установку в открывшемся окне.";
                        notPipeStatusNote = "Открыт установщик APK";
                        if (container != null && currentStep == STEP_NOTPIPE) {
                            renderStep();
                        }
                        launchStandardInstaller(apk);
                        startNotPipePoll();
                    }
                });
            }
        }).start();
    }

    private boolean runPmInstallDirect(String apkPath) {
        Process proc = null;
        BufferedReader br = null;
        try {
            proc = new ProcessBuilder("pm", "install", "-r", apkPath)
                    .redirectErrorStream(true)
                    .start();
            br = new BufferedReader(new InputStreamReader(proc.getInputStream()));
            StringBuilder out = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                out.append(line).append('\n');
            }
            int code = proc.waitFor();
            return code == 0 && out.toString().toLowerCase().contains("success");
        } catch (Exception ignored) {
            return false;
        } finally {
            if (br != null) {
                try {
                    br.close();
                } catch (Exception ignored) {
                }
            }
            if (proc != null) {
                try {
                    proc.destroy();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private boolean runPmInstallWithSu(String apkPath) {
        Process proc = null;
        BufferedReader br = null;
        DataOutputStream dos = null;
        try {
            proc = new ProcessBuilder("su")
                    .redirectErrorStream(true)
                    .start();
            dos = new DataOutputStream(proc.getOutputStream());
            String escaped = apkPath.replace("'", "'\\''");
            dos.writeBytes("pm install -r '" + escaped + "'\n");
            dos.writeBytes("exit\n");
            dos.flush();
            dos.close();
            dos = null;

            br = new BufferedReader(new InputStreamReader(proc.getInputStream()));
            StringBuilder out = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                out.append(line).append('\n');
            }
            int code = proc.waitFor();
            return code == 0 && out.toString().toLowerCase().contains("success");
        } catch (Exception ignored) {
            return false;
        } finally {
            if (dos != null) {
                try {
                    dos.close();
                } catch (Exception ignored) {
                }
            }
            if (br != null) {
                try {
                    br.close();
                } catch (Exception ignored) {
                }
            }
            if (proc != null) {
                try {
                    proc.destroy();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void startNotPipePoll() {
        notPipePollTicks = 0;
        mainHandler.removeCallbacks(notPipePollTask);
        mainHandler.postDelayed(notPipePollTask, 1000);
    }

    private void ensurePackageReceiverRegistered() {
        if (packageReceiverRegistered) return;
        packageReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                Uri data = intent.getData();
                String changedPkg = (data != null) ? data.getEncodedSchemeSpecificPart() : "";
                if (changedPkg != null && changedPkg.toLowerCase().contains("notpipe")) {
                    onNotPipeInstalled(changedPkg, "Установлен");
                } else {
                    String found = findInstalledAppByKeyword("notpipe");
                    if (found != null) {
                        onNotPipeInstalled(found, "Установлен");
                    }
                }
            }
        };
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_PACKAGE_ADDED);
            filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
            filter.addDataScheme("package");
            ctx.registerReceiver(packageReceiver, filter);
            packageReceiverRegistered = true;
        } catch (Exception ignored) {
            packageReceiverRegistered = false;
        }
    }

    private void unregisterPackageReceiver() {
        if (!packageReceiverRegistered || packageReceiver == null) return;
        try {
            ctx.unregisterReceiver(packageReceiver);
        } catch (Exception ignored) {
        }
        packageReceiverRegistered = false;
        packageReceiver = null;
    }

    // ШАГ 7: ФИНАЛ
    private View buildFinalStep() {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

        root.addView(createStepHeaderBar());

        ScrollView scroll = new ScrollView(ctx);
        scroll.setFillViewport(true);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER);
        body.setPadding(theme.dp(ctx, 14), theme.dp(ctx, 12), theme.dp(ctx, 14), theme.dp(ctx, 12));

        TextView title = new TextView(ctx);
        title.setText("Всё готово!\nПриятного использования!");
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, theme.dp(ctx, 12));
        body.addView(title);

        int count = countSelectedBuiltIn();
        String npPkg = findInstalledAppByKeyword("notpipe");
        String notPipeState;
        if (npPkg != null) {
            notPipeState = addNotPipeShortcut ? "Установлен (ярлык в меню)" : "Установлен (без ярлыка)";
        } else {
            notPipeState = notPipeStatusNote;
        }

        TextView summary = new TextView(ctx);
        summary.setText("Итоги настройки:\n\n"
                + "• Тема: " + theme.getCurrentPresetName() + "\n"
                + "• Wi-Fi: " + getWifiSummary() + "\n"
                + "• Блокировка: " + lockScreen.getModeLabel() + "\n"
                + "• Встроенных плиток: " + count + " из " + BUILTIN_APPS.length + "\n"
                + "• NotPipe: " + notPipeState);
        summary.setTextColor(theme.fgColor);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        summary.setBackgroundDrawable(theme.card(ctx, false));
        summary.setPadding(theme.dp(ctx, 12), theme.dp(ctx, 12), theme.dp(ctx, 12), theme.dp(ctx, 12));
        summary.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(summary);

        scroll.addView(body);
        root.addView(scroll);

        root.addView(createNavFooter("← НАЗАД", new Runnable() {
            @Override
            public void run() {
                goToStep(STEP_NOTPIPE);
            }
        }, "ЗАПУСТИТЬ NANO →", new Runnable() {
            @Override
            public void run() {
                saveSelectedTiles();
                markSetupDone(ctx);
                cleanup();
                if (onCompleteCallback != null) onCompleteCallback.run();
            }
        }));
        return root;
    }

    private void loadInitialSelection() {
        detectedNotPipePkg = findInstalledAppByKeyword("notpipe");
        addNotPipeShortcut = true;

        if (!prefs.contains(KEY_TILES)) {
            for (int i = 0; i < selectedFlags.length; i++) selectedFlags[i] = true;
            return;
        }
        String raw = prefs.getString(KEY_TILES, "");
        List<String> existingIds = new ArrayList<String>();
        for (String line : raw.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String[] parts = trimmed.split("\\|", -1);
            if (parts.length >= 2) {
                existingIds.add(parts[0]);
            }
        }
        for (int i = 0; i < BUILTIN_APPS.length; i++) {
            String id = BUILTIN_APPS[i][0];
            selectedFlags[i] = "sys_settings".equals(id) || existingIds.contains(id);
        }
    }

    private int countSelectedBuiltIn() {
        int count = 0;
        for (int i = 0; i < BUILTIN_APPS.length; i++) {
            if ("sys_settings".equals(BUILTIN_APPS[i][0]) || selectedFlags[i]) {
                count++;
            }
        }
        return count;
    }

    private String buildAllBuiltInRaw() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < BUILTIN_APPS.length; i++) {
            sb.append(BUILTIN_APPS[i][0]).append("|").append(BUILTIN_APPS[i][1]).append("\n");
        }
        return sb.toString();
    }

    private void ensureNotPipeTileInPrefs(String pkg) {
        if (pkg == null || pkg.trim().isEmpty()) return;
        String raw = prefs.contains(KEY_TILES) ? prefs.getString(KEY_TILES, "") : buildAllBuiltInRaw();
        if (raw == null) raw = "";
        for (String line : raw.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String[] parts = trimmed.split("\\|", -1);
            if (parts.length >= 2 && pkg.equals(parts[0])) {
                return;
            }
        }
        StringBuilder sb = new StringBuilder(raw);
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') {
            sb.append('\n');
        }
        sb.append(pkg).append("|NOTPIPE\n");
        prefs.edit().putString(KEY_TILES, sb.toString()).commit();
    }

    private void saveSelectedTiles() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < BUILTIN_APPS.length; i++) {
            if ("sys_settings".equals(BUILTIN_APPS[i][0]) || selectedFlags[i]) {
                sb.append(BUILTIN_APPS[i][0]).append("|").append(BUILTIN_APPS[i][1]).append("\n");
            }
        }

        String notPipePkg = findInstalledAppByKeyword("notpipe");
        if (notPipePkg == null) notPipePkg = detectedNotPipePkg;
        boolean hasNotPipeTile = false;

        // Сохраняем пользовательские плитки при повторном запуске мастера
        if (prefs.contains(KEY_TILES)) {
            String oldRaw = prefs.getString(KEY_TILES, "");
            for (String line : oldRaw.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                String[] parts = trimmed.split("\\|", -1);
                if (parts.length >= 2 && !parts[0].startsWith("sys_")) {
                    if (notPipePkg != null && notPipePkg.equals(parts[0])) {
                        if (!addNotPipeShortcut) continue;
                        hasNotPipeTile = true;
                    }
                    sb.append(parts[0]).append("|").append(parts[1]).append("\n");
                }
            }
        }

        if (addNotPipeShortcut && notPipePkg != null && !hasNotPipeTile) {
            sb.append(notPipePkg).append("|NOTPIPE\n");
        }

        prefs.edit().putString(KEY_TILES, sb.toString()).commit();
    }

    private boolean isWifiConnected() {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null || !wm.isWifiEnabled()) return false;
            WifiInfo info = wm.getConnectionInfo();
            if (info != null && info.getSSID() != null) {
                String ssid = info.getSSID().replace("\"", "").trim();
                return !ssid.isEmpty() && !"<unknown ssid>".equalsIgnoreCase(ssid) && !"0x".equalsIgnoreCase(ssid);
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private String getWifiSummary() {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null || !wm.isWifiEnabled()) return "Выключен";
            WifiInfo info = wm.getConnectionInfo();
            if (info != null && info.getSSID() != null) {
                String ssid = info.getSSID().replace("\"", "").trim();
                if (!ssid.isEmpty() && !"<unknown ssid>".equalsIgnoreCase(ssid) && !"0x".equalsIgnoreCase(ssid)) {
                    return ssid;
                }
            }
            return "Включён (не подключён)";
        } catch (Exception ignored) {
        }
        return "Не настроен";
    }

    private File findNotPipeApk() {
        File sd = Environment.getExternalStorageDirectory();
        File[] exactCandidates = {
                new File(sd, "PapihaOS/NotPipe.apk"),
                new File(sd, "Download/NotPipe.apk"),
                new File(sd, "NotPipe.apk"),
                new File("/system/preinstall/NotPipe.apk"),
                new File("/system/app/NotPipe.apk")
        };
        for (File f : exactCandidates) {
            if (f != null && f.exists() && f.isFile()) return f;
        }

        File[] scanDirs = {
                new File(sd, "PapihaOS"),
                new File(sd, "Download"),
                new File("/system/preinstall")
        };
        for (File dir : scanDirs) {
            if (dir == null || !dir.exists() || !dir.isDirectory()) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (f.isFile()) {
                    String n = f.getName().toLowerCase();
                    if (n.contains("notpipe") && n.endsWith(".apk")) {
                        return f;
                    }
                }
            }
        }
        return null;
    }

    private String findInstalledAppByKeyword(String keyword) {
        try {
            PackageManager pm = ctx.getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> all = pm.queryIntentActivities(main, 0);
            for (ResolveInfo ri : all) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName.toLowerCase();
                String lbl = ri.loadLabel(pm).toString().toLowerCase();
                if (pkg.contains(keyword) || lbl.contains(keyword)) {
                    return ri.activityInfo.packageName;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void launchStandardInstaller(File apk) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(ctx, "Ошибка запуска установки: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void launchPackage(String pkg) {
        try {
            Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
            }
        } catch (Exception e) {
            Toast.makeText(ctx, "Не удалось открыть приложение", Toast.LENGTH_SHORT).show();
        }
    }

    private void openOddMarketOrHint() {
        final String oddPkg = findInstalledAppByKeyword("oddmarket");
        if (oddPkg != null) {
            new AlertDialog.Builder(ctx)
                    .setTitle("Установка NotPipe")
                    .setMessage("Локальный NotPipe.apk не найден. Открыть OddMarket для поиска или установить вручную позже?")
                    .setPositiveButton("Открыть OddMarket", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            notPipeStatusNote = "Открыт OddMarket";
                            waitingForInstallerResult = true;
                            launchPackage(oddPkg);
                        }
                    })
                    .setNegativeButton("Позже", null)
                    .show();
        } else {
            new AlertDialog.Builder(ctx)
                    .setTitle("NotPipe.apk не найден")
                    .setMessage("Чтобы мастер мог поставить NotPipe автоматически, положи файл NotPipe.apk в папку:\n\n"
                            + "/sdcard/PapihaOS/NotPipe.apk\nили в прошивке:\n/system/preinstall/NotPipe.apk")
                    .setPositiveButton("ОК", null)
                    .show();
        }
    }
}