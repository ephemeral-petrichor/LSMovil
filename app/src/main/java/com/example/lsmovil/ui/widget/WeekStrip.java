package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.example.lsmovil.R;
import com.example.lsmovil.data.Days;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.Streak;
import com.google.android.material.color.MaterialColors;

/** The current week, Monday to Sunday: practiced, covered by a grace day, or pending. */
public class WeekStrip extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] names = getResources().getStringArray(R.array.weekdays_short);
    private final boolean[] practiced = new boolean[7];
    private final boolean[] grace = new boolean[7];
    private int today;

    public WeekStrip(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(ResourcesCompat.getFont(context, R.font.lexend_600));
        text.setTextSize(android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP, 13, getResources().getDisplayMetrics()));
    }

    public void bind(LearnerState state, Streak streak) {
        long now = Days.today();
        today = Days.weekday(now);
        int count = 0;
        for (int i = 0; i < 7; i++) {
            long day = now - today + i;
            practiced[i] = state.activityOn(day) > 0;
            grace[i] = streak.graceDays.contains(day);
            count += practiced[i] ? 1 : 0;
        }
        setContentDescription(getResources().getQuantityString(R.plurals.week_description, count, count));
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(getDefaultSize(0, w), Math.round(text.getTextSize() * 2.7f));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cell = getWidth() / 7f, r = Math.min(cell * 0.46f, getHeight() / 2f - 2);
        float cy = getHeight() / 2f;
        float dp = getResources().getDisplayMetrics().density;
        for (int i = 0; i < 7; i++) {
            float cx = cell * (i + 0.5f);
            paint.setStyle(Paint.Style.FILL);
            int back, front;
            if (practiced[i]) {
                back = com.google.android.material.R.attr.colorTertiary;
                front = com.google.android.material.R.attr.colorOnTertiary;
            } else if (grace[i]) {
                back = com.google.android.material.R.attr.colorSecondaryContainer;
                front = com.google.android.material.R.attr.colorOnSecondaryContainer;
            } else {
                back = com.google.android.material.R.attr.colorSurfaceContainerHigh;
                front = com.google.android.material.R.attr.colorOnSurfaceVariant;
            }
            paint.setColor(MaterialColors.getColor(this, back));
            canvas.drawCircle(cx, cy, r, paint);
            if (i == today) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2 * dp);
                paint.setColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary));
                canvas.drawCircle(cx, cy, r, paint);
            }
            text.setColor(MaterialColors.getColor(this, front));
            canvas.drawText(names[i], cx, cy - (text.ascent() + text.descent()) / 2, text);
        }
    }
}
