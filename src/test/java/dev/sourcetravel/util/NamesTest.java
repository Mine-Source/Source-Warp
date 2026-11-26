package dev.sourcetravel.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class NamesTest {

    @Test
    void normalizesToLowerCaseAndTrims() {
        assertEquals("casa", Names.normalize("  Casa "));
    }

    @Test
    void nullBecomesEmptyAndInvalid() {
        assertEquals("", Names.normalize(null));
        assertFalse(Names.isValid(Names.normalize(null)));
    }

    @Test
    void acceptsLettersDigitsUnderscoreAndDash() {
        assertTrue(Names.isValid("casa_1-x"));
    }

    @Test
    void rejectsSpacesAccentsAndTooLongNames() {
        assertFalse(Names.isValid("a b"));
        assertFalse(Names.isValid("ñandu"));
        assertFalse(Names.isValid("a".repeat(33)));
        assertTrue(Names.isValid("a".repeat(32)));
    }
}
