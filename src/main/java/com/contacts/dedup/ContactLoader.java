package com.contacts.dedup;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Parses and validates the address book.
 * Structurally broken rows are rejected (with reason); data-quality issues become warnings.
 */
public final class ContactLoader {

    public static final List<String> EXPECTED_HEADER = List.of("id", "name", "email", "phone", "city");

    public record LoadResult(List<Contact> contacts, List<RejectedRow> rejected, List<String> warnings) {}

    private ContactLoader() {}

    public static LoadResult load(List<String> lines) {
        if (lines.isEmpty()) throw new IllegalArgumentException("Empty file");

        List<String> header = CsvSupport.parseLine(CsvSupport.stripBom(lines.get(0))).stream()
                .map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        if (!header.equals(EXPECTED_HEADER)) {
            throw new IllegalArgumentException("Unexpected header " + header + ", expected " + EXPECTED_HEADER);
        }

        List<RejectedRow> rejected = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<Contact> contacts = new ArrayList<>();
        Set<Integer> seenIds = new HashSet<>();

        for (int i = 1; i < lines.size(); i++) {
            int lineNo = i + 1;
            String raw = lines.get(i);
            if (raw.isBlank()) continue;

            List<String> f;
            try {
                f = CsvSupport.parseLine(raw);
            } catch (IllegalArgumentException e) {
                rejected.add(new RejectedRow(lineNo, e.getMessage(), raw));
                continue;
            }
            if (f.size() != EXPECTED_HEADER.size()) {
                rejected.add(new RejectedRow(lineNo,
                        "expected " + EXPECTED_HEADER.size() + " columns, found " + f.size(), raw));
                continue;
            }

            String idStr = f.get(0).trim(), name = f.get(1).trim(), email = f.get(2),
                   phone = f.get(3), city = f.get(4).trim();
            int id;
            try {
                id = Integer.parseInt(idStr);
            } catch (NumberFormatException e) {
                rejected.add(new RejectedRow(lineNo, "invalid id '" + idStr + "'", raw));
                continue;
            }
            if (!seenIds.add(id)) {
                rejected.add(new RejectedRow(lineNo, "duplicate id " + id, raw));
                continue;
            }
            if (name.isEmpty()) {
                rejected.add(new RejectedRow(lineNo, "missing name (id " + id + ")", raw));
                continue;
            }

            if (!email.equals(email.trim())) warnings.add("id " + id + ": email has leading/trailing spaces");
            if (!email.trim().equals(email.trim().toLowerCase(Locale.ROOT))) {
                warnings.add("id " + id + ": email is not lowercase");
            }
            String normEmail = ContactNormalizer.normalizeEmail(email);
            if (!normEmail.isEmpty() && !ContactNormalizer.isValidEmail(normEmail)) {
                warnings.add("id " + id + ": invalid email '" + email.trim() + "' (kept as-is, not used for matching)");
                normEmail = "";
            }
            String normPhone = ContactNormalizer.normalizePhone(phone);
            if (!phone.isBlank() && normPhone.isEmpty()) {
                warnings.add("id " + id + ": invalid phone '" + phone.trim() + "' (kept as-is, not used for matching)");
            }
            if (normEmail.isEmpty() && normPhone.isEmpty()) warnings.add("id " + id + ": no valid email or phone");
            if (email.isBlank()) warnings.add("id " + id + ": missing email");
            if (phone.isBlank()) warnings.add("id " + id + ": missing phone");
            if (city.isEmpty()) warnings.add("id " + id + ": missing city");

            contacts.add(new Contact(id, name, normEmail, normPhone, city, email.trim(), phone.trim()));
        }
        return new LoadResult(contacts, rejected, warnings);
    }
}
