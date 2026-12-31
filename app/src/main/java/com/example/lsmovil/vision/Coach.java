package com.example.lsmovil.vision;

/** Compares the learner's hand with the model sign and picks the most useful correction. */
public final class Coach {
    private static final float CURL_GAP = 0.38f;

    private Coach() {
    }

    /** Problems with the framing come first: without a clear hand nothing else is reliable. */
    public static Hint framing(HandFrame f) {
        if (f == null) {
            return Hint.of(Hint.Kind.NO_HAND);
        }
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < VisionConfig.LANDMARKS; i++) {
            minX = Math.min(minX, f.points[i * 3]);
            maxX = Math.max(maxX, f.points[i * 3]);
            minY = Math.min(minY, f.points[i * 3 + 1]);
            maxY = Math.max(maxY, f.points[i * 3 + 1]);
        }
        float size = Math.max(maxX - minX, maxY - minY) / Math.min(f.width, f.height);
        if (size > VisionConfig.MAX_HAND_SIZE) {
            return Hint.of(Hint.Kind.TOO_CLOSE);
        }
        if (minX < 0 || minY < 0 || maxX > f.width || maxY > f.height) {
            return Hint.of(Hint.Kind.OUT_OF_FRAME);
        }
        return size < VisionConfig.MIN_HAND_SIZE ? Hint.of(Hint.Kind.TOO_FAR) : null;
    }

    public static Hint compare(HandFrame hand, HandFrame model, boolean motion) {
        Hint framing = framing(hand);
        if (framing != null) {
            return framing;
        }
        Fingers mine = Fingers.of(hand), goal = Fingers.of(model);
        Finger worst = null;
        float gap = 0;
        for (Finger finger : Finger.values()) {
            float d = mine.curl[finger.ordinal()] - goal.curl[finger.ordinal()];
            // The thumb is measured less precisely, so it only wins when it is clearly wrong.
            float weight = finger == Finger.THUMB ? 0.8f : 1f;
            if (mine.extended(finger) != goal.extended(finger)
                    && Math.abs(d) * weight > Math.max(gap, CURL_GAP)) {
                gap = Math.abs(d) * weight;
                worst = finger;
            }
        }
        if (worst == Finger.THUMB) {
            return Hint.of(goal.extended(worst) ? Hint.Kind.THUMB_OUT : Hint.Kind.THUMB_IN);
        }
        if (worst != null) {
            return new Hint(goal.extended(worst) ? Hint.Kind.EXTEND : Hint.Kind.BEND, worst);
        }
        float turn = Math.abs(wrap(direction(hand) - direction(model)));
        if (turn > 50) {
            double goalDirection = Math.toRadians(direction(model));
            double up = -Math.sin(goalDirection);
            return Hint.of(up > 0.6 ? Hint.Kind.POINT_UP
                    : up < -0.6 ? Hint.Kind.POINT_DOWN : Hint.Kind.POINT_SIDE);
        }
        if (goal.extended(Finger.INDEX) && goal.extended(Finger.MIDDLE)) {
            float d = spread(hand) - spread(model);
            if (d < -0.28f) {
                return Hint.of(Hint.Kind.SPREAD);
            }
            if (d > 0.28f) {
                return Hint.of(Hint.Kind.JOIN);
            }
        }
        return Hint.of(motion ? Hint.Kind.MOVE : Hint.Kind.ALMOST);
    }

    /** Where the hand points, in degrees, from the wrist to the base of the middle finger. */
    static float direction(HandFrame f) {
        return (float) Math.toDegrees(Math.atan2(f.y(9) - f.y(0), f.x(9) - f.x(0)));
    }

    /** Gap between the tips of index and middle finger over the finger length. */
    static float spread(HandFrame f) {
        return f.dist(8, 12) / Math.max(f.dist(5, 8), 1e-3f);
    }

    private static float wrap(float degrees) {
        float d = degrees % 360;
        return d > 180 ? d - 360 : d < -180 ? d + 360 : d;
    }
}
