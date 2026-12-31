package com.example.lsmovil.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.example.lsmovil.TestAssets;
import com.example.lsmovil.catalog.Catalog;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;

public class TogetherTest {
    private final Catalog catalog = TestAssets.catalog();

    @Test
    public void messagesKeepOnlyWhatCanBeSpelled() {
        assertEquals("MAÑANA NOS VEMOS", SecretMessage.clean("  mañana   nos vemos! "));
        assertEquals("QUE DIA", SecretMessage.clean("¿Qué día? 7"));
        assertEquals("", SecretMessage.clean("123 !?"));
        String cut = SecretMessage.clean("una frase demasiado larga para deletrearla");
        assertTrue(cut.length() <= SecretMessage.MAX_LENGTH);
    }

    @Test
    public void codesSurviveTheTripInsideAChat() {
        for (String s : Arrays.asList("A", "NIÑO", "HOLA MUNDO", "ABCDEFGHIJKLMNOPQRSTUVWX", "ZZZZ")) {
            String code = SecretMessage.encode(s);
            assertEquals(s, SecretMessage.decode(code));
            assertEquals(s, SecretMessage.decode("Mira esto:\n" + code.toLowerCase() + "\nhttps://example.com/LSM-x"));
            assertFalse(code, code.contains(s) && s.length() > 1);
        }
    }

    @Test
    public void damagedCodesAreRejected() {
        assertNull(SecretMessage.decode(""));
        assertNull(SecretMessage.decode("LSM-"));
        assertNull(SecretMessage.decode("LSM-0000-0000"));
        String code = SecretMessage.encode("HOLA MUNDO");
        int accepted = 0, tried = 0;
        for (int i = 4; i < code.length(); i++) {
            for (char c : "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray()) {
                if (code.charAt(i) != '-' && code.charAt(i) != c) {
                    tried++;
                    accepted += SecretMessage.decode(code.substring(0, i) + c + code.substring(i + 1)) == null ? 0 : 1;
                }
            }
        }
        assertTrue(accepted + " of " + tried, accepted * 50 < tried);
    }

    @Test
    public void randomMessagesNeverBreakTheCode() {
        Random r = new Random(5);
        for (int n = 0; n < 3000; n++) {
            StringBuilder s = new StringBuilder();
            for (int i = 1 + r.nextInt(24); i > 0; i--) {
                s.append(" ABCDEFGHIJKLMNOPQRSTUVWXYZÑ".charAt(r.nextInt(28)));
            }
            String clean = SecretMessage.clean(s.toString());
            if (!clean.isEmpty()) {
                assertEquals(clean, SecretMessage.decode(SecretMessage.encode(clean)));
            }
        }
    }

    @Test
    public void aPairTakesTurnsAndSharesTheResult() {
        PairGame g = new PairGame(catalog, catalog.unit("familia").signs, new Random(1));
        assertEquals(PairGame.ROUNDS, g.total());
        for (int i = 0; i < g.total(); i++) {
            assertEquals(i % 2, g.signer());
            assertEquals(PairGame.Phase.READY, g.phase());
            assertThrows(IllegalStateException.class, () -> g.guess("W_yo"));
            g.advance();
            assertEquals(PairGame.Phase.SIGN, g.phase());
            g.advance();
            g.advance();
            assertEquals("only an answer leaves the question", PairGame.Phase.GUESS, g.phase());
            Exercise round = g.round();
            assertEquals(4, new HashSet<>(round.options).size());
            assertTrue(round.options.contains(round.target));
            String wrong = round.options.get(round.options.get(0).equals(round.target) ? 1 : 0);
            assertEquals(i != 2, g.guess(i == 2 ? wrong : round.target));
            assertEquals(i < 2 ? i + 1 : i, g.understood());
            g.advance();
        }
        assertEquals(PairGame.Phase.DONE, g.phase());
        assertEquals(7, g.understood());
        assertEquals(1, g.missed().size());
    }

    @Test
    public void aPairCanPlayWithFewSigns() {
        PairGame g = new PairGame(catalog, Arrays.asList("L_A", "N_1"), new Random(1));
        assertEquals(2, g.total());
        assertEquals(4, g.round().options.size());
    }
}
