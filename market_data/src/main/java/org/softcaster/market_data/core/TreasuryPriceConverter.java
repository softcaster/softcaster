/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.core;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TreasuryPriceConverter {

    private static final BigDecimal THIRTY_TWO = new BigDecimal("32");
    private static final BigDecimal SIXTY_FOUR = new BigDecimal("64");
    private static final BigDecimal TWO_FIFTY_SIX = new BigDecimal("256");

    // Accetta separatori '-', ':' o ''' (formato CME), 2 cifre per i 32esimi (00-31)
    // e opzionalmente '+' o una terza cifra (0-7, ottavi di 1/32)
    private static final Pattern QUOTE_PATTERN
            = Pattern.compile("^(\\d+)[-:']([0-2]\\d|3[01])([+0-7])?$");

    public static double toDouble(String quote) {
        BigDecimal value = toDecimal(quote);
        if(value != null)
            return value.doubleValue();
        else
            return 0.;
    }

    public static BigDecimal toDecimal(String quote) {
        if (quote == null || quote.isBlank()) {
            throw new IllegalArgumentException("La quotazione non può essere vuota.");
        }

        Matcher matcher = QUOTE_PATTERN.matcher(quote.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Formato quotazione non valido: " + quote);
        }

        BigDecimal handle = new BigDecimal(matcher.group(1));
        BigDecimal ticks = new BigDecimal(matcher.group(2));
        String fractionSuffix = matcher.group(3);

        // Tutte le divisioni per 32, 64 e 256 sono esatte in base 10 (potenze di 2)
        BigDecimal result = handle.add(ticks.divide(THIRTY_TWO));

        if (fractionSuffix != null) {
            if ("+".equals(fractionSuffix)) {
                result = result.add(BigDecimal.ONE.divide(SIXTY_FOUR));
            } else {
                BigDecimal eighthsOfTick = new BigDecimal(fractionSuffix);
                result = result.add(eighthsOfTick.divide(TWO_FIFTY_SIX));
            }
        }

        return result;
    }

    public static void main(String[] args) {
        System.out.println(toDecimal("99-16"));    // 99.5
        System.out.println(toDecimal("99:16+"));   // 99.515625
        System.out.println(toDecimal("99-162"));   // 99.5078125
        System.out.println(toDecimal("110'16"));   // 110.5
        System.out.println(toDecimal("110'165"));  // 110.515625 (mezzo tick CME = 4/256? Attenzione sotto!)
    }
}
