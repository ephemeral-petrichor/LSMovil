package com.example.lsmovil.ui;

import android.animation.ObjectAnimator;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.lsmovil.ui.widget.PoseView;

/** Small helpers shared by the screens. */
public final class Ui {
    private Ui() {
    }

    /**
     * Adds system bars, cutouts and keyboard to the padding that the view already has.
     * The view that takes the top also takes the sides.
     */
    public static void insets(View view, boolean top, boolean bottom) {
        int l = view.getPaddingLeft(), t = view.getPaddingTop();
        int r = view.getPaddingRight(), b = view.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, all) -> {
            Insets i = all.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(l + (top ? i.left : 0), t + (top ? i.top : 0),
                    r + (top ? i.right : 0), b + (bottom ? i.bottom : 0));
            return all;
        });
        ViewCompat.requestApplyInsets(view);
    }

    /** A right answer, for the fingers and the ears. The eyes get it on the screen. */
    public static void good(View v) {
        Sounds.play(v.getContext(), Sounds.Effect.RIGHT);
        v.performHapticFeedback(android.os.Build.VERSION.SDK_INT >= 30
                ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.VIRTUAL_KEY);
    }

    public static void tick(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    public static void bad(View v) {
        Sounds.play(v.getContext(), Sounds.Effect.WRONG);
        v.performHapticFeedback(android.os.Build.VERSION.SDK_INT >= 30
                ? HapticFeedbackConstants.REJECT : HapticFeedbackConstants.LONG_PRESS);
    }

    /** A short entrance for a new step. Skipped when the phone has animations off. */
    public static void enter(View v) {
        if (PoseView.animationsOff(v.getContext())) {
            return;
        }
        float dp = v.getResources().getDisplayMetrics().density;
        v.setTranslationX(24 * dp);
        v.setAlpha(0f);
        v.animate().translationX(0).alpha(1f).setDuration(220)
                .setInterpolator(new DecelerateInterpolator(2f)).start();
    }

    public static void pop(View v) {
        if (PoseView.animationsOff(v.getContext())) {
            return;
        }
        ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(v,
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 0.94f, 1f),
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.94f, 1f));
        a.setDuration(260);
        a.setInterpolator(new DecelerateInterpolator(2.5f));
        a.start();
    }
}
