package fr.clubsportif.presences.web;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FormIdempotencyTest {

    @Test
    void unJetonNeSeConsommeQuUneFois() {
        MockHttpSession session = new MockHttpSession();
        String jeton = FormIdempotency.emettre(session, "sondage-1");
        assertTrue(FormIdempotency.consommer(session, "sondage-1", jeton));
        assertFalse(FormIdempotency.consommer(session, "sondage-1", jeton));
    }

    @Test
    void remettrePermetDeRetenterApresErreur() {
        MockHttpSession session = new MockHttpSession();
        String jeton = FormIdempotency.emettre(session, "sondage-1");
        assertTrue(FormIdempotency.consommer(session, "sondage-1", jeton));
        FormIdempotency.remettre(session, "sondage-1", jeton);
        assertTrue(FormIdempotency.consommer(session, "sondage-1", jeton));
    }

    @Test
    void deuxEmissionsDonnentDeuxJetons() {
        MockHttpSession session = new MockHttpSession();
        String un = FormIdempotency.emettre(session, "sondage-1");
        String deux = FormIdempotency.emettre(session, "sondage-1");
        assertNotEquals(un, deux);
        assertTrue(FormIdempotency.consommer(session, "sondage-1", un));
        assertTrue(FormIdempotency.consommer(session, "sondage-1", deux));
    }

    @Test
    void jetonAbsentEstRefuse() {
        MockHttpSession session = new MockHttpSession();
        assertFalse(FormIdempotency.consommer(session, "sondage-1", null));
        assertFalse(FormIdempotency.consommer(session, "sondage-1", "inconnu"));
    }
}
