package com.contacts.dedup;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Normalization of emails, phones and names, plus fuzzy name compatibility. */
public final class ContactNormalizer {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private ContactNormalizer() {}

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isValidEmail(String normalizedEmail) {
        return EMAIL.matcher(normalizedEmail).matches();
    }

    /**
     * Returns a 9-digit Spanish national number, or "" if it can't be interpreted.
     * Limitation: Spain-only; in production use libphonenumber for international numbers.
     */
    public static String normalizePhone(String phone) {
        if (phone == null) return "";
        String d = phone.replaceAll("\\D", "");
        if (d.startsWith("00")) d = d.substring(2);
        if (d.length() == 11 && d.startsWith("34")) d = d.substring(2);
        return d.length() == 9 ? d : "";
    }

    public static String formatPhone(String nineDigits) {
        if (nineDigits.isEmpty()) return "";
        return "+34 " + nineDigits.substring(0, 3) + " " + nineDigits.substring(3, 6) + " " + nineDigits.substring(6);
    }

    /** "García López, María" -> [maria, garcia, lopez]; accents, case and dots removed. */
    public static List<String> nameTokens(String name) {
        String s = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replace(".", " ");
        int comma = s.indexOf(',');
        if (comma >= 0) s = s.substring(comma + 1) + " " + s.substring(0, comma);
        return Arrays.stream(s.trim().split("\\s+")).filter(t -> !t.isEmpty()).toList();
    }

    /** Tokens match if equal, or one is a prefix/initial of the other ("j" ~ "javier", "javi" ~ "javier"). */
    static boolean tokenCompatible(String a, String b) {
        return a.startsWith(b) || b.startsWith(a);
    }

    /** First names must be compatible; surnames must overlap (or one side has no surname). */
    public static boolean namesCompatible(String n1, String n2) {
        List<String> a = nameTokens(n1), b = nameTokens(n2);
        if (a.isEmpty() || b.isEmpty() || !tokenCompatible(a.get(0), b.get(0))) return false;
        List<String> la = a.subList(1, a.size()), lb = b.subList(1, b.size());
        if (la.isEmpty() || lb.isEmpty()) return true;
        for (String x : la) {
            for (String y : lb) {
                if (tokenCompatible(x, y)) return true;
            }
        }
        return false;
    }
}
