package dev.newal.code.lite;

import static org.junit.Assert.*;
import org.junit.Test;

public class LiveTimingTest {
    private LiveTiming slow() {
        LiveTiming p = new LiveTiming("");
        for (int i = 0; i < 8; i++) p.success(0, 3);
        assertTrue(p.evaluate());
        return p;
    }

    @Test public void holdoutCanRejectAnOverfitPolicy() {
        LiveTiming p = new LiveTiming(null);
        for (int i = 0; i < 8; i++) p.success(0, i % 4 == 3 ? 0 : 3);
        assertTrue(p.evaluate());
        assertEquals(0, p.first);
        assertEquals(0, p.changes);
        assertEquals(1, p.trials);
        assertFalse(p.evaluate());
    }

    @Test public void skipUnproductiveProbesAndKeepExploring() {
        LiveTiming p = slow();
        assertEquals(2, p.first);
        assertEquals(0, p.start());
        p.success(p.start(), 3);
        assertEquals(2, p.start());
        for (int i = 0; i < 3; i++) p.success(p.start(), 2);
        assertEquals(0, p.start());
        assertEquals(1, p.fresh);
        assertFalse(p.evaluate());
        assertEquals(p.save(), new LiveTiming(p.save()).save());
    }

    @Test public void fasterOpeningsRestoreEarlyChecks() {
        LiveTiming p = slow();
        for (int i = 0; i < 48; i++) p.success(0, 0);
        assertTrue(p.evaluate());
        assertEquals(0, p.first);
        assertEquals(2, p.changes);
        assertTrue(p.save().indexOf(',') <= 48);
    }

    @Test public void twoConsecutiveTimeoutsRevertAndRequireNewData() {
        LiveTiming p = slow();
        p.timeout();
        p.success(p.start(), 2);
        p.timeout();
        assertEquals(2, p.first);
        p = new LiveTiming(p.save());
        p.timeout();
        assertEquals(0, p.first);
        assertEquals(1, p.resets);
        assertFalse(p.evaluate());
        assertEquals(9, p.verified);
    }

    @Test public void rejectedOrIncompleteHistoryCannotChangeDefaults() {
        for (String s : new String[]{"", "33333333,4,0,1,1,1,0,8", "0,2,0,0,0,0,0,1",
                "unexpected", "33333333,1,10,0,0,0,0,8", "11111111,1,-1,0,0,0,0,8"}) {
            LiveTiming p = new LiveTiming(s);
            assertEquals(0, p.start());
            assertEquals(0, p.first);
            assertEquals(0, p.verified);
        }
        LiveTiming p = new LiveTiming("");
        for (int i = 0; i < 7; i++) p.success(0, i + 2);
        assertFalse(p.evaluate());
    }
}
