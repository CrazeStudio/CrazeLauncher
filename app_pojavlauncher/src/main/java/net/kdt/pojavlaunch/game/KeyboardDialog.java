package net.kdt.pojavlaunch.game;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import net.kdt.pojavlaunch.CallbackBridge;

/** "Send custom keycode" laid out like a physical Windows keyboard. */
public final class KeyboardDialog {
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

    private KeyboardDialog() {}

    public static void show(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int gap = Math.round(2 * density);
        AlertDialog dialog = new AlertDialog.Builder(context).create();

        LinearLayout board = new LinearLayout(context);
        board.setOrientation(LinearLayout.VERTICAL);
        board.setPadding(gap * 3, gap * 3, gap * 3, gap * 3);

        for (String spec : ROWS) {
            LinearLayout row = new LinearLayout(context);
            for (String item : spec.split(" ")) {
                String[] part = item.split(":");
                int code = KeyEvent.keyCodeFromString("KEYCODE_" + part[1]);
                float weight = part.length > 2 ? Float.parseFloat(part[2]) : 1f;

                TextView key = new TextView(context);
                key.setText(part[0]);
                key.setTextColor(Color.WHITE);
                key.setTextSize(11);
                key.setGravity(Gravity.CENTER);
                GradientDrawable background = new GradientDrawable();
                background.setColor(0xFF3A3F4B);
                background.setCornerRadius(5 * density);
                key.setBackground(background);
                key.setOnClickListener(v -> {
                    dialog.dismiss();
                    CallbackBridge.sendKeyPress(code);
                });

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
}
