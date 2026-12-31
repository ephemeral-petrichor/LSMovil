package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import com.example.lsmovil.R;

/** Places children in rows and wraps when a row is full. */
public class FlowLayout extends ViewGroup {
    private final int gap;
    private final boolean centered;

    public FlowLayout(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        gap = Math.round(8 * getResources().getDisplayMetrics().density);
        TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.FlowLayout);
        centered = a.getBoolean(R.styleable.FlowLayout_centered, false);
        a.recycle();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE / 2 : MeasureSpec.getSize(widthSpec);
        measureChildren(MeasureSpec.makeMeasureSpec(width - getPaddingLeft() - getPaddingRight(),
                MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(place(width, false), heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        place(r - l, true);
    }

    private int place(int width, boolean layout) {
        int y = getPaddingTop(), room = width - getPaddingStart() - getPaddingEnd();
        int from = 0;
        while (from < getChildCount()) {
            // Measure one row, then lay it out.
            int used = 0, height = 0, to = from;
            for (; to < getChildCount(); to++) {
                View c = getChildAt(to);
                if (c.getVisibility() == GONE) {
                    continue;
                }
                int next = used + (used == 0 ? 0 : gap) + c.getMeasuredWidth();
                if (used > 0 && next > room) {
                    break;
                }
                used = next;
                height = Math.max(height, c.getMeasuredHeight());
            }
            if (layout) {
                layoutRow(from, to, width, y, getPaddingStart() + (centered ? Math.max(0, room - used) / 2 : 0));
            }
            y += height + (to < getChildCount() ? gap : 0);
            from = to;
        }
        return y + getPaddingBottom();
    }

    private void layoutRow(int from, int to, int width, int y, int x) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = from; i < to; i++) {
            View c = getChildAt(i);
            if (c.getVisibility() != GONE) {
                int left = rtl ? width - x - c.getMeasuredWidth() : x;
                c.layout(left, y, left + c.getMeasuredWidth(), y + c.getMeasuredHeight());
                x += c.getMeasuredWidth() + gap;
            }
        }
    }
}
