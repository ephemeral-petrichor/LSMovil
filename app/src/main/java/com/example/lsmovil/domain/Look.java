package com.example.lsmovil.domain;

import java.util.EnumMap;
import java.util.Map;

/** How the signer looks: one item for each slot. */
public final class Look {
    public enum Slot { BODY, SKIN, HAIR, HAIR_COLOR, EYES, TOP, TOP_COLOR, PATTERN, EXTRA, PLACE }

    private final EnumMap<Slot, String> items = new EnumMap<>(Slot.class);

    public Look() {
        for (Slot s : Slot.values()) {
            items.put(s, Wardrobe.of(s).get(0).id);
        }
    }

    public Look(Look other) {
        items.putAll(other.items);
    }

    /** Unknown ids are ignored, so that an old version can read the choice of a new one. */
    public static Look decode(String text) {
        Look l = new Look();
        if (text != null) {
            for (String pair : text.split(";")) {
                int i = pair.indexOf('=');
                for (Slot s : Slot.values()) {
                    if (i > 0 && s.name().equals(pair.substring(0, i))) {
                        l.wear(s, pair.substring(i + 1));
                    }
                }
            }
        }
        return l;
    }

    public String encode() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<Slot, String> e : items.entrySet()) {
            out.append(out.length() == 0 ? "" : ";").append(e.getKey().name()).append('=').append(e.getValue());
        }
        return out.toString();
    }

    public String get(Slot slot) {
        return items.get(slot);
    }

    public void wear(Slot slot, String id) {
        for (Wardrobe.Item i : Wardrobe.of(slot)) {
            if (i.id.equals(id)) {
                items.put(slot, id);
            }
        }
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Look && ((Look) o).items.equals(items);
    }

    @Override
    public int hashCode() {
        return items.hashCode();
    }
}
