package com.contacts.dedup;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Merges each duplicate group into one output row.
 * Survivor = lowest id; empty fields are filled from the other rows; extra emails/phones are
 * kept in other_emails / other_phones. other_phones is omitted when no contact needs it.
 */
public final class ContactMerger {

    public record MergeResult(List<List<String>> rows, List<String> mergeLog) {}

    private ContactMerger() {}

    public static MergeResult merge(List<List<Contact>> groups) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("id", "name", "email", "phone", "city", "other_emails", "other_phones"));
        List<String> mergeLog = new ArrayList<>();

        for (List<Contact> g : groups) {
            Contact keep = g.get(0); // groups are sorted by id: lowest id survives
            // Valid values in normalized form (deduplicated); invalid ones kept exactly as written.
            LinkedHashSet<String> emails = new LinkedHashSet<>(), phones = new LinkedHashSet<>();
            String city = keep.city();
            for (Contact c : g) {
                if (!c.outputEmail().isEmpty()) emails.add(c.outputEmail());
                if (!c.outputPhone().isEmpty()) phones.add(c.outputPhone());
                if (city.isEmpty()) city = c.city();
            }
            String email = !keep.outputEmail().isEmpty() ? keep.outputEmail() : first(emails);
            String phone = !keep.outputPhone().isEmpty() ? keep.outputPhone() : first(phones);
            emails.remove(email);
            phones.remove(phone);

            if (g.size() > 1) {
                String mergedIds = String.join(", ", g.stream().skip(1).map(c -> String.valueOf(c.id())).toList());
                mergeLog.add("id " + keep.id() + " <- " + mergedIds + "   " + g.stream().map(Contact::name).toList());
            }
            rows.add(List.of(String.valueOf(keep.id()), keep.name(), email, phone, city,
                    String.join(";", emails), String.join(";", phones)));
        }

        int otherPhonesCol = rows.get(0).indexOf("other_phones");
        if (rows.stream().skip(1).allMatch(r -> r.get(otherPhonesCol).isEmpty())) {
            rows.replaceAll(r -> r.subList(0, otherPhonesCol));
        }
        return new MergeResult(rows, mergeLog);
    }

    private static String first(Set<String> s) {
        return s.isEmpty() ? "" : s.iterator().next();
    }
}
