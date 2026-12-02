package com.contacts.dedup;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class DeduplicationServiceTest {

    private static final String HEADER = "id,name,email,phone,city";

    private static DeduplicationService.Result process(String... rows) {
        List<String> lines = new ArrayList<>();
        lines.add(HEADER);
        lines.addAll(List.of(rows));
        return DeduplicationService.process(lines);
    }

    private static List<String> ids(DeduplicationService.Result r) {
        return r.output().stream().skip(1).map(row -> row.get(0)).toList();
    }

    // ---------------- Header ----------------

    @Test
    void wrongHeaderIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> DeduplicationService.process(List.of("id,name,mail,phone,city")));
    }

    @Test
    void emptyFileIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> DeduplicationService.process(List.of()));
    }

    @Test
    void bomAndUppercaseHeaderAreAccepted() {
        var r = DeduplicationService.process(List.of("﻿ID,Name,Email,Phone,City",
                "1,Ana Torres,ana@x.com,600000001,Madrid"));
        assertEquals(1, r.contacts().size());
    }

    // ---------------- Matching ----------------

    @Test
    void samePersonWithThreePhoneFormatsBecomesOneContact() {
        var r = process(
                "4,Lucía Fernández,lucia.fernandez@gmail.com,+34 600 11 22 33,Bilbao",
                "11,Lucia Fernandez,,600-112-233,Bilbao",
                "16,Lucía F.,lfernandez@uni.eus,0034600112233,Bilbao");
        assertEquals(1, r.uniqueCount());
        List<String> row = r.output().get(1);
        assertEquals("4", row.get(0), "lowest id survives");
        assertEquals("+34 600 112 233", row.get(3));
        assertEquals("lfernandez@uni.eus", row.get(5), "other_emails");
    }

    @Test
    void sharedPhoneButDifferentPeopleStaySeparate() {
        var r = process(
                "5,Carlos Pérez,carlos.perez@hotmail.com,+34 91 555 12 34,Madrid",
                "9,Elena Pérez,elena.perez@gmail.com,+34 91 555 12 34,Madrid");
        assertEquals(List.of("5", "9"), ids(r));
        assertTrue(r.review().stream().anyMatch(s -> s.contains("ids 5 & 9")), "flagged for review");
    }

    @Test
    void bridgeRowDoesNotChainDifferentPeople() {
        var r = process(
                "1,Javier Ruiz,jruiz@empresa.com,,Madrid",
                "2,J. Ruiz,jruiz@empresa.com,655 123 456,Madrid",
                "3,Juan Ruiz,juan.ruiz@gmail.com,655123456,Madrid");
        assertEquals(List.of("1", "3"), ids(r), "Javier + J. merged, Juan kept separate");
        assertTrue(r.review().stream().anyMatch(s -> s.contains("incompatible names")));
    }

    // ---------------- No data loss ----------------

    @Test
    void brokenRowsAreRejectedWithReasonNotDropped() {
        var r = process(
                "1,Ana Torres,ana@x.com,600000001,Madrid",
                "1,Duplicate Id,dup@x.com,600000002,Madrid",
                "2,,nameless@x.com,600000003,Madrid",
                "abc,Bad Id,bad@x.com,600000004,Madrid",
                "3,Too,Many,Columns,Here,Extra",
                "4,\"Unterminated,x@x.com,600000005,Madrid",
                "");
        assertEquals(List.of(3, 4, 5, 6, 7), r.rejected().stream().map(RejectedRow::line).toList());
        assertTrue(r.rejected().get(0).reason().contains("duplicate id"));
        assertTrue(r.rejected().get(1).reason().contains("missing name"));
        assertEquals("1,Duplicate Id,dup@x.com,600000002,Madrid", r.rejected().get(0).raw(), "raw row kept");
    }

    @Test
    void invalidEmailAndPhoneAreKeptInOutput() {
        var r = process("5,Ana López,not-an-email,+1 415 555 0100,Madrid");
        List<String> row = r.output().get(1);
        assertEquals("not-an-email", row.get(2));
        assertEquals("+1 415 555 0100", row.get(3));
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("invalid email")));
    }

    // ---------------- Output shape ----------------

    @Test
    void otherPhonesColumnIsDroppedWhenEmpty() {
        var r = process(
                "1,Ana Torres,ana@x.com,600000001,Madrid",
                "2,Ana Torres,ana@x.com,+34 600 000 001,Madrid");
        assertFalse(r.output().get(0).contains("other_phones"));
    }

    @Test
    void otherPhonesColumnAppearsWhenNeeded() {
        var r = process(
                "1,Ana Torres,ana@x.com,600000001,Madrid",
                "2,Ana Torres,ana@x.com,699000111,Madrid");
        assertTrue(r.output().get(0).contains("other_phones"));
        assertEquals("+34 699 000 111", r.output().get(1).get(6));
    }

    // ---------------- Golden test on the provided sample ----------------

    @Test
    void sampleFileProducesExpectedResult() throws IOException, URISyntaxException {
        Path sample = Path.of(Objects.requireNonNull(getClass().getResource("/contacts.csv")).toURI());
        var r = DeduplicationService.process(Files.readAllLines(sample, StandardCharsets.UTF_8));

        assertEquals(20, r.contacts().size());
        assertTrue(r.rejected().isEmpty());
        assertEquals(List.of("1", "2", "3", "4", "5", "7", "9", "10", "12", "15", "17", "18", "19"), ids(r));
        assertTrue(DeduplicationService.verifyNoDataLost(r).isEmpty());

        // accounting: valid contacts = output rows + rows merged away
        int mergedAway = r.mergeLog().stream()
                .mapToInt(l -> l.split("<-")[1].split("\\[")[0].split(",").length).sum();
        assertEquals(r.contacts().size(), r.uniqueCount() + mergedAway);
    }
}
