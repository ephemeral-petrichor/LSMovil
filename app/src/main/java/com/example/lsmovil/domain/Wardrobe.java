package com.example.lsmovil.domain;

import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignUnit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Everything the signer can wear and every place to visit. Each item says what opens it, and the
 * answer is always something the learner did. Nothing is bought, drawn by luck or lost.
 */
public final class Wardrobe {
    /** What opens an item. */
    public enum Need {
        /** From the first day. */
        NONE,
        /** All the signs of a unit were met. The argument is the unit. */
        UNIT,
        /** Signs met. */
        SIGNS,
        /** Days with practice, in a row or not. */
        DAYS,
        /** Signs of the collection that reached jade or more. */
        JADE,
        /** Achievements. */
        ACHIEVEMENTS,
        /** Words spelled with the camera. */
        SPELLED,
        /** Challenges finished. */
        CHALLENGES
    }

    public static final class Item {
        public final String id;
        public final Look.Slot slot;
        public final Need need;
        public final int amount;
        /** Only for units. */
        public final String unit;

        Item(Look.Slot slot, String id, Need need, int amount, String unit) {
            this.slot = slot;
            this.id = id;
            this.need = need;
            this.amount = amount;
            this.unit = unit;
        }

        /** Unique among all the slots. */
        public String key() {
            return slot.name() + "." + id;
        }
    }

    private static final Map<Look.Slot, List<Item>> ITEMS = new EnumMap<>(Look.Slot.class);

    static {
        // How a person is never has to be earned.
        free(Look.Slot.BODY, "mujer", "hombre");
        free(Look.Slot.SKIN, "canela", "miel", "arena", "cacao", "cafe", "trigo");
        free(Look.Slot.HAIR, "corto", "melena", "rizos", "trenzas", "afro", "largo", "chongo", "ninguno");
        add(Look.Slot.HAIR, "cresta", Need.UNIT, 0, "movimiento");
        free(Look.Slot.HAIR_COLOR, "negro", "castano", "cobrizo", "rubio", "canas");
        add(Look.Slot.HAIR_COLOR, "azul", Need.DAYS, 5, null);
        add(Look.Slot.HAIR_COLOR, "turquesa", Need.DAYS, 12, null);
        add(Look.Slot.HAIR_COLOR, "magenta", Need.DAYS, 20, null);
        free(Look.Slot.EYES, "ojos_cafe", "ojos_miel", "ojos_verde", "ojos_azul", "ojos_gris");
        add(Look.Slot.EYES, "ojos_violeta", Need.JADE, 25, null);
        free(Look.Slot.TOP, "playera");
        add(Look.Slot.TOP, "sudadera", Need.UNIT, 0, "vocales");
        add(Look.Slot.TOP, "bufanda", Need.UNIT, 0, "sensaciones");
        add(Look.Slot.TOP, "overol", Need.UNIT, 0, "animales");
        add(Look.Slot.TOP, "chamarra", Need.UNIT, 0, "acciones");
        free(Look.Slot.TOP_COLOR, "marino", "teja", "jade");
        add(Look.Slot.TOP_COLOR, "mostaza", Need.SIGNS, 10, null);
        add(Look.Slot.TOP_COLOR, "grana", Need.SIGNS, 20, null);
        add(Look.Slot.TOP_COLOR, "lavanda", Need.SIGNS, 35, null);
        add(Look.Slot.TOP_COLOR, "carbon", Need.SIGNS, 50, null);
        add(Look.Slot.TOP_COLOR, "hueso", Need.SIGNS, 65, null);
        add(Look.Slot.TOP_COLOR, "rosa", Need.SIGNS, 80, null);
        add(Look.Slot.TOP_COLOR, "nocturno", Need.SIGNS, 100, null);
        free(Look.Slot.PATTERN, "liso");
        add(Look.Slot.PATTERN, "rayas", Need.UNIT, 0, "arriba");
        add(Look.Slot.PATTERN, "degradado", Need.UNIT, 0, "punos");
        add(Look.Slot.PATTERN, "bordado", Need.UNIT, 0, "familia");
        add(Look.Slot.PATTERN, "greca", Need.UNIT, 0, "preguntas");
        add(Look.Slot.PATTERN, "mangas", Need.UNIT, 0, "lado");
        add(Look.Slot.PATTERN, "estrellas", Need.UNIT, 0, "meses");
        free(Look.Slot.EXTRA, "nada", "lentes", "aretes");
        add(Look.Slot.EXTRA, "lentes_cuadrados", Need.UNIT, 0, "numeros1");
        add(Look.Slot.EXTRA, "gorra", Need.UNIT, 0, "numeros2");
        add(Look.Slot.EXTRA, "audifonos", Need.SPELLED, 5, null);
        add(Look.Slot.EXTRA, "flores", Need.UNIT, 0, "salud");
        free(Look.Slot.PLACE, "estudio");
        add(Look.Slot.PLACE, "plaza", Need.CHALLENGES, 3, null);
        add(Look.Slot.PLACE, "playa", Need.CHALLENGES, 9, null);
        add(Look.Slot.PLACE, "desierto", Need.CHALLENGES, 18, null);
        add(Look.Slot.PLACE, "selva", Need.UNIT, 0, "dias");
        add(Look.Slot.PLACE, "cempasuchil", Need.UNIT, 0, "tiempo");
        add(Look.Slot.PLACE, "feria", Need.ACHIEVEMENTS, 8, null);
        add(Look.Slot.PLACE, "cosmos", Need.JADE, 50, null);
    }

    private Wardrobe() {
    }

    private static void free(Look.Slot slot, String... ids) {
        for (String id : ids) {
            add(slot, id, Need.NONE, 0, null);
        }
    }

    private static void add(Look.Slot slot, String id, Need need, int amount, String unit) {
        if (!ITEMS.containsKey(slot)) {
            ITEMS.put(slot, new ArrayList<>());
        }
        ITEMS.get(slot).add(new Item(slot, id, need, amount, unit));
    }

    public static List<Item> of(Look.Slot slot) {
        return Collections.unmodifiableList(ITEMS.get(slot));
    }

    /** What was done and what is needed, both in the unit of the item. */
    public static int[] progress(Item item, Catalog catalog, LearnerState s) {
        switch (item.need) {
            case UNIT:
                SignUnit unit = catalog.unit(item.unit);
                int n = 0;
                for (String id : unit.signs) {
                    n += s.knows(id) ? 1 : 0;
                }
                return new int[]{n, unit.signs.size()};
            case SIGNS:
                return pair(s.knownCount(), item.amount);
            case DAYS:
                return pair(s.activity().size(), item.amount);
            case JADE:
                int jade = 0;
                for (Sign sign : catalog.all()) {
                    jade += Piece.of(s, sign.id).ordinal() >= Piece.JADE.ordinal() ? 1 : 0;
                }
                return pair(jade, item.amount);
            case ACHIEVEMENTS:
                return pair(s.achievements().size(), item.amount);
            case SPELLED:
                return pair(s.spelled().size(), item.amount);
            case CHALLENGES:
                return pair(s.challengesDone(), item.amount);
            default:
                return new int[]{1, 1};
        }
    }

    private static int[] pair(int done, int total) {
        return new int[]{Math.min(done, total), total};
    }

    public static boolean open(Item item, Catalog catalog, LearnerState s) {
        int[] p = progress(item, catalog, s);
        return p[0] >= p[1];
    }

    /** Keys of everything that is open now, to notice what is new after a lesson. */
    public static List<String> openKeys(Catalog catalog, LearnerState s) {
        List<String> out = new ArrayList<>();
        for (List<Item> list : ITEMS.values()) {
            for (Item i : list) {
                if (i.need != Need.NONE && open(i, catalog, s)) {
                    out.add(i.key());
                }
            }
        }
        return out;
    }

    public static Item byKey(String key) {
        for (List<Item> list : ITEMS.values()) {
            for (Item i : list) {
                if (i.key().equals(key)) {
                    return i;
                }
            }
        }
        return null;
    }
}
