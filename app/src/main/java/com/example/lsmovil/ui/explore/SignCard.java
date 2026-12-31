package com.example.lsmovil.ui.explore;

import android.view.View;

import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.databinding.ItemSignBinding;
import com.example.lsmovil.ui.widget.Labels;

/** Small still picture of a sign with its name. */
final class SignCard {
    private SignCard() {
    }

    static void bind(ItemSignBinding card, Sign sign, View.OnClickListener onClick) {
        card.pose.setSign(sign.id, false);
        card.label.setText(sign.label);
        card.getRoot().setContentDescription(Labels.full(card.getRoot().getContext(), sign));
        card.getRoot().setOnClickListener(onClick);
    }
}
