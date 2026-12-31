package com.example.lsmovil.three;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** One mesh of assets/tres, as ml/avatar/build.py writes it. The buffers go to the GPU untouched. */
final class PartData {
    static final int MAGIC = 0x4C534D34;

    String name;
    int vertices;
    int indices;
    ByteBuffer positions, tangents, masks, bones, weights, triangles;
    /** Distances from the base shape. Four numbers for each vertex, because the engine asks for them. */
    float[][] morphs;
    short[][] morphTangents;

    static Map<String, PartData> parse(byte[] file) throws IOException {
        // Direct memory, because the driver reads it after the call returns.
        ByteBuffer b = ByteBuffer.allocateDirect(file.length).order(ByteOrder.LITTLE_ENDIAN);
        b.put(file).flip();
        Map<String, PartData> out = new LinkedHashMap<>();
        try {
            if (b.getInt() != MAGIC) {
                throw new IOException("Not a mesh file");
            }
            for (int n = b.getInt(); n > 0; n--) {
                PartData p = new PartData();
                byte[] name = new byte[b.getShort()];
                b.get(name);
                p.name = new String(name, StandardCharsets.UTF_8);
                p.vertices = b.getInt();
                p.indices = b.getInt();
                int morphs = b.getInt();
                p.positions = take(b, p.vertices * 12);
                p.tangents = take(b, p.vertices * 8);
                p.masks = take(b, p.vertices * 4);
                p.bones = take(b, p.vertices * 4);
                p.weights = take(b, p.vertices * 4);
                p.morphs = new float[morphs][p.vertices * 4];
                p.morphTangents = new short[morphs][p.vertices * 4];
                for (int m = 0; m < morphs; m++) {
                    for (int i = 0; i < p.vertices * 4; i++) {
                        p.morphTangents[m][i] = p.tangents.getShort(i * 2);
                    }
                    // Only the vertices that move are written.
                    int[] moved = new int[b.getInt()];
                    for (int i = 0; i < moved.length; i++) {
                        moved[i] = b.getShort() & 0xffff;
                    }
                    for (int v : moved) {
                        for (int k = 0; k < 3; k++) {
                            p.morphs[m][v * 4 + k] = b.getFloat() - p.positions.getFloat((v * 3 + k) * 4);
                        }
                    }
                    for (int v : moved) {
                        for (int k = 0; k < 4; k++) {
                            p.morphTangents[m][v * 4 + k] = b.getShort();
                        }
                    }
                }
                p.triangles = take(b, p.indices * 2);
                out.put(p.name, p);
            }
        } catch (BufferUnderflowException | IllegalArgumentException | IndexOutOfBoundsException | NegativeArraySizeException e) {
            throw new IOException("Truncated mesh file", e);
        }
        return out;
    }

    private static ByteBuffer take(ByteBuffer b, int bytes) {
        ByteBuffer s = b.slice().order(ByteOrder.LITTLE_ENDIAN);
        s.limit(bytes);
        b.position(b.position() + bytes);
        return s.slice().order(ByteOrder.LITTLE_ENDIAN);
    }
}
