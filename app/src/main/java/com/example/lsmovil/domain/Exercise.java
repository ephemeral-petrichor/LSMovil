package com.example.lsmovil.domain;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/** One step of a lesson. */
public final class Exercise implements Serializable {
    private static final long serialVersionUID = 1L;

    public enum Type {
        /** Presents a new sign. Not graded. */
        INTRO,
        /** Watch a sign, choose what it means. */
        SIGN_TO_TEXT,
        /** Read the meaning, choose the sign. */
        TEXT_TO_SIGN,
        /** Watch a word being fingerspelled, choose the word. */
        READ_WORD,
        /** Make the sign in front of the camera. */
        CAMERA
    }

    public final Type type;
    /** Sign id, or the word for READ_WORD. */
    public final String target;
    /** Sign ids or words, target included. Empty for INTRO and CAMERA. */
    public final ArrayList<String> options;
    public final boolean retry;

    public Exercise(Type type, String target, List<String> options, boolean retry) {
        this.type = type;
        this.target = target;
        this.options = new ArrayList<>(options);
        this.retry = retry;
    }

    public boolean graded() {
        return type != Type.INTRO;
    }

    public Skill skill() {
        return type == Type.CAMERA ? Skill.PRODUCE : Skill.RECOGNIZE;
    }

    Exercise again() {
        return new Exercise(type, target, options, true);
    }
}
