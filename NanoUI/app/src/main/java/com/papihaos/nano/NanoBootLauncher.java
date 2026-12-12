package com.papihaos.nano;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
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

    public static List<ResolveInfo> getUserAppsOnly(Activity act) {
        PackageManager pm = act.getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> all = pm.queryIntentActivities(mainIntent, 0);
        List<ResolveInfo> filtered = new ArrayList<ResolveInfo>();
        String myPkg = act.getPackageName();

        for (ResolveInfo ri : all) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (myPkg.equals(pkg)) continue;
            ApplicationInfo ai = ri.activityInfo.applicationInfo;
            boolean isSystem = (ai != null) && ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0);
            boolean isUpdatedSystem = (ai != null) && ((ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0);
            if (!isSystem || isUpdatedSystem) {
                filtered.add(ri);
            }
        }
        sortApps(pm, filtered);
        return filtered;
    }

    public static List<ResolveInfo> getAllApps(Activity act) {
        PackageManager pm = act.getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> all = pm.queryIntentActivities(mainIntent, 0);
        List<ResolveInfo> result = new ArrayList<ResolveInfo>();
        String myPkg = act.getPackageName();

        for (ResolveInfo ri : all) {
            if (ri.activityInfo == null) continue;
            if (myPkg.equals(ri.activityInfo.packageName)) continue;
            result.add(ri);
        }
        sortApps(pm, result);
        return result;
    }

    private static void sortApps(final PackageManager pm, List<ResolveInfo> list) {
        Collections.sort(list, new Comparator<ResolveInfo>() {
            @Override
            public int compare(ResolveInfo a, ResolveInfo b) {
                String la = a.loadLabel(pm).toString();
                String lb = b.loadLabel(pm).toString();
                return la.compareToIgnoreCase(lb);
            }
        });
    }

    public static View buildClassicLauncherView(final Activity act, final NanoTheme theme, final Runnable onReturnNano) {
        final PackageManager pm = act.getPackageManager();
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#111317"));
        root.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout topBar = new LinearLayout(act);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor(Color.parseColor("#1B1F26"));
        topBar.setPadding(theme.dp(act, 8), theme.dp(act, 8), theme.dp(act, 8), theme.dp(act, 8));
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(act);
        title.setText("BOOT ANDROID • AOSP CLASSIC");
        title.setTextColor(Color.parseColor("#A4C639"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        topBar.addView(title, titleLp);

        TextView backBtn = new TextView(act);
        backBtn.setText("← В NANO");
        backBtn.setTextColor(Color.WHITE);
        backBtn.setBackgroundColor(Color.parseColor("#2E3540"));
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        backBtn.setTypeface(Typeface.DEFAULT_BOLD);
        backBtn.setPadding(theme.dp(act, 10), theme.dp(act, 6), theme.dp(act, 10), theme.dp(act, 6));
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onReturnNano != null) onReturnNano.run();
            }
        });
        topBar.addView(backBtn);
        root.addView(topBar);

        ScrollView scroll = new ScrollView(act);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scroll.setLayoutParams(scrollLp);

        LinearLayout gridContainer = new LinearLayout(act);
        gridContainer.setOrientation(LinearLayout.VERTICAL);
        gridContainer.setPadding(theme.dp(act, 6), theme.dp(act, 8), theme.dp(act, 6), theme.dp(act, 8));

        List<ResolveInfo> apps = getAllApps(act);
        int cols = 4;
        LinearLayout row = null;

        for (int i = 0; i < apps.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setWeightSum(cols);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.bottomMargin = theme.dp(act, 8);
                gridContainer.addView(row, rLp);
            }

            final ResolveInfo ri = apps.get(i);
            final String pkg = ri.activityInfo.packageName;
            final String cls = ri.activityInfo.name;
            final String label = ri.loadLabel(pm).toString();
            Drawable icon = ri.loadIcon(pm);

            LinearLayout cell = new LinearLayout(act);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(theme.dp(act, 3), theme.dp(act, 4), theme.dp(act, 3), theme.dp(act, 4));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

            ImageView iv = new ImageView(act);
            iv.setImageDrawable(icon);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(theme.dp(act, 40), theme.dp(act, 40));
            cell.addView(iv, ivLp);

            TextView tv = new TextView(act);
            tv.setText(label);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(2);
            LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tvLp.topMargin = theme.dp(act, 3);
            cell.addView(tv, tvLp);

            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        Intent launch = new Intent(Intent.ACTION_MAIN);
                        launch.addCategory(Intent.CATEGORY_LAUNCHER);
                        launch.setClassName(pkg, cls);
                        launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        act.startActivity(launch);
                    } catch (Exception e) {
                        Toast.makeText(act, "Не удалось открыть: " + label, Toast.LENGTH_SHORT).show();
                    }
                }
            });

            cell.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    try {
                        Intent info = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        info.setData(Uri.parse("package:" + pkg));
                        act.startActivity(info);
                    } catch (Exception e) {
                        Toast.makeText(act, pkg, Toast.LENGTH_SHORT).show();
                    }
                    return true;
                }
            });

            row.addView(cell, cLp);
        }

        if (row != null && apps.size() % cols != 0) {
            int rem = cols - (apps.size() % cols);
            for (int k = 0; k < rem; k++) {
                View empty = new View(act);
                row.addView(empty, new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }

        scroll.addView(gridContainer);
        root.addView(scroll);

        LinearLayout dock = new LinearLayout(act);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setBackgroundColor(Color.parseColor("#1B1F26"));
        dock.setPadding(theme.dp(act, 6), theme.dp(act, 6), theme.dp(act, 6), theme.dp(act, 6));
        dock.setWeightSum(3f);

        dock.addView(makeDockBtn(act, theme, "ТЕЛЕФОН", new Runnable() {
            @Override
            public void run() {
                try {
                    act.startActivity(new Intent(Intent.ACTION_DIAL));
                } catch (Exception e) {
                    Toast.makeText(act, "Звонилка недоступна", Toast.LENGTH_SHORT).show();
                }
            }
        }));

        dock.addView(makeDockBtn(act, theme, "БРАУЗЕР", new Runnable() {
            @Override
            public void run() {
                try {
                    act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("http://ya.ru")));
                } catch (Exception e) {
                    Toast.makeText(act, "Браузер недоступен", Toast.LENGTH_SHORT).show();
                }
            }
        }));

        dock.addView(makeDockBtn(act, theme, "НАСТРОЙКИ", new Runnable() {
            @Override
            public void run() {
                try {
                    act.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
                } catch (Exception e) {
                    Toast.makeText(act, "Настройки недоступны", Toast.LENGTH_SHORT).show();
                }
            }
        }));

        root.addView(dock);
        return root;
    }

    private static TextView makeDockBtn(Activity act, NanoTheme theme, String text, final Runnable action) {
        TextView btn = new TextView(act);
        btn.setText(text);
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundColor(Color.parseColor("#2A303B"));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(theme.dp(act, 4), theme.dp(act, 10), theme.dp(act, 4), theme.dp(act, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = theme.dp(act, 3);
        lp.rightMargin = theme.dp(act, 3);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (action != null) action.run();
            }
        });
        return btn;
    }
}
