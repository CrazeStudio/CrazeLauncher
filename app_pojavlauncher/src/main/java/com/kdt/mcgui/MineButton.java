package com.kdt.mcgui;

import android.content.*;
import android.util.*;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import git.artdeell.mojo.R;

public class MineButton extends androidx.appcompat.widget.AppCompatButton {
	
	public MineButton(Context ctx) {
		this(ctx, null);
	}
	
	public MineButton(Context ctx, AttributeSet attrs) {
		super(ctx, attrs);
		init();
	}

	public void init() {
		setTypeface(ResourcesCompat.getFont(getContext(), R.font.noto_sans_bold));
		setBackground(ResourcesCompat.getDrawable(getResources(), R.drawable.mine_button_background, null));
		// Dark text on the pastel button; disabled state falls back to muted grey.
		setTextColor(new android.content.res.ColorStateList(
				new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
				new int[]{
						ContextCompat.getColor(getContext(), R.color.craze_text_muted),
						ContextCompat.getColor(getContext(), R.color.craze_on_accent)
				}));
		setAllCaps(false);
		setStateListAnimator(null);
		setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimensionPixelSize(R.dimen._13ssp));
	}

}
