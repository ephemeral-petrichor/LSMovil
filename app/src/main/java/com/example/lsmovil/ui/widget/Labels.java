package com.example.lsmovil.ui.widget;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import androidx.core.content.ContextCompat;

import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.domain.Challenge;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.Streak;
import com.example.lsmovil.domain.Wardrobe;
import com.example.lsmovil.vision.Finger;
import com.example.lsmovil.vision.Hint;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns model objects into words for the learner. */
public final class Labels {
    private static final String[] FINGER_WORDS = {"pulgar", "índice", "medio", "anular", "meñique"};
    private static final int[] FINGER_COLORS = {R.color.finger_thumb_text, R.color.finger_index_text,
            R.color.finger_middle_text, R.color.finger_ring_text, R.color.finger_pinky_text};
    private static final int[] FINGER_STAGE_COLORS = {R.color.finger_thumb, R.color.finger_index,
            R.color.finger_middle, R.color.finger_ring, R.color.finger_pinky};
    private static final Pattern FINGERS =
            Pattern.compile("\\b(pulgar|índice|medio|anular|meñique)\\b",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private Labels() {
    }

    /** "Letra A", "Número 7", "Mamá". */
    public static String full(Context c, Sign s) {
        switch (s.kind) {
            case LETTER:
                return c.getString(R.string.letter_name, s.label);
            case NUMBER:
                return c.getString(R.string.number_name, s.label);
            default:
                return s.label;
        }
    }

    /** "la letra A", "el número 7", "“Mamá”": to use inside a sentence. */
    public static String inSentence(Context c, Sign s) {
        switch (s.kind) {
            case LETTER:
                return c.getString(R.string.the_letter, s.label);
            case NUMBER:
                return c.getString(R.string.the_number, s.label);
            default:
                return c.getString(R.string.the_word, s.label);
        }
    }

    public static String mastery(Context c, int box) {
        return c.getResources().getStringArray(R.array.mastery)[box];
    }

    /** The current run, or the days practiced so far. A run that ended is never mentioned. */
    public static String rhythm(Context c, LearnerState state, Streak streak) {
        if (streak.days > 0) {
            return c.getResources().getQuantityString(R.plurals.streak_days, streak.days, streak.days);
        }
        int days = state.activity().size();
        return days == 0 ? c.getString(R.string.streak_none)
                : c.getResources().getQuantityString(R.plurals.practice_days, days, days);
    }

    public static String achievement(Context c, String id) {
        switch (id) {
            case "vocales":
                return c.getString(R.string.ach_vocales);
            case "primera_sena":
                return c.getString(R.string.ach_primera_sena);
            case "primera_palabra":
                return c.getString(R.string.ach_primera_palabra);
            case "alfabeto_leer":
                return c.getString(R.string.ach_alfabeto_leer);
            case "alfabeto_hacer":
                return c.getString(R.string.ach_alfabeto_hacer);
            case "movimiento":
                return c.getString(R.string.ach_movimiento);
            case "numeros":
                return c.getString(R.string.ach_numeros);
            case "diez_palabras":
                return c.getString(R.string.ach_diez_palabras);
            case "vocabulario":
                return c.getString(R.string.ach_vocabulario);
            case "memoria":
                return c.getString(R.string.ach_memoria);
            case "siete_dias":
                return c.getString(R.string.ach_siete_dias);
            case "treinta_dias":
                return c.getString(R.string.ach_treinta_dias);
            case "retos":
                return c.getString(R.string.ach_retos);
            case "oro":
                return c.getString(R.string.ach_oro);
            case "todas":
                return c.getString(R.string.ach_todas);
            default:
                throw new IllegalArgumentException(id);
        }
    }

    /** Name of an item of the wardrobe. */
    public static String item(Context c, Wardrobe.Item item) {
        return c.getString(c.getResources().getIdentifier("item_" + item.id, "string", c.getPackageName()));
    }

    /** What opens an item, as an action: "Conoce las señas de Vocales". */
    public static String need(Context c, Wardrobe.Item item, Catalog catalog) {
        int n = item.amount;
        switch (item.need) {
            case UNIT:
                return c.getString(R.string.need_unit, catalog.unit(item.unit).title);
            case SIGNS:
                return c.getString(R.string.need_signs, n);
            case DAYS:
                return c.getString(R.string.need_days, n);
            case JADE:
                return c.getString(R.string.need_jade, n);
            case ACHIEVEMENTS:
                return c.getString(R.string.need_achievements, n);
            case SPELLED:
                return c.getString(R.string.need_spelled, n);
            case CHALLENGES:
                return c.getString(R.string.need_challenges, n);
            default:
                return "";
        }
    }

    @SuppressLint("StringFormatInvalid") // Goals that happen once do not say how many.
    public static String challenge(Context c, Challenge goal) {
        int id = 0;
        switch (goal) {
            case LESSON:
                id = R.string.goal_lesson;
                break;
            case MEET:
                id = R.string.goal_meet;
                break;
            case ANSWER:
                id = R.string.goal_answer;
                break;
            case MAKE:
                id = R.string.goal_make;
                break;
            case SPELL:
                id = R.string.goal_spell;
                break;
            case FLASH:
                id = R.string.goal_flash;
                break;
            case PAIRS:
                id = R.string.goal_pairs;
                break;
            case READ:
                id = R.string.goal_read;
                break;
            case WRITE:
                id = R.string.goal_write;
                break;
        }
        return c.getString(id, goal.total);
    }

    /** Gives each finger word the color that the finger has in the drawing. */
    public static CharSequence colorFingers(Context c, String text, boolean onStage) {
        SpannableString s = new SpannableString(text);
        Matcher m = FINGERS.matcher(text);
        while (m.find()) {
            for (int i = 0; i < FINGER_WORDS.length; i++) {
                if (FINGER_WORDS[i].equalsIgnoreCase(m.group())) {
                    int color = ContextCompat.getColor(c, (onStage ? FINGER_STAGE_COLORS : FINGER_COLORS)[i]);
                    s.setSpan(new ForegroundColorSpan(color), m.start(), m.end(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    s.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), m.start(), m.end(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }
        return s;
    }

    public static String finger(Finger f) {
        return FINGER_WORDS[f.ordinal()];
    }

    public static String hint(Context c, Hint h) {
        switch (h.kind) {
            case NO_HAND:
                return c.getString(R.string.hint_no_hand);
            case TOO_FAR:
                return c.getString(R.string.hint_too_far);
            case TOO_CLOSE:
                return c.getString(R.string.hint_too_close);
            case OUT_OF_FRAME:
                return c.getString(R.string.hint_out_of_frame);
            case EXTEND:
                return c.getString(R.string.hint_extend, finger(h.finger));
            case BEND:
                return c.getString(R.string.hint_bend, finger(h.finger));
            case THUMB_OUT:
                return c.getString(R.string.hint_thumb_out);
            case THUMB_IN:
                return c.getString(R.string.hint_thumb_in);
            case SPREAD:
                return c.getString(R.string.hint_spread);
            case JOIN:
                return c.getString(R.string.hint_join);
            case POINT_UP:
                return c.getString(R.string.hint_point_up);
            case POINT_DOWN:
                return c.getString(R.string.hint_point_down);
            case POINT_SIDE:
                return c.getString(R.string.hint_point_side);
            case MOVE:
                return c.getString(R.string.hint_move);
            case SHOW_FACE:
                return c.getString(R.string.hint_show_face);
            case STEP_BACK:
                return c.getString(R.string.hint_step_back);
            case OTHER_HAND:
                return c.getString(R.string.hint_other_hand);
            case HIGHER:
                return c.getString(R.string.hint_higher);
            case LOWER:
                return c.getString(R.string.hint_lower);
            case CLOSER:
                return c.getString(R.string.hint_closer);
            case APART:
                return c.getString(R.string.hint_apart);
            case PALM_OUT:
                return c.getString(R.string.hint_palm_out);
            case PALM_IN:
                return c.getString(R.string.hint_palm_in);
            default:
                return c.getString(R.string.hint_almost);
        }
    }
}
