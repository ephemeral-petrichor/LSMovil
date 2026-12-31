package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.domain.Look;
import com.example.lsmovil.three.Scenery;
import com.example.lsmovil.three.SignerStage;
import com.example.lsmovil.three.Studio;

/** A stage without controls for covers and celebrations: the signer in 3D, or the drawing. */
public class SignWindow extends FrameLayout {
    private final SignerStage signer;
    private final PoseView drawing;

    public SignWindow(Context c, @Nullable AttributeSet attrs) {
        super(c, attrs);
        LayoutParams all = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        setBackgroundResource(R.drawable.bg_stage);
        setClipToOutline(true);
        if (LsmApp.from(c).settings().threeD() && Studio.supported(c)) {
            signer = new SignerStage(c);
            // The padding belongs to the picture, which fills the whole window.
            signer.setPadding(getPaddingLeft(), getPaddingTop(), getPaddingRight(), getPaddingBottom());
            setPadding(0, 0, 0, 0);
            drawing = null;
            addView(waiting(c), all);
            addView(signer, all);
        } else {
            signer = null;
            drawing = new PoseView(c);
            addView(drawing, all);
        }
    }

    /** The place where the signer is about to appear. */
    static ImageView waiting(Context c) {
        ImageView v = new ImageView(c);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        v.setAlpha(0.6f);
        Scenery.show(v, LsmApp.from(c).settings().look().get(Look.Slot.PLACE));
        return v;
    }

    /** Null when the phone shows the drawing. */
    @Nullable
    public SignerStage signer() {
        return signer;
    }

    public void setSign(String id) {
        if (signer != null) {
            signer.setSign(id, true);
            signer.setCloseUp(false);
        } else {
            drawing.setSign(id, true);
        }
    }

    /** Shows a sign to be read: letters and numbers from close. */
    public void ask(String id) {
        if (signer != null) {
            signer.setSign(id, true);
        } else {
            drawing.setSign(id, true);
        }
    }

    /** Whether the sign can be seen already. The first scene takes a moment. */
    public boolean isReady() {
        return signer == null || signer.isSeen();
    }

    /** Applause. The drawing makes a sign instead. */
    public void cheer(String otherwise) {
        if (signer != null) {
            signer.cheer();
        } else {
            drawing.setSign(otherwise, true);
        }
    }
}
