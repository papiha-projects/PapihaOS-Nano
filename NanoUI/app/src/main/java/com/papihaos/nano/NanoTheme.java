package com.papihaos.nano;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class NanoTheme {
    private static final String PREFS_NAME = "papihaos_nano_prefs";
    private static final String KEY_CUSTOM_THEMES = "custom_themes_v1";

    public int bgColor = Color.BLACK;
    public int fgColor = Color.WHITE;
    private final SharedPreferences prefs;

    private static class CustomTheme {
        String name;
        int bg;
        int fg;

        CustomTheme(String name, int bg, int fg) {
            this.name = name;
            this.bg = bg;
            this.fg = fg;
        }
    }

    public NanoTheme(Context ctx) {
        prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        bgColor = prefs.getInt("bg_color", Color.BLACK);
        fgColor = prefs.getInt("fg_color", Color.WHITE);
    }

    public void setColors(int bg, int fg) {
        bgColor = bg;
        fgColor = fg;
        prefs.edit().putInt("bg_color", bg).putInt("fg_color", fg).commit();
    }

    public int dp(Context ctx, int val) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, val, ctx.getResources().getDisplayMetrics());
    }

    public GradientDrawable card(Context ctx, boolean filled) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 6));
        if (filled) {
            gd.setColor(fgColor);
        } else {
            gd.setColor(bgColor);
            gd.setStroke(dp(ctx, 2), fgColor);
        }
        return gd;
    }

    public TextView button(Context ctx, String text, boolean filled) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(filled ? bgColor : fgColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(ctx, 10), dp(ctx, 12), dp(ctx, 10), dp(ctx, 12));
        tv.setBackgroundDrawable(card(ctx, filled));
        return tv;
    }

    private List<CustomTheme> loadCustomThemes() {
        List<CustomTheme> list = new ArrayList<CustomTheme>();
        String raw = prefs.getString(KEY_CUSTOM_THEMES, "");
        if (raw == null || raw.trim().isEmpty()) return list;
        for (String line : raw.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String[] parts = trimmed.split("\\|", -1);
            if (parts.length >= 3) {
                try {
                    String name = parts[0].trim();
                    int bg = Color.parseColor(parts[1].trim());
                    int fg = Color.parseColor(parts[2].trim());
                    if (!name.isEmpty()) {
                        list.add(new CustomTheme(name, bg, fg));
                    }
                } catch (Exception ignored) {
                }
            }
        }
        return list;
    }

    private void writeCustomThemes(List<CustomTheme> list) {
        StringBuilder sb = new StringBuilder();
        for (CustomTheme t : list) {
            String bgHex = String.format("#%06X", (0xFFFFFF & t.bg));
            String fgHex = String.format("#%06X", (0xFFFFFF & t.fg));
            sb.append(t.name).append("|").append(bgHex).append("|").append(fgHex).append("\n");
        }
        prefs.edit().putString(KEY_CUSTOM_THEMES, sb.toString()).commit();
    }

    private void saveCustomTheme(String rawName, int bg, int fg) {
        String cleanName = (rawName == null) ? "" : rawName.replace("|", " ").replace("\n", " ").trim();
        if (cleanName.isEmpty()) {
            cleanName = "HEX " + String.format("#%06X", (0xFFFFFF & bg)) + " / " + String.format("#%06X", (0xFFFFFF & fg));
        }
        List<CustomTheme> list = loadCustomThemes();
        boolean replaced = false;
        for (CustomTheme t : list) {
            if (t.name.equalsIgnoreCase(cleanName)) {
                t.bg = bg;
                t.fg = fg;
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            list.add(new CustomTheme(cleanName, bg, fg));
        }
        writeCustomThemes(list);
    }

    public void showThemeDialog(final Context ctx, final Runnable onUpdated) {
        final List<CustomTheme> customList = loadCustomThemes();
        final List<String> items = new ArrayList<String>();

        items.add("Чисто чёрная (OLED Black)");
        items.add("Чисто белая (Paper White)");
        items.add("Матрица (Чёрный + Зелёный)");
        items.add("Янтарный терминал (Чёрный + Янтарь)");
        items.add("Чернильно-синяя (Тёмно-синий + Белый)");

        final int customStart = items.size();
        for (CustomTheme ct : customList) {
            items.add("[СВОЯ] " + ct.name);
        }

        final int addHexIndex = items.size();
        items.add("+ Свой цвет (сохранить HEX-тему)");

        final int deleteHexIndex = customList.isEmpty() ? -1 : items.size();
        if (!customList.isEmpty()) {
            items.add("× Удалить сохранённую тему...");
        }

        new AlertDialog.Builder(ctx)
                .setTitle("Темы и цвета оформления")
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) setColors(Color.BLACK, Color.WHITE);
                        else if (which == 1) setColors(Color.WHITE, Color.BLACK);
                        else if (which == 2) setColors(Color.BLACK, Color.parseColor("#00FF66"));
                        else if (which == 3) setColors(Color.BLACK, Color.parseColor("#FFB000"));
                        else if (which == 4) setColors(Color.parseColor("#0A192F"), Color.WHITE);
                        else if (which >= customStart && which < addHexIndex) {
                            CustomTheme picked = customList.get(which - customStart);
                            setColors(picked.bg, picked.fg);
                        } else if (which == addHexIndex) {
                            showCustomHexDialog(ctx, onUpdated);
                            return;
                        } else if (which == deleteHexIndex) {
                            showDeleteCustomThemeDialog(ctx, customList, onUpdated);
                            return;
                        }
                        if (onUpdated != null) onUpdated.run();
                    }
                }).show();
    }

    private void showDeleteCustomThemeDialog(final Context ctx, final List<CustomTheme> customList, final Runnable onUpdated) {
        String[] names = new String[customList.size()];
        for (int i = 0; i < customList.size(); i++) {
            names[i] = customList.get(i).name;
        }
        new AlertDialog.Builder(ctx)
                .setTitle("Удалить свою тему")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String removed = customList.get(which).name;
                        customList.remove(which);
                        writeCustomThemes(customList);
                        Toast.makeText(ctx, "Удалено: " + removed, Toast.LENGTH_SHORT).show();
                        showThemeDialog(ctx, onUpdated);
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private int parseHexColor(String raw) {
        String s = raw.trim();
        if (!s.startsWith("#")) {
            s = "#" + s;
        }
        return Color.parseColor(s);
    }

    private void showCustomHexDialog(final Context ctx, final Runnable onUpdated) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));

        final EditText nameInput = new EditText(ctx);
        nameInput.setHint("Название темы (необязательно)");
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT);

        final EditText bgInput = new EditText(ctx);
        bgInput.setHint("Цвет фона (например #000000)");
        bgInput.setText(String.format("#%06X", (0xFFFFFF & bgColor)));
        bgInput.setInputType(InputType.TYPE_CLASS_TEXT);

        final EditText fgInput = new EditText(ctx);
        fgInput.setHint("Цвет элементов (например #FFFFFF)");
        fgInput.setText(String.format("#%06X", (0xFFFFFF & fgColor)));
        fgInput.setInputType(InputType.TYPE_CLASS_TEXT);

        box.addView(nameInput);
        box.addView(bgInput);
        box.addView(fgInput);

        new AlertDialog.Builder(ctx)
                .setTitle("Своя тема (HEX)")
                .setView(box)
                .setPositiveButton("Сохранить и применить", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            int b = parseHexColor(bgInput.getText().toString());
                            int f = parseHexColor(fgInput.getText().toString());
                            saveCustomTheme(nameInput.getText().toString(), b, f);
                            setColors(b, f);
                            Toast.makeText(ctx, "Тема сохранена!", Toast.LENGTH_SHORT).show();
                            if (onUpdated != null) onUpdated.run();
                        } catch (Exception e) {
                            Toast.makeText(ctx, "Неверный HEX-формат (пример: #112233)", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }
}