/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.cme;

import com.fasterxml.jackson.annotation.JsonProperty;

public class Settlement {

    public String month;
    @JsonProperty("open")
    public String myopen;
    public String high;
    public String low;
    public String last;
    public String change;
    public String settle;
    public String volume;
    public String openInterest;
}
