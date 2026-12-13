package net.kdt.pojavlaunch.game;

import static net.kdt.pojavlaunch.game.platform.Platform.PLATFORM;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import net.kdt.pojavlaunch.CallbackBridge;
import net.kdt.pojavlaunch.LwjglGlfwKeycode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** "Send custom keycode" laid out like a physical keyboard with single-tap and multi-key combo support. */
public final class KeyboardDialog {
    private static final String TAG = "KeyboardDialog";
    private static final int BG_DIALOG = 0xF514171F;
    private static final int BORDER_DIALOG = 0xFF2B313E;
    private static final int KEY_BG = 0xFF262B36;
    private static final int KEY_BORDER = 0xFF3A4150;
    private static final int KEY_BG_ACTIVE = 0xFF00E5A0;
    private static final int KEY_BG_MOD = 0xFF2563EB;
    private static final int BTN_MUTED = 0xFF2D3340;
    private static final int TEXT_DARK = 0xFF0B1114;

    // Each key is label:ANDROID_NAME or label:ANDROID_NAME:weight
    private static final String[] ROWS = {
            "Esc:ESCAPE:1.4 F1:F1 F2:F2 F3:F3 F4:F4 F5:F5 F6:F6 F7:F7 F8:F8 F9:F9 F10:F10 F11:F11 F12:F12",
            "`:GRAVE 1:1 2:2 3:3 4:4 5:5 6:6 7:7 8:8 9:9 0:0 -:MINUS =:EQUALS ⌫:DEL:2",
            "Tab:TAB:1.5 Q:Q W:W E:E R:R T:T Y:Y U:U I:I O:O P:P [:LEFT_BRACKET ]:RIGHT_BRACKET \\:BACKSLASH:1.5",
            "Caps:CAPS_LOCK:1.8 A:A S:S D:D F:F G:G H:H J:J K:K L:L ;:SEMICOLON ':APOSTROPHE Enter:ENTER:2.2",
            "Shift:SHIFT_LEFT:2.3 Z:Z X:X C:C V:V B:B N:N M:M ,:COMMA .:PERIOD /:SLASH Shift:SHIFT_RIGHT:2.7",
            "Ctrl:CTRL_LEFT:1.5 Alt:ALT_LEFT:1.5 Space:SPACE:5.5 Alt:ALT_RIGHT:1.3 Ctrl:CTRL_RIGHT:1.3 ←:DPAD_LEFT ↑:DPAD_UP ↓:DPAD_DOWN →:DPAD_RIGHT",
            "Ins:INSERT Home:MOVE_HOME PgUp:PAGE_UP PgDn:PAGE_DOWN End:MOVE_END Del:FORWARD_DEL Pause:BREAK Num:NUM_LOCK",
            "N0:NUMPAD_0 N1:NUMPAD_1 N2:NUMPAD_2 N3:NUMPAD_3 N4:NUMPAD_4 N5:NUMPAD_5 N6:NUMPAD_6 N7:NUMPAD_7 N8:NUMPAD_8 N9:NUMPAD_9 N/:NUMPAD_DIVIDE N*:NUMPAD_MULTIPLY N-:NUMPAD_SUBTRACT N+:NUMPAD_ADD N.:NUMPAD_DOT NEnt:NUMPAD_ENTER:1.4"
    };

    private KeyboardDialog() {}

    public static void show(Context context) {
        if (context == null) return;
        float density = context.getResources().getDisplayMetrics().density;
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int gap = Math.max(2, Math.round(2.5f * density));

        AlertDialog dialog = new AlertDialog.Builder(context).create();
        dialog.setCanceledOnTouchOutside(true);

        final boolean[] modifiers = new boolean[5]; // shift, ctrl, alt, caps, num
        final boolean[] multiMode = {false};
        final Map<Integer, String> selectedKeys = new LinkedHashMap<>();
        final Map<Integer, List<TextView>> keyViewsByCode = new HashMap<>();

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable dialogBg = new GradientDrawable();
        dialogBg.setColor(BG_DIALOG);
        dialogBg.setCornerRadius(14 * density);
        dialogBg.setStroke(Math.max(1, Math.round(density)), BORDER_DIALOG);
        root.setBackground(dialogBg);
        root.setPadding(gap * 4, gap * 3, gap * 4, gap * 4);

        // Header row: Title + Multi-Key toggle + Send + Clear + Done
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout titleCol = new LinearLayout(context);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setText("Send Custom Keycode");
        title.setTextColor(Color.WHITE);
        title.setTextSize(14f);
        title.setTypeface(null, Typeface.BOLD);
        title.setSingleLine(true);
        titleCol.addView(title);

        TextView selectionPreview = new TextView(context);
        selectionPreview.setText("Tap any key to send immediately");
        selectionPreview.setTextColor(0xFF9CA3AF);
        selectionPreview.setTextSize(11f);
        selectionPreview.setSingleLine(true);
        selectionPreview.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(selectionPreview);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView multiBtn = createHeaderButton(context, density, "Multi-Key: OFF", BTN_MUTED, Color.WHITE);
        TextView sendBtn = createHeaderButton(context, density, "Send (0)", KEY_BG_ACTIVE, TEXT_DARK);
        sendBtn.setVisibility(View.GONE);
        TextView clearBtn = createHeaderButton(context, density, "Clear", BTN_MUTED, Color.WHITE);
        clearBtn.setVisibility(View.GONE);
        TextView doneBtn = createHeaderButton(context, density, "Done", KEY_BG_ACTIVE, TEXT_DARK);

        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnLp.setMarginStart(gap * 2);
        header.addView(multiBtn, btnLp);
        header.addView(sendBtn, btnLp);
        header.addView(clearBtn, btnLp);
        header.addView(doneBtn, btnLp);

        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerParams.setMargins(gap, 0, gap, gap * 3);
        root.addView(header, headerParams);

        LinearLayout board = new LinearLayout(context);
        board.setOrientation(LinearLayout.VERTICAL);

        final Runnable refreshState = () -> {
            for (Map.Entry<Integer, List<TextView>> entry : keyViewsByCode.entrySet()) {
                int code = entry.getKey();
                int modIdx = modifierIndex(code);
                boolean isModActive = modIdx >= 0 && modifiers[modIdx];
                boolean isMultiSelected = selectedKeys.containsKey(code);
                for (TextView tv : entry.getValue()) {
                    if (isMultiSelected) {
                        styleKey(tv, density, KEY_BG_ACTIVE, TEXT_DARK);
                    } else if (isModActive) {
                        styleKey(tv, density, KEY_BG_MOD, Color.WHITE);
                    } else {
                        styleKey(tv, density, KEY_BG, Color.WHITE);
                    }
                }
            }
            if (multiMode[0]) {
                multiBtn.setText("Multi-Key: ON");
                styleKey(multiBtn, density, KEY_BG_MOD, Color.WHITE);
                int count = selectedKeys.size();
                sendBtn.setVisibility(View.VISIBLE);
                sendBtn.setText("Send (" + count + ")");
                sendBtn.setEnabled(count > 0);
                sendBtn.setAlpha(count > 0 ? 1f : 0.45f);
                clearBtn.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
                if (count == 0) {
                    selectionPreview.setText("Tap multiple keys (e.g. F3 + G), then tap Send");
                    selectionPreview.setTextColor(0xFF9CA3AF);
                } else {
                    selectionPreview.setText("Combo: " + TextUtils.join(" + ", selectedKeys.values()));
                    selectionPreview.setTextColor(KEY_BG_ACTIVE);
                }
            } else {
                multiBtn.setText("Multi-Key: OFF");
                styleKey(multiBtn, density, BTN_MUTED, Color.WHITE);
                sendBtn.setVisibility(View.GONE);
                clearBtn.setVisibility(View.GONE);
                selectionPreview.setText("Tap any key to send immediately");
                selectionPreview.setTextColor(0xFF9CA3AF);
            }
        };

        int keyHeight = Math.round(35 * density);
        for (int r = 0; r < ROWS.length; r++) {
            String spec = ROWS[r];
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            String[] items = spec.split(" ");
            float rowWeightSum = 0f;
            for (String item : items) {
                String[] part = item.split(":");
                if (part.length < 2) continue;
                String label = part[0];
                int code = keyCodeFor(part[1]);
                float weight = part.length > 2 ? Float.parseFloat(part[2]) : 1f;
                rowWeightSum += weight;

                TextView key = new TextView(context);
                key.setText(label);
                key.setTextSize(10.5f);
                key.setTypeface(null, Typeface.BOLD);
                key.setSingleLine(true);
                key.setMaxLines(1);
                key.setIncludeFontPadding(false);
                key.setEllipsize(TextUtils.TruncateAt.END);
                key.setPadding(gap, 0, gap, 0);
                key.setGravity(Gravity.CENTER);
                key.setTag(code);
                styleKey(key, density, KEY_BG, Color.WHITE);

                List<TextView> list = keyViewsByCode.get(code);
                if (list == null) {
                    list = new ArrayList<>();
                    keyViewsByCode.put(code, list);
                }
                list.add(key);

                key.setOnClickListener(v -> {
                    if (multiMode[0]) {
                        if (selectedKeys.containsKey(code)) {
                            selectedKeys.remove(code);
                        } else {
                            selectedKeys.put(code, label);
                        }
                        refreshState.run();
                        return;
                    }
                    int modIdx = modifierIndex(code);
                    if (modIdx >= 0) {
                        modifiers[modIdx] = !modifiers[modIdx];
                    } else {
                        sendSingleKey(code, modifiers);
                    }
                    refreshState.run();
                });

                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, keyHeight, weight);
                params.setMargins(gap, gap, gap, gap);
                row.addView(key, params);
            }
            // Keep shorter nav row proportioned instead of stretching 8 keys across the full keyboard width
            if (r == 6 && rowWeightSum < 15f) {
                View spacer = new View(context);
                row.addView(spacer, new LinearLayout.LayoutParams(0, keyHeight, 15f - rowWeightSum));
            }
            board.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        multiBtn.setOnClickListener(v -> {
            multiMode[0] = !multiMode[0];
            if (!multiMode[0]) {
                selectedKeys.clear();
            }
            refreshState.run();
        });

        clearBtn.setOnClickListener(v -> {
            selectedKeys.clear();
            for (int i = 0; i < modifiers.length; i++) modifiers[i] = false;
            refreshState.run();
        });

        sendBtn.setOnClickListener(v -> {
            if (selectedKeys.isEmpty()) return;
            List<Integer> codes = new ArrayList<>(selectedKeys.keySet());
            sendMultiKeyCombo(board, codes, modifiers);
            selectedKeys.clear();
            refreshState.run();
        });

        doneBtn.setOnClickListener(v -> dialog.dismiss());
        refreshState.run();

        int minBoardWidth = Math.round(680 * density);
        int maxDialogWidth = Math.min(Math.round(820 * density), screenWidth - Math.round(24 * density));
        int boardWidth = Math.max(minBoardWidth, maxDialogWidth - gap * 8);

        HorizontalScrollView sideways = new HorizontalScrollView(context);
        sideways.setFillViewport(true);
        sideways.setHorizontalScrollBarEnabled(true);
        sideways.addView(board, new ViewGroup.LayoutParams(boardWidth, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView vertical = new ScrollView(context);
        vertical.setVerticalScrollBarEnabled(true);
        vertical.addView(sideways, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(vertical, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setView(root);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(maxDialogWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static TextView createHeaderButton(Context context, float density, String text, int bgColor, int textColor) {
        int hPad = Math.round(10 * density);
        int vPad = Math.round(6 * density);
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(11.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(hPad, vPad, hPad, vPad);
        tv.setClickable(true);
        tv.setFocusable(true);
        styleKey(tv, density, bgColor, textColor);
        return tv;
    }

    private static void styleKey(TextView key, float density, int bgColor, int textColor) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(bgColor);
        background.setCornerRadius(6 * density);
        background.setStroke(Math.max(1, Math.round(density * 0.75f)),
                bgColor == KEY_BG ? KEY_BORDER : bgColor);
        key.setBackground(background);
        key.setTextColor(textColor);
    }

    private static void sendSingleKey(int code, boolean[] modifiers) {
        int mods = CallbackBridge.getCurrentMods();
        if (modifiers[0]) mods |= LwjglGlfwKeycode.GLFW_MOD_SHIFT;
        if (modifiers[1]) mods |= LwjglGlfwKeycode.GLFW_MOD_CONTROL;
        if (modifiers[2]) mods |= LwjglGlfwKeycode.GLFW_MOD_ALT;
        if (modifiers[3]) mods |= LwjglGlfwKeycode.GLFW_MOD_CAPS_LOCK;
        if (modifiers[4]) mods |= LwjglGlfwKeycode.GLFW_MOD_NUM_LOCK;

        boolean shift = modifiers[0] || CallbackBridge.holdingShift;
        boolean caps = modifiers[3] || CallbackBridge.holdingCapslock;
        CallbackBridge.sendKeyPress(code, mods, codepointFor(code, shift, caps));

        // Shift/Ctrl/Alt only apply to the next key (sticky modifier behaviour).
        modifiers[0] = false;
        modifiers[1] = false;
        modifiers[2] = false;
    }

    private static void sendMultiKeyCombo(View anchor, List<Integer> codes, boolean[] modifiers) {
        for (int code : codes) {
            CallbackBridge.setModifiers(code, true);
            int mods = CallbackBridge.getCurrentMods();
            if (modifiers[0]) mods |= LwjglGlfwKeycode.GLFW_MOD_SHIFT;
            if (modifiers[1]) mods |= LwjglGlfwKeycode.GLFW_MOD_CONTROL;
            if (modifiers[2]) mods |= LwjglGlfwKeycode.GLFW_MOD_ALT;
            if (modifiers[3]) mods |= LwjglGlfwKeycode.GLFW_MOD_CAPS_LOCK;
            if (modifiers[4]) mods |= LwjglGlfwKeycode.GLFW_MOD_NUM_LOCK;
            PLATFORM.sendKeyEvent(code, 1, mods);
        }

        // Release all keys in reverse order after a short hold so combos like F3+G or Ctrl+A register cleanly
        anchor.postDelayed(() -> {
            for (int i = codes.size() - 1; i >= 0; i--) {
                int code = codes.get(i);
                CallbackBridge.setModifiers(code, false);
                PLATFORM.sendKeyEvent(code, 0, CallbackBridge.getCurrentMods());
            }
        }, 60L);

        modifiers[0] = false;
        modifiers[1] = false;
        modifiers[2] = false;
    }

    private static int modifierIndex(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_SHIFT_LEFT:
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
                return 0;
            case KeyEvent.KEYCODE_CTRL_LEFT:
            case KeyEvent.KEYCODE_CTRL_RIGHT:
                return 1;
            case KeyEvent.KEYCODE_ALT_LEFT:
            case KeyEvent.KEYCODE_ALT_RIGHT:
                return 2;
            case KeyEvent.KEYCODE_CAPS_LOCK:
                return 3;
            case KeyEvent.KEYCODE_NUM_LOCK:
                return 4;
            default:
                return -1;
        }
    }

    private static int keyCodeFor(String name) {
        try {
            return KeyEvent.class.getField("KEYCODE_" + name).getInt(null);
        } catch (Exception e) {
            Log.w(TAG, "Unknown keycode: " + name, e);
            return KeyEvent.KEYCODE_UNKNOWN;
        }
    }

    private static char codepointFor(int code, boolean shift, boolean caps) {
        char base = baseChar(code);
        if (base == 0) return 0;
        if (base >= 'a' && base <= 'z') {
            return (shift ^ caps) ? Character.toUpperCase(base) : base;
        }
        if (shift) {
            char shifted = shiftedChar(code);
            if (shifted != 0) return shifted;
        }
        return base;
    }

    private static char baseChar(int code) {
        if (code >= KeyEvent.KEYCODE_A && code <= KeyEvent.KEYCODE_Z) {
            return (char) ('a' + code - KeyEvent.KEYCODE_A);
        }
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
            return (char) ('0' + code - KeyEvent.KEYCODE_0);
        }
        if (code >= KeyEvent.KEYCODE_NUMPAD_0 && code <= KeyEvent.KEYCODE_NUMPAD_9) {
            return (char) ('0' + code - KeyEvent.KEYCODE_NUMPAD_0);
        }
        switch (code) {
            case KeyEvent.KEYCODE_SPACE: return ' ';
            case KeyEvent.KEYCODE_GRAVE: return '`';
            case KeyEvent.KEYCODE_MINUS: return '-';
            case KeyEvent.KEYCODE_EQUALS: return '=';
            case KeyEvent.KEYCODE_LEFT_BRACKET: return '[';
            case KeyEvent.KEYCODE_RIGHT_BRACKET: return ']';
            case KeyEvent.KEYCODE_BACKSLASH: return '\\';
            case KeyEvent.KEYCODE_SEMICOLON: return ';';
            case KeyEvent.KEYCODE_APOSTROPHE: return '\'';
            case KeyEvent.KEYCODE_COMMA: return ',';
            case KeyEvent.KEYCODE_PERIOD: return '.';
            case KeyEvent.KEYCODE_SLASH: return '/';
            case KeyEvent.KEYCODE_NUMPAD_DOT: return '.';
            case KeyEvent.KEYCODE_NUMPAD_DIVIDE: return '/';
            case KeyEvent.KEYCODE_NUMPAD_MULTIPLY: return '*';
            case KeyEvent.KEYCODE_NUMPAD_SUBTRACT: return '-';
            case KeyEvent.KEYCODE_NUMPAD_ADD: return '+';
            default: return 0;
        }
    }

    private static char shiftedChar(int code) {
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
            return ")!@#$%^&*(".charAt(code - KeyEvent.KEYCODE_0);
        }
        switch (code) {
            case KeyEvent.KEYCODE_GRAVE: return '~';
            case KeyEvent.KEYCODE_MINUS: return '_';
            case KeyEvent.KEYCODE_EQUALS: return '+';
            case KeyEvent.KEYCODE_LEFT_BRACKET: return '{';
            case KeyEvent.KEYCODE_RIGHT_BRACKET: return '}';
            case KeyEvent.KEYCODE_BACKSLASH: return '|';
            case KeyEvent.KEYCODE_SEMICOLON: return ':';
            case KeyEvent.KEYCODE_APOSTROPHE: return '"';
            case KeyEvent.KEYCODE_COMMA: return '<';
            case KeyEvent.KEYCODE_PERIOD: return '>';
            case KeyEvent.KEYCODE_SLASH: return '?';
            default: return 0;
        }
    }
}
