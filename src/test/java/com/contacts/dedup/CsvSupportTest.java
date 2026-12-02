package com.contacts.dedup;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CsvSupportTest {

    @Test
    void quotedCommaStaysInOneField() {
        assertEquals(List.of("13", "García López, María", "a@b.es"),
                CsvSupport.parseLine("13,\"García López, María\",a@b.es"));
    }

    @Test
    void escapedQuotesAndTrailingEmptyField() {
        assertEquals(List.of("1", "say \"hi\"", ""), CsvSupport.parseLine("1,\"say \"\"hi\"\"\","));
    }

    @Test
    void escapeAndParseRoundTrip() {
        List<String> values = List.of("plain", "with, comma", "with \"quotes\"", "");
        String line = String.join(",", values.stream().map(CsvSupport::escape).toList());
        assertEquals(values, CsvSupport.parseLine(line));
    }

    @Test
    void unterminatedQuoteIsAnError() {
        assertThrows(IllegalArgumentException.class, () -> CsvSupport.parseLine("1,\"unterminated,x"));
    }

    @Test
    void stripBom() {
        assertEquals("id", CsvSupport.stripBom("﻿id"));
        assertEquals("id", CsvSupport.stripBom("id"));
    }
}
