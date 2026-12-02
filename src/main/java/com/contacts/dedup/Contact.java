package com.contacts.dedup;

/**
 * A validated address-book row.
 *
 * @param email    normalized, valid email used for matching ("" if missing or invalid)
 * @param phone    normalized 9-digit phone used for matching ("" if missing or invalid)
 * @param rawEmail original email as written (trimmed), kept so invalid values are never lost
 * @param rawPhone original phone as written (trimmed), kept so invalid values are never lost
 */
public record Contact(int id, String name, String email, String phone, String city,
                      String rawEmail, String rawPhone) {

    /** Normalized email if valid, otherwise the original value as written ("" if blank). */
    public String outputEmail() {
        return !email.isEmpty() ? email : rawEmail;
    }

    /** Formatted phone if valid, otherwise the original value as written ("" if blank). */
    public String outputPhone() {
        return !phone.isEmpty() ? ContactNormalizer.formatPhone(phone) : rawPhone;
    }
}
