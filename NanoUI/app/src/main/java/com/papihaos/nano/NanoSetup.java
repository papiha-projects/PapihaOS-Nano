package com.papihaos.nano;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Environment;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class NanoSetup {

    private static final String PREFS_NAME = "papihaos_nano_prefs";
    private static final String KEY_TILES = "nano_tiles_v4";
    private static final String KEY_SETUP_DONE = "setup_done_v1";

    private static final int TOTAL_STEPS = 6;

    private static final String[][] BUILTIN_APPS = {
            {"sys_phone", "ТЕЛЕФОН"},
            {"sys_sms", "СООБЩЕНИЯ"},
            {"sys_apps", "ПРИЛОЖЕНИЯ"},
            {"sys_market", "ODDMARKET"},
            {"sys_settings", "НАСТРОЙКИ"},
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

    private final boolean[] selectedFlags = new boolean[BUILTIN_APPS.length];
    private FrameLayout container;
    private Runnable onCompleteCallback;
    private int currentStep = 0;
    private String notPipeStatusNote = "Пропущено";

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
        if (builtInApps != null) {
            builtInApps.cleanup();
        }
    }

    public boolean handleBack() {
        if (currentStep > 0) {
            goToStep(currentStep - 1);
            return true;
        }
        return true;
    }

    public View buildSetupView(final Runnable onComplete) {
        this.onCompleteCallback = onComplete;
        this.currentStep = 0;
        loadInitialSelection();

        container = new FrameLayout(ctx);
        container.setBackgroundColor(theme.bgColor);
        container.setClickable(true);

        renderStep();
        return container;
    }

    private void goToStep(int step) {
        cleanup();
        if (step < 0) step = 0;
        if (step >= TOTAL_STEPS) step = TOTAL_STEPS - 1;
        currentStep = step;
        renderStep();
    }

    private void renderStep() {
        if (container == null) return;
        container.removeAllViews();

        View stepView;
        if (currentStep == 0) {
            stepView = buildWelcomeStep();
        } else if (currentStep == 1) {
            stepView = buildWifiStep();
        } else if (currentStep == 2) {
            stepView = buildLockStep();
        } else if (currentStep == 3) {
            stepView = buildAppsStep();
        } else if (currentStep == 4) {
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
        brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        StringBuilder dots = new StringBuilder();
        for (int i = 0; i < TOTAL_STEPS; i++) {
            dots.append(i == currentStep ? "●" : "○");
            if (i < TOTAL_STEPS - 1) dots.append(" ");
        }

        TextView stepTv = new TextView(ctx);
        stepTv.setText(dots.toString() + "  (" + (currentStep + 1) + "/" + TOTAL_STEPS + ")");
        stepTv.setTextColor(theme.fgColor);
        stepTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        stepTv.setTypeface(Typeface.DEFAULT_BOLD);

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
        nextBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, backText != null ? 1.2f : 1f));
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
                goToStep(1);
            }
        }));
        return root;
    }

    // ШАГ 2: WI-FI (ИЛИ ПРОПУСК)
    private View buildWifiStep() {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

        root.addView(createStepHeaderBar());

        View wifiView = builtInApps.buildWifiManagerView(new Runnable() {
            @Override
            public void run() {
                goToStep(0);
            }
        });
        wifiView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(wifiView);

        String nextLabel = isWifiConnected() ? "ДАЛЕЕ →" : "ПРОПУСТИТЬ →";
        root.addView(createNavFooter("← НАЗАД", new Runnable() {
            @Override
            public void run() {
                goToStep(0);
            }
        }, nextLabel, new Runnable() {
            @Override
            public void run() {
                goToStep(2);
            }
        }));
        return root;
    }

    // ШАГ 3: БЛОКИРОВКА ЭКРАНА (ИЛИ ПРОПУСК)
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

        addLockOption(list, (mode == NanoLockScreen.MODE_NONE ? "[*] " : "[ ] ") + "БЕЗ ЗАЩИТЫ (СВАЙП)", mode == NanoLockScreen.MODE_NONE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                lockScreen.setLock(NanoLockScreen.MODE_NONE, "");
                renderStep();
            }
        });

        addLockOption(list, (mode == NanoLockScreen.MODE_PATTERN ? "[*] " : "[ ] ") + "ГРАФИЧЕСКИЙ КЛЮЧ (3×3)", mode == NanoLockScreen.MODE_PATTERN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                lockScreen.showSetPatternDialog(refreshStep);
            }
        });

        addLockOption(list, (mode == NanoLockScreen.MODE_PIN ? "[*] " : "[ ] ") + "ЦИФРОВОЙ PIN-КОД", mode == NanoLockScreen.MODE_PIN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                lockScreen.showSetTextDialog("Задайте цифровой PIN-код", true, NanoLockScreen.MODE_PIN, refreshStep);
            }
        });

        addLockOption(list, (mode == NanoLockScreen.MODE_PASSWORD ? "[*] " : "[ ] ") + "БУКВЕННЫЙ ПАРОЛЬ", mode == NanoLockScreen.MODE_PASSWORD, new View.OnClickListener() {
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
                goToStep(1);
            }
        }, nextLabel, new Runnable() {
            @Override
            public void run() {
                goToStep(3);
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

    // ШАГ 4: ВЫБОР ВСТРОЕННЫХ ПРИЛОЖЕНИЙ ЛАУНЧЕРА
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
                            || "sys_settings".equals(id);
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
                goToStep(2);
            }
        }, "ДАЛЕЕ →", new Runnable() {
            @Override
            public void run() {
                goToStep(4);
            }
        }));
        return root;
    }

    // ШАГ 5: ПРЕДЛОЖЕНИЕ УСТАНОВИТЬ NOTPIPE
    private View buildNotPipeStep() {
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
        final File localApk = findNotPipeApk();

        final TextView statusTv = new TextView(ctx);
        statusTv.setTextColor(theme.fgColor);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, 0, 0, theme.dp(ctx, 10));

        if (installedPkg != null) {
            notPipeStatusNote = "Уже установлен";
            statusTv.setText("[*] NotPipe уже установлен в системе.");
            body.addView(statusTv);

            TextView openBtn = theme.button(ctx, "ОТКРЫТЬ NOTPIPE", false);
            openBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    launchPackage(installedPkg);
                }
            });
            body.addView(openBtn);
        } else if (localApk != null) {
            statusTv.setText("Найден установочный файл: " + localApk.getName());
            body.addView(statusTv);

            TextView installBtn = theme.button(ctx, "УСТАНОВИТЬ NOTPIPE", true);
            installBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    notPipeStatusNote = "Запущена установка APK";
                    installApk(localApk);
                }
            });
            body.addView(installBtn);
        } else {
            statusTv.setText("APK не найден на устройстве (искали в /sdcard/PapihaOS/, Download/ и /system/preinstall/).");
            body.addView(statusTv);

            TextView findBtn = theme.button(ctx, "УСТАНОВИТЬ ПОЗЖЕ / ЧЕРЕЗ ODDMARKET", false);
            findBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    File retryApk = findNotPipeApk();
                    if (retryApk != null) {
                        notPipeStatusNote = "Запущена установка APK";
                        installApk(retryApk);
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
                goToStep(3);
            }
        }, nextLabel, new Runnable() {
            @Override
            public void run() {
                if (findInstalledAppByKeyword("notpipe") != null) {
                    notPipeStatusNote = "Установлен";
                }
                goToStep(5);
            }
        }));
        return root;
    }

    // ШАГ 6: ФИНАЛ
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
        String notPipeState = (findInstalledAppByKeyword("notpipe") != null) ? "Установлен" : notPipeStatusNote;

        TextView summary = new TextView(ctx);
        summary.setText("Итоги настройки:\n\n"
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
                goToStep(4);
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

    private void saveSelectedTiles() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < BUILTIN_APPS.length; i++) {
            if ("sys_settings".equals(BUILTIN_APPS[i][0]) || selectedFlags[i]) {
                sb.append(BUILTIN_APPS[i][0]).append("|").append(BUILTIN_APPS[i][1]).append("\n");
            }
        }

        // Сохраняем уже добавленные пользовательские плитки при повторном запуске мастера
        if (prefs.contains(KEY_TILES)) {
            String oldRaw = prefs.getString(KEY_TILES, "");
            for (String line : oldRaw.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                String[] parts = trimmed.split("\\|", -1);
                if (parts.length >= 2 && !parts[0].startsWith("sys_")) {
                    sb.append(parts[0]).append("|").append(parts[1]).append("\n");
                }
            }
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

    private void installApk(File apk) {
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