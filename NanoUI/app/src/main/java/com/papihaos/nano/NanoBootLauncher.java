package com.papihaos.nano;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class NanoBootLauncher {

    private static final int COLS = 4;

    private static String safeLabel(PackageManager pm, ResolveInfo ri) {
        if (ri == null) return "";
        try {
            CharSequence label = ri.loadLabel(pm);
            if (label != null) {
                String s = label.toString().trim();
                if (!s.isEmpty()) return s;
            }
        } catch (Exception ignored) {
        }
        if (ri.activityInfo != null && ri.activityInfo.packageName != null) {
            return ri.activityInfo.packageName;
        }
        return "";
    }

    public static List<ResolveInfo> getUserAppsOnly(Context ctx) {
        List<ResolveInfo> result = new ArrayList<ResolveInfo>();
        if (ctx == null) return result;

        final PackageManager pm = ctx.getPackageManager();
        String selfPkg = ctx.getPackageName();

        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);

        List<ResolveInfo> all;
        try {
            all = pm.queryIntentActivities(mainIntent, 0);
        } catch (Exception e) {
            return result;
        }
        if (all == null) return result;

        for (ResolveInfo ri : all) {
            if (ri == null || ri.activityInfo == null || ri.activityInfo.applicationInfo == null) {
                continue;
            }
            String pkg = ri.activityInfo.packageName;
            if (pkg == null || pkg.equals(selfPkg)) continue;

            int flags = ri.activityInfo.applicationInfo.flags;
            boolean isSystem = (flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            boolean isUpdatedSystem = (flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
            if (!isSystem || isUpdatedSystem) {
                result.add(ri);
            }
        }

        Collections.sort(result, new Comparator<ResolveInfo>() {
            @Override
            public int compare(ResolveInfo a, ResolveInfo b) {
                return safeLabel(pm, a).compareToIgnoreCase(safeLabel(pm, b));
            }
        });
        return result;
    }

    private static List<ResolveInfo> getAllLaunchableApps(Context ctx) {
        List<ResolveInfo> result = new ArrayList<ResolveInfo>();
        final PackageManager pm = ctx.getPackageManager();
        String selfPkg = ctx.getPackageName();

        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);

        List<ResolveInfo> all;
        try {
            all = pm.queryIntentActivities(mainIntent, 0);
        } catch (Exception e) {
            return result;
        }
        if (all == null) return result;

        for (ResolveInfo ri : all) {
            if (ri == null || ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg == null || pkg.equals(selfPkg)) continue;
            result.add(ri);
        }

        Collections.sort(result, new Comparator<ResolveInfo>() {
            @Override
            public int compare(ResolveInfo a, ResolveInfo b) {
                return safeLabel(pm, a).compareToIgnoreCase(safeLabel(pm, b));
            }
        });
        return result;
    }

    private static GradientDrawable makeBackButtonBg(Context ctx, NanoTheme theme) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#2B313B"));
        gd.setCornerRadius(theme.dp(ctx, 3));
        gd.setStroke(theme.dp(ctx, 1), Color.parseColor("#3E4654"));
        return gd;
    }

    public static View buildClassicLauncherView(final Context ctx, final NanoTheme theme, final Runnable onBackToNano) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#14171C"));
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Верхняя панель: заголовок и возврат в Nano
        LinearLayout topBar = new LinearLayout(ctx);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#1C2026"));
        topBar.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 8));

        TextView title = new TextView(ctx);
        title.setText("BOOT ANDROID • AOSP CLASSIC");
        title.setTextColor(Color.parseColor("#A4C639"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView backBtn = new TextView(ctx);
        backBtn.setText("← В NANO");
        backBtn.setTextColor(Color.WHITE);
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        backBtn.setTypeface(Typeface.DEFAULT_BOLD);
        backBtn.setGravity(Gravity.CENTER);
        backBtn.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 6), theme.dp(ctx, 10), theme.dp(ctx, 6));
        backBtn.setBackgroundDrawable(makeBackButtonBg(ctx, theme));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = theme.dp(ctx, 8);
        backBtn.setLayoutParams(blp);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onBackToNano != null) onBackToNano.run();
            }
        });

        topBar.addView(title);
        topBar.addView(backBtn);
        root.addView(topBar);

        View divider = new View(ctx);
        divider.setBackgroundColor(Color.parseColor("#282E38"));
        divider.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(ctx, 1)));
        root.addView(divider);

        // Сетка приложений на всю оставшуюся высоту экрана (без нижней панели кнопок)
        ScrollView scroll = new ScrollView(ctx);
        scroll.setFillViewport(true);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(theme.dp(ctx, 6), theme.dp(ctx, 10), theme.dp(ctx, 6), theme.dp(ctx, 10));

        final PackageManager pm = ctx.getPackageManager();
        List<ResolveInfo> apps = getAllLaunchableApps(ctx);

        if (apps.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("Приложения не найдены.");
            empty.setTextColor(Color.parseColor("#C5CBD3"));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(theme.dp(ctx, 12), theme.dp(ctx, 24), theme.dp(ctx, 12), theme.dp(ctx, 24));
            grid.addView(empty);
        } else {
            int total = apps.size();
            int rows = (int) Math.ceil(total / (double) COLS);
            int iconSize = theme.dp(ctx, 42);

            for (int r = 0; r < rows; r++) {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = theme.dp(ctx, 12);
                row.setLayoutParams(rlp);

                for (int c = 0; c < COLS; c++) {
                    int idx = r * COLS + c;
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

                    if (idx < total) {
                        final ResolveInfo ri = apps.get(idx);
                        final String pkg = ri.activityInfo.packageName;
                        final String actName = ri.activityInfo.name;
                        final String appLabel = safeLabel(pm, ri);

                        LinearLayout cell = new LinearLayout(ctx);
                        cell.setOrientation(LinearLayout.VERTICAL);
                        cell.setGravity(Gravity.CENTER_HORIZONTAL);
                        cell.setPadding(theme.dp(ctx, 3), theme.dp(ctx, 4), theme.dp(ctx, 3), theme.dp(ctx, 4));
                        cell.setLayoutParams(clp);

                        ImageView iconView = new ImageView(ctx);
                        iconView.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
                        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
                        try {
                            Drawable d = ri.loadIcon(pm);
                            if (d != null) iconView.setImageDrawable(d);
                        } catch (Throwable ignored) {
                        }

                        TextView labelView = new TextView(ctx);
                        labelView.setText(appLabel);
                        labelView.setTextColor(Color.parseColor("#ECEFF4"));
                        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                        labelView.setGravity(Gravity.CENTER_HORIZONTAL);
                        labelView.setMaxLines(2);
                        labelView.setEllipsize(TextUtils.TruncateAt.END);
                        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        llp.topMargin = theme.dp(ctx, 4);
                        labelView.setLayoutParams(llp);

                        cell.addView(iconView);
                        cell.addView(labelView);
                        cell.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                launchApp(ctx, pm, pkg, actName, appLabel);
                            }
                        });
                        row.addView(cell);
                    } else {
                        View emptySlot = new View(ctx);
                        emptySlot.setLayoutParams(clp);
                        row.addView(emptySlot);
                    }
                }
                grid.addView(row);
            }
        }

        scroll.addView(grid);
        root.addView(scroll);
        return root;
    }

    private static void launchApp(Context ctx, PackageManager pm, String pkg, String actName, String label) {
        try {
            Intent intent = pm.getLaunchIntentForPackage(pkg);
            if (intent == null && actName != null) {
                intent = new Intent(Intent.ACTION_MAIN);
                intent.addCategory(Intent.CATEGORY_LAUNCHER);
                intent.setComponent(new ComponentName(pkg, actName));
            }
            if (intent != null) {
                if (!(ctx instanceof Activity)) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                ctx.startActivity(intent);
            } else {
                Toast.makeText(ctx, "Не удалось запустить: " + label, Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(ctx, "Ошибка запуска: " + label, Toast.LENGTH_SHORT).show();
        }
    }
}