package com.papihaos.nano;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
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

    private final Context ctx;
    private final NanoTheme theme;
    private final SharedPreferences prefs;

    public NanoLockScreen(Context ctx, NanoTheme theme) {
        this.ctx = ctx;
        this.theme = theme;
        this.prefs = ctx.getSharedPreferences("papihaos_nano_prefs", Context.MODE_PRIVATE);
    }

    public int getMode() {
        return prefs.getInt("lock_mode", MODE_NONE);
    }

    public String getSecret() {
        return prefs.getString("lock_secret", "");
    }

    public void setLock(int mode, String secret) {
        prefs.edit().putInt("lock_mode", mode).putString("lock_secret", secret).commit();
    }

    public View buildLockView(final Runnable onUnlocked) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);
        root.setPadding(theme.dp(ctx, 14), theme.dp(ctx, 16), theme.dp(ctx, 14), theme.dp(ctx, 16));
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView topInfo = new TextView(ctx);
        topInfo.setText("PAPIHAOS NANO  •  ЗАРЯД: " + getBatteryLevel() + "%");
        topInfo.setTextColor(theme.fgColor);
        topInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        topInfo.setTypeface(Typeface.DEFAULT_BOLD);
        topInfo.setGravity(Gravity.CENTER);
        root.addView(topInfo);

        Date now = new Date();
        TextView clock = new TextView(ctx);
        clock.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(now));
        clock.setTextColor(theme.fgColor);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 48);
        clock.setTypeface(Typeface.DEFAULT_BOLD);
        clock.setGravity(Gravity.CENTER);
        clock.setPadding(0, theme.dp(ctx, 8), 0, 0);
        root.addView(clock);

        TextView date = new TextView(ctx);
        date.setText(new SimpleDateFormat("EEEE, d MMMM", new Locale("ru")).format(now).toUpperCase());
        date.setTextColor(theme.fgColor);
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        date.setGravity(Gravity.CENTER);
        date.setPadding(0, 0, 0, theme.dp(ctx, 16));
        root.addView(date);

        int mode = getMode();
        if (mode == MODE_NONE) {
            View spacer = new View(ctx);
            spacer.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
            root.addView(spacer);

            TextView swipeHint = theme.button(ctx, "▲  НАЖМИ ИЛИ СВАЙПНИ ДЛЯ РАЗБЛОКИРОВКИ", true);
            swipeHint.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onUnlocked.run();
                }
            });
            root.addView(swipeHint);

            root.setOnTouchListener(new View.OnTouchListener() {
                float startY = 0;
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    if (event.getAction() == MotionEvent.ACTION_DOWN) startY = event.getY();
                    else if (event.getAction() == MotionEvent.ACTION_UP) {
                        if (Math.abs(startY - event.getY()) > theme.dp(ctx, 40)) {
                            onUnlocked.run();
                            return true;
                        }
                    }
                    return true;
                }
            });
        } else if (mode == MODE_PATTERN) {
            TextView label = new TextView(ctx);
            label.setText("ВВЕДИТЕ ГРАФИЧЕСКИЙ КЛЮЧ");
            label.setTextColor(theme.fgColor);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, 0, 0, theme.dp(ctx, 8));
            root.addView(label);

            PatternView pv = new PatternView(ctx, theme, new PatternListener() {
                @Override
                public void onPatternFinished(String pattern) {
                    if (pattern.equals(getSecret())) {
                        onUnlocked.run();
                    } else {
                        Toast.makeText(ctx, "Неверный графический ключ!", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            int size = theme.dp(ctx, 230);
            pv.setLayoutParams(new LinearLayout.LayoutParams(size, size));
            root.addView(pv);
        } else if (mode == MODE_PIN) {
            buildPinPad(root, getSecret(), "ВВЕДИТЕ PIN-КОД", onUnlocked);
        } else if (mode == MODE_PASSWORD) {
            TextView label = new TextView(ctx);
            label.setText("ВВЕДИТЕ ПАРОЛЬ");
            label.setTextColor(theme.fgColor);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setPadding(0, 0, 0, theme.dp(ctx, 8));
            root.addView(label);

            final EditText passInput = new EditText(ctx);
            passInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            passInput.setTextColor(theme.fgColor);
            passInput.setBackgroundDrawable(theme.card(ctx, false));
            passInput.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 10), theme.dp(ctx, 10), theme.dp(ctx, 10));
            passInput.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            root.addView(passInput);

            TextView okBtn = theme.button(ctx, "РАЗБЛОКИРОВАТЬ", true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = theme.dp(ctx, 10);
            okBtn.setLayoutParams(lp);
            okBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (passInput.getText().toString().equals(getSecret())) {
                        onUnlocked.run();
                    } else {
                        Toast.makeText(ctx, "Неверный пароль!", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            root.addView(okBtn);
        }

        return root;
    }

    private void buildPinPad(LinearLayout parent, final String expectedPin, String title, final Runnable onSuccess) {
        final StringBuilder entered = new StringBuilder();
        final TextView display = new TextView(ctx);
        display.setText(title);
        display.setTextColor(theme.fgColor);
        display.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        display.setTypeface(Typeface.DEFAULT_BOLD);
        display.setGravity(Gravity.CENTER);
        display.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8));
        display.setBackgroundDrawable(theme.card(ctx, false));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.bottomMargin = theme.dp(ctx, 8);
        display.setLayoutParams(dlp);
        parent.addView(display);

        String[][] keys = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"C", "0", "OK"}
        };

        for (String[] rowKeys : keys) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = theme.dp(ctx, 6);
            row.setLayoutParams(rlp);

            for (final String k : rowKeys) {
                TextView btn = theme.button(ctx, k, "OK".equals(k));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, theme.dp(ctx, 42), 1f);
                blp.leftMargin = theme.dp(ctx, 3);
                blp.rightMargin = theme.dp(ctx, 3);
                btn.setLayoutParams(blp);
                btn.setPadding(0, 0, 0, 0);

                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if ("C".equals(k)) {
                            entered.setLength(0);
                            display.setText("ВВЕДИТЕ PIN");
                        } else if ("OK".equals(k)) {
                            if (entered.toString().equals(expectedPin)) {
                                onSuccess.run();
                            } else {
                                Toast.makeText(ctx, "Неверный PIN!", Toast.LENGTH_SHORT).show();
                                entered.setLength(0);
                                display.setText("ОШИБКА");
                            }
                        } else {
                            if (entered.length() < 8) {
                                entered.append(k);
                                StringBuilder stars = new StringBuilder();
                                for (int i = 0; i < entered.length(); i++) stars.append("● ");
                                display.setText(stars.toString().trim());
                            }
                        }
                    }
                });
                row.addView(btn);
            }
            parent.addView(row);
        }
    }

    public View buildSettingsView(final Runnable onBack, final Runnable onTestLock) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(theme.bgColor);
        layout.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 8));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, theme.dp(ctx, 8));

        TextView back = theme.button(ctx, "< НАЗАД", false);
        back.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 6), theme.dp(ctx, 8), theme.dp(ctx, 6));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBack.run();
            }
        });

        TextView title = new TextView(ctx);
        title.setText("БЛОКИРОВКА ЭКРАНА");
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = theme.dp(ctx, 10);
        title.setLayoutParams(tlp);

        top.addView(back);
        top.addView(title);
        layout.addView(top);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        int current = getMode();
        list.addView(makeOptionRow((current == MODE_NONE ? "[✓] " : "") + "БЕЗ ЗАЩИТЫ (СВАЙП)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setLock(MODE_NONE, "");
                Toast.makeText(ctx, "Установлено: Без пароля", Toast.LENGTH_SHORT).show();
                onBack.run();
            }
        }));

        list.addView(makeOptionRow((current == MODE_PATTERN ? "[✓] " : "") + "ГРАФИЧЕСКИЙ КЛЮЧ (3×3)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSetPatternDialog(onBack);
            }
        }));

        list.addView(makeOptionRow((current == MODE_PIN ? "[✓] " : "") + "ЦИФРОВОЙ PIN-КОД", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSetTextDialog("Задайте цифровой PIN-код", true, MODE_PIN, onBack);
            }
        }));

        list.addView(makeOptionRow((current == MODE_PASSWORD ? "[✓] " : "") + "БУКВЕННЫЙ ПАРОЛЬ", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSetTextDialog("Задайте буквенно-цифровой пароль", false, MODE_PASSWORD, onBack);
            }
        }));

        TextView testBtn = theme.button(ctx, "ЗАБЛОКИРОВАТЬ ЭКРАН СЕЙЧАС", true);
        testBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onTestLock.run();
            }
        });
        list.addView(testBtn);

        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    private TextView makeOptionRow(String text, View.OnClickListener listener) {
        TextView tv = theme.button(ctx, text, false);
        tv.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = theme.dp(ctx, 8);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(listener);
        return tv;
    }

    private void showSetPatternDialog(final Runnable onDone) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(theme.bgColor);
        box.setPadding(theme.dp(ctx, 12), theme.dp(ctx, 12), theme.dp(ctx, 12), theme.dp(ctx, 12));

        TextView hint = new TextView(ctx);
        hint.setText("Нарисуйте ключ (минимум 3 точки):");
        hint.setTextColor(theme.fgColor);
        hint.setPadding(0, 0, 0, theme.dp(ctx, 8));
        box.addView(hint);

        final AlertDialog[] holder = new AlertDialog[1];
        PatternView pv = new PatternView(ctx, theme, new PatternListener() {
            @Override
            public void onPatternFinished(String pattern) {
                if (pattern.length() < 3) {
                    Toast.makeText(ctx, "Соедините минимум 3 точки!", Toast.LENGTH_SHORT).show();
                    return;
                }
                setLock(MODE_PATTERN, pattern);
                Toast.makeText(ctx, "Графический ключ сохранён!", Toast.LENGTH_SHORT).show();
                if (holder[0] != null) holder[0].dismiss();
                onDone.run();
            }
        });
        int size = theme.dp(ctx, 220);
        pv.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        box.addView(pv);

        holder[0] = new AlertDialog.Builder(ctx)
                .setTitle("Новый графический ключ")
                .setView(box)
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showSetTextDialog(String title, boolean numericOnly, final int targetMode, final Runnable onDone) {
        final EditText input = new EditText(ctx);
        input.setInputType(numericOnly
                ? (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD)
                : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
        input.setHint("Введите код...");

        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String val = input.getText().toString().trim();
                        if (val.length() < 3) {
                            Toast.makeText(ctx, "Минимум 3 символа!", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        setLock(targetMode, val);
                        Toast.makeText(ctx, "Защита установлена!", Toast.LENGTH_SHORT).show();
                        onDone.run();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private int getBatteryLevel() {
        try {
            Intent intent = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent != null) {
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (level >= 0 && scale > 0) return (level * 100) / scale;
            }
        } catch (Exception ignored) {
        }
        return 100;
    }

    private interface PatternListener {
        void onPatternFinished(String pattern);
    }

    private static class PatternView extends View {
        private final NanoTheme theme;
        private final PatternListener listener;
        private final List<Integer> selected = new ArrayList<Integer>();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float curX = -1, curY = -1;

        PatternView(Context ctx, NanoTheme theme, PatternListener listener) {
            super(ctx);
            this.theme = theme;
            this.listener = listener;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            float cellW = w / 3f;
            float cellH = h / 3f;

            paint.setColor(theme.fgColor);
            paint.setStrokeWidth(theme.dp(getContext(), 4));

            for (int i = 0; i < selected.size() - 1; i++) {
                int a = selected.get(i);
                int b = selected.get(i + 1);
                canvas.drawLine(
                        (a % 3 + 0.5f) * cellW, (a / 3 + 0.5f) * cellH,
                        (b % 3 + 0.5f) * cellW, (b / 3 + 0.5f) * cellH,
                        paint
                );
            }
            if (!selected.isEmpty() && curX >= 0 && curY >= 0) {
                int last = selected.get(selected.size() - 1);
                canvas.drawLine(
                        (last % 3 + 0.5f) * cellW, (last / 3 + 0.5f) * cellH,
                        curX, curY, paint
                );
            }

            for (int i = 0; i < 9; i++) {
                float cx = (i % 3 + 0.5f) * cellW;
                float cy = (i / 3 + 0.5f) * cellH;
                boolean isSel = selected.contains(i);
                paint.setStyle(isSel ? Paint.Style.FILL : Paint.Style.STROKE);
                paint.setStrokeWidth(theme.dp(getContext(), 2));
                canvas.drawCircle(cx, cy, theme.dp(getContext(), isSel ? 14 : 11), paint);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX();
            float y = event.getY();
            int action = event.getAction();

            if (action == MotionEvent.ACTION_DOWN) {
                selected.clear();
                curX = x;
                curY = y;
                checkHit(x, y);
                invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                curX = x;
                curY = y;
                checkHit(x, y);
                invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_UP) {
                curX = -1;
                curY = -1;
                invalidate();
                if (!selected.isEmpty() && listener != null) {
                    StringBuilder sb = new StringBuilder();
                    for (Integer idx : selected) sb.append(idx);
                    listener.onPatternFinished(sb.toString());
                }
                selected.clear();
                invalidate();
                return true;
            }
            return super.onTouchEvent(event);
        }

        private void checkHit(float x, float y) {
            float cellW = getWidth() / 3f;
            float cellH = getHeight() / 3f;
            float hitR = Math.min(cellW, cellH) * 0.35f;
            for (int i = 0; i < 9; i++) {
                float cx = (i % 3 + 0.5f) * cellW;
                float cy = (i / 3 + 0.5f) * cellH;
                if (Math.hypot(x - cx, y - cy) <= hitR && !selected.contains(i)) {
                    selected.add(i);
                }
            }
        }
    }
}
