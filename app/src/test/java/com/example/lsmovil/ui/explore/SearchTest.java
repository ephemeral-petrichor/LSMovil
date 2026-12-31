package com.example.lsmovil.ui.explore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.lsmovil.TestAssets;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;

import org.junit.Test;

public class SearchTest {
    @Test
    public void forgivesMissingAccentsButNotTheEnye() {
        assertEquals("mama", Search.fold("Mamá"));
        assertEquals("niño", Search.fold("NIÑO"));
        for (Sign s : TestAssets.catalog().ofKind(SignKind.LETTER)) {
            assertEquals(s.id.equals("L_N"), Search.matches(s, "", "n"));
        }
        Sign mama = TestAssets.catalog().sign("W_mama");
        if (mama != null) {
            assertTrue(Search.matches(mama, "", "mama"));
            assertFalse(Search.matches(mama, "", "papa"));
        }
    }
}
