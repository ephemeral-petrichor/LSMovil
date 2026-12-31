package com.example.lsmovil.ui.widget;

/** Something that performs signs: the signer in 3D, or the drawing for phones that cannot show it. */
public interface SignStage {
    interface Listener {
        /** The learner asked for the other distance. */
        void onSwap();

        void onTurned();
    }

    /** @return whether there is a recording of this sign */
    boolean setSign(String id, boolean animate);

    /** Nobody signs: between two words, or between two equal letters. */
    void pauseBetween();

    boolean canAnimate();

    void setCloseUp(boolean closeUp);

    boolean isCloseUp();

    void setOwnView(boolean own);

    void setMirror(boolean mirror);

    void setSpeed(float speed);

    void setPlaying(boolean playing);

    /** Jumps to a frame. */
    void seek(int frame);

    void setTurnable(boolean turnable);

    void setListener(Listener listener);
}
