package com.contacts.dedup;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ContactNormalizerTest {

    @ParameterizedTest
    @ValueSource(strings = {"+34 600 11 22 33", "600-112-233", "0034600112233", "600112233", "+34600112233"})
    void phoneFormatsMapToSameNumber(String phone) {
        assertEquals("600112233", ContactNormalizer.normalizePhone(phone));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "12345", "+1 415 555 0100 99", "abc"})
    void invalidPhonesAreRejected(String phone) {
        assertEquals("", ContactNormalizer.normalizePhone(phone));
    }

    @Test
    void formatPhone() {
        assertEquals("+34 600 112 233", ContactNormalizer.formatPhone("600112233"));
        assertEquals("", ContactNormalizer.formatPhone(""));
    }

    @Test
    void emailIsTrimmedAndLowercased() {
        assertEquals("maria.garcia@gmail.com", ContactNormalizer.normalizeEmail("MARIA.GARCIA@GMAIL.COM "));
    }

    @Test
    void emailValidation() {
        assertTrue(ContactNormalizer.isValidEmail("a@b.es"));
        assertFalse(ContactNormalizer.isValidEmail("not-an-email"));
        assertFalse(ContactNormalizer.isValidEmail("a@b"));
    }

    @Test
    void nameTokensHandleAccentsDotsAndLastFirst() {
        assertEquals(List.of("maria", "garcia", "lopez"), ContactNormalizer.nameTokens("García López, María"));
        assertEquals(List.of("j", "ruiz"), ContactNormalizer.nameTokens("J. Ruiz"));
    }

    @ParameterizedTest(name = "''{0}'' ~ ''{1}''")
    @CsvSource({
            "María García,       Maria Garcia",
            "María García,       'García López, María'",
            "Javier Ruiz,        J. Ruiz",
            "Javier Ruiz,        Javi Ruiz Moreno",
            "Lucía Fernández,    Lucía F."
    })
    void compatibleNames(String a, String b) {
        assertTrue(ContactNormalizer.namesCompatible(a, b));
    }

    @ParameterizedTest(name = "''{0}'' !~ ''{1}''")
    @CsvSource({
            "Carlos Pérez,  Elena Pérez",
            "Javier Ruiz,   Juan Ruiz",
            "Ana Torres,    Ana López"
    })
    void incompatibleNames(String a, String b) {
        assertFalse(ContactNormalizer.namesCompatible(a, b));
    }
}
