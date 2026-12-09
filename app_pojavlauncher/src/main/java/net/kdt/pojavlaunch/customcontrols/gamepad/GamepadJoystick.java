package net.kdt.pojavlaunch.customcontrols.gamepad;

import static net.kdt.pojavlaunch.prefs.LauncherPreferences.PREF_DEADZONE_SCALE;

import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;


import net.kdt.pojavlaunch.utils.MathUtils;

public class GamepadJoystick {

    //Directions
    public static final int DIRECTION_NONE = -1; //GamepadJoystick at the center

    public static final int DIRECTION_EAST = 0;
    public static final int DIRECTION_NORTH_EAST = 1;
    public static final int DIRECTION_NORTH = 2;
    public static final int DIRECTION_NORTH_WEST = 3;
    public static final int DIRECTION_WEST = 4;
    public static final int DIRECTION_SOUTH_WEST = 5;
    public static final int DIRECTION_SOUTH = 6;
    public static final int DIRECTION_SOUTH_EAST = 7;

    /** Base deadzone (0-1) applied to stick values; below it the stick is treated as centered. */
    private static float DEADZONE = 0.15f;

    public static void setDeadzoneScale(float scale) {
        DEADZONE = 0.15f * scale;
    }

    private final InputDevice mInputDevice;

    private final int mHorizontalAxis;
    private final int mVerticalAxis;
    private float mVerticalAxisValue = 0;
    private float mHorizontalAxisValue = 0;

    public GamepadJoystick(int horizontalAxis, int verticalAxis, InputDevice device){
        mHorizontalAxis = horizontalAxis;
        mVerticalAxis = verticalAxis;
        this.mInputDevice = device;
    }

    public double getAngleRadian(){
        //From -PI to PI
        return -Math.atan2(getVerticalAxis(), getHorizontalAxis());
    }


    public double getAngleDegree(){
        //From 0 to 360 degrees
        double result = Math.toDegrees(getAngleRadian());
        if(result < 0) result += 360;

        return result;
    }

    public double getMagnitude(){
        float x = Math.abs(getHorizontalAxis());
        float y = Math.abs(getVerticalAxis());

        return MathUtils.dist(0,0, x, y);
    }

    public float getVerticalAxis(){
        return applyDeadzone(mVerticalAxisValue);
    }

    public float getHorizontalAxis(){
        return applyDeadzone(mHorizontalAxisValue);
    }

    /** If the combined stick magnitude (from raw values) is below the deadzone, report 0 so drift doesn't move the cursor. */
    private float applyDeadzone(float value) {
        double mag = MathUtils.dist(0, 0, Math.abs(mHorizontalAxisValue), Math.abs(mVerticalAxisValue));
        if (mag < DEADZONE) return 0f;
        return value;
    }

    public static boolean isJoystickEvent(MotionEvent event){
        return (event.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && event.getAction() == MotionEvent.ACTION_MOVE;
    }


    public int getHeightDirection(){
        if(getMagnitude() == 0) return DIRECTION_NONE;
        return ((int) ((getAngleDegree()+22.5)/45)) % 8;
    }


    /* Setters */
    public void setXAxisValue(float value){
        this.mHorizontalAxisValue = value;
    }

    public void setYAxisValue(float value){
        this.mVerticalAxisValue = value;
    }
}
