package com.example.lsmovil.domain;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Walks through the exercises. Mistakes come back at the end until they are solved. */
public final class LessonSession implements Serializable {
    private static final long serialVersionUID = 1L;

    private final ArrayList<Exercise> queue;
    private int index;
    private float progress;
    private int firstTryRight;
    private int firstTryTotal;
    private final LinkedHashSet<String> missed = new LinkedHashSet<>();

    public LessonSession(List<Exercise> exercises) {
        queue = new ArrayList<>(exercises);
    }

    public boolean finished() {
        return index >= queue.size();
    }

    public Exercise current() {
        return queue.get(index);
    }

    public int position() {
        return index;
    }

    /** Grades the current exercise. Call {@link #advance()} to move on. */
    public void answer(boolean correct) {
        Exercise e = current();
        if (!e.graded()) {
            return;
        }
        if (!e.retry) {
            firstTryTotal++;
            if (correct) {
                firstTryRight++;
            }
        }
        if (!correct) {
            missed.add(e.target);
            queue.add(e.again());
        }
    }

    public void advance() {
        index++;
        progress = Math.max(progress, index / (float) queue.size());
    }

    /** From 0 to 1. Mistakes add steps, so it may grow slower but never goes back. */
    public float progress() {
        return queue.isEmpty() ? 1f : progress;
    }

    /** Leaves out the remaining camera steps when the learner cannot use the camera now. */
    public int skipCamera() {
        int removed = 0;
        for (int i = queue.size() - 1; i > index; i--) {
            if (queue.get(i).type == Exercise.Type.CAMERA) {
                queue.remove(i);
                removed++;
            }
        }
        return removed;
    }

    public int firstTryRight() {
        return firstTryRight;
    }

    public int firstTryTotal() {
        return firstTryTotal;
    }

    /** Signs or words to look at again. */
    public Set<String> missed() {
        return missed;
    }
}
