package com.example.lsmovil.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.Skill;

import org.json.JSONException;
import org.junit.Test;

import java.util.TimeZone;

public class ProgressJsonTest {
    @Test
    public void nothingIsLostWhenSaving() throws JSONException {
        LearnerState s = new LearnerState();
        s.record("L_A", Skill.RECOGNIZE, true, 20_000);
        s.record("L_NN", Skill.PRODUCE, false, 20_001);
        s.addSpelled("NIÑO", 3);
        s.unlock("vocales", 20_001);
        s.dailyGoal = 30;
        s.updatedAt = 1_766_000_000_000L;
        String text = ProgressJson.write(s);
        LearnerState back = ProgressJson.read(text);
        assertEquals(1, back.get("L_A", Skill.RECOGNIZE).box);
        assertEquals(20_001, back.get("L_A", Skill.RECOGNIZE).dueDay);
        assertEquals(1, back.get("L_NN", Skill.PRODUCE).wrong);
        assertEquals(3, (int) back.spelled().get("NIÑO"));
        assertEquals(20_001L, (long) back.achievements().get("vocales"));
        assertEquals(s.activity(), back.activity());
        assertEquals(30, back.dailyGoal);
        assertEquals(s.updatedAt, back.updatedAt);
    }

    @Test
    public void acceptsAnEmptyBackup() throws JSONException {
        assertTrue(ProgressJson.read("{}").activity().isEmpty());
    }

    @Test(expected = JSONException.class)
    public void refusesBackupsFromTheFuture() throws JSONException {
        ProgressJson.read("{\"version\":99}");
    }

    @Test
    public void daysFollowTheLocalCalendar() {
        TimeZone mexico = TimeZone.getTimeZone("America/Mexico_City");
        long day = 86_400_000L;
        // 03:00 UTC is still the day before in Mexico.
        assertEquals(19_999, Days.of(20_000 * day + 3 * 3_600_000L, mexico));
        assertEquals(20_000, Days.of(20_000 * day + 7 * 3_600_000L, mexico));
        assertEquals(3, Days.weekday(0));
        assertEquals(0, Days.weekday(4));
    }
}
