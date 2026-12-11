package org.softcaster.engine.utils;

/**
 * Prezzi dei future e dei titoli USA quotati in 32esimi (formato CME Globex).
 *
 * Formati riconosciuti, parte intera e frazione separate da apostrofo:
 * <ul>
 * <li>{@code 104'23} : 104 + 23/32 (ZB, UB)</li>
 * <li>{@code 104'23+}: 104 + 23,5/32 (vecchio formato del mezzo 32esimo)</li>
 * <li>{@code 104'232}: 104 + 23,25/32. La terza cifra e' la frazione di 32esimo: 0 = 0, 2 = 1/4,
 * 5 = 1/2, 7 = 3/4 (ZF, ZN, TN); 1, 3, 6, 8 = 1/8, 3/8, 5/8, 7/8 (ZT, ottavi di 32esimo)</li>
 * </ul>
 * Un prezzo senza apostrofo e' letto come decimale.
 */
public final class ThirtySecondsPrice {

    private ThirtySecondsPrice() {
    }

    public static double parse(String quote) {
        String q = quote.trim();
        boolean negative = q.startsWith("-");
        if (negative || q.startsWith("+")) {
            q = q.substring(1);
        }
        int apostrophe = q.indexOf('\'');
        if (apostrophe < 0) {
            double value = Double.parseDouble(q.replace(",", ""));
            return negative ? -value : value;
        }
        double handle = Double.parseDouble(q.substring(0, apostrophe).replace(",", ""));
        String fraction = q.substring(apostrophe + 1);

        double halfTick = 0.;
        if (fraction.endsWith("+")) {
            halfTick = 0.5;
            fraction = fraction.substring(0, fraction.length() - 1);
        }
        double thirtySeconds;
        if (fraction.length() == 2) {
            thirtySeconds = Integer.parseInt(fraction) + halfTick;
        } else if (fraction.length() == 3 && halfTick == 0.) {
            thirtySeconds = Integer.parseInt(fraction.substring(0, 2)) + subTick(fraction.charAt(2), quote);
        } else {
            throw new IllegalArgumentException("Unsupported 32nds price: " + quote);
        }
        if (thirtySeconds >= 32.) {
            throw new IllegalArgumentException("Unsupported 32nds price: " + quote);
        }
        double value = handle + thirtySeconds / 32.;
        return negative ? -value : value;
    }

    private static double subTick(char digit, String quote) {
        return switch (digit) {
            case '0' -> 0.;
            case '1' -> 0.125;
            case '2' -> 0.25;
            case '3' -> 0.375;
            case '5' -> 0.5;
            case '6' -> 0.625;
            case '7' -> 0.75;
            case '8' -> 0.875;
            default -> throw new IllegalArgumentException("Unsupported 32nds price: " + quote);
        };
    }
}
