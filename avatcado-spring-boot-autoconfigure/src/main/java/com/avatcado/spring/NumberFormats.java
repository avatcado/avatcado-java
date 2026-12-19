package com.avatcado.spring;

import java.util.Locale;
import java.util.Set;

/** Offline checks for supported formats. Passing a syntax check does not establish registration. */
public final class NumberFormats {
    private static final int[] SWISS_WEIGHTS = {5, 4, 3, 2, 7, 6, 5, 4};
    private static final int[] NORWEGIAN_WEIGHTS = {3, 2, 7, 6, 5, 4, 3, 2};
    private static final int[] ABN_WEIGHTS = {10, 1, 3, 5, 7, 9, 11, 13, 15, 17, 19};
    private static final Set<String> EORI_COUNTRIES = Set.of(
        "AT", "BE", "BG", "HR", "CY", "CZ", "DK", "EE", "FI", "FR", "DE", "GR", "HU", "IE", "IT", "LV",
        "LT", "LU", "MT", "NL", "PL", "PT", "RO", "SK", "SI", "ES", "SE", "XI", "GB");

    private NumberFormats() {}

    private static String normalize(CharSequence value) {
        return value == null ? "" : value.toString().toUpperCase(Locale.ROOT).replaceAll("(?U)[\\s.-]", "");
    }

    static String normalizeVat(CharSequence input) {
        return normalize(input).replaceFirst("(MWST|TVA|IVA|MVA)$", "")
            .replaceFirst("^(CHE|LI)(?=[0-9])", "CH")
            .replaceFirst("^ABN(?=[0-9])", "AU");
    }

    static String normalizeEori(CharSequence input) {
        return normalize(input).replaceFirst("^EL(?=[0-9])", "GR");
    }

    private static int weightedSum(String digits, int[] weights) {
        int sum = 0;
        for (int i = 0; i < weights.length; ++i) sum += (digits.charAt(i) - '0') * weights[i];
        return sum;
    }

    private static boolean mod11(String digits, int[] weights) {
        if (!digits.matches("[0-9]{9}")) return false;
        int check = (11 - weightedSum(digits, weights) % 11) % 11;
        return digits.charAt(8) - '0' == check;
    }

    /** Checks national VAT and GST syntax, including the Swiss, Norwegian and Australian checksums. */
    public static boolean vat(CharSequence input) {
        String value = normalizeVat(input);
        if (value.length() < 3) return false;
        String digits = value.substring(2);
        return switch (value.substring(0, 2)) {
            case "AT" -> digits.matches("U[0-9]{8}");
            case "BE" -> digits.matches("[01][0-9]{9}");
            case "BG" -> digits.matches("[0-9]{9,10}");
            case "HR", "IT", "LV" -> digits.matches("[0-9]{11}");
            // ABNs subtract one from the first digit before applying the weights.
            case "AU" -> digits.matches("[0-9]{11}") && (weightedSum(digits, ABN_WEIGHTS) - ABN_WEIGHTS[0]) % 89 == 0;
            case "CY" -> digits.matches("[0-9]{8}[A-Z]");
            case "CZ" -> digits.matches("[0-9]{8,10}");
            case "DK", "FI", "HU", "LU", "MT", "SI" -> digits.matches("[0-9]{8}");
            case "EE", "DE", "EL", "PT" -> digits.matches("[0-9]{9}");
            case "CH" -> mod11(digits, SWISS_WEIGHTS);
            case "NO" -> mod11(digits, NORWEGIAN_WEIGHTS);
            case "FR" -> digits.matches("[A-Z0-9]{2}[0-9]{9}");
            case "IE" -> digits.matches("[0-9]{7}[A-Z]{1,2}|[0-9][A-Z][0-9]{5}[A-Z]");
            case "LT", "XI", "GB" -> digits.matches("[0-9]{9}([0-9]{3})?");
            case "NL" -> digits.matches("[0-9]{9}B[0-9]{2}");
            case "PL", "SK" -> digits.matches("[0-9]{10}");
            case "RO" -> digits.matches("[0-9]{2,10}");
            case "ES" -> digits.matches("[A-Z0-9][0-9]{7}[A-Z0-9]");
            case "SE" -> digits.matches("[0-9]{12}");
            default -> false;
        };
    }

    /** Checks customs registration syntax for EU, Northern Ireland and Great Britain prefixes. */
    public static boolean eori(CharSequence input) {
        String value = normalizeEori(input);
        if (!value.matches("[A-Z]{2}[A-Z0-9]{1,15}")) return false;
        if (value.startsWith("GB")) return value.substring(2).matches("[0-9]{12,15}");
        return EORI_COUNTRIES.contains(value.substring(0, 2));
    }
}
