package com.example.lsmovil.vision;

import com.example.lsmovil.catalog.PoseClip;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Compares what the learner does with the sign that the signer performs: the shape of the hands, where they are from the
 * face, where they look and the way they go. There is no trained model behind it, because the only free data of these
 * words has one signer. It answers "is this the sign that was asked for?", never "which sign is this?".
 */
public final class WordMatcher {
    /** Numbers that describe a hand: place, bend of the fingers, two gaps, direction and palm. */
    private static final int PLACE = 0, BEND = 2, SPREAD = 7, PINCH = 8, AHEAD = 9, PALM = 12, SIZE = 15;
    private static final int STEPS = VisionConfig.WORD_STEPS;
    /** Parts of the difference between two moments. */
    private static final int WHERE = 0, WAY = 1, SHAPE = 2, TURN = 3, PARTS = 4;
    private static final float[] WEIGHT = {0.5f, 0.8f, 1.0f, 0.55f};

    /** The sign as the learner should see it, at regular moments. A sign that repeats can start at any point. */
    private final List<float[][]> models = new ArrayList<>();
    private final boolean both;
    private final float moves;
    /** How far below the eyes the hands go, in shoulder widths. */
    private final float lowest;
    private final ArrayDeque<Moment> past = new ArrayDeque<>();
    private float score = Float.MAX_VALUE;

    /** One image, already measured. The second index is the hand: the one that leads and the other one. */
    private static final class Moment {
        final long time;
        /** For somebody who leads with the right hand and for somebody who leads with the left one. */
        final float[][][] by = new float[2][][];

        Moment(long time) {
            this.time = time;
        }
    }

    public WordMatcher(PoseClip clip) {
        both = clip.secondHand;
        List<Moment> all = new ArrayList<>();
        for (int i = 0; i < clip.frames.length; i++) {
            all.add(measure(Scene.ofPose(clip.frames[i], both, Math.round(i * 1000 / clip.fps)), null));
        }
        float[][] model = sample(all, 0, all.get(0).time, all.get(all.size() - 1).time);
        moves = amount(model);
        models.add(model);
        if (apart(model, 0, STEPS - 1) < VisionConfig.WORD_REPEATS) {
            for (int from = STEPS / 4; from < STEPS; from += STEPS / 4) {
                models.add(turned(model, from, 1));
            }
            // The texts say "in a circle", without a direction.
            for (int from = 0; from < STEPS; from += STEPS / 4) {
                models.add(turned(model, from, -1));
            }
        }
        float low = 0;
        for (float[] m : model) {
            for (int h = 0; h < (both ? 2 : 1); h++) {
                low = Math.max(low, m[h * SIZE + 1]);
            }
        }
        // A hand that goes down to rest does not have to be seen.
        lowest = Math.min(low, 1.5f);
    }

    public void clear() {
        past.clear();
        score = Float.MAX_VALUE;
    }

    /** @return whether the last seconds are the sign */
    public boolean update(Scene s) {
        Moment last = past.peekLast();
        if (last != null && s.timeMs - last.time > VisionConfig.GAP_MS) {
            clear();
            last = null;
        }
        if (s.face == null) {
            return false;
        }
        past.addLast(measure(s, last));
        while (s.timeMs - past.peekFirst().time > VisionConfig.WORD_HISTORY_MS) {
            past.removeFirst();
        }
        score = compare();
        return score < VisionConfig.WORD_LIMIT;
    }

    /** How different the last seconds are from the sign. */
    float score() {
        return score;
    }

    /** How near the learner is to the sign, from 0 to 1. */
    public float closeness() {
        return Math.max(0, Math.min(1, (6 - score) / (6 - VisionConfig.WORD_LIMIT)));
    }

    /** What to correct now. Seeing the learner well comes first, then the place, the hand and the movement. */
    public Hint hint(Scene s) {
        if (s.face == null) {
            return Hint.of(Hint.Kind.SHOW_FACE);
        }
        if (s.face[1] + (lowest + 0.3f) * s.face[2] > s.height) {
            return Hint.of(Hint.Kind.STEP_BACK);
        }
        if (s.hands.isEmpty()) {
            return Hint.of(Hint.Kind.NO_HAND);
        }
        if (both && s.hands.size() < 2) {
            return Hint.of(Hint.Kind.OTHER_HAND);
        }
        Moment now = past.isEmpty() ? null : past.peekLast();
        float[][] model = models.get(0);
        float best = Float.MAX_VALUE;
        float[] mine = null, goal = null, part = new float[PARTS], worst = null;
        for (int lead = 0; now != null && lead < 2; lead++) {
            for (float[] row : model) {
                float sum = 0, most = -1;
                float[] a = null, b = null, p = null;
                for (int h = 0; h < (both ? 2 : 1); h++) {
                    float[] seen = now.by[lead][h];
                    if (seen == null) {
                        sum = Float.MAX_VALUE;
                        break;
                    }
                    float[] want = Arrays.copyOfRange(row, h * SIZE, (h + 1) * SIZE);
                    if (Float.isNaN(want[0])) {
                        continue;
                    }
                    differ(seen, want, 0, null, null, 1, part);
                    float d = WEIGHT[WHERE] * part[WHERE] + WEIGHT[SHAPE] * part[SHAPE] + WEIGHT[TURN] * part[TURN];
                    sum += d;
                    if (d > most) {
                        most = d;
                        a = seen;
                        b = want;
                        p = part.clone();
                    }
                }
                if (a != null && sum < best) {
                    best = sum;
                    mine = a;
                    goal = b;
                    worst = p;
                }
            }
        }
        return mine == null ? Hint.of(Hint.Kind.ALMOST) : correction(mine, goal, worst);
    }

    private Hint correction(float[] mine, float[] goal, float[] part) {
        if (part[WHERE] > 1.3f) {
            float dx = Math.abs(goal[PLACE]) - Math.abs(mine[PLACE]), dy = goal[PLACE + 1] - mine[PLACE + 1];
            if (Math.abs(dy) >= Math.abs(dx)) {
                return Hint.of(dy > 0 ? Hint.Kind.LOWER : Hint.Kind.HIGHER);
            }
            return Hint.of(dx > 0 ? Hint.Kind.APART : Hint.Kind.CLOSER);
        }
        Finger finger = null;
        float gap = 0.4f;
        for (Finger f : Finger.values()) {
            float d = Math.abs(mine[BEND + f.ordinal()] - goal[BEND + f.ordinal()]) * (f == Finger.THUMB ? 0.7f : 1);
            if (d > gap) {
                gap = d;
                finger = f;
            }
        }
        if (finger != null) {
            boolean straighter = goal[BEND + finger.ordinal()] < mine[BEND + finger.ordinal()];
            return finger == Finger.THUMB ? Hint.of(straighter ? Hint.Kind.THUMB_OUT : Hint.Kind.THUMB_IN)
                    : new Hint(straighter ? Hint.Kind.EXTEND : Hint.Kind.BEND, finger);
        }
        if (part[TURN] > 1.6f) {
            // The palm looks at the camera when its direction goes towards it.
            if (Math.abs(goal[PALM + 2]) > 0.6f && goal[PALM + 2] * mine[PALM + 2] < 0) {
                return Hint.of(goal[PALM + 2] < 0 ? Hint.Kind.PALM_OUT : Hint.Kind.PALM_IN);
            }
            if (dot(mine, goal, AHEAD) < 0.6f) {
                float up = -goal[AHEAD + 1];
                return Hint.of(up > 0.6f ? Hint.Kind.POINT_UP : up < -0.6f ? Hint.Kind.POINT_DOWN : Hint.Kind.POINT_SIDE);
            }
        }
        return Hint.of(moves > VisionConfig.WORD_SMALL_MOVE ? Hint.Kind.MOVE : Hint.Kind.ALMOST);
    }

    // Measures

    private Moment measure(Scene s, Moment before) {
        Moment m = new Moment(s.timeMs);
        for (int lead = 0; lead < 2; lead++) {
            HandFrame[] h = roles(s.hands, lead == 1);
            m.by[lead] = new float[][]{h[0] == null ? null : describe(h[0], s.face, lead == 1, false),
                    h[1] == null || !both ? null : describe(h[1], s.face, lead == 1, true)};
        }
        return m;
    }

    /** The hand that leads and the other one. The tracker sometimes says that both are the same one. */
    private static HandFrame[] roles(List<HandFrame> hands, boolean leftLeads) {
        HandFrame[] out = new HandFrame[2];
        if (hands.size() > 1 && hands.get(0).leftHand == hands.get(1).leftHand) {
            // Seen from the front, the right hand is on the left of the picture.
            boolean first = hands.get(0).points[27] < hands.get(1).points[27];
            HandFrame right = hands.get(first ? 0 : 1), left = hands.get(first ? 1 : 0);
            return leftLeads ? new HandFrame[]{left, right} : new HandFrame[]{right, left};
        }
        for (HandFrame h : hands) {
            out[h.leftHand == leftLeads ? 0 : 1] = h;
        }
        return out;
    }

    private static float[] describe(HandFrame hand, float[] face, boolean mirror, boolean other) {
        // Every hand is measured as if it were the right one.
        HandFrame h = new HandFrame(hand.points, mirror != other, hand.width, hand.height, hand.timeMs);
        float[] p = hand.points, out = new float[SIZE];
        float x = (p[0] + p[15] + p[27] + p[51]) / 4 - face[0], y = (p[1] + p[16] + p[28] + p[52]) / 4 - face[1];
        out[PLACE] = (mirror ? -x : x) / face[2];
        out[PLACE + 1] = y / face[2];
        System.arraycopy(Fingers.of(h).curl, 0, out, BEND, 5);
        out[SPREAD] = Math.min(1, h.dist(8, 12) / Math.max(h.dist(5, 8), 1e-3f));
        out[PINCH] = Math.min(1, h.dist(4, 8) / Math.max(h.dist(0, 9), 1e-3f));
        float ax = h.x(5) - h.x(0), ay = h.y(5) - h.y(0), az = h.z(5) - h.z(0);
        float bx = h.x(17) - h.x(0), by = h.y(17) - h.y(0), bz = h.z(17) - h.z(0);
        unit(out, AHEAD, h.x(9) - h.x(0), h.y(9) - h.y(0), h.z(9) - h.z(0));
        unit(out, PALM, ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx);
        return out;
    }

    private static void unit(float[] out, int at, float x, float y, float z) {
        float n = Math.max(1e-6f, (float) Math.sqrt(x * x + y * y + z * z));
        out[at] = x / n;
        out[at + 1] = y / n;
        out[at + 2] = z / n;
    }

    /**
     * The hands at regular moments between two times, one after the other in each row.
     *
     * @return null when they were not seen for too long. The other hand may be hidden: then its numbers are NaN
     */
    private float[][] sample(Iterable<Moment> all, int lead, long from, long to) {
        float[][] out = new float[STEPS][SIZE * 2];
        for (int h = 0; h < 2; h++) {
            int hidden = 0, next = 0;
            Moment a = null;
            for (Moment b : all) {
                if (b.by[lead][h] == null) {
                    continue;
                }
                for (; next < STEPS; next++) {
                    float t = from + (to - from) * next / (STEPS - 1f);
                    if (t > b.time) {
                        break;
                    }
                    hidden += fill(out[next], h, a, b, lead, t) ? 0 : 1;
                }
                a = b;
            }
            for (; next < STEPS; next++) {
                hidden += fill(out[next], h, a, null, lead, from + (to - from) * next / (STEPS - 1f)) ? 0 : 1;
            }
            if (h == 0 ? hidden > 2 : both && hidden > STEPS * VisionConfig.WORD_MOST_HIDDEN) {
                return null;
            }
        }
        return out;
    }

    private static boolean fill(float[] row, int h, Moment a, Moment b, int lead, float t) {
        float before = a == null ? Float.MAX_VALUE : t - a.time, after = b == null ? Float.MAX_VALUE : b.time - t;
        if (before > VisionConfig.WORD_BLINK_MS && after > VisionConfig.WORD_BLINK_MS) {
            for (int k = 0; k < SIZE; k++) {
                row[h * SIZE + k] = Float.NaN;
            }
            return false;
        }
        float[] p = a == null ? b.by[lead][h] : a.by[lead][h], q = b == null ? p : b.by[lead][h];
        float w = a == null || b == null ? 0 : before / Math.max(1, before + after);
        for (int k = 0; k < SIZE; k++) {
            row[h * SIZE + k] = p[k] + (q[k] - p[k]) * w;
        }
        return true;
    }

    private static float[][] turned(float[][] model, int from, int way) {
        float[][] out = new float[STEPS][];
        for (int i = 0; i < STEPS; i++) {
            out[i] = model[Math.floorMod(from + way * i, STEPS)];
        }
        return out;
    }

    private float apart(float[][] m, int a, int b) {
        float most = 0;
        for (int h = 0; h < (both ? 2 : 1); h++) {
            float d = (float) Math.hypot(m[a][h * SIZE] - m[b][h * SIZE], m[a][h * SIZE + 1] - m[b][h * SIZE + 1]);
            for (int k = BEND; k < SPREAD; k++) {
                d = Math.max(d, Math.abs(m[a][h * SIZE + k] - m[b][h * SIZE + k]) * 0.4f);
            }
            most = Math.max(most, d);
        }
        return most;
    }

    /** How much there is of movement: of the place, of the fingers and of the palm. */
    private float amount(float[][] m) {
        float sum = 0;
        for (int h = 0; h < (both ? 2 : 1); h++) {
            sum += spread(m, h * SIZE, 2) / sq(0.16f) + spread(m, h * SIZE + BEND, 5) / sq(0.45f) * 0.6f
                    + spread(m, h * SIZE + AHEAD, 6);
        }
        return (float) Math.sqrt(sum);
    }

    /** Sum of the variances of some columns. */
    private static float spread(float[][] m, int from, int count) {
        float sum = 0;
        for (int k = from; k < from + count; k++) {
            float mean = 0, square = 0;
            int n = 0;
            for (float[] row : m) {
                if (!Float.isNaN(row[k])) {
                    mean += row[k];
                    square += row[k] * row[k];
                    n++;
                }
            }
            sum += n == 0 ? 0 : Math.max(0, square / n - sq(mean / n));
        }
        return sum;
    }

    // Comparison

    private float compare() {
        long end = past.peekLast().time, begin = past.peekFirst().time;
        float best = Float.MAX_VALUE;
        for (long window : VisionConfig.WORD_WINDOWS_MS) {
            if (end - begin < window * 0.92f) {
                break;
            }
            for (int lead = 0; lead < 2; lead++) {
                float[][] mine = sample(past, lead, end - window, end);
                if (mine == null) {
                    continue;
                }
                float ratio = amount(mine) / moves;
                if (moves > VisionConfig.WORD_SMALL_MOVE && ratio < VisionConfig.WORD_LEAST_MOVE) {
                    continue;
                }
                float extra = 0.5f * Math.max(0, ratio - 2.4f);
                for (float[][] model : models) {
                    best = Math.min(best, extra + align(mine, model));
                }
            }
        }
        return best;
    }

    /** Dynamic time warping: nobody keeps the rhythm of the model. */
    private float align(float[][] mine, float[][] model) {
        int hands = both ? 2 : 1, reach = 4;
        float[][] centers = new float[hands * 2][];
        float[] scale = new float[hands];
        for (int h = 0; h < hands; h++) {
            centers[h * 2] = middle(mine, h * SIZE);
            centers[h * 2 + 1] = middle(model, h * SIZE);
            // A circle is the same sign when it is larger or smaller.
            scale[h] = Math.max(0.6f, Math.min(1.7f, (float) Math.sqrt((spread(model, h * SIZE, 2) + 1e-4f) / (spread(mine, h * SIZE, 2) + 1e-4f))));
        }
        float[] cost = new float[STEPS * STEPS], length = new float[STEPS * STEPS];
        float[] part = new float[PARTS];
        for (int i = 0; i < STEPS; i++) {
            for (int j = 0; j < STEPS; j++) {
                int at = i * STEPS + j;
                if (Math.abs(i - j) > reach) {
                    cost[at] = Float.MAX_VALUE / 4;
                    continue;
                }
                float here = 0;
                for (int h = 0; h < hands; h++) {
                    differ(mine[i], model[j], h * SIZE, centers[h * 2], centers[h * 2 + 1], scale[h], part);
                    for (int k = 0; k < PARTS; k++) {
                        here += WEIGHT[k] * part[k] / hands;
                    }
                }
                float best = 0, steps = 0;
                if (!(i == 0 && j <= 1 || j == 0 && i <= 1)) {
                    float a = i > 0 && j > 0 ? cost[at - STEPS - 1] : Float.MAX_VALUE / 4;
                    float b = i > 0 ? cost[at - STEPS] + 0.15f : Float.MAX_VALUE / 4;
                    float c = j > 0 ? cost[at - 1] + 0.15f : Float.MAX_VALUE / 4;
                    best = Math.min(a, Math.min(b, c));
                    steps = best == a ? length[at - STEPS - 1] : best == b ? length[at - STEPS] : length[at - 1];
                }
                cost[at] = best + here;
                length[at] = steps + 1;
            }
        }
        int last = STEPS * STEPS - 1;
        float a = cost[last] / Math.max(1, length[last]), b = cost[last - 1] / Math.max(1, length[last - 1]),
                c = cost[last - STEPS] / Math.max(1, length[last - STEPS]);
        return Math.min(a, Math.min(b, c));
    }

    private static float[] middle(float[][] m, int at) {
        float x = 0, y = 0;
        int n = 0;
        for (float[] row : m) {
            if (!Float.isNaN(row[at])) {
                x += row[at];
                y += row[at + 1];
                n++;
            }
        }
        return new float[]{x / Math.max(1, n), y / Math.max(1, n)};
    }

    /** Difference of one hand at one moment, by parts. 1 is what a learner may miss without being wrong. */
    private static void differ(float[] mine, float[] model, int o, float[] myMiddle, float[] itsMiddle, float scale, float[] out) {
        if (Float.isNaN(mine[o]) || Float.isNaN(model[o])) {
            Arrays.fill(out, VisionConfig.WORD_HIDDEN);
            return;
        }
        out[WHERE] = top((sq(mine[o] - model[o]) + sq(mine[o + 1] - model[o + 1])) / sq(0.32f));
        out[WAY] = myMiddle == null ? 0 : top((sq((mine[o] - myMiddle[0]) * scale - model[o] + itsMiddle[0])
                + sq((mine[o + 1] - myMiddle[1]) * scale - model[o + 1] + itsMiddle[1])) / sq(0.18f));
        float worst = 0, sum = 0;
        for (int k = BEND; k < SPREAD; k++) {
            float miss = Math.abs(mine[o + k] - model[o + k]) / 0.45f;
            if (k > BEND && model[o + k] > 0.7f) {
                // The tracker often sees a small closed fist as half open.
                miss *= VisionConfig.WORD_FIST;
            }
            float d = sq(Math.min(1.6f, miss)) * (k == BEND ? 0.6f : 1);
            worst = Math.max(worst, d);
            sum += d;
        }
        out[SHAPE] = top(0.6f * worst + 0.24f * sum
                + 0.4f * sq(Math.min(1.5f, Math.abs(mine[o + SPREAD] - model[o + SPREAD]) / 0.45f))
                + 0.4f * sq(Math.min(1.5f, Math.abs(mine[o + PINCH] - model[o + PINCH]) / 0.4f)));
        out[TURN] = top((1 - dot(mine, model, o + AHEAD)) / 0.45f + (1 - dot(mine, model, o + PALM)) / 0.6f);
    }

    private static float dot(float[] a, float[] b, int o) {
        return a[o] * b[o] + a[o + 1] * b[o + 1] + a[o + 2] * b[o + 2];
    }

    private static float top(float x) {
        return Math.min(6, x);
    }

    private static float sq(float x) {
        return x * x;
    }
}
