package com.example.lsmovil.three;

import com.example.lsmovil.domain.Look;

import java.util.HashMap;
import java.util.Map;

/** The colors behind the ids of the wardrobe. */
public final class Paint3 {
    private static final Map<String, int[]> COLORS = new HashMap<>();

    static {
        // Skin: the skin, its warm zones and the lips.
        put("canela", 0xC68863, 0xC9543F, 0xA84F45);
        put("miel", 0xDFA57E, 0xDC6A55, 0xBE6157);
        put("arena", 0xF0C3A2, 0xE88673, 0xCF7469);
        put("cacao", 0x8C5638, 0x9A3A2C, 0x7A3632);
        put("cafe", 0x5F3825, 0x7A2A20, 0x5A2826);
        put("trigo", 0xE6B48C, 0xE07A60, 0xC4695E);
        // Hair: roots and tips.
        put("negro", 0x17110F, 0x2E2420);
        put("castano", 0x3A2116, 0x6A3E26);
        put("cobrizo", 0x6B2411, 0xB4501F);
        put("rubio", 0x8A5D2A, 0xD9A755);
        put("canas", 0x6E7480, 0xC5CAD3);
        put("azul", 0x12356E, 0x2E9BE0);
        put("magenta", 0x5E1050, 0xE0409A);
        put("turquesa", 0x0A4B4F, 0x35D0BA);
        // Eyes.
        put("ojos_cafe", 0x6B3A1C);
        put("ojos_miel", 0xA86A22);
        put("ojos_verde", 0x3F7F4A);
        put("ojos_azul", 0x2F74B5);
        put("ojos_gris", 0x6E8494);
        put("ojos_violeta", 0x7A48C2);
        // Clothes: the cloth, the second color and the detail.
        put("marino", 0x1D4C7E, 0xF1EBDC, 0xF2B84B);
        put("teja", 0xB5482F, 0xF4E3C8, 0x1F7F86);
        put("jade", 0x12716A, 0xF3EFDF, 0xF07B62);
        put("mostaza", 0xD49420, 0x2B3A5B, 0xF7F0DE);
        put("grana", 0x9A1F3C, 0xF6E6D2, 0xF2B84B);
        put("lavanda", 0x7C6BC4, 0xF5F0FF, 0xFFD27A);
        put("carbon", 0x2C3240, 0xE6E9F2, 0x54C7A5);
        put("hueso", 0xE9DEC8, 0xB5304F, 0x1F7F86);
        put("rosa", 0xD6246E, 0xFFE9D6, 0x3A2380);
        put("nocturno", 0x231A52, 0x5B3BB0, 0xFFE7A0);
    }

    private Paint3() {
    }

    private static void put(String id, int... rgb) {
        COLORS.put(id, rgb);
    }

    /** For the swatches of the wardrobe. */
    public static int swatch(String id, int n) {
        int[] c = COLORS.get(id);
        return c == null ? 0xFF808080 : 0xFF000000 | c[Math.min(n, c.length - 1)];
    }

    static float[] linear(Look look, Look.Slot slot, int n) {
        return linear(swatch(look.get(slot), n));
    }

    static float[] linear(int argb) {
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) {
            float v = (argb >> (16 - 8 * i) & 255) / 255f;
            out[i] = v <= 0.04045f ? v / 12.92f : (float) Math.pow((v + 0.055f) / 1.055f, 2.4);
        }
        return out;
    }
}
