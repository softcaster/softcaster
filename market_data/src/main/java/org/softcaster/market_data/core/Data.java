/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Record.java to edit this template
 */
package org.softcaster.market_data.core;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Prezzo denaro/lettera con la data (e l'ora, se il provider la da') a cui
 * si riferisce: es. settlement Eurex del giorno, ultimo contratto di Borsa
 * Italiana. Null se il provider non la indica.
 */
public record Data(double bid, double ask, LocalDate priceDate, LocalTime priceTime) {

    public Data(double bid, double ask) {
        this(bid, ask, null, null);
    }
}
