package com.example.lsmovil.catalog;

import java.util.Collections;
import java.util.List;

/** One sign the learner can study. Immutable. */
public final class Sign {
    public final String id;
    public final SignKind kind;
    /** What the sign means, ready to show: "A", "7", "Mamá". */
    public final String label;
    /** Unit the sign belongs to. */
    public final String group;
    /** Original how-to text. For words it describes what the animation shows. */
    public final String howTo;
    public final String tip;
    public final boolean motion;
    /** Signs that learners mix up with this one, used to pick useful distractors. */
    public final List<String> confusables;
    public final Face face;

    public Sign(String id, SignKind kind, String label, String group, String howTo, String tip,
                boolean motion, List<String> confusables, Face face) {
        this.id = id;
        this.kind = kind;
        this.label = label;
        this.group = group;
        this.howTo = howTo;
        this.tip = tip;
        this.motion = motion;
        this.confusables = Collections.unmodifiableList(confusables);
        this.face = face;
    }
}
