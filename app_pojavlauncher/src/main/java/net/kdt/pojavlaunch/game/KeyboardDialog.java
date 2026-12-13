package net.kdt.pojavlaunch.game;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import net.kdt.pojavlaunch.CallbackBridge;
import net.kdt.pojavlaunch.LwjglGlfwKeycode;

import java.util.ArrayList;
import java.util.List;

/** "Send custom keycode" laid out like a physical Windows keyboard. */
public final class KeyboardDialog {
    private static final String TAG = "KeyboardDialog";
    private static final int KEY_BACKGROUND = 0xFF3A3F4B;
    private static final int KEY_BACKGROUND_ACTIVE = 0xFF22C55E;

    // Each key is label:ANDROID_NAME or label:ANDROID_NAME:width
    private static final String[] ROWS = {
            "Esc:ESCAPE:1.5 F1:F1 F2:F2 F3:F3 F4:F4 F5:F5 F6:F6 F7:F7 F8:F8 F9:F9 F10:F10 F11:F11 F12:F12",
            "`:GRAVE 1:1 2:2 3:3 4:4 5:5 6:6 7:7 8:8 9:9 0:0 -:MINUS =:EQUALS ⌫:DEL:2",
            "Tab:TAB:1.5 Q:Q W:W E:E R:R T:T Y:Y U:U I:I O:O P:P [:LEFT_BRACKET ]:RIGHT_BRACKET \\:BACKSLASH:1.5",
            "Caps:CAPS_LOCK:1.8 A:A S:S D:D F:F G:G H:H J:J K:K L:L ;:SEMICOLON ':APOSTROPHE Enter:ENTER:2.2",
            "Shift:SHIFT_LEFT:2.3 Z:Z X:X C:C V:V B:B N:N M:M ,:COMMA .:PERIOD /:SLASH Shift:SHIFT_RIGHT:2.7",
            "Ctrl:CTRL_LEFT:1.5 Alt:ALT_LEFT:1.5 Space:SPACE:6 Alt:ALT_RIGHT Ctrl:CTRL_RIGHT ←:DPAD_LEFT ↑:DPAD_UP ↓:DPAD_DOWN →:DPAD_RIGHT",
            "Ins:INSERT Home:MOVE_HOME PgUp:PAGE_UP PgDn:PAGE_DOWN End:MOVE_END Pause:BREAK Num:NUM_LOCK",
            "N0:NUMPAD_0 N1:NUMPAD_1 N2:NUMPAD_2 N3:NUMPAD_3 N4:NUMPAD_4 N5:NUMPAD_5 N6:NUMPAD_6 N7:NUMPAD_7 N8:NUMPAD_8 N9:NUMPAD_9 N/:NUMPAD_DIVIDE N*:NUMPAD_MULTIPLY N-:NUMPAD_SUBTRACT N+:NUMPAD_ADD N.:NUMPAD_DOT NEnt:NUMPAD_ENTER"
    };

    // shift, ctrl, alt, caps lock, num lock
    private static final boolean[] MODIFIERS = new boolean[5];
    private static final List<TextView> MODIFIER_VIEWS = new ArrayList<>();

    private KeyboardDialog() {}

    public static void show(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int gap = Math.round(2 * density);
        AlertDialog dialog = new AlertDialog.Builder(context).create();
        dialog.setCanceledOnTouchOutside(true);

        resetModifiers();

        LinearLayout board = new LinearLayout(context);
        board.setOrientation(LinearLayout.VERTICAL);
        board.setPadding(gap * 3, gap * 3, gap * 3, gap * 3);

        // Title / close row
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(context);
        title.setText("Send custom keycode");
        title.setTextColor(Color.WHITE);
        title.setTextSize(13);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView done = new TextView(context);
        done.setText("Done");
        done.setTextColor(Color.WHITE);
        done.setTextSize(12);
        done.setGravity(Gravity.CENTER);
        GradientDrawable doneBg = new GradientDrawable();
        doneBg.setColor(KEY_BACKGROUND_ACTIVE);
        doneBg.setCornerRadius(5 * density);
        done.setBackground(doneBg);
        done.setPadding(gap * 8, gap * 4, gap * 8, gap * 4);
        done.setOnClickListener(v -> dialog.dismiss());
        header.addView(done);
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerParams.setMargins(gap, gap, gap, gap * 2);
        board.addView(header, headerParams);

        for (String spec : ROWS) {
            LinearLayout row = new LinearLayout(context);
            for (String item : spec.split(" ")) {
                String[] part = item.split(":");
                if (part.length < 2) continue;
                int code = keyCodeFor(part[1]);
                float weight = part.length > 2 ? Float.parseFloat(part[2]) : 1f;

                TextView key = new TextView(context);
                key.setText(part[0]);
                key.setTextColor(Color.WHITE);
                key.setTextSize(11);
                key.setGravity(Gravity.CENTER);
                key.setTag(code);
                applyKeyBackground(key, density, false);

                int modifierIndex = modifierIndex(code);
                if (modifierIndex >= 0) {
                    MODIFIER_VIEWS.add(key);
                    key.setOnClickListener(v -> {
                        MODIFIERS[modifierIndex] = !MODIFIERS[modifierIndex];
                        refreshModifierHighlights(density);
                    });
                } else {
                    key.setOnClickListener(v -> {
                        sendKey(code, MODIFIERS);
                        refreshModifierHighlights(density);
                    });
                }

                LinearLayout.LayoutParams params =
                        new LinearLayout.LayoutParams(0, Math.round(38 * density), weight);
                params.setMargins(gap, gap, gap, gap);
                row.addView(key, params);
            }
            board.addView(row);
        }

        // Full width in landscape; scrolls sideways on narrow screens so keys stay tappable.
        int width = Math.max(Math.round(640 * density),
                context.getResources().getDisplayMetrics().widthPixels - Math.round(24 * density));
        HorizontalScrollView sideways = new HorizontalScrollView(context);
        sideways.addView(board, new ViewGroup.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(sideways);

        dialog.setView(scroll);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(0xF21E2128));
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static void resetModifiers() {
        for (int i = 0; i < MODIFIERS.length; i++) MODIFIERS[i] = false;
        MODIFIER_VIEWS.clear();
    }

    private static void refreshModifierHighlights(float density) {
        for (TextView view : MODIFIER_VIEWS) {
            Object tag = view.getTag();
            int code = tag instanceof Integer ? (Integer) tag : KeyEvent.KEYCODE_UNKNOWN;
            int index = modifierIndex(code);
            applyKeyBackground(view, density, index >= 0 && MODIFIERS[index]);
        }
    }

    private static void applyKeyBackground(TextView key, float density, boolean active) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(active ? KEY_BACKGROUND_ACTIVE : KEY_BACKGROUND);
        background.setCornerRadius(5 * density);
        key.setBackground(background);
    }

    private static void sendKey(int code, boolean[] modifiers) {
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

    /**
     * Resolve Android key constants by name. KeyEvent.keyCodeFromString is only available on
     * API 29+, while the launcher supports API 21+, so reflection over the public constants is
     * used instead.
     */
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
