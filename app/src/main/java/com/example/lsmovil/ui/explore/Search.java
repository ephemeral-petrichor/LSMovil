package com.example.lsmovil.ui.explore;

import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;

import java.text.Normalizer;
import java.util.Locale;

/** Search that forgives missing accents. Ñ is a different letter, so it is kept. */
final class Search {
    private Search() {
    }

    static String fold(String text) {
        String kept = text.toLowerCase(Locale.ROOT).replace('ñ', '\u0001');
        return Normalizer.normalize(kept, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('\u0001', 'ñ');
    }

    /** @param query already folded */
    static boolean matches(Sign sign, String unitTitle, String query) {
        if (query.isEmpty()) {
            return true;
        }
        String label = fold(sign.label);
        if (sign.kind != SignKind.WORD && query.length() == 1) {
            return label.equals(query);
        }
        return label.contains(query) || fold(unitTitle).contains(query);
    }
}
