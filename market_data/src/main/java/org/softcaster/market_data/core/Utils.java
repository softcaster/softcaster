/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.core;

public class Utils {
    
    public static double thirtySecondsToDecimals(String thirtySeconds) {
        return TreasuryPriceConverter.toDouble(thirtySeconds);
    }
}
