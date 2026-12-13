package net.kdt.pojavlaunch.game.platform.input.gamepad;

import android.content.Context;
import android.view.KeyEvent;
import android.view.MotionEvent;

import net.kdt.pojavlaunch.game.platform.input.PlatformGamepad;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;

import fr.spse.gamepad_remapper.GamepadHandler;
import fr.spse.gamepad_remapper.RemapperManager;
import git.artdeell.dnbootstrap.glfw.GLFW;
import git.artdeell.dnbootstrap.glfw.GamepadKeycodes;

/**
 * GLFW Gamepad implementation
 */
public class GLFWGamepad implements PlatformGamepad, GamepadHandler {
    /** Base radial deadzone for the sticks, scaled by the user's deadzone preference. */
    private static final float STICK_DEADZONE = 0.15f;

    private final RemapperManager mRemapperManager;
    private final Context mContext;
    private boolean gamepadConnected = false;
    private float mLeftX, mLeftY, mRightX, mRightY;
    public GLFWGamepad(Context context, RemapperManager remapperManager){
        this.mContext = context;
        this.mRemapperManager = remapperManager;
    }

    /**
     * Games read these axes directly, so a stick that rests slightly off-centre would turn the
     * camera on its own. Treat a stick inside the deadzone as centred.
     */
    private static void putStick(int axisX, int axisY, float x, float y) {
        float deadzone = STICK_DEADZONE * LauncherPreferences.PREF_DEADZONE_SCALE;
        if (Math.hypot(x, y) < deadzone) {
            x = 0f;
            y = 0f;
        }
        GLFW.gamepadAxisBuffer.put(axisX, x);
        GLFW.gamepadAxisBuffer.put(axisY, y);
    }

    public void handleGamepadInput(int keycode, float value) {
        if(!gamepadConnected) {
            GLFW.nativeNotifyGamepadConnected();
            gamepadConnected = true;
        }
        int gKeycode = -1, gAxis = -1;
        boolean normalize = false;
        switch (keycode) {
            case KeyEvent.KEYCODE_BUTTON_A: gKeycode = GamepadKeycodes.BUTTON_A; break;
            case KeyEvent.KEYCODE_BUTTON_B: gKeycode = GamepadKeycodes.BUTTON_B; break;
            case KeyEvent.KEYCODE_BUTTON_X: gKeycode = GamepadKeycodes.BUTTON_X; break;
            case KeyEvent.KEYCODE_BUTTON_Y: gKeycode = GamepadKeycodes.BUTTON_Y; break;
            case KeyEvent.KEYCODE_BUTTON_L1: gKeycode = GamepadKeycodes.BUTTON_LEFT_BUMPER; break;
            case KeyEvent.KEYCODE_BUTTON_R1: gKeycode = GamepadKeycodes.BUTTON_RIGHT_BUMPER; break;
            case KeyEvent.KEYCODE_BUTTON_L2:
            case MotionEvent.AXIS_LTRIGGER:
                gAxis = GamepadKeycodes.AXIS_LEFT_TRIGGER;
                normalize = true;
                break;
            case KeyEvent.KEYCODE_BUTTON_R2:
            case MotionEvent.AXIS_RTRIGGER:
                gAxis = GamepadKeycodes.AXIS_RIGHT_TRIGGER;
                normalize = true;
                break;
            case KeyEvent.KEYCODE_BUTTON_THUMBL: gKeycode = GamepadKeycodes.BUTTON_LEFT_THUMB; break;
            case KeyEvent.KEYCODE_BUTTON_THUMBR: gKeycode = GamepadKeycodes.BUTTON_RIGHT_THUMB; break;
            case KeyEvent.KEYCODE_BUTTON_START: gKeycode = GamepadKeycodes.BUTTON_START; break;
            case KeyEvent.KEYCODE_BUTTON_SELECT: gKeycode = GamepadKeycodes.BUTTON_BACK; break;
            case KeyEvent.KEYCODE_DPAD_UP: gKeycode = GamepadKeycodes.BUTTON_DPAD_UP; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: gKeycode = GamepadKeycodes.BUTTON_DPAD_DOWN; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: gKeycode = GamepadKeycodes.BUTTON_DPAD_LEFT; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: gKeycode = GamepadKeycodes.BUTTON_DPAD_RIGHT; break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
                // Behave the same way as the Gamepad here, as GLFW doesn't have a keycode
                // for the dpad center.
                GLFW.gamepadButtonBuffer.put(GamepadKeycodes.BUTTON_DPAD_UP, GamepadKeycodes.GLFW_RELEASE);
                GLFW.gamepadButtonBuffer.put(GamepadKeycodes.BUTTON_DPAD_DOWN, GamepadKeycodes.GLFW_RELEASE);
                GLFW.gamepadButtonBuffer.put(GamepadKeycodes.BUTTON_DPAD_LEFT, GamepadKeycodes.GLFW_RELEASE);
                GLFW.gamepadButtonBuffer.put(GamepadKeycodes.BUTTON_DPAD_RIGHT, GamepadKeycodes.GLFW_RELEASE);
                return;
            case MotionEvent.AXIS_X:
                mLeftX = value;
                putStick(GamepadKeycodes.AXIS_LEFT_X, GamepadKeycodes.AXIS_LEFT_Y, mLeftX, mLeftY);
                return;
            case MotionEvent.AXIS_Y:
                mLeftY = value;
                putStick(GamepadKeycodes.AXIS_LEFT_X, GamepadKeycodes.AXIS_LEFT_Y, mLeftX, mLeftY);
                return;
            case MotionEvent.AXIS_Z:
                mRightX = value;
                putStick(GamepadKeycodes.AXIS_RIGHT_X, GamepadKeycodes.AXIS_RIGHT_Y, mRightX, mRightY);
                return;
            case MotionEvent.AXIS_RZ:
                mRightY = value;
                putStick(GamepadKeycodes.AXIS_RIGHT_X, GamepadKeycodes.AXIS_RIGHT_Y, mRightX, mRightY);
                return;
            case MotionEvent.AXIS_HAT_X:
                GLFW.gamepadButtonBuffer.put(
                        GamepadKeycodes.BUTTON_DPAD_LEFT,
                        value < -0.85 ? GamepadKeycodes.GLFW_PRESS : GamepadKeycodes.GLFW_RELEASE
                );
                GLFW.gamepadButtonBuffer.put(
                        GamepadKeycodes.BUTTON_DPAD_RIGHT,
                        value > 0.85 ? GamepadKeycodes.GLFW_PRESS : GamepadKeycodes.GLFW_RELEASE
                );
                return;
            case MotionEvent.AXIS_HAT_Y:
                GLFW.gamepadButtonBuffer.put(
                        GamepadKeycodes.BUTTON_DPAD_UP,
                        value < -0.85 ? GamepadKeycodes.GLFW_PRESS : GamepadKeycodes.GLFW_RELEASE
                );
                GLFW.gamepadButtonBuffer.put(
                        GamepadKeycodes.BUTTON_DPAD_DOWN,
                        value > 0.85 ? GamepadKeycodes.GLFW_PRESS : GamepadKeycodes.GLFW_RELEASE
                );
                return;
        }
        if(gKeycode != -1) {
            GLFW.gamepadButtonBuffer.put(gKeycode, value > 0.85 ? GamepadKeycodes.GLFW_PRESS : GamepadKeycodes.GLFW_RELEASE);
        }
        if(gAxis != -1) {
            if(normalize) value = value * 2 - 1;
            GLFW.gamepadAxisBuffer.put(gAxis, value);
        }
    }

    @Override
    public void sendKeyEvent(KeyEvent event) {
        this.mRemapperManager.handleKeyEventInput(mContext, event, this);
    }

    @Override
    public void sendMotionEvent(MotionEvent event) {
        this.mRemapperManager.handleMotionEventInput(mContext, event, this);
    }

    @Override
    public void onDestroy() {
        gamepadConnected = false;
        // Don't leave the last stick position behind for the game to keep reading.
        mLeftX = mLeftY = mRightX = mRightY = 0f;
        putStick(GamepadKeycodes.AXIS_LEFT_X, GamepadKeycodes.AXIS_LEFT_Y, 0f, 0f);
        putStick(GamepadKeycodes.AXIS_RIGHT_X, GamepadKeycodes.AXIS_RIGHT_Y, 0f, 0f);
    }
}
