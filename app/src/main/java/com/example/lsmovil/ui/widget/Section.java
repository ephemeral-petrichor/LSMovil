package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.data.Settings;

/**
 * A part of a screen that folds under its title. What the learner folds stays folded the next
 * time, in every sign.
 */
public class Section extends LinearLayout {
    private static final long FOLD_MS = 220;
    private final SectionHeader header;
    private final LinearLayout content;
    private final String key;
    private boolean ready;

    public Section(Context c, @Nullable AttributeSet attrs) {
        super(c, attrs);
        setOrientation(VERTICAL);
        header = new SectionHeader(c);
        TypedArray look = c.obtainStyledAttributes(new int[]{com.google.android.material.R.attr.textAppearanceTitleLarge});
        TextViewCompat.setTextAppearance(header, look.getResourceId(0, 0));
        look.recycle();
        TypedArray a = c.obtainStyledAttributes(attrs, R.styleable.Section);
        header.setText(a.getString(R.styleable.Section_sectionTitle));
        key = a.getString(R.styleable.Section_sectionKey);
        a.recycle();
        content = new LinearLayout(c);
        content.setOrientation(VERTICAL);
        super.addView(header, -1, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        super.addView(content, -1, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        ready = true;
        if (!isInEditMode()) {
            show(!settings().folded().contains(key), false);
            header.setOnClickListener(v -> toggle());
        }
    }

    private Settings settings() {
        return LsmApp.from(getContext()).settings();
    }

    /** Everything written inside the section in a layout goes under the title. */
    @Override
    public void addView(View child, int index, ViewGroup.LayoutParams params) {
        if (ready) {
            content.addView(child, index, params);
        } else {
            super.addView(child, index, params);
        }
    }

    private void toggle() {
        boolean open = content.getVisibility() != VISIBLE;
        settings().setFolded(key, !open);
        if (!PoseView.animationsOff(getContext()) && getParent() instanceof ViewGroup) {
            TransitionManager.beginDelayedTransition((ViewGroup) getParent(), new AutoTransition()
                    .setOrdering(AutoTransition.ORDERING_TOGETHER).setDuration(FOLD_MS)
                    // The scene in 3D has its own window and must not take part.
                    .excludeTarget(SignPlayer.class, true).excludeChildren(SignPlayer.class, true));
        }
        show(open, true);
    }

    private void show(boolean open, boolean animate) {
        content.setVisibility(open ? VISIBLE : GONE);
        header.setOpen(open, animate);
    }
}
