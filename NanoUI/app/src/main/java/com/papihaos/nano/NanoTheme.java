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

public class NanoTheme {
    public int bgColor = Color.BLACK;
    public int fgColor = Color.WHITE;
    private final SharedPreferences prefs;

    public NanoTheme(Context ctx) {
        prefs = ctx.getSharedPreferences("papihaos_nano_prefs", Context.MODE_PRIVATE);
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

    public void showThemeDialog(final Context ctx, final Runnable onUpdated) {
        String[] items = new String[]{
                "Чисто чёрная (OLED Black)",
                "Чисто белая (Paper White)",
                "Матрица (Чёрный + Зелёный)",
                "Янтарный терминал (Чёрный + Янтарь)",
                "Чернильно-синяя (Тёмно-синий + Белый)",
                "Свой цвет (Ввести HEX-коды)"
        };
        new AlertDialog.Builder(ctx)
                .setTitle("Темы и цвета оформления")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) setColors(Color.BLACK, Color.WHITE);
                        else if (which == 1) setColors(Color.WHITE, Color.BLACK);
                        else if (which == 2) setColors(Color.BLACK, Color.parseColor("#00FF66"));
                        else if (which == 3) setColors(Color.BLACK, Color.parseColor("#FFB000"));
                        else if (which == 4) setColors(Color.parseColor("#0A192F"), Color.WHITE);
                        else if (which == 5) {
                            showCustomHexDialog(ctx, onUpdated);
                            return;
                        }
                        if (onUpdated != null) onUpdated.run();
                    }
                }).show();
    }

    private void showCustomHexDialog(final Context ctx, final Runnable onUpdated) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));

        final EditText bgInput = new EditText(ctx);
        bgInput.setHint("Цвет фона (например #000000)");
        bgInput.setText(String.format("#%06X", (0xFFFFFF & bgColor)));
        bgInput.setInputType(InputType.TYPE_CLASS_TEXT);

        final EditText fgInput = new EditText(ctx);
        fgInput.setHint("Цвет элементов (например #FFFFFF)");
        fgInput.setText(String.format("#%06X", (0xFFFFFF & fgColor)));
        fgInput.setInputType(InputType.TYPE_CLASS_TEXT);

        box.addView(bgInput);
        box.addView(fgInput);

        new AlertDialog.Builder(ctx)
                .setTitle("Свои цвета (HEX)")
                .setView(box)
                .setPositiveButton("Применить", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            int b = Color.parseColor(bgInput.getText().toString().trim());
                            int f = Color.parseColor(fgInput.getText().toString().trim());
                            setColors(b, f);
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
