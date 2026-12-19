package com.papihaos.nano;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Vibrator;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public class NanoClock {

    public static final int TAB_CLOCK = 0;
    public static final int TAB_ALARMS = 1;
    public static final int TAB_STOPWATCH = 2;
    public static final int TAB_TIMER = 3;

    public static final String EXTRA_TRIGGER_TYPE = "nano_clock_trigger_type";
    public static final String EXTRA_ALARM_ID = "nano_clock_alarm_id";
    public static final String EXTRA_ALARM_LABEL = "nano_clock_alarm_label";
    public static final String TYPE_ALARM = "alarm";
    public static final String TYPE_TIMER = "timer";

    private static final String PREFS_NAME = "papihaos_nano_prefs";
    private static final String KEY_ALARMS = "nano_clock_alarms_v1";
    private static final String KEY_NEXT_ID = "nano_clock_next_id";
    private static final String KEY_LAST_FIRED = "nano_clock_last_fired";

    private static final String KEY_SW_RUNNING = "nano_clock_sw_running";
    private static final String KEY_SW_ACCUM = "nano_clock_sw_accum";
    private static final String KEY_SW_START_ELAPSED = "nano_clock_sw_start_elapsed";
    private static final String KEY_SW_LAPS = "nano_clock_sw_laps";

    private static final String KEY_TIMER_SET_MS = "nano_clock_timer_set_ms";
    private static final String KEY_TIMER_REM_MS = "nano_clock_timer_rem_ms";
    private static final String KEY_TIMER_END_WALL = "nano_clock_timer_end_wall";
    private static final String KEY_TIMER_RUNNING = "nano_clock_timer_running";

    private static final int REQ_ALARM_BASE = 41000;
    private static final int REQ_TIMER = 42001;
    private static final int REQ_SNOOZE = 42002;
    private static final long DEFAULT_TIMER_MS = 5L * 60L * 1000L;
    private static final long MAX_TIMER_MS = 99L * 3600L * 1000L + 59L * 60L * 1000L + 59L * 1000L;
    private static final long AUTO_STOP_RING_MS = 120000L;

    private static final Locale RU_LOCALE = new Locale("ru");
    private static final String[] DAY_SHORT = {"ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС"};

    // Фиксированные GMT-смещения не зависят от устаревшей базы часовых поясов Android 2.3.5
    private static final String[][] WORLD_ZONES = {
            {"КАЛИНИНГРАД", "GMT+2"},
            {"МОСКВА", "GMT+3"},
            {"ЕКАТЕРИНБУРГ", "GMT+5"},
            {"НОВОСИБИРСК", "GMT+7"},
            {"ВЛАДИВОСТОК", "GMT+10"},
            {"ЛОНДОН (UTC)", "GMT+0"},
            {"НЬЮ-ЙОРК", "GMT-5"}
    };

    public static class TriggerEvent {
        public final boolean isTimer;
        public final int alarmId;
        public final String label;

        public TriggerEvent(boolean isTimer, int alarmId, String label) {
            this.isTimer = isTimer;
            this.alarmId = alarmId;
            this.label = label;
        }
    }

    private static class AlarmItem {
        int id;
        int hour;
        int minute;
        boolean enabled;
        int daysMask; // bit 0 = ПН .. bit 6 = ВС; 0 = один раз
        String label;

        AlarmItem(int id, int hour, int minute, boolean enabled, int daysMask, String label) {
            this.id = id;
            this.hour = hour;
            this.minute = minute;
            this.enabled = enabled;
            this.daysMask = daysMask;
            this.label = label != null ? label : "";
        }
    }

    private final Context ctx;
    private final NanoTheme theme;
    private final SharedPreferences prefs;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final List<AlarmItem> alarms = new ArrayList<AlarmItem>();

    private int currentTab = TAB_CLOCK;
    private FrameLayout contentHost;
    private final TextView[] tabButtons = new TextView[4];
    private Dialog activeDialog = null;
    private NanoBuiltInApps.NanoKeyboard activeDialogKeyboard = null;

    // Ссылки для обновления текста на месте без пересоздания View
    private TextView bigClockView;
    private TextView clockDateView;
    private TextView nextAlarmView;
    private TextView[] worldTimeViews;

    private TextView swDisplayView;
    private TextView swStartPauseBtn;
    private TextView swLapResetBtn;
    private LinearLayout swLapsContainer;

    private TextView timerDisplayView;
    private TextView timerStartPauseBtn;
    private LinearLayout timerConfigBox;

    // Состояние секундомера
    private boolean swRunning = false;
    private long swAccumMs = 0L;
    private long swStartElapsed = 0L;
    private final List<Long> swLaps = new ArrayList<Long>();

    // Состояние таймера
    private long timerSetMs = DEFAULT_TIMER_MS;
    private long timerRemMs = DEFAULT_TIMER_MS;
    private long timerEndWall = 0L;
    private boolean timerRunning = false;

    // Сигнал срабатывания (звук + вибрация)
    private boolean isRinging = false;
    private MediaPlayer ringPlayer = null;
    private ToneGenerator ringToneGen = null;
    private Vibrator ringVibrator = null;

    private final Runnable clockTickTask = new Runnable() {
        @Override
        public void run() {
            if (contentHost == null || currentTab != TAB_CLOCK) return;
            updateClockTabViews();
            uiHandler.postDelayed(this, 1000);
        }
    };

    private final Runnable swTickTask = new Runnable() {
        @Override
        public void run() {
            if (contentHost == null || currentTab != TAB_STOPWATCH) return;
            updateStopwatchDisplay();
            if (swRunning) {
                uiHandler.postDelayed(this, 100);
            }
        }
    };

    private final Runnable timerTickTask = new Runnable() {
        @Override
        public void run() {
            if (contentHost == null || currentTab != TAB_TIMER) return;
            updateTimerDisplay();
            if (timerRunning) {
                uiHandler.postDelayed(this, 250);
            }
        }
    };

    private final Runnable toneBeepTask = new Runnable() {
        @Override
        public void run() {
            if (!isRinging || ringToneGen == null) return;
            try {
                ringToneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 350);
            } catch (Exception ignored) {
            }
            uiHandler.postDelayed(this, 900);
        }
    };

    private final Runnable autoStopRingTask = new Runnable() {
        @Override
        public void run() {
            stopRinging();
        }
    };

    public NanoClock(Context ctx, NanoTheme theme) {
        this.ctx = ctx;
        this.theme = theme;
        this.prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        loadAlarms();
        loadStopwatchState();
        loadTimerState();
    }

    public void cleanup() {
        stopUiTickers();
        dismissActiveDialog();
        contentHost = null;
        clearViewRefs();
    }

    public void cleanupAll() {
        cleanup();
        stopRinging();
    }

    private void stopUiTickers() {
        uiHandler.removeCallbacks(clockTickTask);
        uiHandler.removeCallbacks(swTickTask);
        uiHandler.removeCallbacks(timerTickTask);
    }

    private void clearViewRefs() {
        bigClockView = null;
        clockDateView = null;
        nextAlarmView = null;
        worldTimeViews = null;
        swDisplayView = null;
        swStartPauseBtn = null;
        swLapResetBtn = null;
        swLapsContainer = null;
        timerDisplayView = null;
        timerStartPauseBtn = null;
        timerConfigBox = null;
    }

    public boolean handleBack() {
        if (activeDialog != null && activeDialog.isShowing()) {
            if (activeDialogKeyboard != null && activeDialogKeyboard.isVisible()) {
                activeDialogKeyboard.hide();
                return true;
            }
            dismissActiveDialog();
            return true;
        }
        return false;
    }

    private void dismissActiveDialog() {
        if (activeDialog != null) {
            try {
                if (activeDialog.isShowing()) activeDialog.dismiss();
            } catch (Exception ignored) {
            }
            activeDialog = null;
            activeDialogKeyboard = null;
        }
    }

    private int getHintColor() {
        return Color.argb(145, Color.red(theme.fgColor), Color.green(theme.fgColor), Color.blue(theme.fgColor));
    }

    private static String two(int n) {
        return (n < 10 ? "0" : "") + n;
    }

    private static String sanitizeLabel(String raw) {
        if (raw == null) return "";
        return raw.replace("|", " ").replace("\n", " ").replace("\r", " ").trim();
    }

    private static int getDayBitFromCalendar(int calDow) {
        return (calDow == Calendar.SUNDAY) ? 6 : (calDow - Calendar.MONDAY);
    }

    // =========================================================================
    // ГЛАВНЫЙ ЭКРАН ПРИЛОЖЕНИЯ «ЧАСЫ»
    // =========================================================================
    public View buildClockView(final Runnable onBack) {
        return buildClockView(TAB_CLOCK, onBack);
    }

    public View buildClockView(int startTab, final Runnable onBack) {
        cleanup();
        this.currentTab = Math.max(TAB_CLOCK, Math.min(TAB_TIMER, startTab));
        loadAlarms();
        loadStopwatchState();
        loadTimerState();

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);
        root.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 6));

        // Заголовок
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, theme.dp(ctx, 6));

        TextView backBtn = theme.button(ctx, "< НАЗАД", false);
        backBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 6), theme.dp(ctx, 8), theme.dp(ctx, 6));
        backBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cleanup();
                if (onBack != null) onBack.run();
            }
        });

        TextView title = new TextView(ctx);
        title.setText("ЧАСЫ NANO");
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = theme.dp(ctx, 10);
        title.setLayoutParams(tlp);

        top.addView(backBtn);
        top.addView(title);
        root.addView(top);

        // Вкладки: ЧАСЫ | БУДИЛ. | СЕКУНД. | ТАЙМЕР
        String[] labels = {"ЧАСЫ", "БУДИЛ.", "СЕКУНД.", "ТАЙМЕР"};
        LinearLayout tabBar = new LinearLayout(ctx);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tblp.bottomMargin = theme.dp(ctx, 8);
        tabBar.setLayoutParams(tblp);

        for (int i = 0; i < 4; i++) {
            final int tabIdx = i;
            TextView tb = theme.button(ctx, labels[i], i == currentTab);
            tb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            tb.setSingleLine(true);
            tb.setPadding(theme.dp(ctx, 2), theme.dp(ctx, 7), theme.dp(ctx, 2), theme.dp(ctx, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 3) lp.rightMargin = theme.dp(ctx, 3);
            tb.setLayoutParams(lp);
            tb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (currentTab != tabIdx) {
                        currentTab = tabIdx;
                        renderActiveTab();
                    }
                }
            });
            tabButtons[i] = tb;
            tabBar.addView(tb);
        }
        root.addView(tabBar);

        contentHost = new FrameLayout(ctx);
        contentHost.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(contentHost);

        renderActiveTab();
        return root;
    }

    private void renderActiveTab() {
        stopUiTickers();
        clearViewRefs();
        if (contentHost == null) return;
        contentHost.removeAllViews();

        for (int i = 0; i < 4; i++) {
            TextView tb = tabButtons[i];
            if (tb == null) continue;
            boolean active = (i == currentTab);
            tb.setBackgroundDrawable(theme.card(ctx, active));
            tb.setTextColor(active ? theme.bgColor : theme.fgColor);
        }

        View page;
        if (currentTab == TAB_ALARMS) {
            page = buildAlarmsTab();
        } else if (currentTab == TAB_STOPWATCH) {
            page = buildStopwatchTab();
        } else if (currentTab == TAB_TIMER) {
            page = buildTimerTab();
        } else {
            page = buildClockTab();
        }

        contentHost.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (currentTab == TAB_CLOCK) {
            updateClockTabViews();
            uiHandler.postDelayed(clockTickTask, 1000);
        } else if (currentTab == TAB_STOPWATCH) {
            updateStopwatchDisplay();
            if (swRunning) uiHandler.postDelayed(swTickTask, 100);
        } else if (currentTab == TAB_TIMER) {
            updateTimerDisplay();
            if (timerRunning) uiHandler.postDelayed(timerTickTask, 250);
        }
    }

    // -------------------------------------------------------------------------
    // ВКЛАДКА 1: ЧАСЫ И МИРОВОЕ ВРЕМЯ
    // -------------------------------------------------------------------------
    private View buildClockTab() {
        ScrollView scroll = new ScrollView(ctx);
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);

        LinearLayout hero = new LinearLayout(ctx);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER);
        hero.setBackgroundDrawable(theme.card(ctx, false));
        hero.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 14), theme.dp(ctx, 10), theme.dp(ctx, 14));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = theme.dp(ctx, 8);
        hero.setLayoutParams(hlp);

        bigClockView = new TextView(ctx);
        bigClockView.setTextColor(theme.fgColor);
        bigClockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 36);
        bigClockView.setTypeface(Typeface.DEFAULT_BOLD);
        bigClockView.setGravity(Gravity.CENTER);

        clockDateView = new TextView(ctx);
        clockDateView.setTextColor(theme.fgColor);
        clockDateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        clockDateView.setGravity(Gravity.CENTER);
        clockDateView.setPadding(0, theme.dp(ctx, 4), 0, 0);

        hero.addView(bigClockView);
        hero.addView(clockDateView);
        body.addView(hero);

        nextAlarmView = new TextView(ctx);
        nextAlarmView.setTextColor(theme.fgColor);
        nextAlarmView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        nextAlarmView.setBackgroundDrawable(theme.card(ctx, false));
        nextAlarmView.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 8));
        LinearLayout.LayoutParams nalp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nalp.bottomMargin = theme.dp(ctx, 8);
        nextAlarmView.setLayoutParams(nalp);
        nextAlarmView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentTab = TAB_ALARMS;
                renderActiveTab();
            }
        });
        body.addView(nextAlarmView);

        TextView worldHdr = new TextView(ctx);
        worldHdr.setText("МИРОВОЕ ВРЕМЯ");
        worldHdr.setTextColor(theme.fgColor);
        worldHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        worldHdr.setTypeface(Typeface.DEFAULT_BOLD);
        worldHdr.setPadding(theme.dp(ctx, 2), 0, 0, theme.dp(ctx, 4));
        body.addView(worldHdr);

        worldTimeViews = new TextView[WORLD_ZONES.length];
        for (int i = 0; i < WORLD_ZONES.length; i++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundDrawable(theme.card(ctx, false));
            row.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 6), theme.dp(ctx, 8), theme.dp(ctx, 6));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = theme.dp(ctx, 4);
            row.setLayoutParams(rlp);

            TextView cityTv = new TextView(ctx);
            cityTv.setText(WORLD_ZONES[i][0] + " (" + WORLD_ZONES[i][1] + ")");
            cityTv.setTextColor(theme.fgColor);
            cityTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            cityTv.setSingleLine(true);
            cityTv.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView timeTv = new TextView(ctx);
            timeTv.setTextColor(theme.fgColor);
            timeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            timeTv.setTypeface(Typeface.DEFAULT_BOLD);
            worldTimeViews[i] = timeTv;

            row.addView(cityTv);
            row.addView(timeTv);
            body.addView(row);
        }

        TextView sysDateBtn = theme.button(ctx, "СИСТЕМНЫЕ ДАТА И ВРЕМЯ", false);
        sysDateBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = theme.dp(ctx, 6);
        sysDateBtn.setLayoutParams(slp);
        sysDateBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSystemDateSettings();
            }
        });
        body.addView(sysDateBtn);

        scroll.addView(body);
        return scroll;
    }

    private void updateClockTabViews() {
        Date now = new Date();
        long nowMs = now.getTime();
        if (bigClockView != null) {
            bigClockView.setText(new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(now));
        }
        if (clockDateView != null) {
            String d = new SimpleDateFormat("EEEE, d MMMM yyyy", RU_LOCALE).format(now).toUpperCase(RU_LOCALE);
            clockDateView.setText(d);
        }
        if (nextAlarmView != null) {
            AlarmItem next = null;
            long bestTime = Long.MAX_VALUE;
            for (AlarmItem a : alarms) {
                if (!a.enabled) continue;
                long t = computeNextTriggerMillis(a, nowMs);
                if (t < bestTime) {
                    bestTime = t;
                    next = a;
                }
            }
            if (next != null) {
                String lbl = next.label.isEmpty() ? "" : (" • " + next.label);
                nextAlarmView.setText("Ближайший будильник: " + two(next.hour) + ":" + two(next.minute)
                        + lbl + "\n(" + formatRemainingShort(bestTime - nowMs) + ")");
            } else {
                nextAlarmView.setText("Активных будильников нет (нажмите, чтобы добавить)");
            }
        }
        if (worldTimeViews != null) {
            SimpleDateFormat fmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
            for (int i = 0; i < WORLD_ZONES.length && i < worldTimeViews.length; i++) {
                TextView tv = worldTimeViews[i];
                if (tv == null) continue;
                fmt.setTimeZone(TimeZone.getTimeZone(WORLD_ZONES[i][1]));
                tv.setText(fmt.format(now));
            }
        }
    }

    private void openSystemDateSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_DATE_SETTINGS);
            if (!(ctx instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return;
        } catch (Exception ignored) {
        }
        try {
            Intent fallback = new Intent(Settings.ACTION_SETTINGS);
            if (!(ctx instanceof Activity)) fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(fallback);
        } catch (Exception e) {
            Toast.makeText(ctx, "Не удалось открыть настройки времени", Toast.LENGTH_SHORT).show();
        }
    }

    // -------------------------------------------------------------------------
    // ВКЛАДКА 2: БУДИЛЬНИКИ
    // -------------------------------------------------------------------------
    private View buildAlarmsTab() {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView addBtn = theme.button(ctx, "+ НОВЫЙ БУДИЛЬНИК", true);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.bottomMargin = theme.dp(ctx, 8);
        addBtn.setLayoutParams(alp);
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Calendar now = Calendar.getInstance();
                now.add(Calendar.MINUTE, 5);
                showAlarmEditorDialog(null, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
            }
        });
        box.addView(addBtn);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        if (alarms.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("Будильников пока нет.\nНажмите «+ Новый будильник».");
            empty.setTextColor(theme.fgColor);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 20), theme.dp(ctx, 8), theme.dp(ctx, 10));
            list.addView(empty);
        } else {
            for (final AlarmItem a : alarms) {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackgroundDrawable(theme.card(ctx, false));
                row.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8));
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = theme.dp(ctx, 6);
                row.setLayoutParams(rlp);

                LinearLayout infoCol = new LinearLayout(ctx);
                infoCol.setOrientation(LinearLayout.VERTICAL);
                infoCol.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView timeTv = new TextView(ctx);
                timeTv.setText(two(a.hour) + ":" + two(a.minute));
                timeTv.setTextColor(theme.fgColor);
                timeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
                timeTv.setTypeface(Typeface.DEFAULT_BOLD);

                String desc = formatDaysMask(a.daysMask);
                if (!a.label.isEmpty()) {
                    desc = desc + " • " + a.label;
                }
                TextView subTv = new TextView(ctx);
                subTv.setText(desc);
                subTv.setTextColor(theme.fgColor);
                subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                subTv.setSingleLine(true);

                infoCol.addView(timeTv);
                infoCol.addView(subTv);
                infoCol.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showAlarmEditorDialog(a, a.hour, a.minute);
                    }
                });

                TextView toggleBtn = theme.button(ctx, a.enabled ? "ВКЛ" : "ВЫКЛ", a.enabled);
                toggleBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                toggleBtn.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 8));
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tlp.leftMargin = theme.dp(ctx, 8);
                toggleBtn.setLayoutParams(tlp);
                toggleBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.enabled = !a.enabled;
                        saveAlarms();
                        if (a.enabled) {
                            long next = scheduleAlarm(a);
                            Toast.makeText(ctx, "Будильник " + formatRemainingShort(next - System.currentTimeMillis()),
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            cancelAlarmIntent(a.id);
                        }
                        renderActiveTab();
                    }
                });

                row.addView(infoCol);
                row.addView(toggleBtn);
                list.addView(row);
            }
        }

        scroll.addView(list);
        box.addView(scroll);
        return box;
    }

    private void showAlarmEditorDialog(final AlarmItem existing, int defHour, int defMin) {
        dismissActiveDialog();

        final int[] editHour = {defHour};
        final int[] editMin = {defMin};
        final int[] editMask = {existing != null ? existing.daysMask : 0};
        final String startLabel = existing != null ? existing.label : "";

        final NanoBuiltInApps.NanoKeyboard[] kbRef = new NanoBuiltInApps.NanoKeyboard[1];
        final Dialog dialog = new Dialog(ctx, android.R.style.Theme_NoTitleBar_Fullscreen) {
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
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                if (activeDialog == dialog) {
                    activeDialog = null;
                    activeDialogKeyboard = null;
                }
            }
        });
        activeDialog = dialog;

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

        // Шапка диалога
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 6));

        TextView cancelBtn = theme.button(ctx, "< ОТМЕНА", false);
        cancelBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        cancelBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 6), theme.dp(ctx, 8), theme.dp(ctx, 6));
        cancelBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        TextView hdrTitle = new TextView(ctx);
        hdrTitle.setText(existing == null ? "НОВЫЙ БУДИЛЬНИК" : "РЕДАКТ. БУДИЛЬНИК");
        hdrTitle.setTextColor(theme.fgColor);
        hdrTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hdrTitle.setTypeface(Typeface.DEFAULT_BOLD);
        hdrTitle.setSingleLine(true);
        LinearLayout.LayoutParams htlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htlp.leftMargin = theme.dp(ctx, 8);
        hdrTitle.setLayoutParams(htlp);

        top.addView(cancelBtn);
        top.addView(hdrTitle);
        root.addView(top);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout form = new LinearLayout(ctx);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 4), theme.dp(ctx, 10), theme.dp(ctx, 8));

        // Выбор времени (крупные кнопки + / - без тесных стоковых колёсиков)
        final TextView hourTv = new TextView(ctx);
        final TextView minTv = new TextView(ctx);
        final Runnable refreshTime = new Runnable() {
            @Override
            public void run() {
                hourTv.setText(two(editHour[0]));
                minTv.setText(two(editMin[0]));
            }
        };

        LinearLayout pickerRow = new LinearLayout(ctx);
        pickerRow.setOrientation(LinearLayout.HORIZONTAL);
        pickerRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prlp.bottomMargin = theme.dp(ctx, 6);
        pickerRow.setLayoutParams(prlp);

        LinearLayout hourCol = makeTimeSpinnerColumn("ЧАС", hourTv,
                new Runnable() {
                    @Override
                    public void run() {
                        editHour[0] = (editHour[0] + 1) % 24;
                        refreshTime.run();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        editHour[0] = (editHour[0] + 23) % 24;
                        refreshTime.run();
                    }
                });
        hourCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView colon = new TextView(ctx);
        colon.setText(":");
        colon.setTextColor(theme.fgColor);
        colon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        colon.setTypeface(Typeface.DEFAULT_BOLD);
        colon.setGravity(Gravity.CENTER);
        colon.setPadding(theme.dp(ctx, 6), 0, theme.dp(ctx, 6), 0);

        LinearLayout minCol = makeTimeSpinnerColumn("МИН", minTv,
                new Runnable() {
                    @Override
                    public void run() {
                        editMin[0] = (editMin[0] + 1) % 60;
                        refreshTime.run();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        editMin[0] = (editMin[0] + 59) % 60;
                        refreshTime.run();
                    }
                });
        minCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        pickerRow.addView(hourCol);
        pickerRow.addView(colon);
        pickerRow.addView(minCol);
        form.addView(pickerRow);

        // Быстрая подстройка минут
        LinearLayout quickMinRow = new LinearLayout(ctx);
        quickMinRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qmlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qmlp.bottomMargin = theme.dp(ctx, 8);
        quickMinRow.setLayoutParams(qmlp);

        String[] qLabels = {"-5М", "+5М", ":00", ":30"};
        for (int i = 0; i < qLabels.length; i++) {
            final int qi = i;
            TextView qb = theme.button(ctx, qLabels[i], false);
            qb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            qb.setPadding(0, theme.dp(ctx, 6), 0, theme.dp(ctx, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 3) lp.rightMargin = theme.dp(ctx, 4);
            qb.setLayoutParams(lp);
            qb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (qi == 0) editMin[0] = (editMin[0] + 55) % 60;
                    else if (qi == 1) editMin[0] = (editMin[0] + 5) % 60;
                    else if (qi == 2) editMin[0] = 0;
                    else editMin[0] = 30;
                    refreshTime.run();
                }
            });
            quickMinRow.addView(qb);
        }
        form.addView(quickMinRow);
        refreshTime.run();

        // Дни повтора
        TextView daysLbl = new TextView(ctx);
        daysLbl.setText("ПОВТОР:");
        daysLbl.setTextColor(theme.fgColor);
        daysLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        daysLbl.setTypeface(Typeface.DEFAULT_BOLD);
        daysLbl.setPadding(0, 0, 0, theme.dp(ctx, 4));
        form.addView(daysLbl);

        final TextView[] dayBtns = new TextView[7];
        final Runnable refreshDays = new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < 7; i++) {
                    boolean on = (editMask[0] & (1 << i)) != 0;
                    dayBtns[i].setBackgroundDrawable(theme.card(ctx, on));
                    dayBtns[i].setTextColor(on ? theme.bgColor : theme.fgColor);
                }
            }
        };

        LinearLayout daysRow = new LinearLayout(ctx);
        daysRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams drlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        drlp.bottomMargin = theme.dp(ctx, 5);
        daysRow.setLayoutParams(drlp);

        for (int i = 0; i < 7; i++) {
            final int bit = i;
            TextView db = theme.button(ctx, DAY_SHORT[i], false);
            db.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            db.setPadding(0, theme.dp(ctx, 7), 0, theme.dp(ctx, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 6) lp.rightMargin = theme.dp(ctx, 2);
            db.setLayoutParams(lp);
            db.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editMask[0] ^= (1 << bit);
                    refreshDays.run();
                }
            });
            dayBtns[i] = db;
            daysRow.addView(db);
        }
        form.addView(daysRow);
        refreshDays.run();

        // Пресеты повтора
        LinearLayout dayPresets = new LinearLayout(ctx);
        dayPresets.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams dplp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dplp.bottomMargin = theme.dp(ctx, 8);
        dayPresets.setLayoutParams(dplp);

        String[] pNames = {"РАЗ", "БУДНИ", "ЕЖЕДН."};
        final int[] pMasks = {0, 31, 127};
        for (int i = 0; i < pNames.length; i++) {
            final int pm = pMasks[i];
            TextView pb = theme.button(ctx, pNames[i], false);
            pb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            pb.setPadding(0, theme.dp(ctx, 5), 0, theme.dp(ctx, 5));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 2) lp.rightMargin = theme.dp(ctx, 4);
            pb.setLayoutParams(lp);
            pb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editMask[0] = pm;
                    refreshDays.run();
                }
            });
            dayPresets.addView(pb);
        }
        form.addView(dayPresets);

        // Подпись будильника через встроенную NanoKeyboard
        TextView lblTitle = new TextView(ctx);
        lblTitle.setText("ПОДПИСЬ (НЕОБЯЗАТЕЛЬНО):");
        lblTitle.setTextColor(theme.fgColor);
        lblTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        lblTitle.setTypeface(Typeface.DEFAULT_BOLD);
        lblTitle.setPadding(0, 0, 0, theme.dp(ctx, 3));
        form.addView(lblTitle);

        final EditText labelInput = new EditText(ctx);
        labelInput.setHint("Например: Подъём");
        labelInput.setTextColor(theme.fgColor);
        labelInput.setHintTextColor(getHintColor());
        labelInput.setBackgroundDrawable(theme.card(ctx, false));
        labelInput.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 7), theme.dp(ctx, 8), theme.dp(ctx, 7));
        LinearLayout.LayoutParams lilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lilp.bottomMargin = theme.dp(ctx, 10);
        labelInput.setLayoutParams(lilp);
        form.addView(labelInput);

        // Кнопки Сохранить / Удалить
        TextView saveBtn = theme.button(ctx, "СОХРАНИТЬ БУДИЛЬНИК", true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = theme.dp(ctx, 6);
        saveBtn.setLayoutParams(slp);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String lbl = sanitizeLabel(labelInput.getText() != null ? labelInput.getText().toString() : "");
                AlarmItem target;
                if (existing == null) {
                    int nextId = prefs.getInt(KEY_NEXT_ID, 1);
                    prefs.edit().putInt(KEY_NEXT_ID, nextId + 1).commit();
                    target = new AlarmItem(nextId, editHour[0], editMin[0], true, editMask[0], lbl);
                    alarms.add(target);
                } else {
                    target = existing;
                    target.hour = editHour[0];
                    target.minute = editMin[0];
                    target.daysMask = editMask[0];
                    target.label = lbl;
                    target.enabled = true;
                }
                sortAlarms();
                saveAlarms();
                long next = scheduleAlarm(target);
                dialog.dismiss();
                Toast.makeText(ctx, "Будильник " + formatRemainingShort(next - System.currentTimeMillis()),
                        Toast.LENGTH_SHORT).show();
                renderActiveTab();
            }
        });
        form.addView(saveBtn);

        if (existing != null) {
            TextView delBtn = theme.button(ctx, "УДАЛИТЬ БУДИЛЬНИК", false);
            delBtn.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            delBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    new AlertDialog.Builder(ctx)
                            .setTitle("Удалить будильник?")
                            .setMessage(two(existing.hour) + ":" + two(existing.minute))
                            .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int w) {
                                    cancelAlarmIntent(existing.id);
                                    alarms.remove(existing);
                                    saveAlarms();
                                    dialog.dismiss();
                                    renderActiveTab();
                                }
                            })
                            .setNegativeButton("Отмена", null)
                            .show();
                }
            });
            form.addView(delBtn);
        }

        scroll.addView(form);
        root.addView(scroll);

        final NanoBuiltInApps.NanoKeyboard kb = new NanoBuiltInApps.NanoKeyboard(ctx, theme);
        kb.hide();
        kb.setOnOkListener(new Runnable() {
            @Override
            public void run() {
                kb.hide();
            }
        });
        kbRef[0] = kb;
        activeDialogKeyboard = kb;

        NanoBuiltInApps.suppressStockKeyboard(ctx, labelInput, startLabel, false, false, new Runnable() {
            @Override
            public void run() {
                kb.attachTarget(labelInput, NanoBuiltInApps.NanoKeyboard.MODE_RU);
                kb.show();
            }
        });

        root.addView(kb.getView());
        dialog.setContentView(root);
        if (win != null) {
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.show();
    }

    private LinearLayout makeTimeSpinnerColumn(String caption, TextView valTv,
                                               final Runnable onPlus, final Runnable onMinus) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView capTv = new TextView(ctx);
        capTv.setText(caption);
        capTv.setTextColor(theme.fgColor);
        capTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        capTv.setTypeface(Typeface.DEFAULT_BOLD);
        capTv.setGravity(Gravity.CENTER);
        col.addView(capTv);

        TextView plusBtn = theme.button(ctx, "+", false);
        plusBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        plusBtn.setPadding(0, theme.dp(ctx, 5), 0, theme.dp(ctx, 5));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = theme.dp(ctx, 2);
        plusBtn.setLayoutParams(blp);
        plusBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onPlus != null) onPlus.run();
            }
        });

        valTv.setTextColor(theme.fgColor);
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        valTv.setTypeface(Typeface.DEFAULT_BOLD);
        valTv.setGravity(Gravity.CENTER);
        valTv.setBackgroundDrawable(theme.card(ctx, false));
        valTv.setPadding(0, theme.dp(ctx, 6), 0, theme.dp(ctx, 6));
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = theme.dp(ctx, 3);
        vlp.bottomMargin = theme.dp(ctx, 3);
        valTv.setLayoutParams(vlp);

        TextView minusBtn = theme.button(ctx, "-", false);
        minusBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        minusBtn.setPadding(0, theme.dp(ctx, 5), 0, theme.dp(ctx, 5));
        minusBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        minusBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onMinus != null) onMinus.run();
            }
        });

        col.addView(plusBtn);
        col.addView(valTv);
        col.addView(minusBtn);
        return col;
    }

    // -------------------------------------------------------------------------
    // ВКЛАДКА 3: СЕКУНДОМЕР
    // -------------------------------------------------------------------------
    private View buildStopwatchTab() {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        swDisplayView = new TextView(ctx);
        swDisplayView.setTextColor(theme.fgColor);
        swDisplayView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
        swDisplayView.setTypeface(Typeface.DEFAULT_BOLD);
        swDisplayView.setGravity(Gravity.CENTER);
        swDisplayView.setBackgroundDrawable(theme.card(ctx, false));
        swDisplayView.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 18), theme.dp(ctx, 10), theme.dp(ctx, 18));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.bottomMargin = theme.dp(ctx, 8);
        swDisplayView.setLayoutParams(dlp);
        box.addView(swDisplayView);

        LinearLayout controls = new LinearLayout(ctx);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = theme.dp(ctx, 8);
        controls.setLayoutParams(clp);

        swStartPauseBtn = theme.button(ctx, swRunning ? "ПАУЗА" : "СТАРТ", true);
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f);
        splp.rightMargin = theme.dp(ctx, 6);
        swStartPauseBtn.setLayoutParams(splp);
        swStartPauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (swRunning) {
                    long nowEl = SystemClock.elapsedRealtime();
                    if (nowEl >= swStartElapsed) {
                        swAccumMs += (nowEl - swStartElapsed);
                    }
                    swRunning = false;
                    swStartElapsed = 0L;
                    uiHandler.removeCallbacks(swTickTask);
                } else {
                    swStartElapsed = SystemClock.elapsedRealtime();
                    swRunning = true;
                    uiHandler.removeCallbacks(swTickTask);
                    uiHandler.postDelayed(swTickTask, 100);
                }
                saveStopwatchState();
                updateStopwatchDisplay();
            }
        });

        swLapResetBtn = theme.button(ctx, swRunning ? "КРУГ" : "СБРОС", false);
        swLapResetBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        swLapResetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (swRunning) {
                    long total = getStopwatchElapsedMs();
                    swLaps.add(total);
                    saveStopwatchState();
                    renderStopwatchLaps();
                } else {
                    swAccumMs = 0L;
                    swStartElapsed = 0L;
                    swLaps.clear();
                    saveStopwatchState();
                    updateStopwatchDisplay();
                    renderStopwatchLaps();
                }
            }
        });

        controls.addView(swStartPauseBtn);
        controls.addView(swLapResetBtn);
        box.addView(controls);

        TextView lapsHdr = new TextView(ctx);
        lapsHdr.setText("КРУГИ:");
        lapsHdr.setTextColor(theme.fgColor);
        lapsHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        lapsHdr.setTypeface(Typeface.DEFAULT_BOLD);
        lapsHdr.setPadding(theme.dp(ctx, 2), 0, 0, theme.dp(ctx, 4));
        box.addView(lapsHdr);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        swLapsContainer = new LinearLayout(ctx);
        swLapsContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(swLapsContainer);
        box.addView(scroll);

        renderStopwatchLaps();
        return box;
    }

    private long getStopwatchElapsedMs() {
        if (!swRunning) return swAccumMs;
        long nowEl = SystemClock.elapsedRealtime();
        if (nowEl < swStartElapsed) return swAccumMs;
        return swAccumMs + (nowEl - swStartElapsed);
    }

    private void updateStopwatchDisplay() {
        if (swDisplayView != null) {
            swDisplayView.setText(formatStopwatch(getStopwatchElapsedMs()));
        }
        if (swStartPauseBtn != null) {
            swStartPauseBtn.setText(swRunning ? "ПАУЗА" : (swAccumMs > 0 ? "ДАЛЕЕ" : "СТАРТ"));
        }
        if (swLapResetBtn != null) {
            swLapResetBtn.setText(swRunning ? "КРУГ" : "СБРОС");
        }
    }

    private void renderStopwatchLaps() {
        if (swLapsContainer == null) return;
        swLapsContainer.removeAllViews();
        if (swLaps.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("Нет записанных кругов.");
            empty.setTextColor(theme.fgColor);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            swLapsContainer.addView(empty);
            return;
        }
        for (int i = swLaps.size() - 1; i >= 0; i--) {
            long total = swLaps.get(i);
            long prev = (i > 0) ? swLaps.get(i - 1) : 0L;
            long delta = Math.max(0L, total - prev);

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBackgroundDrawable(theme.card(ctx, false));
            row.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 6), theme.dp(ctx, 8), theme.dp(ctx, 6));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = theme.dp(ctx, 4);
            row.setLayoutParams(rlp);

            TextView idxTv = new TextView(ctx);
            idxTv.setText("#" + (i + 1));
            idxTv.setTextColor(theme.fgColor);
            idxTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            idxTv.setTypeface(Typeface.DEFAULT_BOLD);
            idxTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.7f));

            TextView deltaTv = new TextView(ctx);
            deltaTv.setText("+" + formatStopwatch(delta));
            deltaTv.setTextColor(theme.fgColor);
            deltaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            deltaTv.setGravity(Gravity.CENTER);
            deltaTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));

            TextView totalTv = new TextView(ctx);
            totalTv.setText(formatStopwatch(total));
            totalTv.setTextColor(theme.fgColor);
            totalTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            totalTv.setTypeface(Typeface.DEFAULT_BOLD);
            totalTv.setGravity(Gravity.RIGHT);
            totalTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));

            row.addView(idxTv);
            row.addView(deltaTv);
            row.addView(totalTv);
            swLapsContainer.addView(row);
        }
    }

    private static String formatStopwatch(long ms) {
        if (ms < 0) ms = 0;
        long tenths = (ms / 100L) % 10L;
        long totalSec = ms / 1000L;
        long sec = totalSec % 60L;
        long min = (totalSec / 60L) % 60L;
        long hrs = totalSec / 3600L;
        if (hrs > 0) {
            return hrs + ":" + two((int) min) + ":" + two((int) sec) + "." + tenths;
        }
        return two((int) min) + ":" + two((int) sec) + "." + tenths;
    }

    // -------------------------------------------------------------------------
    // ВКЛАДКА 4: ТАЙМЕР
    // -------------------------------------------------------------------------
    private View buildTimerTab() {
        ScrollView scroll = new ScrollView(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        timerDisplayView = new TextView(ctx);
        timerDisplayView.setTextColor(theme.fgColor);
        timerDisplayView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        timerDisplayView.setTypeface(Typeface.DEFAULT_BOLD);
        timerDisplayView.setGravity(Gravity.CENTER);
        timerDisplayView.setBackgroundDrawable(theme.card(ctx, false));
        timerDisplayView.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 16), theme.dp(ctx, 10), theme.dp(ctx, 16));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.bottomMargin = theme.dp(ctx, 8);
        timerDisplayView.setLayoutParams(dlp);
        box.addView(timerDisplayView);

        timerConfigBox = new LinearLayout(ctx);
        timerConfigBox.setOrientation(LinearLayout.VERTICAL);

        // Быстрые пресеты
        TextView presetHdr = new TextView(ctx);
        presetHdr.setText("ПРЕСЕТЫ:");
        presetHdr.setTextColor(theme.fgColor);
        presetHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        presetHdr.setTypeface(Typeface.DEFAULT_BOLD);
        presetHdr.setPadding(theme.dp(ctx, 2), 0, 0, theme.dp(ctx, 4));
        timerConfigBox.addView(presetHdr);

        LinearLayout presetRow = new LinearLayout(ctx);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prlp.bottomMargin = theme.dp(ctx, 6);
        presetRow.setLayoutParams(prlp);

        String[] pLabels = {"1М", "3М", "5М", "10М", "30М"};
        final long[] pValues = {60000L, 180000L, 300000L, 600000L, 1800000L};
        for (int i = 0; i < pLabels.length; i++) {
            final long val = pValues[i];
            TextView pb = theme.button(ctx, pLabels[i], false);
            pb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            pb.setPadding(0, theme.dp(ctx, 7), 0, theme.dp(ctx, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < pLabels.length - 1) lp.rightMargin = theme.dp(ctx, 3);
            pb.setLayoutParams(lp);
            pb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setTimerDuration(val);
                }
            });
            presetRow.addView(pb);
        }
        timerConfigBox.addView(presetRow);

        // Прибавить время
        LinearLayout plusRow = new LinearLayout(ctx);
        plusRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams plrlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plrlp.bottomMargin = theme.dp(ctx, 4);
        plusRow.setLayoutParams(plrlp);

        String[] addLabels = {"+10С", "+1М", "+5М", "+1Ч"};
        final long[] addVals = {10000L, 60000L, 300000L, 3600000L};
        for (int i = 0; i < addLabels.length; i++) {
            final long delta = addVals[i];
            TextView ab = theme.button(ctx, addLabels[i], false);
            ab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            ab.setPadding(0, theme.dp(ctx, 7), 0, theme.dp(ctx, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < addLabels.length - 1) lp.rightMargin = theme.dp(ctx, 3);
            ab.setLayoutParams(lp);
            ab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    adjustTimer(delta);
                }
            });
            plusRow.addView(ab);
        }
        timerConfigBox.addView(plusRow);

        // Убавить время
        LinearLayout minusRow = new LinearLayout(ctx);
        minusRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrlp.bottomMargin = theme.dp(ctx, 8);
        minusRow.setLayoutParams(mrlp);

        String[] subLabels = {"-10С", "-1М", "-5М", "0:00"};
        final long[] subVals = {-10000L, -60000L, -300000L, 0L};
        for (int i = 0; i < subLabels.length; i++) {
            final int idx = i;
            TextView sb = theme.button(ctx, subLabels[i], false);
            sb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            sb.setPadding(0, theme.dp(ctx, 7), 0, theme.dp(ctx, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < subLabels.length - 1) lp.rightMargin = theme.dp(ctx, 3);
            sb.setLayoutParams(lp);
            sb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (idx == 3) setTimerDuration(0L);
                    else adjustTimer(subVals[idx]);
                }
            });
            minusRow.addView(sb);
        }
        timerConfigBox.addView(minusRow);
        box.addView(timerConfigBox);

        // Управление таймером
        LinearLayout controls = new LinearLayout(ctx);
        controls.setOrientation(LinearLayout.HORIZONTAL);

        timerStartPauseBtn = theme.button(ctx, timerRunning ? "ПАУЗА" : "СТАРТ", true);
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f);
        splp.rightMargin = theme.dp(ctx, 6);
        timerStartPauseBtn.setLayoutParams(splp);
        timerStartPauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (timerRunning) {
                    long rem = Math.max(0L, timerEndWall - System.currentTimeMillis());
                    timerRunning = false;
                    timerRemMs = rem;
                    timerEndWall = 0L;
                    cancelTimerAlarm();
                    uiHandler.removeCallbacks(timerTickTask);
                } else {
                    if (timerRemMs <= 0L) {
                        if (timerSetMs > 0L) {
                            timerRemMs = timerSetMs;
                        } else {
                            Toast.makeText(ctx, "Задайте время таймера", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    timerEndWall = System.currentTimeMillis() + timerRemMs;
                    timerRunning = true;
                    scheduleTimerAlarm(timerEndWall);
                    uiHandler.removeCallbacks(timerTickTask);
                    uiHandler.postDelayed(timerTickTask, 250);
                }
                saveTimerState();
                updateTimerDisplay();
            }
        });

        TextView resetBtn = theme.button(ctx, "СБРОС", false);
        resetBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        resetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                timerRunning = false;
                timerEndWall = 0L;
                timerRemMs = timerSetMs;
                cancelTimerAlarm();
                uiHandler.removeCallbacks(timerTickTask);
                saveTimerState();
                updateTimerDisplay();
            }
        });

        controls.addView(timerStartPauseBtn);
        controls.addView(resetBtn);
        box.addView(controls);

        scroll.addView(box);
        return scroll;
    }

    private void setTimerDuration(long ms) {
        if (timerRunning) return;
        long clamped = Math.max(0L, Math.min(MAX_TIMER_MS, ms));
        timerSetMs = clamped;
        timerRemMs = clamped;
        saveTimerState();
        updateTimerDisplay();
    }

    private void adjustTimer(long deltaMs) {
        if (timerRunning) return;
        long next = Math.max(0L, Math.min(MAX_TIMER_MS, timerRemMs + deltaMs));
        timerRemMs = next;
        timerSetMs = next;
        saveTimerState();
        updateTimerDisplay();
    }

    private void updateTimerDisplay() {
        long showMs;
        if (timerRunning) {
            showMs = Math.max(0L, timerEndWall - System.currentTimeMillis());
            if (showMs == 0L) {
                timerRunning = false;
                timerRemMs = 0L;
                timerEndWall = 0L;
                saveTimerState();
            }
        } else {
            showMs = Math.max(0L, timerRemMs);
        }
        if (timerDisplayView != null) {
            timerDisplayView.setText(formatTimer(showMs));
        }
        if (timerStartPauseBtn != null) {
            timerStartPauseBtn.setText(timerRunning ? "ПАУЗА" : (timerRemMs > 0 && timerRemMs < timerSetMs ? "ДАЛЕЕ" : "СТАРТ"));
        }
        if (timerConfigBox != null) {
            timerConfigBox.setVisibility(timerRunning ? View.GONE : View.VISIBLE);
        }
    }

    private static String formatTimer(long ms) {
        if (ms < 0) ms = 0;
        long totalSec = (ms + 999L) / 1000L;
        long sec = totalSec % 60L;
        long min = (totalSec / 60L) % 60L;
        long hrs = totalSec / 3600L;
        if (hrs > 0) {
            return two((int) hrs) + ":" + two((int) min) + ":" + two((int) sec);
        }
        return two((int) min) + ":" + two((int) sec);
    }

    // =========================================================================
    // ЭКРАН СРАБАТЫВАНИЯ БУДИЛЬНИКА / ТАЙМЕРА + ЗВУК / ВИБРАЦИЯ
    // =========================================================================
    public View buildAlarmAlertView(final TriggerEvent ev, final Runnable onDone) {
        startRinging();

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(theme.bgColor);
        root.setPadding(theme.dp(ctx, 16), theme.dp(ctx, 20), theme.dp(ctx, 16), theme.dp(ctx, 20));
        root.setClickable(true);
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);

        TextView badge = new TextView(ctx);
        badge.setText(ev.isTimer ? "ТАЙМЕР ЗАВЕРШЁН" : "БУДИЛЬНИК");
        badge.setTextColor(theme.fgColor);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(0, 0, 0, theme.dp(ctx, 10));
        root.addView(badge);

        TextView clockTv = new TextView(ctx);
        clockTv.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        clockTv.setTextColor(theme.fgColor);
        clockTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 48);
        clockTv.setTypeface(Typeface.DEFAULT_BOLD);
        clockTv.setGravity(Gravity.CENTER);
        root.addView(clockTv);

        String sub = (ev.label != null && !ev.label.isEmpty())
                ? ev.label
                : (ev.isTimer ? "Время вышло!" : "Пора вставать!");
        TextView labelTv = new TextView(ctx);
        labelTv.setText(sub);
        labelTv.setTextColor(theme.fgColor);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        labelTv.setGravity(Gravity.CENTER);
        labelTv.setBackgroundDrawable(theme.card(ctx, false));
        labelTv.setPadding(theme.dp(ctx, 12), theme.dp(ctx, 10), theme.dp(ctx, 12), theme.dp(ctx, 10));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = theme.dp(ctx, 14);
        llp.bottomMargin = theme.dp(ctx, 20);
        labelTv.setLayoutParams(llp);
        root.addView(labelTv);

        if (!ev.isTimer) {
            TextView snoozeBtn = theme.button(ctx, "ОТЛОЖИТЬ НА 5 МИНУТ", false);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.bottomMargin = theme.dp(ctx, 10);
            snoozeBtn.setLayoutParams(slp);
            snoozeBtn.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 12), theme.dp(ctx, 10), theme.dp(ctx, 12));
            snoozeBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    stopRinging();
                    scheduleSnooze(ev.alarmId, ev.label);
                    Toast.makeText(ctx, "Отложено на 5 минут", Toast.LENGTH_SHORT).show();
                    if (onDone != null) onDone.run();
                }
            });
            root.addView(snoozeBtn);
        }

        TextView stopBtn = theme.button(ctx, "ВЫКЛЮЧИТЬ", true);
        stopBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        stopBtn.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 14), theme.dp(ctx, 10), theme.dp(ctx, 14));
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopRinging();
                if (onDone != null) onDone.run();
            }
        });
        root.addView(stopBtn);

        return root;
    }

    public void startRinging() {
        if (isRinging) return;
        isRinging = true;

        uiHandler.removeCallbacks(autoStopRingTask);
        uiHandler.postDelayed(autoStopRingTask, AUTO_STOP_RING_MS);

        boolean startedAudio = false;
        try {
            Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (uri != null) {
                ringPlayer = new MediaPlayer();
                ringPlayer.setAudioStreamType(AudioManager.STREAM_ALARM);
                ringPlayer.setDataSource(ctx, uri);
                ringPlayer.setLooping(true);
                ringPlayer.prepare();
                ringPlayer.start();
                startedAudio = true;
            }
        } catch (Exception ignored) {
            releaseRingPlayer();
        }

        if (!startedAudio) {
            try {
                ringToneGen = new ToneGenerator(AudioManager.STREAM_ALARM, 90);
                uiHandler.post(toneBeepTask);
            } catch (Exception ignored) {
                ringToneGen = null;
            }
        }

        try {
            ringVibrator = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (ringVibrator != null) {
                ringVibrator.vibrate(new long[]{0, 500, 400}, 0);
            }
        } catch (Throwable ignored) {
            ringVibrator = null;
        }
    }

    public void stopRinging() {
        isRinging = false;
        uiHandler.removeCallbacks(toneBeepTask);
        uiHandler.removeCallbacks(autoStopRingTask);
        releaseRingPlayer();
        if (ringToneGen != null) {
            try {
                ringToneGen.stopTone();
                ringToneGen.release();
            } catch (Exception ignored) {
            }
            ringToneGen = null;
        }
        if (ringVibrator != null) {
            try {
                ringVibrator.cancel();
            } catch (Throwable ignored) {
            }
            ringVibrator = null;
        }
    }

    private void releaseRingPlayer() {
        if (ringPlayer != null) {
            try {
                if (ringPlayer.isPlaying()) ringPlayer.stop();
                ringPlayer.release();
            } catch (Exception ignored) {
            }
            ringPlayer = null;
        }
    }

    // =========================================================================
    // ПЛАНИРОВАНИЕ ALARMMANAGER И ПРОВЕРКА СРАБАТЫВАНИЯ
    // =========================================================================
    public TriggerEvent consumeTriggerIntent(Intent intent) {
        if (intent == null || !intent.hasExtra(EXTRA_TRIGGER_TYPE)) return null;
        String type = intent.getStringExtra(EXTRA_TRIGGER_TYPE);
        int alarmId = intent.getIntExtra(EXTRA_ALARM_ID, -1);
        String label = intent.getStringExtra(EXTRA_ALARM_LABEL);
        intent.removeExtra(EXTRA_TRIGGER_TYPE);
        intent.removeExtra(EXTRA_ALARM_ID);
        intent.removeExtra(EXTRA_ALARM_LABEL);

        if (TYPE_TIMER.equals(type)) {
            timerRunning = false;
            timerEndWall = 0L;
            timerRemMs = 0L;
            saveTimerState();
            return new TriggerEvent(true, -1, label != null ? label : "Таймер завершён!");
        }
        if (TYPE_ALARM.equals(type)) {
            String key = alarmId + ":" + minuteStamp(System.currentTimeMillis());
            if (key.equals(prefs.getString(KEY_LAST_FIRED, ""))) {
                return null;
            }
            prefs.edit().putString(KEY_LAST_FIRED, key).commit();
            handleAlarmFiredState(alarmId);
            return new TriggerEvent(false, alarmId, label != null ? label : "");
        }
        return null;
    }

    public TriggerEvent checkDueTriggers() {
        long now = System.currentTimeMillis();

        // Проверка таймера
        loadTimerState();
        if (timerRunning && timerEndWall > 0L && now >= timerEndWall) {
            timerRunning = false;
            timerEndWall = 0L;
            timerRemMs = 0L;
            saveTimerState();
            cancelTimerAlarm();
            return new TriggerEvent(true, -1, "Время таймера вышло!");
        }

        // Проверка будильников на случай, если оболочка уже открыта
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int nowHour = c.get(Calendar.HOUR_OF_DAY);
        int nowMin = c.get(Calendar.MINUTE);
        int nowBit = getDayBitFromCalendar(c.get(Calendar.DAY_OF_WEEK));
        String stamp = minuteStamp(now);

        for (AlarmItem a : alarms) {
            if (!a.enabled) continue;
            if (a.hour != nowHour || a.minute != nowMin) continue;
            if (a.daysMask != 0 && (a.daysMask & (1 << nowBit)) == 0) continue;

            String key = a.id + ":" + stamp;
            if (key.equals(prefs.getString(KEY_LAST_FIRED, ""))) continue;

            prefs.edit().putString(KEY_LAST_FIRED, key).commit();
            handleAlarmFiredState(a.id);
            return new TriggerEvent(false, a.id, a.label);
        }
        return null;
    }

    private void handleAlarmFiredState(int alarmId) {
        if (alarmId <= 0) return;
        for (AlarmItem a : alarms) {
            if (a.id == alarmId) {
                if (a.daysMask == 0) {
                    a.enabled = false;
                    cancelAlarmIntent(a.id);
                } else {
                    scheduleAlarm(a);
                }
                saveAlarms();
                break;
            }
        }
    }

    public void rescheduleAllAlarms() {
        for (AlarmItem a : alarms) {
            if (a.enabled) {
                scheduleAlarm(a);
            }
        }
        if (timerRunning && timerEndWall > System.currentTimeMillis()) {
            scheduleTimerAlarm(timerEndWall);
        }
    }

    private long scheduleAlarm(AlarmItem a) {
        long triggerAt = computeNextTriggerMillis(a, System.currentTimeMillis());
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                Intent i = new Intent(ctx, MainActivity.class);
                i.setAction("com.papihaos.nano.CLOCK_ALARM_" + a.id);
                i.putExtra(EXTRA_TRIGGER_TYPE, TYPE_ALARM);
                i.putExtra(EXTRA_ALARM_ID, a.id);
                i.putExtra(EXTRA_ALARM_LABEL, a.label);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent pi = PendingIntent.getActivity(
                        ctx, REQ_ALARM_BASE + Math.abs(a.id % 900), i, PendingIntent.FLAG_UPDATE_CURRENT);
                am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi);
            }
        } catch (Exception ignored) {
        }
        return triggerAt;
    }

    private void cancelAlarmIntent(int alarmId) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                Intent i = new Intent(ctx, MainActivity.class);
                i.setAction("com.papihaos.nano.CLOCK_ALARM_" + alarmId);
                PendingIntent pi = PendingIntent.getActivity(
                        ctx, REQ_ALARM_BASE + Math.abs(alarmId % 900), i, PendingIntent.FLAG_NO_CREATE);
                if (pi != null) {
                    am.cancel(pi);
                    pi.cancel();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void scheduleSnooze(int alarmId, String label) {
        long triggerAt = System.currentTimeMillis() + 5L * 60L * 1000L;
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                Intent i = new Intent(ctx, MainActivity.class);
                i.setAction("com.papihaos.nano.CLOCK_SNOOZE");
                i.putExtra(EXTRA_TRIGGER_TYPE, TYPE_ALARM);
                i.putExtra(EXTRA_ALARM_ID, -100 - Math.abs(alarmId));
                i.putExtra(EXTRA_ALARM_LABEL, (label == null || label.isEmpty()) ? "Отложенный будильник" : (label + " (отложен)"));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent pi = PendingIntent.getActivity(ctx, REQ_SNOOZE, i, PendingIntent.FLAG_UPDATE_CURRENT);
                am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi);
            }
        } catch (Exception ignored) {
        }
    }

    private void scheduleTimerAlarm(long triggerAtWall) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                Intent i = new Intent(ctx, MainActivity.class);
                i.setAction("com.papihaos.nano.CLOCK_TIMER");
                i.putExtra(EXTRA_TRIGGER_TYPE, TYPE_TIMER);
                i.putExtra(EXTRA_ALARM_ID, -1);
                i.putExtra(EXTRA_ALARM_LABEL, "Время таймера вышло!");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent pi = PendingIntent.getActivity(ctx, REQ_TIMER, i, PendingIntent.FLAG_UPDATE_CURRENT);
                am.set(AlarmManager.RTC_WAKEUP, triggerAtWall, pi);
            }
        } catch (Exception ignored) {
        }
    }

    private void cancelTimerAlarm() {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                Intent i = new Intent(ctx, MainActivity.class);
                i.setAction("com.papihaos.nano.CLOCK_TIMER");
                PendingIntent pi = PendingIntent.getActivity(ctx, REQ_TIMER, i, PendingIntent.FLAG_NO_CREATE);
                if (pi != null) {
                    am.cancel(pi);
                    pi.cancel();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static long computeNextTriggerMillis(AlarmItem a, long nowMs) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(nowMs);
        c.set(Calendar.HOUR_OF_DAY, a.hour);
        c.set(Calendar.MINUTE, a.minute);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);

        if (a.daysMask == 0) {
            if (c.getTimeInMillis() <= nowMs) {
                c.add(Calendar.DAY_OF_MONTH, 1);
            }
            return c.getTimeInMillis();
        }

        for (int i = 0; i < 8; i++) {
            int bit = getDayBitFromCalendar(c.get(Calendar.DAY_OF_WEEK));
            if ((a.daysMask & (1 << bit)) != 0 && c.getTimeInMillis() > nowMs) {
                return c.getTimeInMillis();
            }
            c.add(Calendar.DAY_OF_MONTH, 1);
        }
        return c.getTimeInMillis();
    }

    private static String minuteStamp(long ms) {
        return new SimpleDateFormat("yyyyMMddHHmm", Locale.US).format(new Date(ms));
    }

    private static String formatDaysMask(int mask) {
        if (mask == 0) return "ОДИН РАЗ";
        if (mask == 127) return "ЕЖЕДНЕВНО";
        if (mask == 31) return "БУДНИ (ПН-ПТ)";
        if (mask == 96) return "ВЫХОДНЫЕ";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((mask & (1 << i)) != 0) {
                if (sb.length() > 0) sb.append(" ");
                sb.append(DAY_SHORT[i]);
            }
        }
        return sb.toString();
    }

    private static String formatRemainingShort(long diffMs) {
        if (diffMs < 60000L) return "менее минуты";
        long totalMin = (diffMs + 59999L) / 60000L;
        long days = totalMin / (24L * 60L);
        long hours = (totalMin % (24L * 60L)) / 60L;
        long mins = totalMin % 60L;
        StringBuilder sb = new StringBuilder("через ");
        if (days > 0) sb.append(days).append(" д ");
        if (hours > 0) sb.append(hours).append(" ч ");
        if (mins > 0 || (days == 0 && hours == 0)) sb.append(mins).append(" мин");
        return sb.toString().trim();
    }

    // =========================================================================
    // СОХРАНЕНИЕ И ЗАГРУЗКА (SHAREDPREFERENCES)
    // =========================================================================
    private void sortAlarms() {
        Collections.sort(alarms, new Comparator<AlarmItem>() {
            @Override
            public int compare(AlarmItem a, AlarmItem b) {
                if (a.hour != b.hour) return a.hour - b.hour;
                return a.minute - b.minute;
            }
        });
    }

    private void loadAlarms() {
        alarms.clear();
        String raw = prefs.getString(KEY_ALARMS, "");
        if (TextUtils.isEmpty(raw)) return;
        for (String line : raw.split("\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] p = t.split("\\|", -1);
            if (p.length >= 6) {
                try {
                    int id = Integer.parseInt(p[0]);
                    int h = Math.max(0, Math.min(23, Integer.parseInt(p[1])));
                    int m = Math.max(0, Math.min(59, Integer.parseInt(p[2])));
                    boolean en = "1".equals(p[3]);
                    int mask = Integer.parseInt(p[4]);
                    alarms.add(new AlarmItem(id, h, m, en, mask, p[5]));
                } catch (Exception ignored) {
                }
            }
        }
        sortAlarms();
    }

    private void saveAlarms() {
        StringBuilder sb = new StringBuilder();
        for (AlarmItem a : alarms) {
            sb.append(a.id).append('|')
                    .append(a.hour).append('|')
                    .append(a.minute).append('|')
                    .append(a.enabled ? '1' : '0').append('|')
                    .append(a.daysMask).append('|')
                    .append(sanitizeLabel(a.label)).append('\n');
        }
        prefs.edit().putString(KEY_ALARMS, sb.toString()).commit();
    }

    private void loadStopwatchState() {
        swRunning = prefs.getBoolean(KEY_SW_RUNNING, false);
        swAccumMs = prefs.getLong(KEY_SW_ACCUM, 0L);
        swStartElapsed = prefs.getLong(KEY_SW_START_ELAPSED, 0L);
        if (swRunning && SystemClock.elapsedRealtime() < swStartElapsed) {
            swRunning = false;
            swStartElapsed = 0L;
        }
        swLaps.clear();
        String lapsRaw = prefs.getString(KEY_SW_LAPS, "");
        if (!TextUtils.isEmpty(lapsRaw)) {
            for (String s : lapsRaw.split(",")) {
                try {
                    swLaps.add(Long.parseLong(s.trim()));
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void saveStopwatchState() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < swLaps.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(swLaps.get(i));
        }
        prefs.edit()
                .putBoolean(KEY_SW_RUNNING, swRunning)
                .putLong(KEY_SW_ACCUM, swAccumMs)
                .putLong(KEY_SW_START_ELAPSED, swStartElapsed)
                .putString(KEY_SW_LAPS, sb.toString())
                .commit();
    }

    private void loadTimerState() {
        timerSetMs = prefs.getLong(KEY_TIMER_SET_MS, DEFAULT_TIMER_MS);
        timerRemMs = prefs.getLong(KEY_TIMER_REM_MS, timerSetMs);
        timerEndWall = prefs.getLong(KEY_TIMER_END_WALL, 0L);
        timerRunning = prefs.getBoolean(KEY_TIMER_RUNNING, false);
    }

    private void saveTimerState() {
        prefs.edit()
                .putLong(KEY_TIMER_SET_MS, timerSetMs)
                .putLong(KEY_TIMER_REM_MS, timerRemMs)
                .putLong(KEY_TIMER_END_WALL, timerEndWall)
                .putBoolean(KEY_TIMER_RUNNING, timerRunning)
                .commit();
    }
}