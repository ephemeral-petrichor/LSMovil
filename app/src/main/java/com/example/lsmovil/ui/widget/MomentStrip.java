package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.databinding.ItemMomentBinding;

import java.util.Collections;
import java.util.List;

/** The key moments of a sign side by side. Touching one takes the player to it. */
public class MomentStrip extends LinearLayout {
    /** With fewer cells than this, the ones that exist would look too wide. */
    private static final int MIN_CELLS = 3;

    public MomentStrip(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
        setBaselineAligned(false);
    }

    /** Hides itself when the sign is a single pose, which the player already shows. */
    public void bind(String sign, SignPlayer player) {
        removeAllViews();
        LsmApp app = LsmApp.from(getContext());
        PoseClip clip = app.poses().clip(sign);
        List<Integer> moments = clip == null || !clip.hasBody ? Collections.emptyList() : clip.moments();
        setVisibility(moments.size() < 2 ? GONE : VISIBLE);
        if (moments.size() < 2) {
            return;
        }
        int gap = getResources().getDimensionPixelSize(R.dimen.option_gap);
        for (int i = 0; i < moments.size(); i++) {
            int frame = moments.get(i), next = i + 1 < moments.size() ? moments.get(i + 1) : -1;
            ItemMomentBinding cell = ItemMomentBinding.inflate(LayoutInflater.from(getContext()), this, false);
            cell.pose.showMoment(clip, frame, next, app.settings().leftHanded());
            cell.number.setText(String.valueOf(i + 1));
            cell.getRoot().setContentDescription(getContext().getString(R.string.moment_n, i + 1, moments.size()));
            cell.getRoot().setOnClickListener(v -> player.showMoment(frame));
            LayoutParams p = (LayoutParams) cell.getRoot().getLayoutParams();
            p.setMarginEnd(i + 1 < Math.max(MIN_CELLS, moments.size()) ? gap : 0);
            addView(cell.getRoot(), p);
        }
        setWeightSum(Math.max(MIN_CELLS, moments.size()));
    }
}
