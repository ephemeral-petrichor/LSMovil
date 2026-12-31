package com.example.lsmovil.three;

import android.content.Context;

/** Development tool: a camera that goes anywhere, to look at the model closely. */
public final class InspectStage extends SignerStage {
    public InspectStage(Context c) {
        super(c);
    }

    /** @param at middle of the picture (3 numbers), half its width, half its height, turn and height of the camera */
    public void inspect(float[] at) {
        limitYaw(0, Float.MAX_VALUE);
        turnTo(at[5], at[6]);
        look(at[0], at[1], at[2], at[3], at[4], false);
    }
}
