package com.contacts.dedup;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/** Golden test on src/test/resources/contacts_messy.csv: one assertion group per corner case. */
class MessyDataTest {

    private static DeduplicationService.Result r;

    @BeforeAll
    static void load() throws Exception {
        Path file = Path.of(Objects.requireNonNull(MessyDataTest.class.getResource("/contacts_messy.csv")).toURI());
        r = DeduplicationService.process(Files.readAllLines(file, StandardCharsets.UTF_8));
    }

    private static List<String> row(int id) {
        return r.output().stream().filter(x -> x.get(0).equals(String.valueOf(id))).findFirst()
                .orElseThrow(() -> new AssertionError("id " + id + " not in output"));
    }

    private static boolean inOutput(int id) {
        return r.output().stream().skip(1).anyMatch(x -> x.get(0).equals(String.valueOf(id)));
    }

    private static boolean merged(int survivor, int... others) {
        String prefix = "id " + survivor + " <- ";
        return r.mergeLog().stream().anyMatch(l -> {
            if (!l.startsWith(prefix)) return false;
            List<String> ids = List.of(l.substring(prefix.length()).split("\\[")[0].trim().split(",\\s*"));
            return java.util.Arrays.stream(others).allMatch(o -> ids.contains(String.valueOf(o)));
        });
    }

    private static boolean reviewed(int a, int b) {
        return r.review().stream().anyMatch(s -> s.startsWith("ids " + a + " & " + b + ":"));
    }

    @Test
    void totals() {
        assertEquals(31, r.contacts().size());
        assertEquals(7, r.rejected().size());
        assertEquals(22, r.uniqueCount());
        assertTrue(DeduplicationService.verifyNoDataLost(r).isEmpty());
    }

    @Test
    void bomSpacedUppercaseHeaderAndMixedLineEndingsAreAccepted() {
        assertTrue(inOutput(101));
        assertTrue(r.output().stream().flatMap(List::stream).noneMatch(v -> v.contains("\r")));
    }

    @Test
    void formattingNoiseLastFirstAndUppercaseNameMerge() {
        assertTrue(merged(101, 102, 103));
        assertEquals(List.of("101", "María José Martín", "mj.martin@gmail.com", "+34 610 101 010", "Madrid", ""), row(101));
    }

    @Test
    void accentsAndEnyeAreIgnoredAndMissingFieldsAreFilled() {
        assertTrue(merged(110, 111));
        assertEquals("+34 622 000 111", row(110).get(3), "phone filled from 111");
        assertEquals("Pamplona", row(110).get(4), "city filled from 111");
    }

    @Test
    void bridgeRowDoesNotChainJavierAndJuan() {
        assertTrue(merged(120, 121));
        assertTrue(inOutput(122));
        assertTrue(reviewed(121, 122));
    }

    @Test
    void compatibleChainAcrossEmailAndPhoneMerges() {
        assertTrue(merged(130, 131, 132));
        assertEquals("s.navarro@uni.es", row(130).get(5));
    }

    @Test
    void sharedOfficePhoneKeepsThreePeopleSeparate() {
        assertTrue(inOutput(140) && inOutput(141) && inOutput(142));
        assertTrue(reviewed(140, 141) && reviewed(140, 142) && reviewed(141, 142));
    }

    @Test
    void sharedFamilyEmailKeepsPeopleSeparate() {
        assertTrue(inOutput(150) && inOutput(151));
        assertTrue(reviewed(150, 151));
    }

    @Test
    void sameNameWithoutSharedDataIsOnlyReviewed() {
        assertTrue(inOutput(160) && inOutput(161));
        assertTrue(reviewed(160, 161));
    }

    /** Documents current behaviour of the known weaknesses (see MATCHING_RULES.md §9). */
    @Test
    void knownWeaknessesPrefixAndFirstNameOnlyMerge() {
        assertTrue(merged(170, 171), "Ana ~ Anabel via prefix");
        assertTrue(merged(180, 181), "'Lucía' without surname");
    }

    @Test
    void quotesAndCommasInsideFieldsRoundTrip() {
        assertTrue(merged(190, 191));
        assertEquals("José \"Pepe\" Gil", row(190).get(1));
        assertEquals("Alcalá de Henares, Madrid", row(190).get(4));
    }

    @Test
    void invalidContactDataIsKeptVerbatimAndNeverMatched() {
        assertEquals(List.of("laura.gomez@", "n/a"), row(200).subList(2, 4));
        assertTrue(inOutput(201), "same 'n/a' phone must not match");
        assertTrue(inOutput(203), "same invalid email must not match");
        assertEquals("+1 (415) 555-0100", row(203).get(3));
        assertEquals(List.of("", ""), row(204).subList(2, 4));
    }

    @Test
    void foreignNumberIsNotTruncatedIntoASpanishMatch() {
        assertTrue(inOutput(205));
        assertEquals("+44 610 101 010 99", row(205).get(3));
    }

    @Test
    void brokenRowsAreRejectedWithReasons() {
        List<String> reasons = r.rejected().stream().map(RejectedRow::reason).toList();
        assertEquals(List.of("duplicate id 101", "invalid id 'abc'", "missing name (id 210)",
                "missing name (id 211)", "expected 5 columns, found 3", "expected 5 columns, found 7",
                "unterminated quoted field"), reasons);
        assertEquals(List.of(32, 33, 34, 35, 36, 37, 38), r.rejected().stream().map(RejectedRow::line).toList());
    }

    @Test
    void blankLinesSkippedAndSpacedIdAccepted() {
        assertTrue(inOutput(215));
    }
}
