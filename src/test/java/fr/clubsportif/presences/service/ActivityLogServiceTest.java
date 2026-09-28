package fr.clubsportif.presences.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ActivityLogServiceTest {

    @Test
    void tronquerLaissePasserUnTexteCourt() {
        assertEquals("ok", ActivityLogService.tronquer("ok", 10));
    }

    @Test
    void tronquerCoupeUnTexteTropLong() {
        assertEquals("abcde", ActivityLogService.tronquer("abcdefghij", 5));
    }

    @Test
    void tronquerAccepteNull() {
        assertNull(ActivityLogService.tronquer(null, 10));
    }
}
