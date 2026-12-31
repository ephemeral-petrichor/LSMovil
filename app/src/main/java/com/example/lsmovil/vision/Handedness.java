package com.example.lsmovil.vision;

/**
 * Meaning of the hand label given by the landmarker, decided only here. The app always analyzes
 * the image without mirroring it. Checked with real photos and clips in RecognitionTest.
 */
public final class Handedness {
    private Handedness() {
    }

    public static boolean isLeft(String label) {
        return "Left".equalsIgnoreCase(label);
    }
}
