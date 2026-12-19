package com.papihaos.nano;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentProviderOperation;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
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
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class NanoBuiltInApps {

    public interface ContactPickListener {
        void onContactPicked(String name, String phone);
    }

    private static class ContactEntry {
        long rawContactId;
        String name;
        String phone;

        ContactEntry(long rawContactId, String name, String phone) {
            this.rawContactId = rawContactId;
            this.name = name;
            this.phone = phone;
        }
    }

    // =========================================================================
    // ВСТРОЕННАЯ КРУПНАЯ КЛАВИАТУРА (4x8 RU / 4x7 EN / 4x8 SYM / PHONE)
    // =========================================================================
    public static class NanoKeyboard {
        public static final int MODE_RU = 0;
        public static final int MODE_EN = 1;
        public static final int MODE_SYM = 2;
        public static final int MODE_PHONE = 3;

        private static final int SHIFT_OFF = 0;
        private static final int SHIFT_ONCE = 1;
        private static final int SHIFT_CAPS = 2;

        private static final int KEY_HEIGHT_DP = 41;
        private static final int PHONE_HEIGHT_DP = 40;
        private static final int ROW_GAP_DP = 3;

        private static final Locale RU_LOCALE = new Locale("ru");

        private static final String[] RU_ROW1 = {"й", "ц", "у", "к", "е", "н", "г", "ш"};
        private static final String[] RU_ROW2 = {"щ", "з", "х", "ф", "ы", "в", "а", "п"};
        private static final String[] RU_ROW3 = {"р", "о", "л", "д", "ж", "э", "я", "ч"};
        private static final String[] RU_ROW4 = {"с", "м", "и", "т", "ь", "б", "ю"};

        private static final String[] EN_ROW1 = {"q", "w", "e", "r", "t", "y", "u"};
        private static final String[] EN_ROW2 = {"i", "o", "p", "a", "s", "d", "f"};
        private static final String[] EN_ROW3 = {"g", "h", "j", "k", "l", "z", "x"};
        private static final String[] EN_ROW4 = {"c", "v", "b", "n", "m"};

        private static final String[] SYM_ROW1 = {"1", "2", "3", "4", "5", "6", "7", "8"};
        private static final String[] SYM_ROW2 = {"9", "0", "@", "#", "$", "%", "&", "-"};
        private static final String[] SYM_ROW3 = {"+", "(", ")", "_", "!", "?", ":", ";"};
        private static final String[] SYM_ROW4 = {"\"", "'", "/", "*", "=", "ё", "ъ"};

        private final Context ctx;
        private final NanoTheme theme;
        private final LinearLayout container;

        private EditText target;
        private int mode = MODE_RU;
        private int lastTextLang = MODE_RU;
        private int shiftState = SHIFT_OFF;
        private Runnable onOkListener;

        public NanoKeyboard(Context ctx, NanoTheme theme) {
            this.ctx = ctx;
            this.theme = theme;
            this.container = new LinearLayout(ctx);
            this.container.setOrientation(LinearLayout.VERTICAL);
            this.container.setBackgroundColor(theme.bgColor);
            this.container.setPadding(theme.dp(ctx, 2), theme.dp(ctx, 4), theme.dp(ctx, 2), theme.dp(ctx, 3));
            renderKeys();
        }

        public View getView() {
            return container;
        }

        public void setOnOkListener(Runnable listener) {
            this.onOkListener = listener;
        }

        public void setMode(int newMode) {
            this.mode = newMode;
            if (newMode == MODE_RU || newMode == MODE_EN) {
                this.lastTextLang = newMode;
            }
            renderKeys();
        }

        public void attachTarget(EditText field, int desiredMode) {
            this.target = field;
            if (field != null) {
                field.requestFocus();
                hideStockKeyboard(ctx, field);
                int len = field.getText() != null ? field.getText().length() : 0;
                try {
                    field.setSelection(len);
                } catch (Exception ignored) {
                }
            }
            if (this.mode != desiredMode) {
                setMode(desiredMode);
            }
        }

        public void show() {
            container.setVisibility(View.VISIBLE);
            if (target != null) {
                hideStockKeyboard(ctx, target);
            }
        }

        public void hide() {
            container.setVisibility(View.GONE);
        }

        public boolean isVisible() {
            return container.getVisibility() == View.VISIBLE;
        }

        private GradientDrawable keyBg(boolean filled) {
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(theme.dp(ctx, 4));
            if (filled) {
                gd.setColor(theme.fgColor);
            } else {
                gd.setColor(theme.bgColor);
                gd.setStroke(Math.max(1, theme.dp(ctx, 1)), theme.fgColor);
            }
            return gd;
        }

        private TextView makeKey(String label, float weight, int heightDp, boolean filled, int textSp) {
            TextView tv = new TextView(ctx);
            tv.setText(label);
            tv.setTextColor(filled ? theme.bgColor : theme.fgColor);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, 0, 0, 0);
            tv.setSingleLine(true);
            tv.setBackgroundDrawable(keyBg(filled));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, theme.dp(ctx, heightDp), weight);
            int m = Math.max(1, theme.dp(ctx, 1));
            lp.leftMargin = m;
            lp.rightMargin = m;
            tv.setLayoutParams(lp);
            return tv;
        }

        private LinearLayout makeRow(int bottomMarginDp) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = theme.dp(ctx, bottomMarginDp);
            row.setLayoutParams(lp);
            return row;
        }

        private TextView makeShiftKey(float weight, int rowH) {
            boolean shiftActive = (shiftState != SHIFT_OFF);
            String shiftTxt = (shiftState == SHIFT_CAPS) ? "^^" : "^";
            TextView shiftBtn = makeKey(shiftTxt, weight, rowH, shiftActive, 14);
            shiftBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    shiftState = (shiftState == SHIFT_OFF) ? SHIFT_ONCE : SHIFT_OFF;
                    renderKeys();
                }
            });
            shiftBtn.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    shiftState = (shiftState == SHIFT_CAPS) ? SHIFT_OFF : SHIFT_CAPS;
                    renderKeys();
                    return true;
                }
            });
            return shiftBtn;
        }

        private TextView makeOkKey(float weight, int rowH) {
            TextView okBtn = makeKey("ОК", weight, rowH, true, 12);
            okBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (onOkListener != null) {
                        onOkListener.run();
                    } else {
                        hide();
                    }
                }
            });
            return okBtn;
        }

        private TextView makeDotWithCommaLongPress(float weight, int rowH) {
            TextView dotBtn = makeKey(".", weight, rowH, false, 15);
            dotBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertText(".");
                }
            });
            dotBtn.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    insertText(",");
                    return true;
                }
            });
            return dotBtn;
        }

        private void renderKeys() {
            container.removeAllViews();

            View topLine = new View(ctx);
            topLine.setBackgroundColor(theme.fgColor);
            LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, theme.dp(ctx, 1)));
            lineLp.bottomMargin = theme.dp(ctx, 4);
            topLine.setLayoutParams(lineLp);
            container.addView(topLine);

            if (mode == MODE_PHONE) {
                renderPhonePad();
            } else if (mode == MODE_SYM) {
                renderSymLayout();
            } else if (mode == MODE_EN) {
                renderEnLayout();
            } else {
                renderRuLayout();
            }
        }

        private void renderRuLayout() {
            LinearLayout r1 = makeRow(ROW_GAP_DP);
            for (String ch : RU_ROW1) r1.addView(makeLetterKey(ch, KEY_HEIGHT_DP));
            container.addView(r1);

            LinearLayout r2 = makeRow(ROW_GAP_DP);
            for (String ch : RU_ROW2) r2.addView(makeLetterKey(ch, KEY_HEIGHT_DP));
            container.addView(r2);

            LinearLayout r3 = makeRow(ROW_GAP_DP);
            for (String ch : RU_ROW3) r3.addView(makeLetterKey(ch, KEY_HEIGHT_DP));
            container.addView(r3);

            LinearLayout r4 = makeRow(ROW_GAP_DP);
            for (String ch : RU_ROW4) r4.addView(makeLetterKey(ch, KEY_HEIGHT_DP));
            r4.addView(makeBackspaceKey(1f, KEY_HEIGHT_DP));
            container.addView(r4);

            LinearLayout r5 = makeRow(0);
            r5.addView(makeShiftKey(1.0f, KEY_HEIGHT_DP));

            TextView symBtn = makeKey("123", 1.15f, KEY_HEIGHT_DP, false, 11);
            symBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mode = MODE_SYM;
                    renderKeys();
                }
            });
            r5.addView(symBtn);

            TextView langBtn = makeKey("RU", 1.0f, KEY_HEIGHT_DP, false, 11);
            langBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mode = MODE_EN;
                    lastTextLang = MODE_EN;
                    renderKeys();
                }
            });
            r5.addView(langBtn);

            TextView spaceBtn = makeKey("ПРОБЕЛ", 2.6f, KEY_HEIGHT_DP, false, 10);
            spaceBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertText(" ");
                }
            });
            r5.addView(spaceBtn);

            // Запятая доступна по долгому тапу на точку и напрямую в 123
            r5.addView(makeDotWithCommaLongPress(0.85f, KEY_HEIGHT_DP));
            r5.addView(makeOkKey(1.25f, KEY_HEIGHT_DP));
            container.addView(r5);
        }

        private void renderEnLayout() {
            LinearLayout r1 = makeRow(ROW_GAP_DP);
            for (String ch : EN_ROW1) r1.addView(makeLetterKey(ch, KEY_HEIGHT_DP));
            container.addView(r1);

            LinearLayout r2 = makeRow(ROW_GAP_DP);
            for (String ch : EN_ROW2) r2.addView(makeLetterKey(ch, KEY_HEIGHT_DP));
            container.addView(r2);

            LinearLayout r3 = makeRow(ROW_GAP_DP);
            for (String ch : EN_ROW3) r3.addView(makeLetterKey(ch, KEY_HEIGHT_DP));
            container.addView(r3);

            LinearLayout r4 = makeRow(ROW_GAP_DP);
            for (String ch : EN_ROW4) r4.addView(makeLetterKey(ch, KEY_HEIGHT_DP));
            TextView commaBtn = makeKey(",", 1f, KEY_HEIGHT_DP, false, 15);
            commaBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertText(",");
                }
            });
            r4.addView(commaBtn);
            r4.addView(makeBackspaceKey(1f, KEY_HEIGHT_DP));
            container.addView(r4);

            LinearLayout r5 = makeRow(0);
            r5.addView(makeShiftKey(1.0f, KEY_HEIGHT_DP));

            TextView symBtn = makeKey("123", 1.15f, KEY_HEIGHT_DP, false, 11);
            symBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mode = MODE_SYM;
                    renderKeys();
                }
            });
            r5.addView(symBtn);

            TextView langBtn = makeKey("EN", 1.0f, KEY_HEIGHT_DP, false, 11);
            langBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mode = MODE_RU;
                    lastTextLang = MODE_RU;
                    renderKeys();
                }
            });
            r5.addView(langBtn);

            TextView spaceBtn = makeKey("SPACE", 2.6f, KEY_HEIGHT_DP, false, 10);
            spaceBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertText(" ");
                }
            });
            r5.addView(spaceBtn);

            r5.addView(makeDotWithCommaLongPress(0.85f, KEY_HEIGHT_DP));
            r5.addView(makeOkKey(1.25f, KEY_HEIGHT_DP));
            container.addView(r5);
        }

        private void renderSymLayout() {
            LinearLayout r1 = makeRow(ROW_GAP_DP);
            for (String s : SYM_ROW1) r1.addView(makeSymKey(s));
            container.addView(r1);

            LinearLayout r2 = makeRow(ROW_GAP_DP);
            for (String s : SYM_ROW2) r2.addView(makeSymKey(s));
            container.addView(r2);

            LinearLayout r3 = makeRow(ROW_GAP_DP);
            for (String s : SYM_ROW3) r3.addView(makeSymKey(s));
            container.addView(r3);

            LinearLayout r4 = makeRow(ROW_GAP_DP);
            for (String s : SYM_ROW4) r4.addView(makeSymKey(s));
            r4.addView(makeBackspaceKey(1f, KEY_HEIGHT_DP));
            container.addView(r4);

            LinearLayout r5 = makeRow(0);
            r5.addView(makeShiftKey(0.9f, KEY_HEIGHT_DP));

            TextView abcBtn = makeKey(lastTextLang == MODE_RU ? "АБВ" : "ABC", 1.2f, KEY_HEIGHT_DP, false, 11);
            abcBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mode = lastTextLang;
                    renderKeys();
                }
            });
            r5.addView(abcBtn);

            TextView commaBtn = makeKey(",", 0.8f, KEY_HEIGHT_DP, false, 15);
            commaBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertText(",");
                }
            });
            r5.addView(commaBtn);

            TextView spaceBtn = makeKey(lastTextLang == MODE_RU ? "ПРОБЕЛ" : "SPACE", 2.2f, KEY_HEIGHT_DP, false, 10);
            spaceBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertText(" ");
                }
            });
            r5.addView(spaceBtn);

            TextView dotBtn = makeKey(".", 0.8f, KEY_HEIGHT_DP, false, 15);
            dotBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertText(".");
                }
            });
            r5.addView(dotBtn);

            r5.addView(makeOkKey(1.2f, KEY_HEIGHT_DP));
            container.addView(r5);
        }

        private TextView makeSymKey(final String s) {
            final boolean isRuSpecial = "ё".equals(s) || "ъ".equals(s);
            final String out = (isRuSpecial && shiftState != SHIFT_OFF) ? s.toUpperCase(RU_LOCALE) : s;
            TextView k = makeKey(out, 1f, KEY_HEIGHT_DP, false, 15);
            k.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertText(out);
                    if (isRuSpecial && shiftState == SHIFT_ONCE) {
                        shiftState = SHIFT_OFF;
                        renderKeys();
                    }
                }
            });
            return k;
        }

        private void renderPhonePad() {
            String[][] rows = {
                    {"1", "2", "3"},
                    {"4", "5", "6"},
                    {"7", "8", "9"},
                    {"+", "0", "*"}
            };

            for (String[] rowArr : rows) {
                LinearLayout row = makeRow(ROW_GAP_DP);
                for (final String d : rowArr) {
                    TextView k = makeKey(d, 1f, PHONE_HEIGHT_DP, false, 18);
                    k.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            insertText(d);
                        }
                    });
                    row.addView(k);
                }
                container.addView(row);
            }

            LinearLayout lastRow = makeRow(0);
            TextView hashBtn = makeKey("#", 1f, PHONE_HEIGHT_DP, false, 18);
            hashBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertText("#");
                }
            });
            lastRow.addView(hashBtn);
            lastRow.addView(makeBackspaceKey(1f, PHONE_HEIGHT_DP));
            lastRow.addView(makeOkKey(1f, PHONE_HEIGHT_DP));
            container.addView(lastRow);
        }

        private TextView makeLetterKey(final String baseLower, int rowH) {
            final boolean isUpper = (shiftState != SHIFT_OFF);
            final String display = isUpper ? baseLower.toUpperCase(RU_LOCALE) : baseLower;
            TextView tv = makeKey(display, 1f, rowH, false, 15);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertText(display);
                    if (shiftState == SHIFT_ONCE) {
                        shiftState = SHIFT_OFF;
                        renderKeys();
                    }
                }
            });

            // Долгий тап по "е" -> "ё", по "ь" -> "ъ"
            if (mode == MODE_RU && ("е".equals(baseLower) || "ь".equals(baseLower))) {
                tv.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        String alt = "е".equals(baseLower) ? "ё" : "ъ";
                        if (shiftState != SHIFT_OFF) {
                            alt = alt.toUpperCase(RU_LOCALE);
                        }
                        insertText(alt);
                        if (shiftState == SHIFT_ONCE) {
                            shiftState = SHIFT_OFF;
                            renderKeys();
                        }
                        return true;
                    }
                });
            }
            return tv;
        }

        private TextView makeBackspaceKey(float weight, int rowH) {
            TextView delBtn = makeKey("<X", weight, rowH, false, 12);
            delBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    deleteChar();
                }
            });
            delBtn.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    if (target != null) {
                        Editable ed = ensureEditable(target);
                        ed.clear();
                    }
                    return true;
                }
            });
            return delBtn;
        }

        private Editable ensureEditable(EditText et) {
            Editable ed = et.getText();
            if (ed == null) {
                et.setText("", TextView.BufferType.EDITABLE);
                ed = et.getText();
            }
            return ed;
        }

        private void insertText(String txt) {
            if (target == null || txt == null) return;
            Editable ed = ensureEditable(target);
            int start = target.getSelectionStart();
            int end = target.getSelectionEnd();
            int len = ed.length();
            if (start < 0) start = len;
            if (end < 0) end = len;
            int min = Math.max(0, Math.min(start, end));
            int max = Math.min(len, Math.max(start, end));
            ed.replace(min, max, txt);
            int newPos = min + txt.length();
            try {
                target.setSelection(Math.min(newPos, ed.length()));
            } catch (Exception ignored) {
            }
        }

        private void deleteChar() {
            if (target == null) return;
            Editable ed = ensureEditable(target);
            int len = ed.length();
            if (len == 0) return;
            int start = target.getSelectionStart();
            int end = target.getSelectionEnd();
            if (start < 0) start = len;
            if (end < 0) end = len;
            int min = Math.max(0, Math.min(start, end));
            int max = Math.min(len, Math.max(start, end));
            if (min != max) {
                ed.delete(min, max);
            } else if (min > 0) {
                ed.delete(min - 1, min);
            }
        }
    }

    public static void hideStockKeyboard(Context ctx, View v) {
        if (ctx == null || v == null) return;
        try {
            InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
            }
        } catch (Exception ignored) {
        }
    }

    // Полностью глушит системную клавиатуру на EditText и передаёт нажатия нашей NanoKeyboard
    public static void suppressStockKeyboard(final Context ctx,
                                             final EditText et,
                                             String initialText,
                                             boolean multiLine,
                                             boolean isPassword,
                                             final Runnable onActivate) {
        et.setInputType(InputType.TYPE_NULL);
        if (multiLine) {
            et.setSingleLine(false);
            et.setHorizontallyScrolling(false);
            et.setMaxLines(3);
        } else {
            et.setSingleLine(true);
        }
        et.setText(initialText != null ? initialText : "", TextView.BufferType.EDITABLE);
        if (isPassword) {
            et.setTransformationMethod(PasswordTransformationMethod.getInstance());
        }
        et.setCursorVisible(true);
        et.setFocusable(true);
        et.setFocusableInTouchMode(true);
        et.setLongClickable(false);

        et.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    hideStockKeyboard(ctx, v);
                }
            }
        });

        et.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    et.requestFocus();
                    hideStockKeyboard(ctx, et);
                    int len = et.getText() != null ? et.getText().length() : 0;
                    try {
                        et.setSelection(len);
                    } catch (Exception ignored) {
                    }
                    if (onActivate != null) {
                        onActivate.run();
                    }
                }
                return true;
            }
        });
    }

    private final Context ctx;
    private final NanoTheme theme;
    private Camera activeCamera;
    private BroadcastReceiver activeReceiver;
    private MediaRecorder activeRecorder;
    private MediaPlayer activeAudioPlayer;
    private ImageView activeImageView;
    private Bitmap activeBitmap;
    private NanoKeyboard activeInlineKeyboard;
    private Dialog activeInputDialog;
    private boolean isRecording = false;
    private final Handler handler = new Handler();
    private final Map<String, String> contactNameCache = new HashMap<String, String>();

    public NanoBuiltInApps(Context ctx, NanoTheme theme) {
        this.ctx = ctx;
        this.theme = theme;
    }

    public boolean hideKeyboardIfVisible() {
        if (activeInlineKeyboard != null && activeInlineKeyboard.isVisible()) {
            activeInlineKeyboard.hide();
            return true;
        }
        return false;
    }

    private int getHintColor() {
        return Color.argb(145, Color.red(theme.fgColor), Color.green(theme.fgColor), Color.blue(theme.fgColor));
    }

    private Dialog createFullscreenNanoDialog() {
        if (activeInputDialog != null) {
            try {
                if (activeInputDialog.isShowing()) activeInputDialog.dismiss();
            } catch (Exception ignored) {
            }
            activeInputDialog = null;
        }
        final Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(theme.bgColor));
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                if (activeInputDialog == dialog) {
                    activeInputDialog = null;
                }
            }
        });
        activeInputDialog = dialog;
        return dialog;
    }

    private void showFullscreenNanoDialog(Dialog dialog, View content) {
        dialog.setContentView(content);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.show();
    }

    private LinearLayout createDialogHeader(String titleText, final Dialog dialog) {
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 6));

        TextView closeBtn = theme.button(ctx, "< ОТМЕНА", false);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        closeBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 6), theme.dp(ctx, 8), theme.dp(ctx, 6));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        TextView title = new TextView(ctx);
        title.setText(titleText);
        title.setTextColor(theme.fgColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = theme.dp(ctx, 8);
        title.setLayoutParams(tlp);

        top.addView(closeBtn);
        top.addView(title);
        return top;
    }

    private EditText makeStyledInput(String hintText) {
        EditText et = new EditText(ctx);
        et.setHint(hintText);
        et.setTextColor(theme.fgColor);
        et.setHintTextColor(getHintColor());
        et.setBackgroundDrawable(theme.card(ctx, false));
        et.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8), theme.dp(ctx, 8));
        return et;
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
        activeInlineKeyboard = null;
        if (activeInputDialog != null) {
            try {
                if (activeInputDialog.isShowing()) activeInputDialog.dismiss();
            } catch (Exception ignored) {
            }
            activeInputDialog = null;
        }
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

    private List<ContactEntry> loadAllContacts() {
        List<ContactEntry> result = new ArrayList<ContactEntry>();
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER,
                            ContactsContract.CommonDataKinds.Phone.RAW_CONTACT_ID
                    },
                    null,
                    null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            );
            if (c != null) {
                List<String> seenKeys = new ArrayList<String>();
                while (c.moveToNext() && result.size() < 400) {
                    String name = c.getString(0);
                    String phone = c.getString(1);
                    long rawId = c.getLong(2);
                    if (phone == null || phone.trim().isEmpty()) continue;
                    String cleanPhone = phone.trim();
                    String cleanName = (name == null || name.trim().isEmpty()) ? cleanPhone : name.trim();
                    String dedupKey = cleanName.toLowerCase() + "|" + cleanPhone;
                    if (!seenKeys.contains(dedupKey)) {
                        seenKeys.add(dedupKey);
                        result.add(new ContactEntry(rawId, cleanName, cleanPhone));
                    }
                }
            }
        } catch (SecurityException se) {
            Toast.makeText(ctx, "Нет доступа к контактам (проверьте READ_CONTACTS)", Toast.LENGTH_SHORT).show();
        } catch (Exception ignored) {
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Exception ignored) {
                }
            }
        }
        return result;
    }

    // ДИАЛОГ СОЗДАНИЯ КОНТАКТА СО ВСТРОЕННОЙ КЛАВИАТУРОЙ NANO
    public void showCreateContactDialog(String presetPhone, final Runnable onSaved) {
        final Dialog dialog = createFullscreenNanoDialog();

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);
        root.addView(createDialogHeader("НОВЫЙ КОНТАКТ", dialog));

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout form = new LinearLayout(ctx);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 4), theme.dp(ctx, 10), theme.dp(ctx, 6));

        final TextView nameLbl = new TextView(ctx);
        nameLbl.setText("> ИМЯ КОНТАКТА:");
        nameLbl.setTextColor(theme.fgColor);
        nameLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        nameLbl.setTypeface(Typeface.DEFAULT_BOLD);
        form.addView(nameLbl);

        final EditText nameInput = makeStyledInput("Введите имя...");
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = theme.dp(ctx, 3);
        nlp.bottomMargin = theme.dp(ctx, 8);
        nameInput.setLayoutParams(nlp);
        form.addView(nameInput);

        final TextView phoneLbl = new TextView(ctx);
        phoneLbl.setText("НОМЕР ТЕЛЕФОНА:");
        phoneLbl.setTextColor(theme.fgColor);
        phoneLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        phoneLbl.setTypeface(Typeface.DEFAULT_BOLD);
        form.addView(phoneLbl);

        final EditText phoneInput = makeStyledInput("+7...");
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = theme.dp(ctx, 3);
        plp.bottomMargin = theme.dp(ctx, 10);
        phoneInput.setLayoutParams(plp);
        form.addView(phoneInput);

        TextView saveBtn = theme.button(ctx, "СОХРАНИТЬ КОНТАКТ", true);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String name = nameInput.getText().toString().trim();
                String phone = phoneInput.getText().toString().trim();
                if (phone.isEmpty()) {
                    Toast.makeText(ctx, "Введите номер телефона", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (name.isEmpty()) {
                    name = phone;
                }
                boolean saved = insertContactDirect(name, phone);
                dialog.dismiss();
                if (saved) {
                    contactNameCache.clear();
                    Toast.makeText(ctx, "Контакт сохранён: " + name, Toast.LENGTH_SHORT).show();
                    if (onSaved != null) onSaved.run();
                } else {
                    openSystemAddContactFallback(name, phone);
                }
            }
        });
        form.addView(saveBtn);

        scroll.addView(form);
        root.addView(scroll);

        final NanoKeyboard kb = new NanoKeyboard(ctx, theme);
        kb.setOnOkListener(new Runnable() {
            @Override
            public void run() {
                if (phoneInput.hasFocus()) {
                    String phone = phoneInput.getText().toString().trim();
                    if (phone.isEmpty()) {
                        nameInput.requestFocus();
                        nameLbl.setText("> ИМЯ КОНТАКТА:");
                        phoneLbl.setText("НОМЕР ТЕЛЕФОНА:");
                        kb.attachTarget(nameInput, NanoKeyboard.MODE_RU);
                    } else {
                        String name = nameInput.getText().toString().trim();
                        if (name.isEmpty()) name = phone;
                        boolean saved = insertContactDirect(name, phone);
                        dialog.dismiss();
                        if (saved) {
                            contactNameCache.clear();
                            Toast.makeText(ctx, "Контакт сохранён: " + name, Toast.LENGTH_SHORT).show();
                            if (onSaved != null) onSaved.run();
                        } else {
                            openSystemAddContactFallback(name, phone);
                        }
                    }
                } else {
                    nameLbl.setText("ИМЯ КОНТАКТА:");
                    phoneLbl.setText("> НОМЕР ТЕЛЕФОНА:");
                    kb.attachTarget(phoneInput, NanoKeyboard.MODE_PHONE);
                }
            }
        });

        suppressStockKeyboard(ctx, nameInput, "", false, false, new Runnable() {
            @Override
            public void run() {
                nameLbl.setText("> ИМЯ КОНТАКТА:");
                phoneLbl.setText("НОМЕР ТЕЛЕФОНА:");
                kb.attachTarget(nameInput, NanoKeyboard.MODE_RU);
                kb.show();
            }
        });

        suppressStockKeyboard(ctx, phoneInput, presetPhone != null ? presetPhone : "", false, false, new Runnable() {
            @Override
            public void run() {
                nameLbl.setText("ИМЯ КОНТАКТА:");
                phoneLbl.setText("> НОМЕР ТЕЛЕФОНА:");
                kb.attachTarget(phoneInput, NanoKeyboard.MODE_PHONE);
                kb.show();
            }
        });

        root.addView(kb.getView());
        kb.attachTarget(nameInput, NanoKeyboard.MODE_RU);
        showFullscreenNanoDialog(dialog, root);
    }

    private boolean insertContactDirect(String name, String phone) {
        try {
            ArrayList<ContentProviderOperation> ops = new ArrayList<ContentProviderOperation>();
            ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                    .build());
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                    .build());
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                    .build());
            ctx.getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
            return true;
        } catch (SecurityException se) {
            Toast.makeText(ctx, "Нет WRITE_CONTACTS — открываю системную форму", Toast.LENGTH_SHORT).show();
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private void openSystemAddContactFallback(String name, String phone) {
        try {
            Intent intent = new Intent(Intent.ACTION_INSERT);
            intent.setType(ContactsContract.Contacts.CONTENT_TYPE);
            intent.putExtra(ContactsContract.Intents.Insert.NAME, name);
            intent.putExtra(ContactsContract.Intents.Insert.PHONE, phone);
            if (!(ctx instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            ctx.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(ctx, "Не удалось сохранить контакт", Toast.LENGTH_SHORT).show();
        }
    }

    private void deleteContact(long rawContactId) {
        try {
            int deleted = ctx.getContentResolver().delete(
                    ContactsContract.RawContacts.CONTENT_URI,
                    ContactsContract.RawContacts._ID + " = ?",
                    new String[]{String.valueOf(rawContactId)}
            );
            contactNameCache.clear();
            Toast.makeText(ctx, deleted > 0 ? "Контакт удалён" : "Не удалось удалить", Toast.LENGTH_SHORT).show();
        } catch (SecurityException se) {
            Toast.makeText(ctx, "Нет права WRITE_CONTACTS в манифесте", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(ctx, "Ошибка удаления: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    public void showContactPickerDialog(final ContactPickListener listener) {
        final List<ContactEntry> contacts = loadAllContacts();
        final List<String> items = new ArrayList<String>();
        items.add("+ СОЗДАТЬ НОВЫЙ КОНТАКТ");
        for (ContactEntry ce : contacts) {
            items.add(ce.name + " — " + ce.phone);
        }

        new AlertDialog.Builder(ctx)
                .setTitle("Контакты")
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            showCreateContactDialog("", new Runnable() {
                                @Override
                                public void run() {
                                    showContactPickerDialog(listener);
                                }
                            });
                            return;
                        }
                        ContactEntry picked = contacts.get(which - 1);
                        if (listener != null) {
                            listener.onContactPicked(picked.name, picked.phone);
                        }
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    // 0. КОНТАКТЫ (ПРОСМОТР, ПОИСК ЧЕРЕЗ NANO KEYBOARD, СОЗДАНИЕ, УДАЛЕНИЕ, ЗВОНОК, SMS)
    public View buildContactsView(final Runnable onBack, final ContactPickListener onPickForDialer) {
        final LinearLayout layout = createHeader("КОНТАКТЫ", onBack);

        TextView addBtn = theme.button(ctx, "+ СОЗДАТЬ НОВЫЙ КОНТАКТ", true);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.bottomMargin = theme.dp(ctx, 6);
        addBtn.setLayoutParams(alp);
        layout.addView(addBtn);

        final EditText searchInput = makeStyledInput("Поиск по имени или номеру...");
        searchInput.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 7), theme.dp(ctx, 8), theme.dp(ctx, 7));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = theme.dp(ctx, 6);
        searchInput.setLayoutParams(slp);
        layout.addView(searchInput);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        layout.addView(scroll);

        final NanoKeyboard kb = new NanoKeyboard(ctx, theme);
        kb.hide();
        layout.addView(kb.getView());
        activeInlineKeyboard = kb;

        suppressStockKeyboard(ctx, searchInput, "", false, false, new Runnable() {
            @Override
            public void run() {
                kb.attachTarget(searchInput, NanoKeyboard.MODE_RU);
                kb.show();
            }
        });

        final List<ContactEntry> cachedContacts = new ArrayList<ContactEntry>();

        final Runnable[] renderListRef = new Runnable[1];
        renderListRef[0] = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                String query = searchInput.getText().toString().trim().toLowerCase();
                int shown = 0;

                for (final ContactEntry ce : cachedContacts) {
                    if (!query.isEmpty()) {
                        boolean matchName = ce.name.toLowerCase().contains(query);
                        boolean matchPhone = ce.phone.toLowerCase().contains(query);
                        if (!matchName && !matchPhone) continue;
                    }
                    shown++;
                    TextView row = theme.button(ctx, ce.name + "\n" + ce.phone, false);
                    row.setGravity(Gravity.LEFT);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = theme.dp(ctx, 5);
                    row.setLayoutParams(rlp);
                    row.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            kb.hide();
                            showContactActionsDialog(ce, onPickForDialer, new Runnable() {
                                @Override
                                public void run() {
                                    cachedContacts.clear();
                                    cachedContacts.addAll(loadAllContacts());
                                    renderListRef[0].run();
                                }
                            });
                        }
                    });
                    list.addView(row);
                }

                if (shown == 0) {
                    TextView empty = new TextView(ctx);
                    empty.setText(cachedContacts.isEmpty()
                            ? "Контактов пока нет. Нажмите «+ Создать новый контакт»."
                            : "По запросу ничего не найдено.");
                    empty.setTextColor(theme.fgColor);
                    empty.setPadding(0, theme.dp(ctx, 10), 0, 0);
                    list.addView(empty);
                }
            }
        };

        final Runnable reloadAll = new Runnable() {
            @Override
            public void run() {
                cachedContacts.clear();
                cachedContacts.addAll(loadAllContacts());
                renderListRef[0].run();
            }
        };

        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                kb.hide();
                showCreateContactDialog("", reloadAll);
            }
        });

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderListRef[0].run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        reloadAll.run();
        return layout;
    }

    private void showContactActionsDialog(final ContactEntry ce,
                                          final ContactPickListener onPickForDialer,
                                          final Runnable onDeleted) {
        final List<String> opts = new ArrayList<String>();
        final List<String> actions = new ArrayList<String>();

        if (onPickForDialer != null) {
            opts.add("Вставить в звонилку");
            actions.add("pick");
        }
        opts.add("Позвонить");
        actions.add("call");
        opts.add("Написать SMS");
        actions.add("sms");
        opts.add("Удалить контакт");
        actions.add("delete");

        new AlertDialog.Builder(ctx)
                .setTitle(ce.name + " (" + ce.phone + ")")
                .setItems(opts.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String act = actions.get(which);
                        if ("pick".equals(act)) {
                            onPickForDialer.onContactPicked(ce.name, ce.phone);
                        } else if ("call".equals(act)) {
                            try {
                                Intent i = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(ce.phone)));
                                if (!(ctx instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                ctx.startActivity(i);
                            } catch (Exception e) {
                                try {
                                    Intent d = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(ce.phone)));
                                    if (!(ctx instanceof Activity)) d.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                    ctx.startActivity(d);
                                } catch (Exception ex) {
                                    Toast.makeText(ctx, "Вызов недоступен", Toast.LENGTH_SHORT).show();
                                }
                            }
                        } else if ("sms".equals(act)) {
                            showComposeSmsDialog(ce.phone, null);
                        } else if ("delete".equals(act)) {
                            new AlertDialog.Builder(ctx)
                                    .setTitle("Удалить контакт?")
                                    .setMessage(ce.name + "\n" + ce.phone)
                                    .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface d, int w) {
                                            deleteContact(ce.rawContactId);
                                            if (onDeleted != null) onDeleted.run();
                                        }
                                    })
                                    .setNegativeButton("Отмена", null)
                                    .show();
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

    // 1. СООБЩЕНИЯ (SMS) СО ВСТРОЕННОЙ КЛАВИАТУРОЙ И MULTIPART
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

    private void sendSmsText(String address, String text) {
        SmsManager smsManager = SmsManager.getDefault();
        ArrayList<String> parts = smsManager.divideMessage(text);
        if (parts != null && parts.size() > 1) {
            smsManager.sendMultipartTextMessage(address, null, parts, null, null);
        } else {
            smsManager.sendTextMessage(address, null, text, null, null);
        }
        saveSentSmsToDb(address, text);
    }

    private void saveSentSmsToDb(String address, String body) {
        try {
            ContentValues cv = new ContentValues();
            cv.put("address", address);
            cv.put("body", body);
            cv.put("type", 2);
            cv.put("read", 1);
            cv.put("date", System.currentTimeMillis());
            ctx.getContentResolver().insert(Uri.parse("content://sms/sent"), cv);
        } catch (Exception ignored) {
        }
    }

    private void renderSmsThreads(final LinearLayout container) {
        activeInlineKeyboard = null;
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
        activeInlineKeyboard = null;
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

        final ScrollView scroll = new ScrollView(ctx);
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
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });

        LinearLayout replyBar = new LinearLayout(ctx);
        replyBar.setOrientation(LinearLayout.HORIZONTAL);
        replyBar.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rblp.topMargin = theme.dp(ctx, 6);
        replyBar.setLayoutParams(rblp);

        final EditText input = makeStyledInput("Нажмите, чтобы ответить...");
        input.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView sendBtn = theme.button(ctx, "ОТПР.", true);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sblp.leftMargin = theme.dp(ctx, 6);
        sendBtn.setLayoutParams(sblp);

        replyBar.addView(input);
        replyBar.addView(sendBtn);
        container.addView(replyBar);

        final NanoKeyboard kb = new NanoKeyboard(ctx, theme);
        kb.hide();
        LinearLayout.LayoutParams kblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        kblp.topMargin = theme.dp(ctx, 4);
        kb.getView().setLayoutParams(kblp);
        container.addView(kb.getView());
        activeInlineKeyboard = kb;

        suppressStockKeyboard(ctx, input, "", true, false, new Runnable() {
            @Override
            public void run() {
                kb.attachTarget(input, NanoKeyboard.MODE_RU);
                kb.show();
                scroll.post(new Runnable() {
                    @Override
                    public void run() {
                        scroll.fullScroll(View.FOCUS_DOWN);
                    }
                });
            }
        });

        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String txt = (input.getText() != null) ? input.getText().toString().trim() : "";
                if (!txt.isEmpty()) {
                    try {
                        sendSmsText(contact.trim(), txt);
                        input.setText("", TextView.BufferType.EDITABLE);
                        kb.hide();
                        Toast.makeText(ctx, "Отправлено!", Toast.LENGTH_SHORT).show();
                        renderSmsChat(container, contact);
                    } catch (Exception e) {
                        Toast.makeText(ctx, "Ошибка: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });
    }

    // ДИАЛОГ НОВОГО SMS СО ВСТРОЕННОЙ КЛАВИАТУРОЙ NANO
    public void showComposeSmsDialog(String presetPhone, final Runnable onSent) {
        final Dialog dialog = createFullscreenNanoDialog();

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);
        root.addView(createDialogHeader("НОВОЕ SMS", dialog));

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout form = new LinearLayout(ctx);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 2), theme.dp(ctx, 10), theme.dp(ctx, 6));

        TextView pickBtn = theme.button(ctx, "+ ИЗ КОНТАКТОВ", false);
        pickBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        pickBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 7), theme.dp(ctx, 8), theme.dp(ctx, 7));
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pblp.bottomMargin = theme.dp(ctx, 6);
        pickBtn.setLayoutParams(pblp);
        form.addView(pickBtn);

        final TextView phoneLbl = new TextView(ctx);
        phoneLbl.setTextColor(theme.fgColor);
        phoneLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        phoneLbl.setTypeface(Typeface.DEFAULT_BOLD);
        form.addView(phoneLbl);

        final EditText phone = makeStyledInput("Номер телефона...");
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = theme.dp(ctx, 2);
        plp.bottomMargin = theme.dp(ctx, 6);
        phone.setLayoutParams(plp);
        form.addView(phone);

        final TextView msgLbl = new TextView(ctx);
        msgLbl.setTextColor(theme.fgColor);
        msgLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        msgLbl.setTypeface(Typeface.DEFAULT_BOLD);
        form.addView(msgLbl);

        final EditText msg = makeStyledInput("Текст сообщения...");
        msg.setMinLines(2);
        msg.setGravity(Gravity.TOP | Gravity.LEFT);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = theme.dp(ctx, 2);
        mlp.bottomMargin = theme.dp(ctx, 8);
        msg.setLayoutParams(mlp);
        form.addView(msg);

        TextView sendBtn = theme.button(ctx, "ОТПРАВИТЬ SMS", true);
        sendBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 9), theme.dp(ctx, 8), theme.dp(ctx, 9));
        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String p = phone.getText().toString().trim();
                String t = msg.getText().toString().trim();
                if (p.isEmpty() || t.isEmpty()) {
                    Toast.makeText(ctx, "Укажите номер и текст сообщения", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    sendSmsText(p, t);
                    Toast.makeText(ctx, "SMS отправлено!", Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                    if (onSent != null) onSent.run();
                } catch (Exception e) {
                    Toast.makeText(ctx, "Ошибка: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        });
        form.addView(sendBtn);

        scroll.addView(form);
        root.addView(scroll);

        final NanoKeyboard kb = new NanoKeyboard(ctx, theme);
        kb.setOnOkListener(new Runnable() {
            @Override
            public void run() {
                if (phone.hasFocus()) {
                    phoneLbl.setText("НОМЕР ТЕЛЕФОНА:");
                    msgLbl.setText("> ТЕКСТ СООБЩЕНИЯ:");
                    kb.attachTarget(msg, NanoKeyboard.MODE_RU);
                } else {
                    kb.hide();
                }
            }
        });

        final String startPhone = (presetPhone != null) ? presetPhone : "";
        suppressStockKeyboard(ctx, phone, startPhone, false, false, new Runnable() {
            @Override
            public void run() {
                phoneLbl.setText("> НОМЕР ТЕЛЕФОНА:");
                msgLbl.setText("ТЕКСТ СООБЩЕНИЯ:");
                kb.attachTarget(phone, NanoKeyboard.MODE_PHONE);
                kb.show();
            }
        });

        suppressStockKeyboard(ctx, msg, "", true, false, new Runnable() {
            @Override
            public void run() {
                phoneLbl.setText("НОМЕР ТЕЛЕФОНА:");
                msgLbl.setText("> ТЕКСТ СООБЩЕНИЯ:");
                kb.attachTarget(msg, NanoKeyboard.MODE_RU);
                kb.show();
            }
        });

        pickBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showContactPickerDialog(new ContactPickListener() {
                    @Override
                    public void onContactPicked(String name, String selectedPhone) {
                        phone.setText(selectedPhone, TextView.BufferType.EDITABLE);
                        phoneLbl.setText("НОМЕР ТЕЛЕФОНА:");
                        msgLbl.setText("> ТЕКСТ СООБЩЕНИЯ:");
                        kb.attachTarget(msg, NanoKeyboard.MODE_RU);
                        kb.show();
                    }
                });
            }
        });

        root.addView(kb.getView());
        if (startPhone.isEmpty()) {
            phoneLbl.setText("> НОМЕР ТЕЛЕФОНА:");
            msgLbl.setText("ТЕКСТ СООБЩЕНИЯ:");
            kb.attachTarget(phone, NanoKeyboard.MODE_PHONE);
        } else {
            phoneLbl.setText("НОМЕР ТЕЛЕФОНА:");
            msgLbl.setText("> ТЕКСТ СООБЩЕНИЯ:");
            kb.attachTarget(msg, NanoKeyboard.MODE_RU);
        }
        showFullscreenNanoDialog(dialog, root);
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

    // 5. ЖИВОЙ WI-FI МЕНЕДЖЕР С BROADCAST RECEIVER И КЛАВИАТУРОЙ NANO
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
        final Dialog dialog = createFullscreenNanoDialog();

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgColor);
        root.addView(createDialogHeader("WI-FI: " + ssid, dialog));

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout form = new LinearLayout(ctx);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(theme.dp(ctx, 10), theme.dp(ctx, 8), theme.dp(ctx, 10), theme.dp(ctx, 8));

        TextView hint = new TextView(ctx);
        hint.setText("Введите пароль (оставьте пустым для открытой сети):");
        hint.setTextColor(theme.fgColor);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hint.setPadding(0, 0, 0, theme.dp(ctx, 6));
        form.addView(hint);

        final EditText pass = makeStyledInput("Пароль от " + ssid);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.bottomMargin = theme.dp(ctx, 10);
        pass.setLayoutParams(plp);
        form.addView(pass);

        final Runnable doConnect = new Runnable() {
            @Override
            public void run() {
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
                dialog.dismiss();
            }
        };

        TextView connBtn = theme.button(ctx, "ПОДКЛЮЧИТЬ", true);
        connBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doConnect.run();
            }
        });
        form.addView(connBtn);

        scroll.addView(form);
        root.addView(scroll);

        final NanoKeyboard kb = new NanoKeyboard(ctx, theme);
        kb.setOnOkListener(doConnect);
        suppressStockKeyboard(ctx, pass, "", false, true, new Runnable() {
            @Override
            public void run() {
                kb.attachTarget(pass, NanoKeyboard.MODE_EN);
                kb.show();
            }
        });

        root.addView(kb.getView());
        kb.attachTarget(pass, NanoKeyboard.MODE_EN);
        showFullscreenNanoDialog(dialog, root);
    }

    // 6. BLUETOOTH МЕНЕДЖЕР (ОЖИДАНИЕ STATE_TURNING_ON ДЛЯ ANDROID 2.3.5 / SPREADTRUM)
    public View buildBluetoothManagerView(final Runnable onBack) {
        LinearLayout layout = createHeader("BLUETOOTH (NANO)", onBack);
        final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();

        final TextView toggleBtn = theme.button(ctx, "BLUETOOTH: ...", false);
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

        final TextView sysBtBtn = theme.button(ctx, "СИСТЕМНЫЕ НАСТРОЙКИ BT", false);
        sysBtBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sysBtBtn.setPadding(theme.dp(ctx, 8), theme.dp(ctx, 7), theme.dp(ctx, 8), theme.dp(ctx, 7));
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sblp.bottomMargin = theme.dp(ctx, 6);
        sysBtBtn.setLayoutParams(sblp);
        sysBtBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSystemBluetoothSettings();
            }
        });
        layout.addView(sysBtBtn);

        final TextView btStatus = new TextView(ctx);
        btStatus.setTextColor(theme.fgColor);
        btStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btStatus.setPadding(0, 0, 0, theme.dp(ctx, 6));
        layout.addView(btStatus);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        layout.addView(scroll);

        final List<String> seenAddresses = new ArrayList<String>();
        final boolean[] pendingScan = {false};
        final boolean[] readyScheduled = {false};
        final int[] pollTicks = {0};
        final BroadcastReceiver[] myReceiverRef = new BroadcastReceiver[1];

        final Runnable updateToggleUi = new Runnable() {
            @Override
            public void run() {
                if (bt == null) {
                    toggleBtn.setText("BLUETOOTH: НЕДОСТУПЕН");
                    toggleBtn.setBackgroundDrawable(theme.card(ctx, false));
                    toggleBtn.setTextColor(theme.fgColor);
                    return;
                }
                int st = bt.getState();
                boolean filled = (st == BluetoothAdapter.STATE_ON);
                String text;
                if (st == BluetoothAdapter.STATE_ON) text = "BLUETOOTH: ВКЛЮЧЁН";
                else if (st == BluetoothAdapter.STATE_TURNING_ON) text = "BLUETOOTH: ВКЛЮЧАЕТСЯ...";
                else if (st == BluetoothAdapter.STATE_TURNING_OFF) text = "BLUETOOTH: ВЫКЛЮЧАЕТСЯ...";
                else text = "BLUETOOTH: ВЫКЛЮЧЕН";
                toggleBtn.setText(text);
                toggleBtn.setBackgroundDrawable(theme.card(ctx, filled));
                toggleBtn.setTextColor(filled ? theme.bgColor : theme.fgColor);
            }
        };

        final Runnable[] startDiscoveryRef = new Runnable[1];
        startDiscoveryRef[0] = new Runnable() {
            @Override
            public void run() {
                if (activeReceiver != myReceiverRef[0]) return;
                if (bt == null) {
                    btStatus.setText("Bluetooth-адаптер отсутствует.");
                    return;
                }
                int state = bt.getState();
                if (state == BluetoothAdapter.STATE_TURNING_ON) {
                    pendingScan[0] = true;
                    btStatus.setText("Bluetooth включается, поиск запустится автоматически...");
                    return;
                }
                if (state != BluetoothAdapter.STATE_ON) {
                    btStatus.setText("Bluetooth выключен.");
                    return;
                }

                list.removeAllViews();
                seenAddresses.clear();
                pendingScan[0] = false;

                try {
                    Set<BluetoothDevice> paired = bt.getBondedDevices();
                    if (paired != null && !paired.isEmpty()) {
                        TextView hdr = new TextView(ctx);
                        hdr.setText("Сопряжённые устройства:");
                        hdr.setTextColor(theme.fgColor);
                        hdr.setTypeface(Typeface.DEFAULT_BOLD);
                        hdr.setPadding(0, 0, 0, theme.dp(ctx, 4));
                        list.addView(hdr);

                        for (BluetoothDevice d : paired) {
                            String addr = d.getAddress();
                            if (addr != null) seenAddresses.add(addr);
                            String n = (d.getName() != null && !d.getName().trim().isEmpty()) ? d.getName() : addr;
                            TextView row = theme.button(ctx, "★ " + n + " (" + addr + ")", false);
                            row.setGravity(Gravity.LEFT);
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            lp.bottomMargin = theme.dp(ctx, 5);
                            row.setLayoutParams(lp);
                            row.setOnClickListener(new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    openSystemBluetoothSettings();
                                }
                            });
                            list.addView(row);
                        }
                    }
                } catch (SecurityException se) {
                    btStatus.setText("Нет права BLUETOOTH в AndroidManifest.xml");
                    return;
                } catch (Exception ignored) {
                }

                startBtDiscoveryWithRetry(bt, btStatus, myReceiverRef, false);
            }
        };

        final Runnable[] pollWaitRef = new Runnable[1];
        pollWaitRef[0] = new Runnable() {
            @Override
            public void run() {
                if (activeReceiver != myReceiverRef[0] || bt == null) return;
                updateToggleUi.run();
                int st = bt.getState();
                if (st == BluetoothAdapter.STATE_ON) {
                    pollTicks[0] = 0;
                    if (!readyScheduled[0]) {
                        readyScheduled[0] = true;
                        btStatus.setText("Bluetooth включён, запуск поиска...");
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if (activeReceiver != myReceiverRef[0]) return;
                                startDiscoveryRef[0].run();
                            }
                        }, 1500);
                    }
                    return;
                }
                if (st == BluetoothAdapter.STATE_TURNING_ON && pollTicks[0] < 24) {
                    pollTicks[0]++;
                    btStatus.setText("Включаем Bluetooth... (" + (pollTicks[0] / 2) + " сек)");
                    handler.postDelayed(pollWaitRef[0], 500);
                } else if (st == BluetoothAdapter.STATE_OFF && pollTicks[0] > 0 && pollTicks[0] < 4) {
                    pollTicks[0]++;
                    handler.postDelayed(pollWaitRef[0], 500);
                } else {
                    pollTicks[0] = 0;
                    pendingScan[0] = false;
                    btStatus.setText("Не удалось включить Bluetooth. Попробуйте «Системные настройки BT».");
                }
            }
        };

        final Runnable enableAndWait = new Runnable() {
            @Override
            public void run() {
                if (bt == null) {
                    btStatus.setText("Bluetooth-адаптер отсутствует.");
                    return;
                }
                int st = bt.getState();
                if (st == BluetoothAdapter.STATE_ON) {
                    startDiscoveryRef[0].run();
                    return;
                }
                pendingScan[0] = true;
                readyScheduled[0] = false;
                if (st == BluetoothAdapter.STATE_OFF) {
                    boolean requested = false;
                    try {
                        requested = bt.enable();
                    } catch (SecurityException se) {
                        btStatus.setText("Нет BLUETOOTH_ADMIN в AndroidManifest.xml");
                        return;
                    } catch (Exception e) {
                        btStatus.setText("Ошибка включения BT: " + e.getMessage());
                        return;
                    }
                    if (!requested) {
                        requestSystemBluetoothEnable();
                    }
                }
                pollTicks[0] = 0;
                updateToggleUi.run();
                btStatus.setText("Включаем Bluetooth, поиск запустится сам...");
                handler.removeCallbacks(pollWaitRef[0]);
                handler.postDelayed(pollWaitRef[0], 500);
            }
        };

        myReceiverRef[0] = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (activeReceiver != myReceiverRef[0]) return;
                String action = intent.getAction();
                if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                    BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    if (dev != null) {
                        String addr = dev.getAddress();
                        if (addr != null && seenAddresses.contains(addr)) return;
                        if (addr != null) seenAddresses.add(addr);
                        String name = (dev.getName() != null && !dev.getName().trim().isEmpty())
                                ? dev.getName() : "Устройство";
                        TextView row = theme.button(ctx, "[BT] " + name + " (" + addr + ")", false);
                        row.setGravity(Gravity.LEFT);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        lp.bottomMargin = theme.dp(ctx, 5);
                        row.setLayoutParams(lp);
                        row.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                openSystemBluetoothSettings();
                            }
                        });
                        list.addView(row);
                    }
                } else if (BluetoothAdapter.ACTION_DISCOVERY_STARTED.equals(action)) {
                    btStatus.setText("... Идёт поиск устройств рядом...");
                } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                    btStatus.setText("Поиск завершён. Найдено устройств: " + seenAddresses.size());
                } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                    int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                    updateToggleUi.run();
                    if (state == BluetoothAdapter.STATE_ON) {
                        pollTicks[0] = 0;
                        if (!readyScheduled[0]) {
                            readyScheduled[0] = true;
                            btStatus.setText("Bluetooth включён, подготовка поиска...");
                            handler.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    if (activeReceiver != myReceiverRef[0]) return;
                                    startDiscoveryRef[0].run();
                                }
                            }, 1500);
                        }
                    } else if (state == BluetoothAdapter.STATE_TURNING_ON) {
                        btStatus.setText("Bluetooth включается...");
                    } else if (state == BluetoothAdapter.STATE_OFF) {
                        readyScheduled[0] = false;
                        pendingScan[0] = false;
                        list.removeAllViews();
                        seenAddresses.clear();
                        btStatus.setText("Bluetooth выключен.");
                    }
                }
            }
        };
        activeReceiver = myReceiverRef[0];

        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        ctx.registerReceiver(activeReceiver, filter);

        scanBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt == null) {
                    btStatus.setText("Bluetooth-адаптер отсутствует.");
                    return;
                }
                int st = bt.getState();
                if (st == BluetoothAdapter.STATE_ON) {
                    startDiscoveryRef[0].run();
                } else {
                    enableAndWait.run();
                }
            }
        });

        toggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt == null) return;
                int st = bt.getState();
                if (st == BluetoothAdapter.STATE_ON || st == BluetoothAdapter.STATE_TURNING_ON) {
                    try {
                        pendingScan[0] = false;
                        readyScheduled[0] = false;
                        bt.disable();
                        updateToggleUi.run();
                        btStatus.setText("Выключение Bluetooth...");
                    } catch (SecurityException se) {
                        btStatus.setText("Нет BLUETOOTH_ADMIN в AndroidManifest.xml");
                    } catch (Exception e) {
                        btStatus.setText("Ошибка выключения BT: " + e.getMessage());
                    }
                } else {
                    enableAndWait.run();
                }
            }
        });

        updateToggleUi.run();
        if (bt == null) {
            btStatus.setText("Bluetooth недоступен на этом устройстве.");
        } else if (bt.getState() == BluetoothAdapter.STATE_ON) {
            readyScheduled[0] = true;
            startDiscoveryRef[0].run();
        } else if (bt.getState() == BluetoothAdapter.STATE_TURNING_ON) {
            pendingScan[0] = true;
            pollTicks[0] = 0;
            btStatus.setText("Bluetooth ещё включается, ожидаем готовность...");
            handler.postDelayed(pollWaitRef[0], 500);
        } else {
            btStatus.setText("Нажмите кнопку выше или «Поиск», чтобы включить Bluetooth.");
        }

        return layout;
    }

    private void startBtDiscoveryWithRetry(final BluetoothAdapter bt,
                                           final TextView btStatus,
                                           final BroadcastReceiver[] myReceiverRef,
                                           final boolean isRetry) {
        if (activeReceiver != myReceiverRef[0]) return;
        try {
            if (bt.isDiscovering()) bt.cancelDiscovery();
            boolean started = bt.startDiscovery();
            if (started) {
                btStatus.setText("... Идёт поиск устройств рядом...");
            } else if (!isRetry) {
                btStatus.setText("Стек BT ещё запускается, повторная попытка...");
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        startBtDiscoveryWithRetry(bt, btStatus, myReceiverRef, true);
                    }
                }, 1500);
            } else {
                btStatus.setText("Не удалось запустить поиск (проверьте BLUETOOTH_ADMIN или системные настройки BT).");
            }
        } catch (SecurityException se) {
            btStatus.setText("Нет BLUETOOTH_ADMIN в AndroidManifest.xml");
        } catch (Exception e) {
            btStatus.setText("Ошибка поиска BT: " + e.getMessage());
        }
    }

    private void requestSystemBluetoothEnable() {
        try {
            Intent req = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
            if (!(ctx instanceof Activity)) {
                req.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            ctx.startActivity(req);
        } catch (Exception ignored) {
        }
    }

    private void openSystemBluetoothSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            if (!(ctx instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Settings.ACTION_SETTINGS);
                if (!(ctx instanceof Activity)) fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(fallback);
            } catch (Exception ignored) {
            }
        }
    }

    // 7. СБРОС НАСТРОЕК (С ПРЯМЫМ ПЕРЕХОДОМ К СБРОСУ ANDROID)
    public View buildResetView(final Runnable onBack, final Runnable onResetNano) {
        LinearLayout layout = createHeader("СБРОС НАСТРОЕК", onBack);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        TextView resetShell = theme.button(ctx, "СБРОСИТЬ НАСТРОЙКИ PAPIHAOS NANO\n(Темы, плитки, пароль, мастер настройки)", false);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.bottomMargin = theme.dp(ctx, 10);
        resetShell.setLayoutParams(lp1);
        resetShell.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(ctx)
                        .setTitle("Сброс PapihaOS Nano")
                        .setMessage("Вернуть стандартные плитки, чёрно-белую тему, убрать пароль и снова запустить мастер настройки?")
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

        TextView openAndroidReset = theme.button(ctx, "ОТКРЫТЬ СБРОС НАСТРОЕК ANDROID\n(Переход в раздел «Конфиденциальность»)", false);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp2.bottomMargin = theme.dp(ctx, 10);
        openAndroidReset.setLayoutParams(lp2);
        openAndroidReset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openAndroidResetSettings();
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
                                boolean isSys = (ctx.getApplicationInfo().flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                                if (isSys) {
                                    try {
                                        ctx.sendBroadcast(new Intent("android.intent.action.MASTER_CLEAR"));
                                        Toast.makeText(ctx, "Запущен системный сброс...", Toast.LENGTH_SHORT).show();
                                        return;
                                    } catch (Exception ignored) {
                                    }
                                }
                                Toast.makeText(ctx, "Открываю системный раздел сброса Android", Toast.LENGTH_SHORT).show();
                                openAndroidResetSettings();
                            }
                        })
                        .setNegativeButton("Отмена", null)
                        .show();
            }
        });

        list.addView(resetShell);
        list.addView(openAndroidReset);
        list.addView(factoryReset);
        scroll.addView(list);
        layout.addView(scroll);
        return layout;
    }

    private void openAndroidResetSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_PRIVACY_SETTINGS);
            if (!(ctx instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return;
        } catch (Exception ignored) {
        }
        try {
            Intent comp = new Intent();
            comp.setComponent(new ComponentName("com.android.settings", "com.android.settings.PrivacySettings"));
            if (!(ctx instanceof Activity)) comp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(comp);
            return;
        } catch (Exception ignored) {
        }
        try {
            Intent fallback = new Intent(Settings.ACTION_SETTINGS);
            if (!(ctx instanceof Activity)) fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(fallback);
        } catch (Exception e) {
            Toast.makeText(ctx, "Не удалось открыть настройки сброса Android", Toast.LENGTH_SHORT).show();
        }
    }
}