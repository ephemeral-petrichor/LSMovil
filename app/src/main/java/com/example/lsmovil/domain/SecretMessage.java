package com.example.lsmovil.domain;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A short fingerspelled message as a code that travels inside any chat. The code keeps the
 * text from being read at a glance. It is a game, not encryption.
 */
public final class SecretMessage {
    public static final int MAX_LENGTH = 24;
    private static final String PREFIX = "LSM";
    /** Digits and letters that nobody mixes up when copying by hand. */
    private static final String CODE = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final String TEXT = " ABCDEFGHIJKLMNOPQRSTUVWXYZÑ";
    private static final int GROUP = 4;
    private static final Pattern FOUND =
            Pattern.compile("\\b" + PREFIX + "((?:-[0-9A-Z]{1," + GROUP + "})+)\\b", Pattern.CASE_INSENSITIVE);

    private SecretMessage() {
    }

    /** Keeps only what can be fingerspelled: capital letters without accents and single spaces. */
    public static String clean(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toUpperCase(Locale.ROOT).toCharArray()) {
            char u = c == 'Ñ' ? c : java.text.Normalizer.normalize(String.valueOf(c),
                    java.text.Normalizer.Form.NFD).charAt(0);
            boolean space = Character.isWhitespace(u);
            if (space && out.length() > 0 && out.charAt(out.length() - 1) != ' ') {
                out.append(' ');
            } else if (!space && TEXT.indexOf(u) > 0) {
                out.append(u);
            }
        }
        String s = out.length() > MAX_LENGTH ? out.substring(0, MAX_LENGTH) : out.toString();
        return s.trim();
    }

    /** @param text a clean message that is not empty */
    public static String encode(String text) {
        int check = checksum(text);
        StringBuilder raw = new StringBuilder();
        raw.append(CODE.charAt(check >> 5)).append(CODE.charAt(check & 31));
        int key = check;
        for (char c : text.toCharArray()) {
            key = step(key);
            raw.append(CODE.charAt(TEXT.indexOf(c) ^ (key >> 16 & 31)));
        }
        StringBuilder out = new StringBuilder(PREFIX);
        for (int i = 0; i < raw.length(); i++) {
            out.append(i % GROUP == 0 ? "-" : "").append(raw.charAt(i));
        }
        return out.toString();
    }

    /** Finds a code anywhere in a pasted text. Returns the message, or null. */
    public static String decode(String pasted) {
        Matcher m = FOUND.matcher(pasted);
        while (m.find()) {
            String text = read(m.group(1).replace("-", "").toUpperCase(Locale.ROOT));
            if (text != null) {
                return text;
            }
        }
        return null;
    }

    private static String read(String raw) {
        if (raw.length() < 3 || raw.length() > MAX_LENGTH + 2) {
            return null;
        }
        int[] v = new int[raw.length()];
        for (int i = 0; i < v.length; i++) {
            v[i] = CODE.indexOf(raw.charAt(i));
            if (v[i] < 0) {
                return null;
            }
        }
        int check = v[0] << 5 | v[1], key = check;
        StringBuilder out = new StringBuilder();
        for (int i = 2; i < v.length; i++) {
            key = step(key);
            int symbol = v[i] ^ (key >> 16 & 31);
            if (symbol >= TEXT.length()) {
                return null;
            }
            out.append(TEXT.charAt(symbol));
        }
        String text = out.toString();
        return checksum(text) == check && text.equals(clean(text)) ? text : null;
    }

    private static int step(int key) {
        return key * 1103515245 + 12345;
    }

    private static int checksum(String text) {
        int h = 7;
        for (char c : text.toCharArray()) {
            h = h * 31 + TEXT.indexOf(c) + 1;
        }
        return (h ^ h >>> 10 ^ h >>> 20) & 1023;
    }
}
