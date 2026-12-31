package com.example.lsmovil.vision;

import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;

/** Answers one question: is the learner making this letter or number right now? Words are for {@link WordMatcher}. */
public final class SignMatcher {
    private final LetterReader letters;

    /** @param letters null when the letter models are not installed: numbers still work */
    public SignMatcher(LetterReader letters) {
        this.letters = letters;
    }

    /** Whether the camera can check a sign in this build. */
    public boolean supports(Sign sign) {
        return sign.kind != SignKind.LETTER || letters != null;
    }

    public boolean matches(Sign sign, HandFrame hand, HandHistory history) {
        if (sign.kind == SignKind.NUMBER) {
            int n = Integer.parseInt(sign.label);
            if (n <= 8) {
                return NumberRules.still(hand) == n;
            }
            return n == 9 ? NumberRules.nine(history.all()) : NumberRules.ten(history.all());
        }
        if (letters == null) {
            return false;
        }
        Reading r = letters.read(hand, history);
        if (sign.motion) {
            return sign.label.equals(r.motion)
                    && r.motionConfidence >= VisionConfig.PRACTICE_MOTION_CONFIDENCE;
        }
        return sign.label.equals(r.still) && r.stillConfidence >= VisionConfig.PRACTICE_CONFIDENCE;
    }
}
