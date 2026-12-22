/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.core;

public class Utils {

    public static double thirtySecondsToDecimals(String thirtySeconds) {
        return TreasuryPriceConverter.toDouble(thirtySeconds);
    }

    public static String cusipToIsin(String cusip) {
        return cusipToIsin(cusip, "US");
    }

    public static String cusipToIsin(String cusip, String countryCode) {
        if (cusip == null || cusip.trim().length() != 9) {
            throw new IllegalArgumentException("Il CUSIP deve essere composto da 9 caratteri.");
        }

        String base = (countryCode + cusip.trim()).toUpperCase();
        StringBuilder digits = new StringBuilder();

        // 1. Converte le lettere in numeri (A=10, B=11, ..., Z=35)
        for (char ch : base.toCharArray()) {
            if (Character.isDigit(ch)) {
                digits.append(ch);
            } else if (ch >= 'A' && ch <= 'Z') {
                digits.append((int) ch - 55);
            } else {
                throw new IllegalArgumentException("Carattere non valido nel codice: " + ch);
            }
        }

        // 2. Applica l'algoritmo di Luhn partendo da destra
        int total = 0;
        String digitStr = digits.toString();
        boolean doubleDigit = true; // La prima cifra a destra va moltiplicata per 2

        for (int i = digitStr.length() - 1; i >= 0; i--) {
            int val = digitStr.charAt(i) - '0';
            if (doubleDigit) {
                val *= 2;
            }
            total += (val / 10) + (val % 10);
            doubleDigit = !doubleDigit;
        }

        // 3. Calcola la cifra di controllo (complemento a 10)
        int checkDigit = (10 - (total % 10)) % 10;

        return base + checkDigit;
    }
}
