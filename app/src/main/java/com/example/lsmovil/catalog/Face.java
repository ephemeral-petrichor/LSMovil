package com.example.lsmovil.catalog;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Locale;

/**
 * What the face and the head do during a sign. Only what a published description of LSM says is
 * here: when there is none, the face stays calm and the app tells the learner so. Immutable.
 */
public final class Face {
    /** Parts of an expression. Every one goes from 0 to 1. */
    public enum Mark {
        SMILE, BROWS_UP, FROWN, OPEN_MOUTH, PUFFED_CHEEKS, CORNERS_DOWN, ROUND_LIPS, SQUINT,
        HEAD_BACK, HEAD_FORWARD, HUNCHED
    }

    public enum Known {
        /** A source describes what the face or the head does. */
        EXPRESSION,
        /** A source describes the sign, and it has no expression of its own. */
        CALM,
        /** The sources that were read do not describe it. */
        UNKNOWN
    }

    public static final Face UNKNOWN = new Face(Known.UNKNOWN, new float[Mark.values().length], "", "");

    public final Known known;
    /** How to do it, in words. Empty when there is nothing to do. */
    public final String how;
    /** Where the description was published. */
    public final String source;
    private final float[] marks;

    private Face(Known known, float[] marks, String how, String source) {
        this.known = known;
        this.marks = marks;
        this.how = how;
        this.source = source;
    }

    static Face parse(JSONObject o) throws JSONException {
        if (o == null) {
            return UNKNOWN;
        }
        float[] marks = new float[Mark.values().length];
        JSONObject list = o.optJSONObject("marks");
        for (Iterator<String> it = list == null ? null : list.keys(); it != null && it.hasNext(); ) {
            String name = it.next();
            try {
                marks[Mark.valueOf(name.toUpperCase(Locale.ROOT)).ordinal()] = (float) list.getDouble(name);
            } catch (IllegalArgumentException e) {
                throw new JSONException("Unknown part of a face: " + name);
            }
        }
        String how = o.optString("how");
        return new Face(how.isEmpty() ? Known.CALM : Known.EXPRESSION, marks, how, o.getString("source"));
    }

    public float of(Mark m) {
        return marks[m.ordinal()];
    }

    /** Whether there is something to see in a picture that does not move. */
    public boolean isVisible() {
        for (float m : marks) {
            if (m > 0) {
                return true;
            }
        }
        return false;
    }
}
