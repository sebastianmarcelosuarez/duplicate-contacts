package com.contacts.dedup;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DeduplicateContactsAppTest {

    private static DeduplicateContactsApp.Options parse(String... args) {
        return DeduplicateContactsApp.parseArgs(args);
    }

    @Test
    void positionalInputAndOutput() {
        var o = parse("in.csv", "out.csv");
        assertEquals("in.csv", o.input());
        assertEquals("out.csv", o.output());
    }

    @Test
    void namedOptions() {
        var o = parse("--output", "out.csv", "-i", "in.csv");
        assertEquals("in.csv", o.input());
        assertEquals("out.csv", o.output());
        assertEquals("in.csv", parse("--input=in.csv").input());
    }

    @Test
    void namedInputPlusPositionalOutput() {
        var o = parse("-i", "in.csv", "out.csv");
        assertEquals("in.csv", o.input());
        assertEquals("out.csv", o.output());
    }

    @Test
    void noArgumentsMeansNoInput() {
        var o = parse();
        assertNull(o.input());
        assertFalse(o.help());
    }

    @Test
    void helpFlag() {
        assertTrue(parse("--help").help());
    }

    @Test
    void invalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> parse("--input"));
        assertThrows(IllegalArgumentException.class, () -> parse("--bogus"));
        assertThrows(IllegalArgumentException.class, () -> parse("a.csv", "b.csv", "c.csv"));
    }

    @Test
    void pathCleanup() {
        assertEquals(Path.of("/tmp/my contacts.csv"), DeduplicateContactsApp.toPath("  '/tmp/my contacts.csv' "));
        assertEquals(Path.of(System.getProperty("user.home"), "c.csv"), DeduplicateContactsApp.toPath("~/c.csv"));
    }
}
