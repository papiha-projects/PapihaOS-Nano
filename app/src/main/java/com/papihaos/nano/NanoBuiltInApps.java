package com.papihaos.nano;

import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.hardware.Camera;
import android.net.Uri;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.Environment;
import android.provider.Settings;
import android.telephony.SmsManager;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

public class NanoBuiltInApps {

    private final Context ctx;
    private final NanoTheme theme;
    private Camera activeCamera;
    private BroadcastReceiver activeReceiver;

    public NanoBuiltInApps(Context ctx, NanoTheme theme) {
        this.ctx = ctx;
        this.theme = theme;
    }

    public void cleanup() {
        if (activeCamera != null) {
            try {
                activeCamera.stopPreview();
                activeCamera.release();
            } catch (Exception ignored) {}
            activeCamera = null;
        }
        if (activeReceiver != null) {
            try {
                ctx.unregisterReceiver(activeReceiver);
            } catch (Exception ignored) {}
            activeReceiver = null;
        }
    }

    private LinearLayout createHeader(String titleText, final Runnable onBack) {
        cleanup();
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
                cleanup();
                onBack.run();
            }
        });

        TextView title = new TextView(ctx);
        title.setText(titleText);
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
        return layout;
    }

    public View buildSmsView(final Runnable onBack) {
        LinearLayout layout = createHeader("СООБЩЕНИЯ (SMS)", onBack);

        TextView newBtn = theme.button(ctx, "+ НАПИСАТЬ НОВОЕ SMS", true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.bottomMargin = theme.dp(ctx, 8);
        newBtn.setLayoutParams(nlp);
        newBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showComposeSmsDialog();
            }
        });
        layout.addView(newBtn);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        try {
            Cursor c = ctx.getContentResolver().query(
                    Uri.parse("content://sms"), new String[]{"address", "body", "type"}, null, null, "date DESC");
            if (c != null) {
                int count = 0;
                while (c.moveToNext() && count < 25) {
                    String addr = c.getString(0);
                    String body = c.getString(1);
                    int type = c.getInt(2);
                    String dir = (type == 2) ? "[ВЫ -> " : "[ОТ: ";

                    TextView row = theme.button(ctx, dir + addr + "]\n" + body, false);
                    row.setGravity(Gravity.LEFT);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = theme.dp(ctx, 6);
                    row.setLayoutParams(rlp);
                    list.addView(row);
                    count++;
                }
                c.close();
            }
        } catch (Exception e) {
            TextView empty = new TextView(ctx);
            empty.setText("Список SMS пуст или нет доступа");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        }

        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    private void showComposeSmsDialog() {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(theme.dp(ctx, 14), theme.dp(ctx, 8), theme.dp(ctx, 14), theme.dp(ctx, 8));

        final EditText phone = new EditText(ctx);
        phone.setHint("Номер телефона");
        phone.setInputType(InputType.TYPE_CLASS_PHONE);

        final EditText msg = new EditText(ctx);
        msg.setHint("Текст сообщения...");

        box.addView(phone);
        box.addView(msg);

        new AlertDialog.Builder(ctx)
                .setTitle("Отправка SMS")
                .setView(box)
                .setPositiveButton("Отправить", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String p = phone.getText().toString().trim();
                        String t = msg.getText().toString().trim();
                        if (!p.isEmpty() && !t.isEmpty()) {
                            try {
                                SmsManager.getDefault().sendTextMessage(p, null, t, null, null);
                                Toast.makeText(ctx, "SMS отправлено!", Toast.LENGTH_SHORT).show();
                            } catch (Exception e) {
                                Toast.makeText(ctx, "Ошибка отправки: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                            }
                        }
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    public View buildCameraView(final Runnable onBack) {
        LinearLayout layout = createHeader("КАМЕРА NANO", onBack);

        SurfaceView surface = new SurfaceView(ctx);
        surface.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        SurfaceHolder holder = surface.getHolder();
        holder.setType(SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS);
        holder.addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder h) {
                try {
                    activeCamera = Camera.open();
                    activeCamera.setDisplayOrientation(90);
                    activeCamera.setPreviewDisplay(h);
                    activeCamera.startPreview();
                } catch (Exception e) {
                    Toast.makeText(ctx, "Камера недоступна: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void surfaceChanged(SurfaceHolder h, int f, int w, int height) {}

            @Override
            public void surfaceDestroyed(SurfaceHolder h) {
                cleanup();
            }
        });

        TextView snapBtn = theme.button(ctx, "СДЕЛАТЬ СНИМОК", true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = theme.dp(ctx, 8);
        snapBtn.setLayoutParams(slp);
        snapBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (activeCamera != null) {
                    activeCamera.takePicture(null, null, new Camera.PictureCallback() {
                        @Override
                        public void onPictureTaken(byte[] data, Camera camera) {
                            try {
                                File dir = new File(Environment.getExternalStoragePublicDirectory(
                                        Environment.DIRECTORY_DCIM), "PapihaOS");
                                if (!dir.exists()) dir.mkdirs();
                                File photo = new File(dir, "NANO_" + System.currentTimeMillis() + ".jpg");
                                FileOutputStream fos = new FileOutputStream(photo);
                                fos.write(data);
                                fos.close();
                                Toast.makeText(ctx, "Фото сохранено: " + photo.getName(), Toast.LENGTH_SHORT).show();
                            } catch (Exception e) {
                                Toast.makeText(ctx, "Ошибка записи: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                            }
                            camera.startPreview();
                        }
                    });
                }
            }
        });

        layout.addView(surface);
        layout.addView(snapBtn);
        return layout;
    }

    public View buildGalleryView(final Runnable onBack) {
        LinearLayout layout = createHeader("ГАЛЕРЕЯ NANO", onBack);
        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        List<File> images = new ArrayList<File>();
        collectImages(new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DCIM), "PapihaOS"), images);
        collectImages(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES), images);
        collectImages(Environment.getExternalStorageDirectory(), images);

        if (images.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("Изображения на SD-карте не найдены.\nСделайте снимок в Камере Nano!");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        } else {
            for (final File img : images) {
                TextView row = theme.button(ctx, "[IMG] " + img.getName(), false);
                row.setGravity(Gravity.LEFT);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = theme.dp(ctx, 6);
                row.setLayoutParams(lp);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showImagePopup(img);
                    }
                });
                list.addView(row);
            }
        }

        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    private void collectImages(File dir, List<File> out) {
        if (dir == null || !dir.exists() || out.size() >= 30) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile()) {
                String n = f.getName().toLowerCase();
                if (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png")) {
                    out.add(f);
                }
            }
        }
    }

    private void showImagePopup(File img) {
        Bitmap bmp = BitmapFactory.decodeFile(img.getAbsolutePath());
        if (bmp == null) return;
        ImageView iv = new ImageView(ctx);
        iv.setImageBitmap(bmp);
        iv.setAdjustViewBounds(true);
        new AlertDialog.Builder(ctx)
                .setTitle(img.getName())
                .setView(iv)
                .setPositiveButton("Закрыть", null)
                .show();
    }

    public View buildWifiManagerView(final Runnable onBack) {
        LinearLayout layout = createHeader("WI-FI СЕТИ (NANO)", onBack);
        final WifiManager wifi = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);

        final TextView toggleBtn = theme.button(ctx,
                "WI-FI СЕЙЧАС: " + (wifi != null && wifi.isWifiEnabled() ? "ВКЛЮЧЁН" : "ВЫКЛЮЧЕН"), true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = theme.dp(ctx, 8);
        toggleBtn.setLayoutParams(tlp);
        layout.addView(toggleBtn);

        ScrollView scroll = new ScrollView(ctx);
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        final Runnable refreshNets = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                if (wifi == null || !wifi.isWifiEnabled()) return;
                wifi.startScan();
                List<ScanResult> results = wifi.getScanResults();
                if (results == null || results.isEmpty()) {
                    TextView tv = new TextView(ctx);
                    tv.setText("Поиск сетей Wi-Fi...");
                    tv.setTextColor(theme.fgColor);
                    list.addView(tv);
                    return;
                }
                for (final ScanResult sr : results) {
                    if (sr.SSID == null || sr.SSID.isEmpty()) continue;
                    TextView item = theme.button(ctx, sr.SSID + "  (" + sr.level + " dBm)", false);
                    item.setGravity(Gravity.LEFT);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = theme.dp(ctx, 6);
                    item.setLayoutParams(lp);
                    item.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            connectWifiDialog(wifi, sr.SSID);
                        }
                    });
                    list.addView(item);
                }
            }
        };

        toggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (wifi != null) {
                    boolean next = !wifi.isWifiEnabled();
                    wifi.setWifiEnabled(next);
                    toggleBtn.setText("WI-FI СЕЙЧАС: " + (next ? "ВКЛЮЧЁН" : "ВЫКЛЮЧЕН"));
                    refreshNets.run();
                }
            }
        });

        refreshNets.run();
        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    private void connectWifiDialog(final WifiManager wifi, final String ssid) {
        final EditText pass = new EditText(ctx);
        pass.setHint("Пароль от " + ssid);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        new AlertDialog.Builder(ctx)
                .setTitle("Подключение: " + ssid)
                .setView(pass)
                .setPositiveButton("Подключить", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        WifiConfiguration wc = new WifiConfiguration();
                        wc.SSID = "\"" + ssid + "\"";
                        String p = pass.getText().toString();
                        if (p.isEmpty()) {
                            wc.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
                        } else {
                            wc.preSharedKey = "\"" + p + "\"";
                        }
                        int netId = wifi.addNetwork(wc);
                        wifi.disconnect();
                        wifi.enableNetwork(netId, true);
                        wifi.reconnect();
                        Toast.makeText(ctx, "Подключаемся к " + ssid, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    public View buildBluetoothManagerView(final Runnable onBack) {
        LinearLayout layout = createHeader("BLUETOOTH (NANO)", onBack);
        final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();

        final TextView toggleBtn = theme.button(ctx,
                "BLUETOOTH: " + (bt != null && bt.isEnabled() ? "ВКЛЮЧЁН" : "ВЫКЛЮЧЕН"), true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = theme.dp(ctx, 8);
        toggleBtn.setLayoutParams(tlp);
        layout.addView(toggleBtn);

        ScrollView scroll = new ScrollView(ctx);
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        TextView scanBtn = theme.button(ctx, "ПОИСК УСТРОЙСТВ РЯДОМ", false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = theme.dp(ctx, 8);
        scanBtn.setLayoutParams(slp);
        scanBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt != null && bt.isEnabled()) {
                    bt.startDiscovery();
                    Toast.makeText(ctx, "Поиск Bluetooth запущен...", Toast.LENGTH_SHORT).show();
                }
            }
        });
        layout.addView(scanBtn);

        activeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (BluetoothDevice.ACTION_FOUND.equals(intent.getAction())) {
                    BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    if (dev != null) {
                        String name = dev.getName() != null ? dev.getName() : dev.getAddress();
                        TextView row = theme.button(ctx, "[BT] " + name + " (" + dev.getAddress() + ")", false);
                        row.setGravity(Gravity.LEFT);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        lp.bottomMargin = theme.dp(ctx, 6);
                        row.setLayoutParams(lp);
                        list.addView(row);
                    }
                }
            }
        };
        ctx.registerReceiver(activeReceiver, new IntentFilter(BluetoothDevice.ACTION_FOUND));

        toggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt != null) {
                    if (bt.isEnabled()) bt.disable();
                    else bt.enable();
                    toggleBtn.setText("BLUETOOTH: " + (!bt.isEnabled() ? "ВКЛЮЧАЕТСЯ..." : "ВЫКЛЮЧАЕТСЯ..."));
                }
            }
        });

        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    public View buildResetView(final Runnable onBack, final Runnable onResetNano) {
        LinearLayout layout = createHeader("СБРОС НАСТРОЕК", onBack);

        TextView resetShell = theme.button(ctx, "СБРОСИТЬ НАСТРОЙКИ PAPIHAOS NANO\n(Темы, плитки, пароль блокировки)", false);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.bottomMargin = theme.dp(ctx, 10);
        resetShell.setLayoutParams(lp1);
        resetShell.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(ctx)
                        .setTitle("Сброс PapihaOS Nano")
                        .setMessage("Вернуть стандартные плитки, чёрно-белую тему и убрать пароль?")
                        .setPositiveButton("Сбросить", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                ctx.getSharedPreferences("papihaos_nano_prefs", Context.MODE_PRIVATE)
                                        .edit().clear().commit();
                                Toast.makeText(ctx, "Настройки Nano сброшены!", Toast.LENGTH_SHORT).show();
                                onResetNano.run();
                            }
                        })
                        .setNegativeButton("Отмена", null)
                        .show();
            }
        });

        TextView factoryReset = theme.button(ctx, "ПОЛНЫЙ ЗАВОДСКОЙ СБРОС УСТРОЙСТВА\n(Удалить все данные с телефона)", true);
        factoryReset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(ctx)
                        .setTitle("ВНИМАНИЕ: Заводской сброс")
                        .setMessage("Все личные данные и приложения на устройстве будут удалены безвозвратно!")
                        .setPositiveButton("Выполнить сброс", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                try {
                                    ctx.sendBroadcast(new Intent("android.intent.action.MASTER_CLEAR"));
                                } catch (Exception e) {
                                    ctx.startActivity(new Intent(Settings.ACTION_PRIVACY_SETTINGS));
                                }
                            }
                        })
                        .setNegativeButton("Отмена", null)
                        .show();
            }
        });

        layout.addView(resetShell);
        layout.addView(factoryReset);
        return layout;
    }
}
