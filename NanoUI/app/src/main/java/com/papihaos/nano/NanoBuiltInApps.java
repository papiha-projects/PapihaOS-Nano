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
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.hardware.Camera;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class NanoBuiltInApps {

    private final Context ctx;
    private final NanoTheme theme;
    private Camera activeCamera;
    private BroadcastReceiver activeReceiver;
    private MediaRecorder activeRecorder;
    private MediaPlayer activeAudioPlayer;
    private boolean isRecording = false;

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
        if (activeRecorder != null) {
            try {
                if (isRecording) activeRecorder.stop();
                activeRecorder.release();
            } catch (Exception ignored) {}
            activeRecorder = null;
            isRecording = false;
        }
        if (activeAudioPlayer != null) {
            try {
                activeAudioPlayer.stop();
                activeAudioPlayer.release();
            } catch (Exception ignored) {}
            activeAudioPlayer = null;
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

    // 1. СВОИ СООБЩЕНИЯ (SMS С ВЕТКАМИ ДИАЛОГОВ)
    public View buildSmsView(final Runnable onBack) {
        LinearLayout layout = createHeader("СООБЩЕНИЯ (SMS)", onBack);

        TextView newBtn = theme.button(ctx, "+ НОВОЕ СООБЩЕНИЕ", true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.bottomMargin = theme.dp(ctx, 8);
        newBtn.setLayoutParams(nlp);
        newBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showComposeSmsDialog("", onBack);
            }
        });
        layout.addView(newBtn);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        Map<String, String> lastMsgMap = new LinkedHashMap<String, String>();
        try {
            Cursor c = ctx.getContentResolver().query(
                    Uri.parse("content://sms"), new String[]{"address", "body", "type"}, null, null, "date DESC");
            if (c != null) {
                while (c.moveToNext() && lastMsgMap.size() < 30) {
                    String addr = c.getString(0);
                    String body = c.getString(1);
                    int type = c.getInt(2);
                    if (addr == null || addr.trim().isEmpty()) addr = "Неизвестный";
                    if (!lastMsgMap.containsKey(addr)) {
                        String prefix = (type == 2) ? "Вы: " : "";
                        lastMsgMap.put(addr, prefix + body);
                    }
                }
                c.close();
            }
        } catch (Exception ignored) {}

        if (lastMsgMap.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("Диалогов пока нет");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        } else {
            for (Map.Entry<String, String> entry : lastMsgMap.entrySet()) {
                final String contactAddr = entry.getKey();
                final String preview = entry.getValue();
                TextView row = theme.button(ctx, "💬 " + contactAddr + "\n" + preview, false);
                row.setGravity(Gravity.LEFT);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = theme.dp(ctx, 6);
                row.setLayoutParams(rlp);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openSmsThreadDialog(contactAddr, onBack);
                    }
                });
                list.addView(row);
            }
        }

        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    private void openSmsThreadDialog(final String addr, final Runnable onRefresh) {
        ScrollView sv = new ScrollView(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(theme.dp(ctx, 12), theme.dp(ctx, 8), theme.dp(ctx, 12), theme.dp(ctx, 8));

        try {
            Cursor c = ctx.getContentResolver().query(
                    Uri.parse("content://sms"), new String[]{"address", "body", "type"},
                    "address = ?", new String[]{addr}, "date ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    String body = c.getString(1);
                    int type = c.getInt(2);
                    TextView msgTv = new TextView(ctx);
                    msgTv.setText((type == 2 ? "[Вы]: " : "[" + addr + "]: ") + body);
                    msgTv.setPadding(0, theme.dp(ctx, 4), 0, theme.dp(ctx, 4));
                    box.addView(msgTv);
                }
                c.close();
            }
        } catch (Exception ignored) {}

        final EditText replyInput = new EditText(ctx);
        replyInput.setHint("Написать ответ...");
        box.addView(replyInput);
        sv.addView(box);

        new AlertDialog.Builder(ctx)
                .setTitle("Чат: " + addr)
                .setView(sv)
                .setPositiveButton("Отправить", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String text = replyInput.getText().toString().trim();
                        if (!text.isEmpty()) {
                            sendSmsDirect(addr, text);
                        }
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private void showComposeSmsDialog(String presetPhone, final Runnable onRefresh) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(theme.dp(ctx, 14), theme.dp(ctx, 8), theme.dp(ctx, 14), theme.dp(ctx, 8));

        final EditText phone = new EditText(ctx);
        phone.setHint("Номер телефона");
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        if (!presetPhone.isEmpty()) phone.setText(presetPhone);

        final EditText msg = new EditText(ctx);
        msg.setHint("Текст сообщения...");

        box.addView(phone);
        box.addView(msg);

        new AlertDialog.Builder(ctx)
                .setTitle("Новое SMS")
                .setView(box)
                .setPositiveButton("Отправить", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String p = phone.getText().toString().trim();
                        String t = msg.getText().toString().trim();
                        if (!p.isEmpty() && !t.isEmpty()) {
                            sendSmsDirect(p, t);
                        }
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void sendSmsDirect(String phone, String text) {
        try {
            SmsManager.getDefault().sendTextMessage(phone, null, text, null, null);
            Toast.makeText(ctx, "SMS отправлено!", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(ctx, "Ошибка SMS: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    // 2. СВОЯ КАМЕРА (С ПОВОРОТОМ СНИМКА НА 90 ГРАДУСОВ)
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

        TextView snapBtn = theme.button(ctx, "● СДЕЛАТЬ СНИМОК", true);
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
                                Bitmap raw = BitmapFactory.decodeByteArray(data, 0, data.length);
                                Matrix m = new Matrix();
                                m.postRotate(90);
                                Bitmap rotated = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), m, true);
                                raw.recycle();

                                File dir = new File(Environment.getExternalStoragePublicDirectory(
                                        Environment.DIRECTORY_DCIM), "PapihaOS");
                                if (!dir.exists()) dir.mkdirs();
                                File photo = new File(dir, "NANO_" + System.currentTimeMillis() + ".jpg");
                                FileOutputStream fos = new FileOutputStream(photo);
                                rotated.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                                fos.close();
                                rotated.recycle();
                                Toast.makeText(ctx, "Сохранено: " + photo.getName(), Toast.LENGTH_SHORT).show();
                            } catch (Exception e) {
                                Toast.makeText(ctx, "Ошибка фото: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                            }
                            try {
                                camera.startPreview();
                            } catch (Exception ignored) {}
                        }
                    });
                }
            }
        });

        layout.addView(surface);
        layout.addView(snapBtn);
        return layout;
    }

    // 3. ПОЛНОЭКРАННАЯ ГАЛЕРЕЯ
    public View buildGalleryView(final Runnable onBack) {
        final LinearLayout root = createHeader("ГАЛЕРЕЯ NANO", onBack);
        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        List<File> images = new ArrayList<File>();
        collectImages(new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DCIM), "PapihaOS"), images);
        collectImages(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DCIM), images);
        collectImages(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES), images);
        collectImages(Environment.getExternalStorageDirectory(), images);

        if (images.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("Фото на SD-карте не найдены.\nСделайте снимок в Камере Nano!");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        } else {
            for (final File img : images) {
                TextView row = theme.button(ctx, "🖼 " + img.getName(), false);
                row.setGravity(Gravity.LEFT);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = theme.dp(ctx, 6);
                row.setLayoutParams(lp);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openFullScreenImage(root, img, onBack);
                    }
                });
                list.addView(row);
            }
        }

        scroll.addView(list);
        root.addView(scroll);
        return root;
    }

    public void openFullScreenImage(LinearLayout container, File img, final Runnable onBack) {
        Bitmap bmp = BitmapFactory.decodeFile(img.getAbsolutePath());
        if (bmp == null) {
            Toast.makeText(ctx, "Не удалось открыть фото", Toast.LENGTH_SHORT).show();
            return;
        }
        container.removeAllViews();
        container.setPadding(0, 0, 0, 0);

        TextView closeBar = theme.button(ctx, "< ЗАКРЫТЬ ФОТО (" + img.getName() + ")", true);
        closeBar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ViewParentReload(container, onBack);
            }
        });

        ImageView iv = new ImageView(ctx);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        container.addView(closeBar);
        container.addView(iv);
    }

    private void ViewParentReload(LinearLayout container, Runnable onBack) {
        ViewGroup parent = (ViewGroup) container.getParent();
        if (parent != null) {
            parent.removeAllViews();
            parent.addView(buildGalleryView(onBack));
        } else {
            onBack.run();
        }
    }

    private void collectImages(File dir, List<File> out) {
        if (dir == null || !dir.exists() || out.size() >= 40) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile()) {
                String n = f.getName().toLowerCase();
                if (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png")) {
                    if (!out.contains(f)) out.add(f);
                }
            }
        }
    }

    // 4. ЖИВОЙ WI-FI МЕНЕДЖЕР С BROADCAST RECEIVER
    public View buildWifiManagerView(final Runnable onBack) {
        LinearLayout layout = createHeader("WI-FI СЕТИ (NANO)", onBack);
        final WifiManager wifi = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);

        final TextView toggleBtn = theme.button(ctx,
                "WI-FI: " + (wifi != null && wifi.isWifiEnabled() ? "ВКЛЮЧЁН" : "ВЫКЛЮЧЕН"), true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = theme.dp(ctx, 6);
        toggleBtn.setLayoutParams(tlp);
        layout.addView(toggleBtn);

        TextView scanBtn = theme.button(ctx, "↻ СКАНИРОВАТЬ СЕТИ", false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = theme.dp(ctx, 8);
        scanBtn.setLayoutParams(slp);
        layout.addView(scanBtn);

        ScrollView scroll = new ScrollView(ctx);
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        final Runnable renderResults = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                if (wifi == null || !wifi.isWifiEnabled()) {
                    TextView tv = new TextView(ctx);
                    tv.setText("Включите Wi-Fi для поиска сетей");
                    tv.setTextColor(theme.fgColor);
                    list.addView(tv);
                    return;
                }
                List<ScanResult> results = wifi.getScanResults();
                if (results == null || results.isEmpty()) {
                    TextView tv = new TextView(ctx);
                    tv.setText("Идёт поиск сетей... Нажмите «Сканировать»");
                    tv.setTextColor(theme.fgColor);
                    list.addView(tv);
                    return;
                }
                for (final ScanResult sr : results) {
                    if (sr.SSID == null || sr.SSID.isEmpty()) continue;
                    TextView item = theme.button(ctx, "📶 " + sr.SSID + " (" + sr.level + " dBm)", false);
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

        activeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                renderResults.run();
            }
        };
        ctx.registerReceiver(activeReceiver, new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION));

        scanBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (wifi != null && wifi.isWifiEnabled()) {
                    wifi.startScan();
                    Toast.makeText(ctx, "Сканирование Wi-Fi...", Toast.LENGTH_SHORT).show();
                    renderResults.run();
                }
            }
        });

        toggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (wifi != null) {
                    boolean next = !wifi.isWifiEnabled();
                    wifi.setWifiEnabled(next);
                    toggleBtn.setText("WI-FI: " + (next ? "ВКЛЮЧЁН" : "ВЫКЛЮЧЕН"));
                    if (next) wifi.startScan();
                    renderResults.run();
                }
            }
        });

        if (wifi != null && wifi.isWifiEnabled()) wifi.startScan();
        renderResults.run();
        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    private void connectWifiDialog(final WifiManager wifi, final String ssid) {
        final EditText pass = new EditText(ctx);
        pass.setHint("Пароль от " + ssid);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        new AlertDialog.Builder(ctx)
                .setTitle("Wi-Fi: " + ssid)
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
                        Toast.makeText(ctx, "Подключение к " + ssid, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    // 5. ЖИВОЙ BLUETOOTH МЕНЕДЖЕР
    public View buildBluetoothManagerView(final Runnable onBack) {
        LinearLayout layout = createHeader("BLUETOOTH (NANO)", onBack);
        final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();

        final TextView toggleBtn = theme.button(ctx,
                "BLUETOOTH: " + (bt != null && bt.isEnabled() ? "ВКЛЮЧЁН" : "ВЫКЛЮЧЕН"), true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = theme.dp(ctx, 6);
        toggleBtn.setLayoutParams(tlp);
        layout.addView(toggleBtn);

        TextView scanBtn = theme.button(ctx, "↻ ПОИСК УСТРОЙСТВ РЯДОМ", false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = theme.dp(ctx, 8);
        scanBtn.setLayoutParams(slp);
        layout.addView(scanBtn);

        ScrollView scroll = new ScrollView(ctx);
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        final Runnable loadBonded = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                if (bt == null || !bt.isEnabled()) return;
                Set<BluetoothDevice> bonded = bt.getBondedDevices();
                if (bonded != null) {
                    for (BluetoothDevice d : bonded) {
                        String n = d.getName() != null ? d.getName() : d.getAddress();
                        TextView row = theme.button(ctx, "★ " + n + " (" + d.getAddress() + ")", false);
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

        scanBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt != null && bt.isEnabled()) {
                    loadBonded.run();
                    if (bt.isDiscovering()) bt.cancelDiscovery();
                    bt.startDiscovery();
                    Toast.makeText(ctx, "Идёт поиск Bluetooth...", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(ctx, "Сначала включите Bluetooth", Toast.LENGTH_SHORT).show();
                }
            }
        });

        activeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (BluetoothDevice.ACTION_FOUND.equals(intent.getAction())) {
                    BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    if (dev != null) {
                        String name = dev.getName() != null ? dev.getName() : dev.getAddress();
                        TextView row = theme.button(ctx, "📡 " + name + " (" + dev.getAddress() + ")", false);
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
                    if (bt.isEnabled()) {
                        bt.disable();
                        toggleBtn.setText("BLUETOOTH: ВЫКЛЮЧЕН");
                        list.removeAllViews();
                    } else {
                        bt.enable();
                        toggleBtn.setText("BLUETOOTH: ВКЛЮЧЁН");
                        loadBonded.run();
                    }
                }
            }
        });

        loadBonded.run();
        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    // 6. ВСТРОЕННЫЙ ДИКТОФОН
    public View buildRecorderView(final Runnable onBack) {
        LinearLayout layout = createHeader("ДИКТОФОН NANO", onBack);

        final TextView statusTv = new TextView(ctx);
        statusTv.setText("ГОТОВ К ЗАПИСИ");
        statusTv.setTextColor(theme.fgColor);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        statusTv.setTypeface(Typeface.DEFAULT_BOLD);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, theme.dp(ctx, 6), 0, theme.dp(ctx, 8));
        layout.addView(statusTv);

        final TextView recBtn = theme.button(ctx, "● НАЧАТЬ ЗАПИСЬ", true);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = theme.dp(ctx, 10);
        recBtn.setLayoutParams(rlp);
        layout.addView(recBtn);

        ScrollView scroll = new ScrollView(ctx);
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        final Runnable refreshRecords = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                File dir = new File(Environment.getExternalStorageDirectory(), "PapihaOS/Records");
                if (!dir.exists()) return;
                File[] files = dir.listFiles();
                if (files == null) return;
                for (final File f : files) {
                    TextView item = theme.button(ctx, "🎙 " + f.getName(), false);
                    item.setGravity(Gravity.LEFT);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = theme.dp(ctx, 6);
                    item.setLayoutParams(lp);
                    item.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            playAudioFile(f, statusTv);
                        }
                    });
                    list.addView(item);
                }
            }
        };

        recBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!isRecording) {
                    try {
                        File dir = new File(Environment.getExternalStorageDirectory(), "PapihaOS/Records");
                        if (!dir.exists()) dir.mkdirs();
                        File out = new File(dir, "REC_" + System.currentTimeMillis() + ".3gp");

                        activeRecorder = new MediaRecorder();
                        activeRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                        activeRecorder.setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP);
                        activeRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB);
                        activeRecorder.setOutputFile(out.getAbsolutePath());
                        activeRecorder.prepare();
                        activeRecorder.start();

                        isRecording = true;
                        recBtn.setText("■ ОСТАНОВИТЬ ЗАПИСЬ");
                        statusTv.setText("ИДЁТ ЗАПИСЬ ЗВУКА...");
                    } catch (Exception e) {
                        Toast.makeText(ctx, "Ошибка микрофона: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                } else {
                    try {
                        activeRecorder.stop();
                        activeRecorder.release();
                    } catch (Exception ignored) {}
                    activeRecorder = null;
                    isRecording = false;
                    recBtn.setText("● НАЧАТЬ ЗАПИСЬ");
                    statusTv.setText("ЗАПИСЬ СОХРАНЕНА!");
                    refreshRecords.run();
                }
            }
        });

        refreshRecords.run();
        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    public void playAudioFile(File f, TextView statusOptional) {
        try {
            if (activeAudioPlayer != null) {
                activeAudioPlayer.stop();
                activeAudioPlayer.release();
            }
            activeAudioPlayer = new MediaPlayer();
            activeAudioPlayer.setDataSource(f.getAbsolutePath());
            activeAudioPlayer.prepare();
            activeAudioPlayer.start();
            if (statusOptional != null) statusOptional.setText("ИГРАЕТ: " + f.getName());
            Toast.makeText(ctx, "Воспроизведение: " + f.getName(), Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(ctx, "Ошибка воспроизведения", Toast.LENGTH_SHORT).show();
        }
    }

    // 7. СБРОС НАСТРОЕК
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
                                } catch (Exception ignored) {}
                                try {
                                    ctx.startActivity(new Intent(Settings.ACTION_PRIVACY_SETTINGS));
                                } catch (Exception ignored) {}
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
