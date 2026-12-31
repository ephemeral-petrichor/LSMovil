package com.example.lsmovil;

import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.PoseFrame;
import com.example.lsmovil.catalog.PoseLibrary;
import com.example.lsmovil.vision.HandFrame;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Loads the assets that ship with the app, so tests check the real content. */
public final class TestAssets {
    private TestAssets() {
    }

    public static byte[] bytes(String name) {
        try {
            return Files.readAllBytes(Paths.get("src/main/assets", name));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean exists(String name) {
        return Files.exists(Paths.get("src/main/assets", name));
    }

    public static Catalog catalog() {
        try {
            return Catalog.parse(new String(bytes("senas/catalogo.json"), StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static PoseLibrary poses() {
        return library("senas/poses.bin");
    }

    /** What the camera is compared with. */
    public static PoseLibrary recordings() {
        return library("senas/camara.bin");
    }

    private static PoseLibrary library(String file) {
        try {
            return PoseLibrary.parse(bytes(file), catalog());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Right hand of a recorded frame as the camera would have seen it. */
    public static HandFrame hand(PoseFrame f, long time) {
        float[] p = new float[63];
        for (int i = 0; i < 63; i++) {
            p[i] = f.right[i] * 300 + (i % 3 == 2 ? 0 : 500);
        }
        return new HandFrame(p, false, 1000, 1000, time);
    }

    public static HandFrame hand(PoseClip c, int frame) {
        return hand(c.frames[frame], Math.round(frame * 1000 / c.fps));
    }
}
