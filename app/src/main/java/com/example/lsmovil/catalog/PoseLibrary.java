package com.example.lsmovil.catalog;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Reads the signs that the signer performs, poses.bin, and what a camera saw, camara.bin. The formats are
 * documented in docs/ARQUITECTURA.md.
 */
public final class PoseLibrary {
    /** Recordings, where only words and numbers have a body, and performances, where every sign has one and a cover. */
    static final int RECORDINGS = 0x4C534D51, PERFORMANCES = 0x4C534D52;
    private static final float UNIT = 4096f;

    private final Map<String, PoseClip> clips = new HashMap<>();

    private PoseLibrary() {
    }

    /** @param catalog tells the face of every sign, which the recordings do not have */
    public static PoseLibrary parse(byte[] data, Catalog catalog) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        PoseLibrary lib = new PoseLibrary();
        try {
            int magic = b.getInt();
            boolean performed = magic == PERFORMANCES;
            if (!performed && magic != RECORDINGS) {
                throw new IOException("Not a pose file");
            }
            int n = b.getInt();
            for (int i = 0; i < n; i++) {
                byte[] name = new byte[b.getShort()];
                b.get(name);
                String id = new String(name, StandardCharsets.UTF_8);
                byte flags = b.get();
                boolean body = (flags & 1) != 0;
                PoseFrame[] frames = new PoseFrame[b.getShort()];
                float fps = b.getShort() / 10f;
                int cover = performed ? b.getShort() : -1;
                if (cover >= frames.length) {
                    throw new IOException("No such cover in " + id);
                }
                for (int f = 0; f < frames.length; f++) {
                    boolean hasRight = b.get() != 0;
                    boolean hasLeft = b.get() != 0;
                    float[] right = read(b, 63);
                    float[] left = read(b, 63);
                    frames[f] = new PoseFrame(hasRight ? right : null, hasLeft ? left : null,
                            body || performed ? read(b, PoseFrame.BODY_POINTS * 3) : null);
                }
                lib.clips.put(id, new PoseClip(id, body, (flags & 2) != 0, fps, frames, cover,
                        catalog.has(id) ? catalog.sign(id).face : Face.UNKNOWN));
            }
        } catch (BufferUnderflowException e) {
            throw new IOException("Truncated pose file", e);
        }
        return lib;
    }

    private static float[] read(ByteBuffer b, int n) {
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            out[i] = b.getShort() / UNIT;
        }
        return out;
    }

    public PoseClip clip(String id) {
        return clips.get(id);
    }

    public Set<String> ids() {
        return clips.keySet();
    }
}
