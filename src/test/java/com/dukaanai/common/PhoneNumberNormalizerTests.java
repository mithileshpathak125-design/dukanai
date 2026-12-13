package com.dukaanai.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PhoneNumberNormalizerTests {

    @Test
    void normalizesTenDigitIndianNumber() {
        assertEquals("+919876543210", PhoneNumberNormalizer.normalize("98765 43210", "IN"));
    }

    @Test
    void normalizesInternationalNumber() {
        assertEquals("+14155550123", PhoneNumberNormalizer.normalize("+1 (415) 555-0123", "IN"));
    }

    @Test
    void rejectsLocalNumberForNonIndianCountry() {
        assertThrows(InvalidPhoneNumberException.class,
                () -> PhoneNumberNormalizer.normalize("9876543210", "US"));
    }

    @Test
    void rejectsInvalidNumber() {
        assertThrows(InvalidPhoneNumberException.class,
                () -> PhoneNumberNormalizer.normalize("1234", "IN"));
    }
}
