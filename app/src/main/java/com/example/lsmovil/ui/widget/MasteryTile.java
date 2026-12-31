package com.example.lsmovil.ui.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;
import com.example.lsmovil.domain.Leitner;
import com.google.android.material.color.MaterialColors;

/** A sign on the path. It fills up like a glass as the learner remembers it for longer. */
public class MasteryTile extends AppCompatTextView {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF();
    private final float radius;
    private final int fillColor;
    private final int emptyColor;
    private final int doneColor;
    private int box;

    public MasteryTile(Context context) {
        this(context, null);
    }

    public MasteryTile(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float dp = getResources().getDisplayMetrics().density;
        radius = 14 * dp;
        emptyColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHigh);
        fillColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimaryContainer);
        doneColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorTertiaryContainer);
        setGravity(Gravity.CENTER);
        setMinHeight(Math.round(56 * dp));
        setMinWidth(Math.round(56 * dp));
        setMaxLines(1);
        setPadding(Math.round(8 * dp), 0, Math.round(8 * dp), 0);
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(radius);
        mask.setColor(0xFFFFFFFF);
        setForeground(new RippleDrawable(ColorStateList.valueOf(MaterialColors.getColor(this,
                androidx.appcompat.R.attr.colorControlHighlight)), null, mask));
        setFocusable(true);
    }

    public void bind(Sign sign, int box) {
        this.box = box;
        boolean word = sign.kind == SignKind.WORD;
        setTextAppearance(word ? R.style.Type_LabelLarge : R.style.Type_TitleLarge);
        if (!word) {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        }
        int side = Math.round((word ? 14 : 8) * getResources().getDisplayMetrics().density);
        setPadding(side, 0, side, 0);
        setTextColor(MaterialColors.getColor(this, box == 0
                ? com.google.android.material.R.attr.colorOnSurfaceVariant
                : box >= Leitner.TOP_BOX
                ? com.google.android.material.R.attr.colorOnTertiaryContainer
                : com.google.android.material.R.attr.colorOnPrimaryContainer));
        setText(sign.label);
        setContentDescription(getResources().getString(R.string.tile_description,
                Labels.full(getContext(), sign), Labels.mastery(getContext(), box)));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        rect.set(0, 0, getWidth(), getHeight());
        clip.rewind();
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        paint.setColor(emptyColor);
        canvas.drawRect(rect, paint);
        if (box > 0) {
            paint.setColor(box >= Leitner.TOP_BOX ? doneColor : fillColor);
            canvas.drawRect(0, getHeight() * (1 - box / (float) Leitner.TOP_BOX), getWidth(), getHeight(), paint);
        }
        canvas.restore();
        super.onDraw(canvas);
    }
}
