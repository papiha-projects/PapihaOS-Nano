package com.papihaos.nano;

import android.app.Activity;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class NanoLockScreen {

    public static final int MODE_NONE = 0;
    public static final int MODE_PATTERN = 1;
    public static final int MODE_PIN = 2;
    public static final int MODE_PASSWORD = 3;

    private static final String PREFS_NAME = "papihaos_nano_prefs";
    private static final String KEY_MODE = "lock_mode";
    private static final String KEY_SECRET = "lock_secret";
    private static final String KEYGUARD_TAG = "PapihaOS_Nano_Keyguard";

    private static final int MIN_PATTERN_DOTS = 4;
    private static final int MIN_PIN_LEN = 4;
    private static final int MAX_PIN_LEN = 12;
    private static final int MIN_PASS_LEN = 4;

    private static final Locale RU_LOCALE = new Locale("ru");

    private final Context ctx;
    private final NanoTheme theme;
    private final SharedPreferences prefs;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private KeyguardManager.KeyguardLock keyguardLock = null;
    private boolean keyguardDisabled = false;
    private Dialog activeDialog = null;

    private interface PinKeyListener {
        void onDigit(String d);
        void onClear();
        void onBackspace();
    }

    private interface PatternCompleteListener {
        void onPatternFinished(String patternCode);
    }

    public NanoLockScreen(Context ctx, NanoTheme theme) {
        this.ctx = ctx;
        this.theme = theme;
        this.prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public int getMode() {
        return prefs.getInt(KEY_MODE, MODE_NONE);
    }

    public String getModeLabel() {
        int mode = getMode();
        if (mode == MODE_PATTERN) return "Графический ключ";
        if (mode == MODE_PIN) return "Цифровой PIN-код";
        if (mode == MODE_PASSWORD) return "Буквенный пароль";
        return "Без защиты (свайп)";
    }

    private String getSecret() {
        return prefs.getString(KEY_SECRET, "");
    }

    public void setLock(int mode, String secret) {
        String cleanSecret = (mode == MODE_NONE || secret == null) ? "" : secret;
        prefs.edit()
                .putInt(KEY_MODE, mode)
                .putString(KEY_SECRET, cleanSecret)
                .commit();
    }

    private int getHintColor() {
        return Color.argb(145, Color.red(theme.fgColor), Color.green(theme.fgColor), Color.blue(theme.fgColor));
    }

    private void dismissActiveDialog() {
        if (activeDialog != null) {
            try {
                if (activeDialog.isShowing()) activeDialog.dismiss();
            } catch (Exception ignored) {
            }
            activeDialog = null;
        }
    }

    private int getBatteryPercent() {
        try {
            Intent bat = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bat != null) {
                int level = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = bat.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (level >= 0 && scale > 0) {
                    return (level * 100) / scale;
                }
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private String buildDateBatteryText() {
        String dateStr = new SimpleDateFormat("EEE, d MMMM", RU_LOCALE).format(new Date()).toUpperCase(RU_LOCALE);
        int bat = getBatteryPercent();
        return bat >= 0 ? (dateStr + "  •  " + bat + "%") : dateStr;
    }

    public void applyWindowFlags(Activity activity) {
        if (activity == null) return;
        Window win = activity.getWindow();
        if (win != null) {
            win.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
    }

    @SuppressWarnings("deprecation")
    public void disableSystemKeyguard() {
        if (keyguardDisabled) return;
        try {
            if (keyguardLock == null) {
                KeyguardManager km = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
                if (km != null) {
                    keyguardLock = km.newKeyguardLock(KEYGUARD_TAG);
                }
            }
            if (keyguardLock != null) {
                keyguardLock.disableKeyguard();
                keyguardDisabled = true;
            }
        } catch (Exception ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    public void reenableSystemKeyguard() {
        if (!keyguardDisabled || keyguardLock == null) return;
        try {
            keyguardLock.reenableKeyguard();
        } catch (Exception ignored) {
        }
        keyguardDisabled = false;
    }

    private static class SwipeUnlockView extends View {
        private final NanoTheme theme;
        private final Runnable onUnlock;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private float dragX = 0f;
        private boolean dragging = false;
        private float startTouchX = 0f;

        SwipeUnlockView(Context ctx, NanoTheme theme, Runnable onUnlock) {
            super(ctx);
            this.theme = theme;
            this.onUnlock = onUnlock;
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float stroke = Math.max(2f, theme.dp(getContext(), 2));
            float pad = theme.dp(getContext(), 4);
            float thumbSize = h - pad * 2f;
            float maxDrag = Math.max(0f, w - pad * 2f - thumbSize);
            if (dragX > maxDrag) dragX = maxDrag;
            if (dragX < 0f) dragX = 0f;

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setColor(theme.fgColor);
            float halfS = stroke / 2f;
            c.drawRect(halfS, halfS, w - halfS, h - halfS, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, 11, getResources().getDisplayMetrics()));
            paint.setTextAlign(Paint.Align.CENTER);
            int alpha = (maxDrag > 0f) ? (int) (255 * Math.max(0.15f, 1f - (dragX / maxDrag) * 1.1f)) : 255;
            paint.setColor(Color.argb(alpha, Color.red(theme.fgColor), Color.green(theme.fgColor), Color.blue(theme.fgColor)));
            Paint.FontMetrics fm = paint.getFontMetrics();
            float textY = h / 2f - (fm.ascent + fm.descent) / 2f;
            c.drawText("ПРОВЕДИТЕ >>>", w / 2f + thumbSize * 0.25f, textY, paint);

            float tx = pad + dragX;
            paint.setColor(theme.fgColor);
            c.drawRect(tx, pad, tx + thumbSize, pad + thumbSize, paint);

            paint.setColor(theme.bgColor);
            paint.setTextSize(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, 15, getResources().getDisplayMetrics()));
            Paint.FontMetrics tfm = paint.getFontMetrics();
            float ty = pad + thumbSize / 2f - (tfm.ascent + tfm.descent) / 2f;
            c.drawText(">", tx + thumbSize / 2f, ty, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int w = getWidth();
            int h = getHeight();
            float pad = theme.dp(getContext(), 4);
            float thumbSize = h - pad * 2f;
            float maxDrag = Math.max(1f, w - pad * 2f - thumbSize);

            int action = ev.getAction();
            if (action == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                if (ev.getX() <= pad + thumbSize + theme.dp(getContext(), 28)) {
                    dragging = true;
                    startTouchX = ev.getX();
                    dragX = 0f;
                    invalidate();
                    return true;
                }
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (dragging) {
                    dragX = Math.max(0f, Math.min(maxDrag, ev.getX() - startTouchX));
                    invalidate();
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (dragging) {
                    boolean passed = (dragX >= maxDrag * 0.62f);
                    dragging = false;
                    if (passed && onUnlock != null) {
                        dragX = maxDrag;
                        invalidate();
                        onUnlock.run();
                    } else {
                        dragX = 0f;
                        invalidate();
                    }
                }
                return true;
            } else if (action == MotionEvent.ACTION_CANCEL) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                dragging = false;
                dragX = 0f;
                invalidate();
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }

    private static class PatternGridView extends View {
        private final NanoTheme theme;
        private final PatternCompleteListener listener;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<Integer> selected = new ArrayList<Integer>();

        private final float[] nodeX = new float[9];
        private final float[] nodeY = new float[9];
        private float cellSize = 0f;
        private float curX = -1f;
        private float curY = -1f;
        private boolean drawing = false;
        private boolean showError = false;
        private boolean inputEnabled = true;

        PatternGridView(Context ctx, NanoTheme theme, PatternCompleteListener listener) {
            super(ctx);
            this.theme = theme;
            this.listener = listener;
        }

        void setInputEnabled(boolean enabled) {
            this.inputEnabled = enabled;
        }

        void showErrorPattern() {
            this.showError = true;
            invalidate();
        }

        void reset() {
            selected.clear();
            drawing = false;
            showError = false;
            curX = -1f;
            curY = -1f;
            invalidate();
        }

        String getCurrentPatternCode() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < selected.size(); i++) {
                sb.append(selected.get(i));
            }
            return sb.toString();
        }

        private void computeNodes(int w, int h) {
            float side = Math.min(w, h);
            float pad = side * 0.14f;
            float usable = side - pad * 2f;
            cellSize = usable / 2f;
            float ox = (w - side) / 2f + pad;
            float oy = (h - side) / 2f + pad;
            for (int i = 0; i < 9; i++) {
                int r = i / 3;
                int c = i % 3;
                nodeX[i] = ox + c * cellSize;
                nodeY[i] = oy + r * cellSize;
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            int maxByScreen = Math.min(dm.widthPixels - theme.dp(getContext(), 48),
                    Math.round(dm.heightPixels * 0.50f));
            int size = Math.min(theme.dp(getContext(), 224), Math.max(theme.dp(getContext(), 150), maxByScreen));
            int w = resolveSize(size, widthMeasureSpec);
            int h = resolveSize(size, heightMeasureSpec);
            int sq = Math.min(w, h);
            setMeasuredDimension(sq, sq);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            computeNodes(w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (cellSize <= 0f) computeNodes(w, h);

            int side = Math.min(w, h);
            float outerR = side * 0.085f;
            float innerR = side * 0.030f;
            float stroke = Math.max(2f, side * 0.015f);

            int drawColor = showError ? Color.parseColor("#FF5252") : theme.fgColor;

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, theme.dp(getContext(), 1)));
            paint.setColor(theme.fgColor);
            float b = paint.getStrokeWidth() / 2f;
            c.drawRect(b, b, w - b, h - b, paint);

            if (!selected.isEmpty()) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke * 1.9f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(drawColor);
                for (int i = 0; i < selected.size() - 1; i++) {
                    int a = selected.get(i);
                    int bIdx = selected.get(i + 1);
                    c.drawLine(nodeX[a], nodeY[a], nodeX[bIdx], nodeY[bIdx], paint);
                }
                if (drawing && curX >= 0f && curY >= 0f) {
                    int last = selected.get(selected.size() - 1);
                    c.drawLine(nodeX[last], nodeY[last], curX, curY, paint);
                }
            }

            for (int i = 0; i < 9; i++) {
                boolean active = selected.contains(i);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(theme.bgColor);
                c.drawCircle(nodeX[i], nodeY[i], outerR, paint);

                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(active ? stroke * 1.7f : stroke);
                paint.setColor(active ? drawColor : theme.fgColor);
                c.drawCircle(nodeX[i], nodeY[i], outerR, paint);

                paint.setStyle(Paint.Style.FILL);
                paint.setColor(active ? drawColor : theme.fgColor);
                c.drawCircle(nodeX[i], nodeY[i], active ? innerR * 1.5f : innerR, paint);
            }
        }

        private int hitNode(float x, float y) {
            float hitR = cellSize * 0.40f;
            float hitR2 = hitR * hitR;
            for (int i = 0; i < 9; i++) {
                float dx = x - nodeX[i];
                float dy = y - nodeY[i];
                if (dx * dx + dy * dy <= hitR2) {
                    return i;
                }
            }
            return -1;
        }

        private void appendNode(int idx) {
            if (idx < 0 || selected.contains(idx)) return;
            if (!selected.isEmpty()) {
                int last = selected.get(selected.size() - 1);
                int r1 = last / 3, c1 = last % 3;
                int r2 = idx / 3, c2 = idx % 3;
                if ((r1 + r2) % 2 == 0 && (c1 + c2) % 2 == 0) {
                    int mid = ((r1 + r2) / 2) * 3 + ((c1 + c2) / 2);
                    if (!selected.contains(mid)) {
                        selected.add(mid);
                    }
                }
            }
            selected.add(idx);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (!inputEnabled) return true;
            if (cellSize <= 0f) computeNodes(getWidth(), getHeight());

            int action = ev.getAction();
            float x = ev.getX();
            float y = ev.getY();

            if (action == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                selected.clear();
                showError = false;
                drawing = true;
                curX = x;
                curY = y;
                int hit = hitNode(x, y);
                if (hit >= 0) appendNode(hit);
                invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                if (!drawing) return true;
                curX = x;
                curY = y;
                int hit = hitNode(x, y);
                if (hit >= 0) appendNode(hit);
                invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_UP) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                drawing = false;
                curX = -1f;
                curY = -1f;
                invalidate();
                if (!selected.isEmpty() && listener != null) {
                    listener.onPatternFinished(getCurrentPatternCode());
                }
                return true;
            } else if (action == MotionEvent.ACTION_CANCEL) {
                // На отмене касания (в т.ч. при removeView) не запускаем повторную проверку ключа
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                drawing = false;
                curX = -1f;
                curY = -1f;
                invalidate();
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }

    private LinearLayout buildPinPad(final PinKeyListener listener, int keyHeightDp) {
        LinearLayout pad = new LinearLayout(ctx);
        pad.setOrientation(LinearLayout.VERTICAL);

        String[][] rows = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"C", "0", "<X"}
        };

        for (int r = 0; r < rows.length; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(ctx, keyHeightDp));
            if (r < rows.length - 1) rlp.bottomMargin = theme.dp(ctx, 4);
            row.setLayoutParams(rlp);

            for (int c = 0; c < 3; c++) {
                final String key = rows[r][c];
                boolean isSpecial = "C".equals(key) || "<X".equals(key);
                TextView btn = theme.button(ctx, key, false);
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, isSpecial ? 14 : 18);
                btn.setPadding(0, 0, 0, 0);
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c < 2) klp.rightMargin = theme.dp(ctx, 4);
                btn.setLayoutParams(klp);

                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (listener == null) return;
                        if ("C".equals(key)) listener.onClear();
                        else if ("<X".equals(key)) listener.onBackspace();
                        else listener.onDigit(key);
                    }
                });
                if ("<X".equals(key)) {
                    btn.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override
                        public boolean onLongClick(View v) {
                            if (listener != null) listener.onClear();
                            return true;
                        }
                    });
                }
                row.addView(btn);
            }
            pad.addView(row);
        }
        return pad;
    }

    private static String makeDotsString(int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            if (i > 0) sb.append(' ');
            sb.append('●');
        }
        return sb.toString();
    }

    public View buildLockView(final Runnable onUnlocked) {
        final TextView[] clockTvRef = new TextView[1];
        final TextView[] dateTvRef = new TextView[1];
        final boolean[] unlocked = {false};

        final Runnable clockTick = new Runnable() {
            @Override
            public void run() {
                if (clockTvRef[0] == null) return;
                clockTvRef[0].setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
                if (dateTvRef[0] != null) {
                    dateTvRef[0].setText(buildDateBatteryText());
                }
                uiHandler.postDelayed(this, 15000);
            }
        };

        final Runnable finishUnlock = new Runnable() {
            @Override
            public void run() {
                if (unlocked[0]) return;
                unlocked[0] = true;
                uiHandler.removeCallbacks(clockTick);
                clockTvRef[0] = null;
                dateTvRef[0] = null;
                if (onUnlocked != null) onUnlocked.run();
            }
        };

        final Runnable postUnlock = new Runnable() {
            @Override
            public void run() {
                uiHandler.post(finishUnlock);
            }
        };

        final LinearLayout root = new LinearLayout(ctx) {
            @Override
            protected void onDetachedFromWindow() {
                super.onDetachedFromWindow();
                uiHandler.removeCallbacks(clockTick);
                clockTvRef[0] = null;
                dateTvRef[0] = null;
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);
        root.setClickable(true);
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);

        final int mode = getMode();
        final String savedSecret = getSecret();

        LinearLayout headerBox = new LinearLayout(ctx);
        headerBox.setOrientation(LinearLayout.VERTICAL);
        headerBox.setGravity(Gravity.CENTER);
        int padTop = (mode == MODE_PASSWORD) ? 6 : 14;
        int padBot = (mode == MODE_PASSWORD) ? 4 : 8;
        headerBox.setPadding(theme.dp(ctx, 10), theme.dp(ctx, padTop), theme.dp(ctx, 10), theme.dp(ctx, padBot));

        TextView brandTv = new TextView(ctx);
        brandTv.setText("PAPIHAOS NANO");
        brandTv.setTextColor(theme.fgColor);
        brandTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        brandTv.setTypeface(Typeface.DEFAULT_BOLD);
        brandTv.setGravity(Gravity.CENTER);
        headerBox.addView(brandTv);

        TextView clockTv = new TextView(ctx);
        clockTv.setTextColor(theme.fgColor);
        clockTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, mode == MODE_PASSWORD ? 26 : 38);
        clockTv.setTypeface(Typeface.DEFAULT_BOLD);
        clockTv.setGravity(Gravity.CENTER);
        clockTvRef[0] = clockTv;
        headerBox.addView(clockTv);

        TextView dateTv = new TextView(ctx);
        dateTv.setTextColor(theme.fgColor);
        dateTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        dateTv.setGravity(Gravity.CENTER);
        dateTvRef[0] = dateTv;
        headerBox.addView(dateTv);

        root.addView(headerBox);
        clockTick.run();

        if (mode == MODE_NONE || savedSecret == null || savedSecret.isEmpty()) {
            View spacerTop = new View(ctx);
            spacerTop.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
            root.addView(spacerTop);

            TextView hintTv = new TextView(ctx);
            hintTv.setText("Экран заблокирован");
            hintTv.setTextColor(theme.fgColor);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            hintTv.setGravity(Gravity.CENTER);
            hintTv.setPadding(0, 0, 0, theme.dp(ctx, 14));
            root.addView(hintTv);

            LinearLayout sliderWrap = new LinearLayout(ctx);
            sliderWrap.setPadding(theme.dp(ctx, 14), 0, theme.dp(ctx, 14), theme.dp(ctx, 26));
            SwipeUnlockView slider = new SwipeUnlockView(ctx, theme, postUnlock);
            slider.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(ctx, 50)));
            sliderWrap.addView(slider);
            root.addView(sliderWrap);

        } else if (mode == MODE_PATTERN) {
            LinearLayout centerBox = new LinearLayout(ctx);
            centerBox.setOrientation(LinearLayout.VERTICAL);
            centerBox.setGravity(Gravity.CENTER);
            centerBox.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 6), theme.dp(ctx, 10), theme.dp(ctx, 12));
            centerBox.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            final TextView statusTv = new TextView(ctx);
            statusTv.setText("Введите графический ключ");
            statusTv.setTextColor(theme.fgColor);
            statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            statusTv.setTypeface(Typeface.DEFAULT_BOLD);
            statusTv.setGravity(Gravity.CENTER);
            statusTv.setPadding(0, 0, 0, theme.dp(ctx, 10));
            centerBox.addView(statusTv);

            final PatternGridView[] gridRef = new PatternGridView[1];
            PatternGridView grid = new PatternGridView(ctx, theme, new PatternCompleteListener() {
                @Override
                public void onPatternFinished(String code) {
                    final PatternGridView gv = gridRef[0];
                    if (savedSecret.equals(code)) {
                        if (gv != null) gv.setInputEnabled(false);
                        // Откладываем снятие экрана за пределы onTouchEvent, чтобы избежать рекурсии ACTION_CANCEL
                        postUnlock.run();
                    } else {
                        statusTv.setText("Неверный ключ! Попробуйте ещё раз");
                        if (gv != null) {
                            gv.showErrorPattern();
                            gv.setInputEnabled(false);
                            uiHandler.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    if (!unlocked[0]) {
                                        gv.reset();
                                        gv.setInputEnabled(true);
                                        statusTv.setText("Введите графический ключ");
                                    }
                                }
                            }, 650);
                        }
                    }
                }
            });
            gridRef[0] = grid;
            centerBox.addView(grid);
            root.addView(centerBox);

        } else if (mode == MODE_PIN) {
            ScrollView scroll = new ScrollView(ctx);
            scroll.setFillViewport(true);
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            LinearLayout body = new LinearLayout(ctx);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setGravity(Gravity.CENTER_VERTICAL);
            body.setPadding(theme.dp(ctx, 12), theme.dp(ctx, 4), theme.dp(ctx, 12), theme.dp(ctx, 10));

            final StringBuilder entered = new StringBuilder();

            final TextView pinDisplay = new TextView(ctx);
            pinDisplay.setHint("Введите PIN-код");
            pinDisplay.setHintTextColor(getHintColor());
            pinDisplay.setTextColor(theme.fgColor);
            pinDisplay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            pinDisplay.setTypeface(Typeface.DEFAULT_BOLD);
            pinDisplay.setGravity(Gravity.CENTER);
            pinDisplay.setSingleLine(true);
            pinDisplay.setBackgroundDrawable(theme.card(ctx, false));
            pinDisplay.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10));
            LinearLayout.LayoutParams pdlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pdlp.bottomMargin = theme.dp(ctx, 4);
            pinDisplay.setLayoutParams(pdlp);
            body.addView(pinDisplay);

            final TextView errTv = new TextView(ctx);
            errTv.setText("");
            errTv.setTextColor(theme.fgColor);
            errTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            errTv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(ctx, 18));
            elp.bottomMargin = theme.dp(ctx, 6);
            errTv.setLayoutParams(elp);
            body.addView(errTv);

            LinearLayout pad = buildPinPad(new PinKeyListener() {
                @Override
                public void onDigit(String d) {
                    if (entered.length() >= MAX_PIN_LEN) return;
                    errTv.setText("");
                    entered.append(d);
                    pinDisplay.setText(makeDotsString(entered.length()));
                }

                @Override
                public void onClear() {
                    entered.setLength(0);
                    errTv.setText("");
                    pinDisplay.setText("");
                }

                @Override
                public void onBackspace() {
                    if (entered.length() > 0) {
                        entered.deleteCharAt(entered.length() - 1);
                        errTv.setText("");
                        pinDisplay.setText(makeDotsString(entered.length()));
                    }
                }
            }, 46);
            LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            padLp.bottomMargin = theme.dp(ctx, 8);
            pad.setLayoutParams(padLp);
            body.addView(pad);

            TextView okBtn = theme.button(ctx, "РАЗБЛОКИРОВАТЬ", true);
            okBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 11), theme.dp(ctx, 8), theme.dp(ctx, 11));
            okBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (savedSecret.equals(entered.toString())) {
                        postUnlock.run();
                    } else {
                        entered.setLength(0);
                        pinDisplay.setText("");
                        errTv.setText("Неверный PIN-код!");
                    }
                }
            });
            body.addView(okBtn);

            scroll.addView(body);
            root.addView(scroll);

        } else {
            ScrollView scroll = new ScrollView(ctx);
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            LinearLayout body = new LinearLayout(ctx);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 4), theme.dp(ctx, 10), theme.dp(ctx, 4));

            final EditText passInput = new EditText(ctx);
            passInput.setHint("Введите пароль...");
            passInput.setTextColor(theme.fgColor);
            passInput.setHintTextColor(getHintColor());
            passInput.setBackgroundDrawable(theme.card(ctx, false));
            passInput.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8));
            LinearLayout.LayoutParams pilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pilp.bottomMargin = theme.dp(ctx, 4);
            passInput.setLayoutParams(pilp);
            body.addView(passInput);

            final TextView errTv = new TextView(ctx);
            errTv.setText("");
            errTv.setTextColor(theme.fgColor);
            errTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            errTv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(ctx, 16));
            elp.bottomMargin = theme.dp(ctx, 4);
            errTv.setLayoutParams(elp);
            body.addView(errTv);

            final Runnable checkPass = new Runnable() {
                @Override
                public void run() {
                    String entered = (passInput.getText() != null) ? passInput.getText().toString() : "";
                    if (savedSecret.equals(entered)) {
                        postUnlock.run();
                    } else {
                        passInput.setText("", TextView.BufferType.EDITABLE);
                        errTv.setText("Неверный пароль!");
                    }
                }
            };

            TextView unlockBtn = theme.button(ctx, "РАЗБЛОКИРОВАТЬ", true);
            unlockBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 9), theme.dp(ctx, 8), theme.dp(ctx, 9));
            unlockBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    checkPass.run();
                }
            });
            body.addView(unlockBtn);

            scroll.addView(body);
            root.addView(scroll);

            final NanoBuiltInApps.NanoKeyboard kb = new NanoBuiltInApps.NanoKeyboard(ctx, theme);
            kb.setOnOkListener(checkPass);
            NanoBuiltInApps.suppressStockKeyboard(ctx, passInput, "", false, true, new Runnable() {
                @Override
                public void run() {
                    kb.attachTarget(passInput, NanoBuiltInApps.NanoKeyboard.MODE_EN);
                    kb.show();
                }
            });
            passInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (s != null && s.length() > 0) errTv.setText("");
                }

                @Override
                public void afterTextChanged(Editable s) {
                }
            });

            root.addView(kb.getView());
            kb.attachTarget(passInput, NanoBuiltInApps.NanoKeyboard.MODE_EN);
            kb.show();
        }

        return root;
    }

    public View buildSettingsView(final Runnable onBack, final Runnable onTestLock) {
        final LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);
        root.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 8));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, theme.dp(ctx, 8));

        TextView backBtn = theme.button(ctx, "< НАЗАД", false);
        backBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 6), theme.dp(ctx, 8), theme.dp(ctx, 6));
        backBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onBack != null) onBack.run();
            }
        });

        TextView title = new TextView(ctx);
        title.setText("БЛОКИРОВКА ЭКРАНА");
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = theme.dp(ctx, 10);
        title.setLayoutParams(tlp);

        top.addView(backBtn);
        top.addView(title);
        root.addView(top);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll);

        final Runnable[] renderRef = new Runnable[1];
        renderRef[0] = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                int mode = getMode();

                TextView curInfo = new TextView(ctx);
                curInfo.setText("Текущий режим: " + getModeLabel());
                curInfo.setTextColor(theme.fgColor);
                curInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                curInfo.setTypeface(Typeface.DEFAULT_BOLD);
                curInfo.setBackgroundDrawable(theme.card(ctx, false));
                curInfo.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 8));
                LinearLayout.LayoutParams cilp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cilp.bottomMargin = theme.dp(ctx, 10);
                curInfo.setLayoutParams(cilp);
                list.addView(curInfo);

                addModeRow(list, (mode == MODE_NONE ? "[*] " : "[ ] ") + "БЕЗ ЗАЩИТЫ (СВАЙП)",
                        mode == MODE_NONE, new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                setLock(MODE_NONE, "");
                                Toast.makeText(ctx, "Защита отключена (свайп)", Toast.LENGTH_SHORT).show();
                                renderRef[0].run();
                            }
                        });

                addModeRow(list, (mode == MODE_PATTERN ? "[*] " : "[ ] ") + "ГРАФИЧЕСКИЙ КЛЮЧ (3×3)",
                        mode == MODE_PATTERN, new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                showSetPatternDialog(renderRef[0]);
                            }
                        });

                addModeRow(list, (mode == MODE_PIN ? "[*] " : "[ ] ") + "ЦИФРОВОЙ PIN-КОД",
                        mode == MODE_PIN, new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                showSetTextDialog("Задайте цифровой PIN-код", true, MODE_PIN, renderRef[0]);
                            }
                        });

                addModeRow(list, (mode == MODE_PASSWORD ? "[*] " : "[ ] ") + "БУКВЕННЫЙ ПАРОЛЬ",
                        mode == MODE_PASSWORD, new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                showSetTextDialog("Задайте буквенный пароль", false, MODE_PASSWORD, renderRef[0]);
                            }
                        });

                if (onTestLock != null) {
                    TextView testBtn = theme.button(ctx, "ПРОВЕРИТЬ БЛОКИРОВКУ СЕЙЧАС", false);
                    LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    testLp.topMargin = theme.dp(ctx, 6);
                    testLp.bottomMargin = theme.dp(ctx, 8);
                    testBtn.setLayoutParams(testLp);
                    testBtn.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            onTestLock.run();
                        }
                    });
                    list.addView(testBtn);
                }

                TextView sysHint = new TextView(ctx);
                sysHint.setText("Чтобы стоковый экран блокировки Android 2.3.5 не всплывал, отключите системный ключ/PIN/пароль в настройках безопасности Android.");
                sysHint.setTextColor(theme.fgColor);
                sysHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                sysHint.setPadding(0, theme.dp(ctx, 4), 0, theme.dp(ctx, 6));
                list.addView(sysHint);

                TextView sysSecBtn = theme.button(ctx, "НАСТРОЙКИ ЗАЩИТЫ ANDROID", false);
                sysSecBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                sysSecBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openSystemSecuritySettings();
                    }
                });
                list.addView(sysSecBtn);
            }
        };

        renderRef[0].run();
        return root;
    }

    private void addModeRow(LinearLayout parent, String text, boolean active, View.OnClickListener l) {
        TextView btn = theme.button(ctx, text, active);
        btn.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = theme.dp(ctx, 7);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(l);
        parent.addView(btn);
    }

    private void openSystemSecuritySettings() {
        try {
            Intent i = new Intent(Settings.ACTION_SECURITY_SETTINGS);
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
            Toast.makeText(ctx, "Не удалось открыть настройки безопасности", Toast.LENGTH_SHORT).show();
        }
    }

    public void showSetPatternDialog(final Runnable onSaved) {
        dismissActiveDialog();
        final Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(theme.bgColor));
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        activeDialog = dialog;

        final String[] firstPattern = {""};
        final String[] draftPattern = {""};
        final boolean[] confirmStep = {false};

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);
        root.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 10));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, theme.dp(ctx, 6));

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

        TextView title = new TextView(ctx);
        title.setText("ГРАФИЧЕСКИЙ КЛЮЧ");
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = theme.dp(ctx, 10);
        title.setLayoutParams(tlp);

        top.addView(cancelBtn);
        top.addView(title);
        root.addView(top);

        final TextView stepHint = new TextView(ctx);
        stepHint.setText("Шаг 1/2: соедините минимум 4 точки");
        stepHint.setTextColor(theme.fgColor);
        stepHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        stepHint.setGravity(Gravity.CENTER);
        stepHint.setPadding(0, theme.dp(ctx, 4), 0, theme.dp(ctx, 8));
        root.addView(stepHint);

        LinearLayout gridWrap = new LinearLayout(ctx);
        gridWrap.setGravity(Gravity.CENTER);
        gridWrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final TextView actionBtn = theme.button(ctx, "ДАЛЕЕ →", true);
        final PatternGridView grid = new PatternGridView(ctx, theme, new PatternCompleteListener() {
            @Override
            public void onPatternFinished(String code) {
                if (code.length() < MIN_PATTERN_DOTS) {
                    draftPattern[0] = "";
                    stepHint.setText("Нужно минимум 4 точки! Повторите.");
                } else {
                    draftPattern[0] = code;
                    stepHint.setText(confirmStep[0]
                            ? "Ключ введён — нажмите «СОХРАНИТЬ»"
                            : "Ключ задан (" + code.length() + " т.) — нажмите «ДАЛЕЕ»");
                }
            }
        });
        gridWrap.addView(grid);
        root.addView(gridWrap);

        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brlp.topMargin = theme.dp(ctx, 8);
        btnRow.setLayoutParams(brlp);

        TextView clearBtn = theme.button(ctx, "СБРОС", false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.rightMargin = theme.dp(ctx, 6);
        clearBtn.setLayoutParams(clp);
        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                draftPattern[0] = "";
                grid.reset();
                stepHint.setText(confirmStep[0]
                        ? "Шаг 2/2: повторите ключ для проверки"
                        : "Шаг 1/2: соедините минимум 4 точки");
            }
        });

        actionBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));
        actionBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String code = draftPattern[0];
                if (code.length() < MIN_PATTERN_DOTS) {
                    Toast.makeText(ctx, "Соедините минимум 4 точки", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!confirmStep[0]) {
                    firstPattern[0] = code;
                    draftPattern[0] = "";
                    confirmStep[0] = true;
                    grid.reset();
                    stepHint.setText("Шаг 2/2: повторите ключ для проверки");
                    actionBtn.setText("СОХРАНИТЬ");
                } else {
                    if (!firstPattern[0].equals(code)) {
                        draftPattern[0] = "";
                        grid.showErrorPattern();
                        stepHint.setText("Ключи не совпадают! Повторите.");
                        uiHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                grid.reset();
                            }
                        }, 550);
                        return;
                    }
                    setLock(MODE_PATTERN, code);
                    dialog.dismiss();
                    Toast.makeText(ctx, "Графический ключ сохранён!", Toast.LENGTH_SHORT).show();
                    if (onSaved != null) onSaved.run();
                }
            }
        });

        btnRow.addView(clearBtn);
        btnRow.addView(actionBtn);
        root.addView(btnRow);

        dialog.setContentView(root);
        if (win != null) {
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.show();
    }

    public void showSetTextDialog(final String title, final boolean isPin, final int mode, final Runnable onSaved) {
        dismissActiveDialog();
        if (isPin) {
            showSetPinDialog(title, mode, onSaved);
        } else {
            showSetPasswordDialog(title, mode, onSaved);
        }
    }

    private void showSetPinDialog(String titleText, final int mode, final Runnable onSaved) {
        final Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(theme.bgColor));
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        activeDialog = dialog;

        final StringBuilder currentPin = new StringBuilder();
        final String[] firstPin = {""};
        final boolean[] confirmStep = {false};
        final boolean[] showPlain = {false};

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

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
        hdrTitle.setText(titleText != null ? titleText.toUpperCase(RU_LOCALE) : "ЦИФРОВОЙ PIN-КОД");
        hdrTitle.setTextColor(theme.fgColor);
        hdrTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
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
        scroll.setFillViewport(true);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 4), theme.dp(ctx, 10), theme.dp(ctx, 10));

        final TextView stepHint = new TextView(ctx);
        stepHint.setText("Шаг 1/2: введите PIN (от 4 до 12 цифр)");
        stepHint.setTextColor(theme.fgColor);
        stepHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        stepHint.setGravity(Gravity.CENTER);
        stepHint.setPadding(0, theme.dp(ctx, 2), 0, theme.dp(ctx, 6));
        body.addView(stepHint);

        LinearLayout displayRow = new LinearLayout(ctx);
        displayRow.setOrientation(LinearLayout.HORIZONTAL);
        displayRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams drlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        drlp.bottomMargin = theme.dp(ctx, 4);
        displayRow.setLayoutParams(drlp);

        final TextView pinView = new TextView(ctx);
        pinView.setHint("----");
        pinView.setHintTextColor(getHintColor());
        pinView.setTextColor(theme.fgColor);
        pinView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        pinView.setTypeface(Typeface.DEFAULT_BOLD);
        pinView.setGravity(Gravity.CENTER);
        pinView.setSingleLine(true);
        pinView.setBackgroundDrawable(theme.card(ctx, false));
        pinView.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10));
        pinView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Runnable updatePinText = new Runnable() {
            @Override
            public void run() {
                if (currentPin.length() == 0) {
                    pinView.setText("");
                } else if (showPlain[0]) {
                    pinView.setText(currentPin.toString());
                } else {
                    pinView.setText(makeDotsString(currentPin.length()));
                }
            }
        };

        final TextView showBtn = theme.button(ctx, "ПОКАЗ.", false);
        showBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        showBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 12), theme.dp(ctx, 8), theme.dp(ctx, 12));
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        sblp.leftMargin = theme.dp(ctx, 6);
        showBtn.setLayoutParams(sblp);
        showBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPlain[0] = !showPlain[0];
                showBtn.setText(showPlain[0] ? "СКРЫТЬ" : "ПОКАЗ.");
                showBtn.setBackgroundDrawable(theme.card(ctx, showPlain[0]));
                showBtn.setTextColor(showPlain[0] ? theme.bgColor : theme.fgColor);
                updatePinText.run();
            }
        });

        displayRow.addView(pinView);
        displayRow.addView(showBtn);
        body.addView(displayRow);

        final TextView errTv = new TextView(ctx);
        errTv.setText("");
        errTv.setTextColor(theme.fgColor);
        errTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        errTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(ctx, 16));
        elp.bottomMargin = theme.dp(ctx, 6);
        errTv.setLayoutParams(elp);
        body.addView(errTv);

        LinearLayout pad = buildPinPad(new PinKeyListener() {
            @Override
            public void onDigit(String d) {
                if (currentPin.length() >= MAX_PIN_LEN) return;
                errTv.setText("");
                currentPin.append(d);
                updatePinText.run();
            }

            @Override
            public void onClear() {
                currentPin.setLength(0);
                errTv.setText("");
                updatePinText.run();
            }

            @Override
            public void onBackspace() {
                if (currentPin.length() > 0) {
                    currentPin.deleteCharAt(currentPin.length() - 1);
                    errTv.setText("");
                    updatePinText.run();
                }
            }
        }, 46);
        LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        padLp.bottomMargin = theme.dp(ctx, 10);
        pad.setLayoutParams(padLp);
        body.addView(pad);

        final TextView actionBtn = theme.button(ctx, "ДАЛЕЕ →", true);
        actionBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 11), theme.dp(ctx, 8), theme.dp(ctx, 11));
        actionBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String code = currentPin.toString();
                if (!confirmStep[0]) {
                    if (code.length() < MIN_PIN_LEN) {
                        errTv.setText("Минимум " + MIN_PIN_LEN + " цифры!");
                        return;
                    }
                    firstPin[0] = code;
                    confirmStep[0] = true;
                    currentPin.setLength(0);
                    errTv.setText("");
                    updatePinText.run();
                    stepHint.setText("Шаг 2/2: повторите PIN-код");
                    actionBtn.setText("СОХРАНИТЬ PIN");
                } else {
                    if (!firstPin[0].equals(code)) {
                        currentPin.setLength(0);
                        updatePinText.run();
                        errTv.setText("PIN-коды не совпадают! Повторите.");
                        return;
                    }
                    setLock(mode, code);
                    dialog.dismiss();
                    Toast.makeText(ctx, "PIN-код сохранён!", Toast.LENGTH_SHORT).show();
                    if (onSaved != null) onSaved.run();
                }
            }
        });
        body.addView(actionBtn);

        scroll.addView(body);
        root.addView(scroll);

        dialog.setContentView(root);
        if (win != null) {
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.show();
    }

    private void showSetPasswordDialog(String titleText, final int mode, final Runnable onSaved) {
        final NanoBuiltInApps.NanoKeyboard[] kbRef = new NanoBuiltInApps.NanoKeyboard[1];
        final Dialog dialog = new Dialog(ctx) {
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
        activeDialog = dialog;

        final String[] firstPass = {""};
        final boolean[] confirmStep = {false};
        final boolean[] showPlain = {false};

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);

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
        hdrTitle.setText(titleText != null ? titleText.toUpperCase(RU_LOCALE) : "БУКВЕННЫЙ ПАРОЛЬ");
        hdrTitle.setTextColor(theme.fgColor);
        hdrTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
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
        form.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 4), theme.dp(ctx, 10), theme.dp(ctx, 6));

        final TextView stepHint = new TextView(ctx);
        stepHint.setText("Шаг 1/2: введите пароль (минимум " + MIN_PASS_LEN + " симв.)");
        stepHint.setTextColor(theme.fgColor);
        stepHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        stepHint.setPadding(0, 0, 0, theme.dp(ctx, 5));
        form.addView(stepHint);

        LinearLayout inputRow = new LinearLayout(ctx);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams irlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        irlp.bottomMargin = theme.dp(ctx, 4);
        inputRow.setLayoutParams(irlp);

        final EditText passInput = new EditText(ctx);
        passInput.setHint("Пароль...");
        passInput.setTextColor(theme.fgColor);
        passInput.setHintTextColor(getHintColor());
        passInput.setBackgroundDrawable(theme.card(ctx, false));
        passInput.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8));
        passInput.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView showBtn = theme.button(ctx, "ПОКАЗ.", false);
        showBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        showBtn.setPadding(theme.dp(ctx, 7), theme.dp(ctx, 9), theme.dp(ctx, 7), theme.dp(ctx, 9));
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sblp.leftMargin = theme.dp(ctx, 5);
        showBtn.setLayoutParams(sblp);
        showBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPlain[0] = !showPlain[0];
                int pos = passInput.getSelectionEnd();
                passInput.setTransformationMethod(showPlain[0] ? null : PasswordTransformationMethod.getInstance());
                Editable ed = passInput.getText();
                if (ed != null && pos >= 0 && pos <= ed.length()) {
                    try {
                        passInput.setSelection(pos);
                    } catch (Exception ignored) {
                    }
                }
                showBtn.setText(showPlain[0] ? "СКРЫТЬ" : "ПОКАЗ.");
                showBtn.setBackgroundDrawable(theme.card(ctx, showPlain[0]));
                showBtn.setTextColor(showPlain[0] ? theme.bgColor : theme.fgColor);
            }
        });

        inputRow.addView(passInput);
        inputRow.addView(showBtn);
        form.addView(inputRow);

        final TextView errTv = new TextView(ctx);
        errTv.setText("");
        errTv.setTextColor(theme.fgColor);
        errTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        errTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(ctx, 16));
        elp.bottomMargin = theme.dp(ctx, 6);
        errTv.setLayoutParams(elp);
        form.addView(errTv);

        final TextView actionBtn = theme.button(ctx, "ДАЛЕЕ →", true);
        actionBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 9), theme.dp(ctx, 8), theme.dp(ctx, 9));

        final Runnable submitAction = new Runnable() {
            @Override
            public void run() {
                String value = (passInput.getText() != null) ? passInput.getText().toString() : "";
                if (!confirmStep[0]) {
                    if (value.length() < MIN_PASS_LEN) {
                        errTv.setText("Минимум " + MIN_PASS_LEN + " символа!");
                        return;
                    }
                    firstPass[0] = value;
                    confirmStep[0] = true;
                    passInput.setText("", TextView.BufferType.EDITABLE);
                    errTv.setText("");
                    stepHint.setText("Шаг 2/2: повторите пароль");
                    actionBtn.setText("СОХРАНИТЬ ПАРОЛЬ");
                } else {
                    if (!firstPass[0].equals(value)) {
                        passInput.setText("", TextView.BufferType.EDITABLE);
                        errTv.setText("Пароли не совпадают! Повторите.");
                        return;
                    }
                    setLock(mode, value);
                    dialog.dismiss();
                    Toast.makeText(ctx, "Пароль сохранён!", Toast.LENGTH_SHORT).show();
                    if (onSaved != null) onSaved.run();
                }
            }
        };

        actionBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submitAction.run();
            }
        });
        form.addView(actionBtn);

        scroll.addView(form);
        root.addView(scroll);

        final NanoBuiltInApps.NanoKeyboard kb = new NanoBuiltInApps.NanoKeyboard(ctx, theme);
        kbRef[0] = kb;
        kb.setOnOkListener(submitAction);
        NanoBuiltInApps.suppressStockKeyboard(ctx, passInput, "", false, true, new Runnable() {
            @Override
            public void run() {
                kb.attachTarget(passInput, NanoBuiltInApps.NanoKeyboard.MODE_EN);
                kb.show();
            }
        });
        passInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s != null && s.length() > 0) errTv.setText("");
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        root.addView(kb.getView());
        kb.attachTarget(passInput, NanoBuiltInApps.NanoKeyboard.MODE_EN);
        kb.show();

        dialog.setContentView(root);
        if (win != null) {
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.show();
    }
}