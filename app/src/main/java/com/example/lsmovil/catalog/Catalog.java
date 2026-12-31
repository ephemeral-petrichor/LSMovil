package com.example.lsmovil.catalog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything that can be learned. Parsed from assets/senas/catalogo.json. */
public final class Catalog {
    private final Map<String, Sign> signs = new LinkedHashMap<>();
    private final Map<String, SignUnit> units = new LinkedHashMap<>();
    private final List<String> spellingWords = new ArrayList<>();

    private Catalog() {
    }

    public static Catalog parse(String json) throws JSONException {
        Catalog c = new Catalog();
        JSONObject root = new JSONObject(json);
        JSONArray unitArray = root.getJSONArray("units");
        Map<String, String> groupOf = new LinkedHashMap<>();
        for (int i = 0; i < unitArray.length(); i++) {
            JSONObject u = unitArray.getJSONObject(i);
            SignUnit unit = new SignUnit(u.getString("id"), u.getString("title"),
                    u.getString("subtitle"), strings(u.getJSONArray("signs")));
            c.units.put(unit.id, unit);
            for (String s : unit.signs) {
                groupOf.put(s, unit.id);
            }
        }
        c.readSigns(root.getJSONArray("letters"), SignKind.LETTER, groupOf);
        c.readSigns(root.getJSONArray("numbers"), SignKind.NUMBER, groupOf);
        c.readSigns(root.getJSONArray("words"), SignKind.WORD, groupOf);
        c.spellingWords.addAll(strings(root.getJSONArray("spelling")));
        for (String id : groupOf.keySet()) {
            if (!c.signs.containsKey(id)) {
                throw new JSONException("Unit refers to unknown sign " + id);
            }
        }
        return c;
    }

    private void readSigns(JSONArray array, SignKind kind, Map<String, String> groupOf)
            throws JSONException {
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            String id = o.getString("id");
            JSONArray conf = o.optJSONArray("confusables");
            signs.put(id, new Sign(id, kind, o.getString("label"),
                    groupOf.containsKey(id) ? groupOf.get(id) : "", o.optString("how"),
                    o.optString("tip"), o.optBoolean("motion", kind == SignKind.WORD),
                    conf == null ? new ArrayList<>() : strings(conf),
                    Face.parse(o.optJSONObject("face"))));
        }
    }

    private static List<String> strings(JSONArray a) throws JSONException {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            out.add(a.getString(i));
        }
        return out;
    }

    public Sign sign(String id) {
        return signs.get(id);
    }

    public boolean has(String id) {
        return signs.containsKey(id);
    }

    public List<Sign> all() {
        return new ArrayList<>(signs.values());
    }

    public List<Sign> ofKind(SignKind kind) {
        List<Sign> out = new ArrayList<>();
        for (Sign s : signs.values()) {
            if (s.kind == kind) {
                out.add(s);
            }
        }
        return out;
    }

    public List<SignUnit> units() {
        return new ArrayList<>(units.values());
    }

    public SignUnit unit(String id) {
        return units.get(id);
    }

    public List<String> spellingWords() {
        return Collections.unmodifiableList(spellingWords);
    }

    /** Sign id of a letter, or null when the character is not a letter. Accents are not signed. */
    public static String letterId(char c) {
        char u = Character.toUpperCase(c);
        if (u == 'Ñ') {
            return "L_NN";
        }
        u = java.text.Normalizer.normalize(String.valueOf(u), java.text.Normalizer.Form.NFD).charAt(0);
        return u >= 'A' && u <= 'Z' ? "L_" + u : null;
    }

    /** Breaks a word into letter ids. */
    public static List<String> spell(String word) {
        List<String> out = new ArrayList<>();
        for (char c : word.toCharArray()) {
            String id = letterId(c);
            if (id != null) {
                out.add(id);
            }
        }
        return out;
    }
}
