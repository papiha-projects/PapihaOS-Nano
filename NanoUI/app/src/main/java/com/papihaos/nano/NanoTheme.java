package com.papihaos.nano;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public class NanoTheme {

    private static final String PREFS_NAME = "papihaos_nano_prefs";
    private static final String KEY_BG = "theme_bg_color";
    private static final String KEY_FG = "theme_fg_color";

    public static final int DEFAULT_BG = Color.BLACK;
    public static final int DEFAULT_FG = Color.WHITE;

    public static class ThemePreset {
        public final String name;
        public final String bgHex;
        public final String fgHex;
        public final int bg;
        public final int fg;

        public ThemePreset(String name, String bgHex, String fgHex) {
            this.name = name;
            this.bgHex = bgHex;
            this.fgHex = fgHex;
            this.bg = Color.parseColor(bgHex);
            this.fg = Color.parseColor(fgHex);
        }
    }

    private static final ThemePreset[] PRESETS = {
            new ThemePreset("НОЧНОЙ МОНОХРОМ", "#000000", "#FFFFFF"),
            new ThemePreset("СВЕТЛАЯ БУМАГА (E-INK)", "#FFFFFF", "#000000"),
            new ThemePreset("ГРАФИТ И МЕЛ", "#181A1F", "#ECEFF4"),
            new ThemePreset("ТЁПЛАЯ СЕПИЯ", "#F4ECD8", "#2B2118"),
            new ThemePreset("ТЕРМИНАЛ MATRIX", "#061108", "#5CFF7A"),
            new ThemePreset("ЯНТАРНЫЙ CRT", "#140D04", "#FFB84D"),
            new ThemePreset("ЛЕДЯНОЙ ЦИАН", "#07131A", "#7CE8FF"),
            new ThemePreset("ТЁМНЫЙ ИНДИГО", "#0F1224", "#D6DCFF"),
            new ThemePreset("КРАСНЫЙ НОЧНОЙ", "#120404", "#FF5E5E")
    };

    private final SharedPreferences prefs;

    public int bgColor;
    public int fgColor;

    public NanoTheme(Context ctx) {
        this.prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        reload();
    }

    public static ThemePreset[] getPresets() {
        return PRESETS;
    }

    public void reload() {
        bgColor = prefs.getInt(KEY_BG, DEFAULT_BG);
        fgColor = prefs.getInt(KEY_FG, DEFAULT_FG);
    }

    public void applyColors(int newBg, int newFg) {
        bgColor = newBg;
        fgColor = newFg;
        prefs.edit()
                .putInt(KEY_BG, newBg)
                .putInt(KEY_FG, newFg)
                .commit();
    }

    public void applyPreset(int index) {
        if (index < 0 || index >= PRESETS.length) return;
        ThemePreset p = PRESETS[index];
        applyColors(p.bg, p.fg);
    }

    public int getCurrentPresetIndex() {
        int curBg = bgColor & 0x00FFFFFF;
        int curFg = fgColor & 0x00FFFFFF;
        for (int i = 0; i < PRESETS.length; i++) {
            if ((PRESETS[i].bg & 0x00FFFFFF) == curBg
                    && (PRESETS[i].fg & 0x00FFFFFF) == curFg) {
                return i;
            }
        }
        return -1;
    }

    public String getCurrentPresetName() {
        int idx = getCurrentPresetIndex();
        if (idx >= 0) {
            return PRESETS[idx].name;
        }
        return "СВОЯ (" + toHex(bgColor) + " / " + toHex(fgColor) + ")";
    }

    public static String toHex(int color) {
        return String.format(Locale.US, "#%06X", (0x00FFFFFF & color));
    }

    public static Integer tryParseHexColor(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toUpperCase(Locale.US);
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        if (s.length() == 3) {
            char r = s.charAt(0);
            char g = s.charAt(1);
            char b = s.charAt(2);
            s = "" + r + r + g + g + b + b;
        }
        if (s.length() != 6) return null;
        for (int i = 0; i < 6; i++) {
            char ch = s.charAt(i);
            boolean hex = (ch >= '0' && ch <= '9') || (ch >= 'A' && ch <= 'F');
            if (!hex) return null;
        }
        try {
            return Color.parseColor("#" + s);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static int colorDistance(int c1, int c2) {
        return Math.abs(Color.red(c1) - Color.red(c2))
                + Math.abs(Color.green(c1) - Color.green(c2))
                + Math.abs(Color.blue(c1) - Color.blue(c2));
    }

    private int getHintColor() {
        return Color.argb(145, Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor));
    }

    public int dp(Context ctx, int value) {
        if (ctx == null) return value;
        float density = ctx.getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }

    public GradientDrawable card(Context ctx, boolean filled) {
        return makeCard(ctx, bgColor, fgColor, filled);
    }

    public GradientDrawable makeCard(Context ctx, int bg, int fg, boolean filled) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 6));
        int strokeW = Math.max(1, dp(ctx, 1));
        if (filled) {
            gd.setColor(fg);
            gd.setStroke(strokeW, fg);
        } else {
            gd.setColor(bg);
            gd.setStroke(strokeW, fg);
        }
        return gd;
    }

    // Без жёсткого setLayoutParams — иначе в горизонтальных панелях кнопки растягиваются и ломают соседей
    public TextView button(Context ctx, String text, boolean filled) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(filled ? bgColor : fgColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(ctx, 10), dp(ctx, 10), dp(ctx, 10), dp(ctx, 10));
        tv.setBackgroundDrawable(card(ctx, filled));
        return tv;
    }

    public LinearLayout makePresetSwatch(Context ctx, ThemePreset preset, int sizeDp) {
        int s = dp(ctx, sizeDp);
        LinearLayout swatch = new LinearLayout(ctx);
        swatch.setGravity(Gravity.CENTER);
        swatch.setLayoutParams(new LinearLayout.LayoutParams(s, s));

        GradientDrawable outer = new GradientDrawable();
        outer.setColor(preset.bg);
        outer.setCornerRadius(dp(ctx, 4));
        outer.setStroke(Math.max(1, dp(ctx, 1)), fgColor);
        swatch.setBackgroundDrawable(outer);

        TextView aa = new TextView(ctx);
        aa.setText("Aa");
        aa.setTextColor(preset.fg);
        aa.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        aa.setTypeface(Typeface.DEFAULT_BOLD);
        aa.setGravity(Gravity.CENTER);
        swatch.addView(aa);
        return swatch;
    }

    // Окно выбора пресета темы или перехода к вводу своих #HEX цветов
    public void showThemeDialog(final Context ctx, final Runnable onApplied) {
        final Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(bgColor));
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgColor);
        root.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, dp(ctx, 8));

        TextView backBtn = button(ctx, "< НАЗАД", false);
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        backBtn.setPadding(dp(ctx, 8), dp(ctx, 6), dp(ctx, 8), dp(ctx, 6));
        backBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        TextView title = new TextView(ctx);
        title.setText("ТЕМЫ ОФОРМЛЕНИЯ");
        title.setTextColor(fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(ctx, 10);
        title.setLayoutParams(tlp);

        top.addView(backBtn);
        top.addView(title);
        root.addView(top);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        int currentIdx = getCurrentPresetIndex();
        for (int i = 0; i < PRESETS.length; i++) {
            final int idx = i;
            final ThemePreset p = PRESETS[i];
            boolean selected = (i == currentIdx);

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundDrawable(card(ctx, selected));
            row.setPadding(dp(ctx, 8), dp(ctx, 7), dp(ctx, 10), dp(ctx, 7));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(ctx, 6);
            row.setLayoutParams(rlp);

            LinearLayout swatch = makePresetSwatch(ctx, p, 28);
            LinearLayout info = new LinearLayout(ctx);
            info.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ilp.leftMargin = dp(ctx, 10);
            info.setLayoutParams(ilp);

            TextView nameTv = new TextView(ctx);
            nameTv.setText((selected ? "[*] " : "[ ] ") + p.name);
            nameTv.setTextColor(selected ? bgColor : fgColor);
            nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            nameTv.setTypeface(Typeface.DEFAULT_BOLD);

            TextView hexTv = new TextView(ctx);
            hexTv.setText("Фон: " + p.bgHex + "  •  Текст: " + p.fgHex);
            hexTv.setTextColor(selected ? bgColor : fgColor);
            hexTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);

            info.addView(nameTv);
            info.addView(hexTv);

            row.addView(swatch);
            row.addView(info);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    applyPreset(idx);
                    dialog.dismiss();
                    Toast.makeText(ctx, "Тема: " + p.name, Toast.LENGTH_SHORT).show();
                    if (onApplied != null) onApplied.run();
                }
            });
            list.addView(row);
        }

        TextView customBtn = button(ctx, "СВОИ ЦВЕТА (#HEX)", currentIdx == -1);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(ctx, 4);
        clp.bottomMargin = dp(ctx, 6);
        customBtn.setLayoutParams(clp);
        customBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                showCustomHexDialog(ctx, onApplied);
            }
        });
        list.addView(customBtn);

        scroll.addView(list);
        root.addView(scroll);

        dialog.setContentView(root);
        if (win != null) {
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.show();
    }

    // Редактор своих #HEX цветов на встроенной NanoKeyboard (без стоковой клавиатуры)
    public void showCustomHexDialog(final Context ctx, final Runnable onApplied) {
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
            win.setBackgroundDrawable(new ColorDrawable(bgColor));
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgColor);

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(ctx, 8), dp(ctx, 8), dp(ctx, 8), dp(ctx, 6));

        TextView cancelBtn = button(ctx, "< ОТМЕНА", false);
        cancelBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        cancelBtn.setPadding(dp(ctx, 8), dp(ctx, 6), dp(ctx, 8), dp(ctx, 6));
        cancelBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        TextView title = new TextView(ctx);
        title.setText("СВОИ ЦВЕТА (#HEX)");
        title.setTextColor(fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(ctx, 8);
        title.setLayoutParams(tlp);

        top.addView(cancelBtn);
        top.addView(title);
        root.addView(top);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout form = new LinearLayout(ctx);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(ctx, 10), dp(ctx, 2), dp(ctx, 10), dp(ctx, 6));

        final LinearLayout previewBox = new LinearLayout(ctx);
        previewBox.setOrientation(LinearLayout.HORIZONTAL);
        previewBox.setGravity(Gravity.CENTER_VERTICAL);
        previewBox.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8));
        previewBox.setBackgroundDrawable(makeCard(ctx, bgColor, fgColor, false));
        LinearLayout.LayoutParams pvlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pvlp.bottomMargin = dp(ctx, 8);
        previewBox.setLayoutParams(pvlp);

        final TextView previewText = new TextView(ctx);
        previewText.setText("ПРЕВЬЮ • PAPIHAOS");
        previewText.setTextColor(fgColor);
        previewText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        previewText.setTypeface(Typeface.DEFAULT_BOLD);
        previewText.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView previewBtn = new TextView(ctx);
        previewBtn.setText("КНОПКА");
        previewBtn.setTextColor(bgColor);
        previewBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        previewBtn.setTypeface(Typeface.DEFAULT_BOLD);
        previewBtn.setPadding(dp(ctx, 8), dp(ctx, 4), dp(ctx, 8), dp(ctx, 4));
        previewBtn.setBackgroundDrawable(makeCard(ctx, bgColor, fgColor, true));

        previewBox.addView(previewText);
        previewBox.addView(previewBtn);
        form.addView(previewBox);

        final TextView bgLbl = new TextView(ctx);
        bgLbl.setText("> ЦВЕТ ФОНА (#RRGGBB):");
        bgLbl.setTextColor(fgColor);
        bgLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        bgLbl.setTypeface(Typeface.DEFAULT_BOLD);
        form.addView(bgLbl);

        final EditText bgInput = new EditText(ctx);
        bgInput.setHint("#000000");
        bgInput.setTextColor(fgColor);
        bgInput.setHintTextColor(getHintColor());
        bgInput.setBackgroundDrawable(card(ctx, false));
        bgInput.setPadding(dp(ctx, 8), dp(ctx, 7), dp(ctx, 8), dp(ctx, 7));
        LinearLayout.LayoutParams bglp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bglp.topMargin = dp(ctx, 2);
        bglp.bottomMargin = dp(ctx, 6);
        bgInput.setLayoutParams(bglp);
        form.addView(bgInput);

        final TextView fgLbl = new TextView(ctx);
        fgLbl.setText("ЦВЕТ ТЕКСТА И РАМОК (#RRGGBB):");
        fgLbl.setTextColor(fgColor);
        fgLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        fgLbl.setTypeface(Typeface.DEFAULT_BOLD);
        form.addView(fgLbl);

        final EditText fgInput = new EditText(ctx);
        fgInput.setHint("#FFFFFF");
        fgInput.setTextColor(fgColor);
        fgInput.setHintTextColor(getHintColor());
        fgInput.setBackgroundDrawable(card(ctx, false));
        fgInput.setPadding(dp(ctx, 8), dp(ctx, 7), dp(ctx, 8), dp(ctx, 7));
        LinearLayout.LayoutParams fglp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fglp.topMargin = dp(ctx, 2);
        fglp.bottomMargin = dp(ctx, 6);
        fgInput.setLayoutParams(fglp);
        form.addView(fgInput);

        final EditText[] activeTarget = {bgInput};

        LinearLayout hexStrip = new LinearLayout(ctx);
        hexStrip.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams hslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hslp.bottomMargin = dp(ctx, 6);
        hexStrip.setLayoutParams(hslp);

        String[] hexKeys = {"#", "A", "B", "C", "D", "E", "F"};
        for (int i = 0; i < hexKeys.length; i++) {
            final String ch = hexKeys[i];
            TextView hk = button(ctx, ch, false);
            hk.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            hk.setPadding(0, dp(ctx, 6), 0, dp(ctx, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < hexKeys.length - 1) lp.rightMargin = dp(ctx, 2);
            hk.setLayoutParams(lp);
            hk.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    EditText target = activeTarget[0];
                    if (target == null) return;
                    Editable ed = target.getText();
                    if (ed == null) {
                        target.setText("", TextView.BufferType.EDITABLE);
                        ed = target.getText();
                    }
                    if (ed.length() >= 7) return;
                    int st = target.getSelectionStart();
                    int en = target.getSelectionEnd();
                    if (st < 0) st = ed.length();
                    if (en < 0) en = ed.length();
                    int min = Math.max(0, Math.min(st, en));
                    int max = Math.min(ed.length(), Math.max(st, en));
                    ed.replace(min, max, ch);
                }
            });
            hexStrip.addView(hk);
        }
        form.addView(hexStrip);

        final Runnable updatePreview = new Runnable() {
            @Override
            public void run() {
                Integer pb = tryParseHexColor(bgInput.getText() != null ? bgInput.getText().toString() : "");
                Integer pf = tryParseHexColor(fgInput.getText() != null ? fgInput.getText().toString() : "");
                int showBg = (pb != null) ? pb : bgColor;
                int showFg = (pf != null) ? pf : fgColor;
                previewBox.setBackgroundDrawable(makeCard(ctx, showBg, showFg, false));
                previewText.setTextColor(showFg);
                previewBtn.setBackgroundDrawable(makeCard(ctx, showBg, showFg, true));
                previewBtn.setTextColor(showBg);
            }
        };

        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updatePreview.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        };

        final Runnable applyCustom = new Runnable() {
            @Override
            public void run() {
                Integer newBg = tryParseHexColor(bgInput.getText() != null ? bgInput.getText().toString() : "");
                Integer newFg = tryParseHexColor(fgInput.getText() != null ? fgInput.getText().toString() : "");
                if (newBg == null || newFg == null) {
                    Toast.makeText(ctx, "Введите корректные HEX-цвета (например #000000)", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (colorDistance(newBg, newFg) < 80) {
                    Toast.makeText(ctx, "Фон и текст слишком близки — будет плохо видно", Toast.LENGTH_SHORT).show();
                    return;
                }
                applyColors(newBg, newFg);
                dialog.dismiss();
                Toast.makeText(ctx, "Применено: " + toHex(newBg) + " / " + toHex(newFg), Toast.LENGTH_SHORT).show();
                if (onApplied != null) onApplied.run();
            }
        };

        TextView saveBtn = button(ctx, "ПРИМЕНИТЬ ЦВЕТА", true);
        saveBtn.setPadding(dp(ctx, 8), dp(ctx, 9), dp(ctx, 8), dp(ctx, 9));
        saveBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                applyCustom.run();
            }
        });
        form.addView(saveBtn);

        scroll.addView(form);
        root.addView(scroll);

        final NanoBuiltInApps.NanoKeyboard kb = new NanoBuiltInApps.NanoKeyboard(ctx, this);
        kbRef[0] = kb;
        kb.setOnOkListener(new Runnable() {
            @Override
            public void run() {
                if (activeTarget[0] == bgInput) {
                    activeTarget[0] = fgInput;
                    bgLbl.setText("ЦВЕТ ФОНА (#RRGGBB):");
                    fgLbl.setText("> ЦВЕТ ТЕКСТА И РАМОК (#RRGGBB):");
                    kb.attachTarget(fgInput, NanoBuiltInApps.NanoKeyboard.MODE_SYM);
                    kb.show();
                } else {
                    applyCustom.run();
                }
            }
        });

        NanoBuiltInApps.suppressStockKeyboard(ctx, bgInput, toHex(bgColor), false, false, new Runnable() {
            @Override
            public void run() {
                activeTarget[0] = bgInput;
                bgLbl.setText("> ЦВЕТ ФОНА (#RRGGBB):");
                fgLbl.setText("ЦВЕТ ТЕКСТА И РАМОК (#RRGGBB):");
                kb.attachTarget(bgInput, NanoBuiltInApps.NanoKeyboard.MODE_SYM);
                kb.show();
            }
        });

        NanoBuiltInApps.suppressStockKeyboard(ctx, fgInput, toHex(fgColor), false, false, new Runnable() {
            @Override
            public void run() {
                activeTarget[0] = fgInput;
                bgLbl.setText("ЦВЕТ ФОНА (#RRGGBB):");
                fgLbl.setText("> ЦВЕТ ТЕКСТА И РАМОК (#RRGGBB):");
                kb.attachTarget(fgInput, NanoBuiltInApps.NanoKeyboard.MODE_SYM);
                kb.show();
            }
        });

        bgInput.addTextChangedListener(watcher);
        fgInput.addTextChangedListener(watcher);
        updatePreview.run();

        root.addView(kb.getView());
        kb.attachTarget(bgInput, NanoBuiltInApps.NanoKeyboard.MODE_SYM);

        dialog.setContentView(root);
        if (win != null) {
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            win.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.show();
    }
}