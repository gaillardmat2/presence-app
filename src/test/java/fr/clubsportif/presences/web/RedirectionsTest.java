package fr.clubsportif.presences.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RedirectionsTest {

    @Test
    void cheminInterneAccepte() {
        assertTrue(Redirections.interne("/eleves/12"));
        assertTrue(Redirections.interne("/admin/eleves?club=1"));
    }

    @Test
    void cheminExterneRefuse() {
        assertFalse(Redirections.interne(null));
        assertFalse(Redirections.interne("//evil.example"));
        assertFalse(Redirections.interne("/\\evil.example"));
        assertFalse(Redirections.interne("https://evil.example"));
    }

    @Test
    void repliQuandCibleInvalide() {
        assertEquals("/eleves/1", Redirections.interneOu("//x", "/eleves/1"));
        assertEquals("/ok", Redirections.interneOu("/ok", "/eleves/1"));
    }
}
