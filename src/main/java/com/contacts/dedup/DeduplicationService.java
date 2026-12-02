package com.contacts.dedup;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Orchestrates load -> match -> merge, with no I/O so it can be tested with in-memory data. */
public final class DeduplicationService {

    public record Result(List<List<String>> output, List<RejectedRow> rejected, List<String> warnings,
                         List<String> mergeLog, List<String> review, List<Contact> contacts) {

        public int uniqueCount() {
            return output.size() - 1;
        }
    }

    private DeduplicationService() {}

    public static Result process(List<String> lines) {
        ContactLoader.LoadResult loaded = ContactLoader.load(lines);
        DuplicateMatcher.MatchResult matched = DuplicateMatcher.match(loaded.contacts());
        ContactMerger.MergeResult merged = ContactMerger.merge(matched.groups());

        Result result = new Result(merged.rows(), loaded.rejected(), loaded.warnings(),
                merged.mergeLog(), matched.review(), loaded.contacts());

        List<String> lost = verifyNoDataLost(result);
        if (!lost.isEmpty()) {
            throw new IllegalStateException("Self-check failed, contact data would be lost: " + lost);
        }
        return result;
    }

    /**
     * Safety net: every email/phone of every valid input contact must appear somewhere in the
     * output (main or other_* columns). Returns a description of anything missing.
     */
    static List<String> verifyNoDataLost(Result r) {
        List<String> header = r.output().get(0);
        Set<String> outEmails = new HashSet<>(), outPhones = new HashSet<>();
        for (List<String> row : r.output().subList(1, r.output().size())) {
            outEmails.add(row.get(header.indexOf("email")));
            outPhones.add(row.get(header.indexOf("phone")));
            if (header.contains("other_emails")) outEmails.addAll(splitList(row.get(header.indexOf("other_emails"))));
            if (header.contains("other_phones")) outPhones.addAll(splitList(row.get(header.indexOf("other_phones"))));
        }
        List<String> missing = new ArrayList<>();
        for (Contact c : r.contacts()) {
            String e = c.outputEmail(), p = c.outputPhone();
            if (!e.isEmpty() && !outEmails.contains(e)) missing.add("email of id " + c.id() + ": " + e);
            if (!p.isEmpty() && !outPhones.contains(p)) missing.add("phone of id " + c.id() + ": " + p);
        }
        return missing;
    }

    private static List<String> splitList(String s) {
        return s.isEmpty() ? List.of() : Arrays.asList(s.split(";"));
    }
}
