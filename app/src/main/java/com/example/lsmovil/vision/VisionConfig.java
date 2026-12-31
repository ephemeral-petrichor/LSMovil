package com.example.lsmovil.vision;

/** Every tunable number of the recognition pipeline, in one place. Times in milliseconds. */
public final class VisionConfig {
    private VisionConfig() {
    }

    // Sizes fixed by the trained models. See docs/MODELO.md.
    public static final int LANDMARKS = 21;
    public static final int STATIC_FEATURES = 139;
    public static final int MOTION_STEPS = 16;
    public static final int MOTION_FEATURES = 629;
    /** Class used by the models for "none of the known signs". */
    public static final String NONE = "_";

    // Thresholds come from validation with signers that were not used for training.
    // Guided practice, where the target is known.
    public static final float PRACTICE_CONFIDENCE = 0.85f;
    public static final float PRACTICE_MOTION_CONFIDENCE = 0.80f;
    public static final int REPETITIONS = 3;
    public static final long HOLD_MS = 1200;
    public static final long DROPOUT_MS = 280;
    public static final long RELEASE_MS = 350;
    public static final long MOTION_RELEASE_MS = 900;
    /** A longer silence means that the camera was paused. */
    public static final long GAP_MS = 700;

    // Free spelling, where any letter can appear.
    public static final float SPELL_CONFIDENCE = 0.90f;
    public static final float SPELL_MOTION_CONFIDENCE = 0.85f;
    public static final long SPELL_STABLE_MS = 650;
    public static final long SPELL_MOTION_COOLDOWN_MS = 1100;
    /** Hand sizes per second under which the hand counts as still. */
    public static final float STILL_SPEED = 0.9f;

    // Motion windows tried on every frame, because people sign at different speeds.
    public static final long[] MOTION_WINDOWS_MS = {1000, 1400, 1900, 2500};
    public static final long HISTORY_MS = 2700;
    public static final int MIN_WINDOW_FRAMES = 8;

    // Words, which are compared with the signer of the app. See docs/MODELO.md for how these were measured.
    public static final int WORD_STEPS = 16;
    public static final long[] WORD_WINDOWS_MS = {1000, 1400, 2000, 2800, 3800};
    public static final long WORD_HISTORY_MS = 4000;
    /** Difference under which the learner is making the sign. */
    public static final float WORD_LIMIT = 2.4f;
    /** Part of the movement of the model that the learner has to do. */
    public static final float WORD_LEAST_MOVE = 0.45f;
    /** Signs that move less than this cannot be told from a hand that is held still. */
    public static final float WORD_SMALL_MOVE = 0.35f;
    /** How often the face is searched while it is visible, in images. It moves much less than the hands. */
    public static final int FACE_EVERY = 4;
    /** The hands often cover the face for a moment. */
    public static final long FACE_KEEP_MS = 2500;
    /** A sign that ends this close to where it began, in shoulder widths, can start anywhere. */
    public static final float WORD_REPEATS = 0.12f;
    /** A hand that the tracker loses for less than this is where it was. */
    public static final long WORD_BLINK_MS = 350;
    /** How much counts a finger that should be closed and looks straighter. */
    public static final float WORD_FIST = 0.6f;
    /** What it costs that a hand is hidden behind the other one. */
    public static final float WORD_HIDDEN = 0.9f;
    /** Part of the time that the other hand may be hidden. Hands that touch are often seen as one. */
    public static final float WORD_MOST_HIDDEN = 0.8f;

    // Framing, relative to the shorter side of the image.
    public static final float MIN_HAND_SIZE = 0.16f;
    public static final float MAX_HAND_SIZE = 0.95f;
}
