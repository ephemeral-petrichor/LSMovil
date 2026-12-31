package com.example.lsmovil.ui.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.Gravity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import com.example.lsmovil.R;
import com.google.android.material.color.MaterialColors;

/** Title of a section that opens and closes, with an arrow that says which one it is. */
public class SectionHeader extends AppCompatTextView {
    private static final long TURN_MS = 200;
    private final Drawable arrow;
    private final int size;
    private boolean open = true;
    /** From 0, closed, to 1, open. */
    private float turn = 1;
    @Nullable
    private ValueAnimator turning;

    public SectionHeader(Context c) {
        this(c, null);
    }

    public SectionHeader(Context c, @Nullable AttributeSet attrs) {
        super(c, attrs);
        float dp = getResources().getDisplayMetrics().density;
        size = Math.round(24 * dp);
        arrow = AppCompatResources.getDrawable(c, R.drawable.ic_expand).mutate();
        arrow.setTint(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant));
        setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface));
        setMinHeight(Math.round(48 * dp));
        setGravity(Gravity.CENTER_VERTICAL);
        setPaddingRelative(0, 0, size + Math.round(12 * dp), 0);
        setBackgroundResource(R.drawable.bg_section);
        ViewCompat.setAccessibilityHeading(this, true);
        ViewCompat.setAccessibilityDelegate(this, new AccessibilityDelegateCompat() {
            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull android.view.View host,
                                                          @NonNull AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Button");
                info.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_CLICK,
                        c.getString(open ? R.string.section_close : R.string.section_open)));
            }
        });
        setOpen(true, false);
    }

    public void setOpen(boolean open, boolean animate) {
        this.open = open;
        ViewCompat.setStateDescription(this, getContext().getString(open ? R.string.section_is_open : R.string.section_is_closed));
        float goal = open ? 1 : 0;
        if (turning != null) {
            turning.cancel();
        }
        if (!animate || PoseView.animationsOff(getContext())) {
            turn = goal;
            invalidate();
            return;
        }
        // Lists use animate() for their own movements and would stop it, so the arrow has its own animator.
        turning = ValueAnimator.ofFloat(turn, goal).setDuration(TURN_MS);
        turning.addUpdateListener(a -> {
            turn = (float) a.getAnimatedValue();
            invalidate();
        });
        turning.start();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int left = getScrollX() + (rtl ? 0 : getWidth() - size), top = getScrollY() + (getHeight() - size) / 2;
        canvas.save();
        canvas.rotate(180 * turn, left + size / 2f, top + size / 2f);
        arrow.setBounds(left, top, left + size, top + size);
        arrow.draw(canvas);
        canvas.restore();
    }
}
