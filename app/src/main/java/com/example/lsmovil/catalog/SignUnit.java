package com.example.lsmovil.catalog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A stop on the learning path: a family of related signs. */
public final class SignUnit {
    public static final int MAX_NEW_SIGNS = 5;

    public final String id;
    public final String title;
    public final String subtitle;
    public final List<String> signs;

    public SignUnit(String id, String title, String subtitle, List<String> signs) {
        this.id = id;
        this.title = title;
        this.subtitle = subtitle;
        this.signs = Collections.unmodifiableList(signs);
    }

    /** Splits the unit into evenly sized lessons that never introduce more than five signs. */
    public List<List<String>> lessons() {
        int count = (signs.size() + MAX_NEW_SIGNS - 1) / MAX_NEW_SIGNS;
        List<List<String>> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.add(signs.subList(i * signs.size() / count, (i + 1) * signs.size() / count));
        }
        return out;
    }
}
