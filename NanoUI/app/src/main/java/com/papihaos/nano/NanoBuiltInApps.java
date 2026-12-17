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
import android.media.ExifInterface;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Environment;
import android.os.Handler;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.telephony.SmsManager;
import android.text.InputType;
import android.util.DisplayMetrics;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class NanoBuiltInApps {

    public interface ContactPickListener {
        void onContactPicked(String name, String phone);
    }

    private final Context ctx;
    private final NanoTheme theme;
    private Camera activeCamera;
    private BroadcastReceiver activeReceiver;
    private MediaRecorder activeRecorder;
    private MediaPlayer activeAudioPlayer;
    private ImageView activeImageView;
    private Bitmap activeBitmap;
    private boolean isRecording = false;
    private final Handler handler = new Handler();
    private final Map<String, String> contactNameCache = new HashMap<String, String>();

    public NanoBuiltInApps(Context ctx, NanoTheme theme) {
        this.ctx = ctx;
        this.theme = theme;
    }

    public void clearActiveImage() {
        if (activeImageView != null) {
            try {
                activeImageView.setImageDrawable(null);
            } catch (Exception ignored) {
            }
            activeImageView = null;
        }
        if (activeBitmap != null) {
            try {
                if (!activeBitmap.isRecycled()) {
                    activeBitmap.recycle();
                }
            } catch (Exception ignored) {
            }
            activeBitmap = null;
        }
    }

    public void cleanup() {
        handler.removeCallbacksAndMessages(null);
        clearActiveImage();
        if (activeCamera != null) {
            try {
                activeCamera.stopPreview();
                activeCamera.release();
            } catch (Exception ignored) {
            }
            activeCamera = null;
        }
        if (activeReceiver != null) {
            try {
                ctx.unregisterReceiver(activeReceiver);
            } catch (Exception ignored) {
            }
            activeReceiver = null;
        }
        if (activeRecorder != null) {
            try {
                if (isRecording) activeRecorder.stop();
                activeRecorder.release();
            } catch (Exception ignored) {
            }
            activeRecorder = null;
            isRecording = false;
        }
        if (activeAudioPlayer != null) {
            try {
                if (activeAudioPlayer.isPlaying()) activeAudioPlayer.stop();
                activeAudioPlayer.release();
            } catch (Exception ignored) {
            }
            activeAudioPlayer = null;
        }
    }

    public String resolveContactName(String phoneNumber) {
        if (phoneNumber == null) return "";
        String key = phoneNumber.trim();
        if (key.isEmpty() || "Неизвестный".equals(key)) return "";
        if (contactNameCache.containsKey(key)) {
            return contactNameCache.get(key);
        }
        String found = "";
        Cursor c = null;
        try {
            Uri lookupUri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(key));
            c = ctx.getContentResolver().query(
                    lookupUri,
                    new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME},
                    null, null, null);
            if (c != null && c.moveToFirst()) {
                String name = c.getString(0);
                if (name != null) found = name.trim();
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Exception ignored) {
                }
            }
        }
        contactNameCache.put(key, found);
        return found;
    }

    private String formatContactDisplay(String addr) {
        String name = resolveContactName(addr);
        if (!name.isEmpty()) return name;
        return addr;
    }

    public void showContactPickerDialog(final ContactPickListener listener) {
        final List<String> displayList = new ArrayList<String>();
        final List<String> names = new ArrayList<String>();
        final List<String> phones = new ArrayList<String>();

        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER
                    },
                    null,
                    null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            );
            if (c != null) {
                while (c.moveToNext() && displayList.size() < 300) {
                    String name = c.getString(0);
                    String phone = c.getString(1);
                    if (phone == null || phone.trim().isEmpty()) continue;
                    String cleanPhone = phone.trim();
                    String cleanName = (name == null || name.trim().isEmpty()) ? cleanPhone : name.trim();
                    String entry = cleanName + " — " + cleanPhone;
                    if (!displayList.contains(entry)) {
                        displayList.add(entry);
                        names.add(cleanName);
                        phones.add(cleanPhone);
                    }
                }
            }
        } catch (Exception e) {
            Toast.makeText(ctx, "Нет доступа к контактам (проверьте READ_CONTACTS)", Toast.LENGTH_SHORT).show();
            return;
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Exception ignored) {
                }
            }
        }

        if (displayList.isEmpty()) {
            Toast.makeText(ctx, "Телефонная книга пуста", Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(ctx)
                .setTitle("Выберите контакт")
                .setItems(displayList.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (listener != null) {
                            listener.onContactPicked(names.get(which), phones.get(which));
                        }
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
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
                if (onBack != null) onBack.run();
            }
        });

        TextView title = new TextView(ctx);
        title.setText(titleText);
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = theme.dp(ctx, 10);
        title.setLayoutParams(tlp);

        top.addView(back);
        top.addView(title);
        layout.addView(top);
        return layout;
    }

    // 1. СООБЩЕНИЯ (SMS) С ДИАЛОГАМИ, ИМЕНАМИ КОНТАКТОВ И ОТВЕТАМИ
    public View buildSmsView(final Runnable onBack) {
        contactNameCache.clear();
        final LinearLayout layout = createHeader("СООБЩЕНИЯ (SMS)", onBack);
        final LinearLayout contentContainer = new LinearLayout(ctx);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        contentContainer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        layout.addView(contentContainer);

        renderSmsThreads(contentContainer);
        return layout;
    }

    private void renderSmsThreads(final LinearLayout container) {
        container.removeAllViews();

        TextView newBtn = theme.button(ctx, "+ НАПИСАТЬ НОВОЕ SMS", true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.bottomMargin = theme.dp(ctx, 8);
        newBtn.setLayoutParams(nlp);
        newBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showComposeSmsDialog("", new Runnable() {
                    @Override
                    public void run() {
                        renderSmsThreads(container);
                    }
                });
            }
        });
        container.addView(newBtn);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        Map<String, String> lastMsgMap = new LinkedHashMap<String, String>();
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(
                    Uri.parse("content://sms"), new String[]{"address", "body", "type"}, null, null, "date DESC");
            if (c != null) {
                while (c.moveToNext() && lastMsgMap.size() < 30) {
                    String addr = c.getString(0);
                    String body = c.getString(1);
                    int type = c.getInt(2);
                    if (addr == null || addr.trim().isEmpty()) addr = "Неизвестный";
                    if (body == null) body = "";
                    if (!lastMsgMap.containsKey(addr)) {
                        String prefix = (type == 2) ? "Вы: " : "";
                        lastMsgMap.put(addr, prefix + body);
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Exception ignored) {
                }
            }
        }

        if (lastMsgMap.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("Диалогов пока нет. Нажмите «Написать новое SMS».");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        } else {
            for (final Map.Entry<String, String> entry : lastMsgMap.entrySet()) {
                final String contact = entry.getKey();
                final String titleName = formatContactDisplay(contact);
                String preview = entry.getValue();
                if (preview.length() > 56) preview = preview.substring(0, 56) + "...";

                TextView row = theme.button(ctx, "> " + titleName + "\n" + preview, false);
                row.setGravity(Gravity.LEFT);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = theme.dp(ctx, 6);
                row.setLayoutParams(rlp);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        renderSmsChat(container, contact);
                    }
                });
                list.addView(row);
            }
        }

        scroll.addView(list);
        container.addView(scroll);
    }

    private void renderSmsChat(final LinearLayout container, final String contact) {
        container.removeAllViews();
        final String displayName = formatContactDisplay(contact);

        LinearLayout nav = new LinearLayout(ctx);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams navLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        navLp.bottomMargin = theme.dp(ctx, 6);
        nav.setLayoutParams(navLp);

        TextView backThreads = theme.button(ctx, "← ЧАТЫ", false);
        backThreads.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 6), theme.dp(ctx, 8), theme.dp(ctx, 6));
        backThreads.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                renderSmsThreads(container);
            }
        });

        TextView contactTitle = new TextView(ctx);
        contactTitle.setText("  " + displayName);
        contactTitle.setTextColor(theme.fgColor);
        contactTitle.setTypeface(Typeface.DEFAULT_BOLD);
        contactTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        contactTitle.setSingleLine(true);

        nav.addView(backThreads);
        nav.addView(contactTitle);
        container.addView(nav);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout messagesBox = new LinearLayout(ctx);
        messagesBox.setOrientation(LinearLayout.VERTICAL);

        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(
                    Uri.parse("content://sms"), new String[]{"address", "body", "type"},
                    "address = ?", new String[]{contact}, "date ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    String body = c.getString(1);
                    int type = c.getInt(2);
                    if (body == null) body = "";
                    boolean isMine = (type == 2);

                    TextView bubble = theme.button(ctx, (isMine ? "[ВЫ]: " : "[" + displayName + "]: ") + body, isMine);
                    bubble.setGravity(Gravity.LEFT);
                    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    blp.bottomMargin = theme.dp(ctx, 5);
                    bubble.setLayoutParams(blp);
                    messagesBox.addView(bubble);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Exception ignored) {
                }
            }
        }

        scroll.addView(messagesBox);
        container.addView(scroll);

        LinearLayout replyBar = new LinearLayout(ctx);
        replyBar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rblp.topMargin = theme.dp(ctx, 6);
        replyBar.setLayoutParams(rblp);

        final EditText input = new EditText(ctx);
        input.setHint("Ответить...");
        input.setTextColor(theme.fgColor);
        input.setHintTextColor(theme.fgColor);
        input.setBackgroundDrawable(theme.card(ctx, false));
        input.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8));
        input.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView sendBtn = theme.button(ctx, "ОТПР.", true);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sblp.leftMargin = theme.dp(ctx, 6);
        sendBtn.setLayoutParams(sblp);
        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String txt = input.getText().toString().trim();
                if (!txt.isEmpty()) {
                    try {
                        SmsManager.getDefault().sendTextMessage(contact, null, txt, null, null);
                        Toast.makeText(ctx, "Отправлено!", Toast.LENGTH_SHORT).show();
                        renderSmsChat(container, contact);
                    } catch (Exception e) {
                        Toast.makeText(ctx, "Ошибка: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });

        replyBar.addView(input);
        replyBar.addView(sendBtn);
        container.addView(replyBar);
    }

    private void showComposeSmsDialog(String presetPhone, final Runnable onSent) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(theme.dp(ctx, 14), theme.dp(ctx, 8), theme.dp(ctx, 14), theme.dp(ctx, 8));

        final EditText phone = new EditText(ctx);
        phone.setHint("Номер телефона");
        phone.setText(presetPhone);
        phone.setInputType(InputType.TYPE_CLASS_PHONE);

        TextView pickBtn = theme.button(ctx, "+ ИЗ КОНТАКТОВ", false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.bottomMargin = theme.dp(ctx, 6);
        pickBtn.setLayoutParams(plp);
        pickBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showContactPickerDialog(new ContactPickListener() {
                    @Override
                    public void onContactPicked(String name, String selectedPhone) {
                        phone.setText(selectedPhone);
                    }
                });
            }
        });

        final EditText msg = new EditText(ctx);
        msg.setHint("Текст сообщения...");

        box.addView(pickBtn);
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
                            try {
                                SmsManager.getDefault().sendTextMessage(p, null, t, null, null);
                                Toast.makeText(ctx, "SMS отправлено!", Toast.LENGTH_SHORT).show();
                                if (onSent != null) onSent.run();
                            } catch (Exception e) {
                                Toast.makeText(ctx, "Ошибка: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                            }
                        }
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    // 2. КАМЕРА С АВТОПОВОРОТОМ СНИМКА НА 90° И ЗАЩИТОЙ ОТ OOM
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
            public void surfaceChanged(SurfaceHolder h, int f, int w, int height) {
            }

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
                                File dir = new File(Environment.getExternalStoragePublicDirectory(
                                        Environment.DIRECTORY_DCIM), "PapihaOS");
                                if (!dir.exists()) dir.mkdirs();
                                File photo = new File(dir, "NANO_" + System.currentTimeMillis() + ".jpg");

                                boolean savedRotated = false;
                                try {
                                    BitmapFactory.Options opts = new BitmapFactory.Options();
                                    opts.inPreferredConfig = Bitmap.Config.RGB_565;
                                    opts.inPurgeable = true;
                                    opts.inInputShareable = true;
                                    Bitmap raw = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                                    if (raw != null) {
                                        Matrix m = new Matrix();
                                        m.postRotate(90);
                                        Bitmap rotated = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), m, true);
                                        FileOutputStream fos = new FileOutputStream(photo);
                                        rotated.compress(Bitmap.CompressFormat.JPEG, 90, fos);
                                        fos.close();
                                        if (rotated != raw) raw.recycle();
                                        rotated.recycle();
                                        savedRotated = true;
                                    }
                                } catch (OutOfMemoryError oom) {
                                    System.gc();
                                }

                                if (!savedRotated) {
                                    FileOutputStream fos = new FileOutputStream(photo);
                                    fos.write(data);
                                    fos.close();
                                }
                                Toast.makeText(ctx, "Сохранено: " + photo.getName(), Toast.LENGTH_SHORT).show();
                            } catch (Exception e) {
                                Toast.makeText(ctx, "Ошибка: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                            }
                            try {
                                camera.startPreview();
                            } catch (Exception ignored) {
                            }
                        }
                    });
                }
            }
        });

        layout.addView(surface);
        layout.addView(snapBtn);
        return layout;
    }

    // 3. ПОЛНОЭКРАННАЯ ГАЛЕРЕЯ С ЗАЩИТОЙ ОТ OOM
    public View buildGalleryView(final Runnable onBack) {
        final LinearLayout layout = createHeader("ГАЛЕРЕЯ NANO", onBack);
        final LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        layout.addView(body);

        renderGalleryList(body);
        return layout;
    }

    private void renderGalleryList(final LinearLayout body) {
        clearActiveImage();
        body.removeAllViews();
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
            empty.setText("Изображения на SD-карте не найдены.\nСделайте снимок в Камере Nano!");
            empty.setTextColor(theme.fgColor);
            list.addView(empty);
        } else {
            for (final File img : images) {
                TextView row = theme.button(ctx, "[ФОТО] " + img.getName(), false);
                row.setGravity(Gravity.LEFT);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = theme.dp(ctx, 6);
                row.setLayoutParams(lp);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        renderFullScreenImage(body, img);
                    }
                });
                list.addView(row);
            }
        }

        scroll.addView(list);
        body.addView(scroll);
    }

    public View buildSingleImageViewer(File img, final Runnable onClose) {
        LinearLayout layout = createHeader(img.getName(), onClose);
        Bitmap bmp = loadOrientedBitmap(img);
        if (bmp != null) {
            activeBitmap = bmp;
            ImageView iv = new ImageView(ctx);
            iv.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(activeBitmap);
            activeImageView = iv;
            layout.addView(iv);
        } else {
            TextView err = new TextView(ctx);
            err.setText("Не удалось загрузить изображение (повреждён файл или мало памяти).");
            err.setTextColor(theme.fgColor);
            err.setGravity(Gravity.CENTER);
            err.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            layout.addView(err);
        }
        return layout;
    }

    private void renderFullScreenImage(final LinearLayout body, final File img) {
        clearActiveImage();
        body.removeAllViews();

        TextView backList = theme.button(ctx, "← К СПИСКУ ФОТО (" + img.getName() + ")", false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.bottomMargin = theme.dp(ctx, 6);
        backList.setLayoutParams(blp);
        backList.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                renderGalleryList(body);
            }
        });

        body.addView(backList);

        Bitmap bmp = loadOrientedBitmap(img);
        if (bmp != null) {
            activeBitmap = bmp;
            ImageView iv = new ImageView(ctx);
            iv.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(activeBitmap);
            activeImageView = iv;
            body.addView(iv);
        } else {
            TextView err = new TextView(ctx);
            err.setText("Не удалось загрузить изображение (мало ОЗУ).");
            err.setTextColor(theme.fgColor);
            err.setGravity(Gravity.CENTER);
            err.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            body.addView(err);
        }
    }

    private Bitmap loadOrientedBitmap(File img) {
        if (img == null || !img.exists()) return null;
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int targetW = Math.max(240, dm.widthPixels);
        int targetH = Math.max(320, dm.heightPixels);

        BitmapFactory.Options boundsOpts = new BitmapFactory.Options();
        boundsOpts.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(img.getAbsolutePath(), boundsOpts);

        int rawW = boundsOpts.outWidth;
        int rawH = boundsOpts.outHeight;
        if (rawW <= 0 || rawH <= 0) return null;

        int sampleSize = 1;
        while ((rawW / sampleSize) > targetW * 1.5 || (rawH / sampleSize) > targetH * 1.5) {
            sampleSize *= 2;
        }
        if (sampleSize < 1) sampleSize = 1;

        Bitmap bmp = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sampleSize;
                opts.inPreferredConfig = Bitmap.Config.RGB_565;
                opts.inPurgeable = true;
                opts.inInputShareable = true;
                bmp = BitmapFactory.decodeFile(img.getAbsolutePath(), opts);
                if (bmp != null) break;
            } catch (OutOfMemoryError oom) {
                System.gc();
                sampleSize *= 2;
            } catch (Exception e) {
                break;
            }
        }
        if (bmp == null) return null;

        try {
            ExifInterface exif = new ExifInterface(img.getAbsolutePath());
            int orient = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int deg = 0;
            if (orient == ExifInterface.ORIENTATION_ROTATE_90) deg = 90;
            else if (orient == ExifInterface.ORIENTATION_ROTATE_180) deg = 180;
            else if (orient == ExifInterface.ORIENTATION_ROTATE_270) deg = 270;
            if (deg != 0) {
                Matrix m = new Matrix();
                m.postRotate(deg);
                Bitmap rot = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                if (rot != bmp) bmp.recycle();
                return rot;
            }
        } catch (OutOfMemoryError oom) {
            System.gc();
            return bmp;
        } catch (Exception ignored) {
        }
        return bmp;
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

    // 4. ВСТРОЕННЫЙ ДИКТОФОН
    public View buildRecorderView(final Runnable onBack) {
        LinearLayout layout = createHeader("ДИКТОФОН NANO", onBack);

        final TextView statusTv = new TextView(ctx);
        statusTv.setText("Готов к записи (/sdcard/PapihaOS/Records/)");
        statusTv.setTextColor(theme.fgColor);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusTv.setPadding(0, 0, 0, theme.dp(ctx, 8));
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
                File[] files = dir.exists() ? dir.listFiles() : null;
                if (files == null || files.length == 0) {
                    TextView empty = new TextView(ctx);
                    empty.setText("Записей пока нет.");
                    empty.setTextColor(theme.fgColor);
                    list.addView(empty);
                    return;
                }
                for (final File f : files) {
                    if (!f.isFile()) continue;
                    TextView row = theme.button(ctx, "▶ " + f.getName() + " (" + (f.length() / 1024) + " КБ)", false);
                    row.setGravity(Gravity.LEFT);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = theme.dp(ctx, 6);
                    row.setLayoutParams(lp);
                    row.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            playRecordFile(f, statusTv);
                        }
                    });
                    list.addView(row);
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
                        recBtn.setText("■ ОСТАНОВИТЬ И СОХРАНИТЬ");
                        statusTv.setText("Идёт запись: " + out.getName() + "...");
                    } catch (Exception e) {
                        statusTv.setText("Ошибка микрофона: " + e.getMessage());
                    }
                } else {
                    try {
                        activeRecorder.stop();
                        activeRecorder.release();
                    } catch (Exception ignored) {
                    }
                    activeRecorder = null;
                    isRecording = false;
                    recBtn.setText("● НАЧАТЬ ЗАПИСЬ");
                    statusTv.setText("Запись сохранена!");
                    refreshRecords.run();
                }
            }
        });

        refreshRecords.run();
        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    private void playRecordFile(File f, TextView statusTv) {
        try {
            if (activeAudioPlayer != null) {
                activeAudioPlayer.stop();
                activeAudioPlayer.release();
            }
            activeAudioPlayer = new MediaPlayer();
            activeAudioPlayer.setDataSource(f.getAbsolutePath());
            activeAudioPlayer.prepare();
            activeAudioPlayer.start();
            statusTv.setText("Воспроизведение: " + f.getName());
        } catch (Exception e) {
            statusTv.setText("Ошибка воспроизведения: " + e.getMessage());
        }
    }

    // 5. ЖИВОЙ WI-FI МЕНЕДЖЕР С BROADCAST RECEIVER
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

        TextView scanBtn = theme.button(ctx, "↻ ОБНОВИТЬ СПИСОК СЕТЕЙ", false);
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
                    TextView off = new TextView(ctx);
                    off.setText("Включите Wi-Fi для поиска точек доступа.");
                    off.setTextColor(theme.fgColor);
                    list.addView(off);
                    return;
                }

                WifiInfo info = wifi.getConnectionInfo();
                String currentSsid = (info != null && info.getSSID() != null) ? info.getSSID().replace("\"", "") : "";
                if (!currentSsid.isEmpty() && !currentSsid.equals("<unknown ssid>")) {
                    TextView conn = new TextView(ctx);
                    conn.setText("Подключено: " + currentSsid);
                    conn.setTextColor(theme.fgColor);
                    conn.setTypeface(Typeface.DEFAULT_BOLD);
                    conn.setPadding(0, 0, 0, theme.dp(ctx, 6));
                    list.addView(conn);
                }

                List<ScanResult> results = wifi.getScanResults();
                if (results == null || results.isEmpty()) {
                    TextView tv = new TextView(ctx);
                    tv.setText("Сканирование эфира... Нажмите «Обновить» через 2 сек.");
                    tv.setTextColor(theme.fgColor);
                    list.addView(tv);
                    return;
                }

                for (final ScanResult sr : results) {
                    if (sr.SSID == null || sr.SSID.trim().isEmpty()) continue;
                    TextView item = theme.button(ctx, "[W] " + sr.SSID + " (" + sr.level + " dBm)", false);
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
                    Toast.makeText(ctx, "Поиск Wi-Fi сетей...", Toast.LENGTH_SHORT).show();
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

    // 6. BLUETOOTH МЕНЕДЖЕР (ANDROID 2.3.5 FIX)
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

        final TextView scanBtn = theme.button(ctx, "ПОИСК УСТРОЙСТВ РЯДОМ", false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = theme.dp(ctx, 6);
        scanBtn.setLayoutParams(slp);
        layout.addView(scanBtn);

        final TextView btStatus = new TextView(ctx);
        btStatus.setTextColor(theme.fgColor);
        btStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btStatus.setPadding(0, 0, 0, theme.dp(ctx, 6));
        layout.addView(btStatus);

        ScrollView scroll = new ScrollView(ctx);
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        final Runnable loadPairedAndStartDiscovery = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                if (bt == null || !bt.isEnabled()) {
                    btStatus.setText("Bluetooth выключен.");
                    return;
                }
                Set<BluetoothDevice> paired = bt.getBondedDevices();
                if (paired != null && !paired.isEmpty()) {
                    TextView hdr = new TextView(ctx);
                    hdr.setText("Сопряжённые устройства:");
                    hdr.setTextColor(theme.fgColor);
                    hdr.setTypeface(Typeface.DEFAULT_BOLD);
                    list.addView(hdr);

                    for (BluetoothDevice d : paired) {
                        String n = d.getName() != null ? d.getName() : d.getAddress();
                        TextView row = theme.button(ctx, "★ " + n + " (" + d.getAddress() + ")", false);
                        row.setGravity(Gravity.LEFT);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        lp.bottomMargin = theme.dp(ctx, 5);
                        row.setLayoutParams(lp);
                        list.addView(row);
                    }
                }

                try {
                    if (bt.isDiscovering()) bt.cancelDiscovery();
                    boolean started = bt.startDiscovery();
                    btStatus.setText(started ? "... Идёт поиск устройств рядом..." : "Не удалось запустить поиск (проверьте BLUETOOTH_ADMIN).");
                } catch (Exception e) {
                    btStatus.setText("Ошибка поиска BT: " + e.getMessage());
                }
            }
        };

        scanBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadPairedAndStartDiscovery.run();
            }
        });

        activeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                    BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    if (dev != null) {
                        String name = dev.getName() != null ? dev.getName() : "Устройство";
                        TextView row = theme.button(ctx, "[BT] " + name + " (" + dev.getAddress() + ")", false);
                        row.setGravity(Gravity.LEFT);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        lp.bottomMargin = theme.dp(ctx, 5);
                        row.setLayoutParams(lp);
                        list.addView(row);
                    }
                } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                    btStatus.setText("Поиск завершён.");
                } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                    int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                    if (state == BluetoothAdapter.STATE_ON) {
                        toggleBtn.setText("BLUETOOTH: ВКЛЮЧЁН");
                        handler.postDelayed(loadPairedAndStartDiscovery, 1000);
                    } else if (state == BluetoothAdapter.STATE_OFF) {
                        toggleBtn.setText("BLUETOOTH: ВЫКЛЮЧЕН");
                        list.removeAllViews();
                        btStatus.setText("Bluetooth выключен.");
                    }
                }
            }
        };

        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        ctx.registerReceiver(activeReceiver, filter);

        toggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt != null) {
                    if (bt.isEnabled()) {
                        bt.disable();
                        toggleBtn.setText("BLUETOOTH: ВЫКЛЮЧАЕТСЯ...");
                    } else {
                        bt.enable();
                        toggleBtn.setText("BLUETOOTH: ВКЛЮЧАЕТСЯ...");
                    }
                }
            }
        });

        if (bt != null && bt.isEnabled()) {
            loadPairedAndStartDiscovery.run();
        } else {
            btStatus.setText("Нажмите кнопку выше, чтобы включить Bluetooth.");
        }

        scroll.addView(list);
        layout.addView(scroll);
        return layout;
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
                                if (onResetNano != null) onResetNano.run();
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
                                    try {
                                        ctx.startActivity(new Intent(Settings.ACTION_PRIVACY_SETTINGS));
                                    } catch (Exception ignored) {
                                    }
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