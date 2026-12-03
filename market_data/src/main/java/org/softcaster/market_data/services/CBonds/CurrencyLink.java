/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.CBonds;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class CurrencyLink {

    private final Map<String, List<Link>> mapLinks = new HashMap<>();

    public List<Link> getLinks(String key) {
        return mapLinks.get(key);
    }

    public CurrencyLink() {
        addChfOis();
        addUsdOis();
        addEurOis();
        addJpyOis();
        addCadOis();
    }

    /**
     * OIS CHF (Annual Money vs SARON). Id della pagina Cbonds, espliciti: il
     * 40Y (217775) ripete il valore del 30Y e non si carica.
     */
    private void addChfOis() {
        List<Link> links = new ArrayList<>();
        links.add(new Link("7D", 217715));
        links.add(new Link("1M", 217717));
        links.add(new Link("2M", 217719));
        links.add(new Link("3M", 217721));
        links.add(new Link("4M", 217723));
        links.add(new Link("5M", 217725));
        links.add(new Link("6M", 217727));
        links.add(new Link("7M", 217729));
        links.add(new Link("8M", 217731));
        links.add(new Link("9M", 217733));
        links.add(new Link("10M", 217735));
        links.add(new Link("11M", 217737));
        links.add(new Link("1Y", 217739));
        links.add(new Link("15M", 217741));
        links.add(new Link("18M", 217743));
        links.add(new Link("21M", 217745));
        links.add(new Link("2Y", 217747));
        links.add(new Link("3Y", 217749));
        links.add(new Link("4Y", 217751));
        links.add(new Link("5Y", 217753));
        links.add(new Link("6Y", 217755));
        links.add(new Link("7Y", 217757));
        links.add(new Link("8Y", 217759));
        links.add(new Link("9Y", 217761));
        links.add(new Link("10Y", 217763));
        links.add(new Link("12Y", 217765));
        links.add(new Link("15Y", 217767));
        links.add(new Link("20Y", 217769));
        links.add(new Link("25Y", 217771));
        links.add(new Link("30Y", 217773));
        mapLinks.put("CHF", links);
    }

    /**
     * OIS USD (Annual Money vs SOFR). Cbonds non pubblica tutti i tenor: tra il
     * 3M e il 3Y mancano (4M...2Y), la curva SOFR_OIS li completa con TERMSOFR
     * (yield_curve.fill_curve). Id espliciti per i buchi.
     */
    private void addUsdOis() {
        List<Link> links = new ArrayList<>();
        links.add(new Link("1W", 218471));
        links.add(new Link("2W", 218473));
        links.add(new Link("3W", 218475));
        links.add(new Link("1M", 218477));
        links.add(new Link("2M", 218479));
        links.add(new Link("3M", 218481));
        links.add(new Link("3Y", 218499));
        links.add(new Link("4Y", 218501));
        links.add(new Link("5Y", 218503));
        links.add(new Link("6Y", 218505));
        links.add(new Link("7Y", 218507));
        links.add(new Link("8Y", 218509));
        links.add(new Link("9Y", 218511));
        links.add(new Link("10Y", 218513));
        links.add(new Link("12Y", 218515));
        links.add(new Link("15Y", 218517));
        links.add(new Link("20Y", 218519));
        links.add(new Link("25Y", 218521));
        links.add(new Link("30Y", 218523));
        links.add(new Link("40Y", 218525));
        links.add(new Link("50Y", 218527));
        mapLinks.put("USD", links);
    }

    /**
     * OIS EUR (Annual Money vs ESTR): curva ESTR_OIS (provider_code EUR). 40Y,
     * 50Y e 60Y sono quotazioni distinte, si caricano.
     */
    private void addEurOis() {
        List<Link> links = new ArrayList<>();
        links.add(new Link("1W", 217575));
        links.add(new Link("2W", 217577));
        links.add(new Link("3W", 217579));
        links.add(new Link("1M", 217581));
        links.add(new Link("2M", 217583));
        links.add(new Link("3M", 217585));
        links.add(new Link("4M", 217587));
        links.add(new Link("5M", 217589));
        links.add(new Link("6M", 217591));
        links.add(new Link("7M", 217593));
        links.add(new Link("8M", 217595));
        links.add(new Link("9M", 217597));
        links.add(new Link("10M", 217599));
        links.add(new Link("11M", 217601));
        links.add(new Link("1Y", 217603));
        links.add(new Link("15M", 217605));
        links.add(new Link("18M", 217607));
        links.add(new Link("21M", 217609));
        links.add(new Link("2Y", 217611));
        links.add(new Link("3Y", 217613));
        links.add(new Link("4Y", 217615));
        links.add(new Link("5Y", 217617));
        links.add(new Link("6Y", 217619));
        links.add(new Link("7Y", 217621));
        links.add(new Link("8Y", 217623));
        links.add(new Link("9Y", 217625));
        links.add(new Link("10Y", 217627));
        links.add(new Link("12Y", 217629));
        links.add(new Link("15Y", 217631));
        links.add(new Link("20Y", 217633));
        links.add(new Link("25Y", 217635));
        links.add(new Link("30Y", 217637));
        links.add(new Link("40Y", 217639));
        links.add(new Link("50Y", 217641));
        links.add(new Link("60Y", 217643));
        mapLinks.put("EUR", links);
    }

    private void addJpyOis() {
        List<Link> links = new ArrayList<>();
        links.add(new Link("1W", 73673));
        links.add(new Link("2W", 73675));
        links.add(new Link("1M", 73677));
        links.add(new Link("2M", 73679));
        links.add(new Link("3M", 73681));
        links.add(new Link("4M", 73683));
        links.add(new Link("5M", 73685));
        links.add(new Link("6M", 73687));
        links.add(new Link("7M", 73689));
        links.add(new Link("8M", 73691));
        links.add(new Link("9M", 73693));
        links.add(new Link("10M", 73695));
        links.add(new Link("11M", 73697));
        links.add(new Link("1Y", 73699));
        links.add(new Link("2Y", 73707));
        links.add(new Link("3Y", 73709));
        links.add(new Link("4Y", 73711));
        links.add(new Link("5Y", 73713));
        links.add(new Link("6Y", 73715));
        links.add(new Link("7Y", 73717));
        links.add(new Link("8Y", 73719));
        links.add(new Link("9Y", 73721));
        links.add(new Link("10Y", 73723));
        links.add(new Link("12Y", 73725));
        links.add(new Link("15Y", 73727));
        links.add(new Link("20Y", 73729));
        links.add(new Link("25Y", 73731));
        links.add(new Link("30Y", 73733));
        links.add(new Link("35Y", 73735));
        links.add(new Link("40Y", 73737));
        mapLinks.put("JPY", links);
    }

    private void addCadOis() {
        List<Link> links = new ArrayList<>();
        links.add(new Link("1W", 218385));
        links.add(new Link("1M", 218387));
        links.add(new Link("3M", 218389));
        links.add(new Link("18M", 218391));
        links.add(new Link("2Y", 218393));
        links.add(new Link("3Y", 218395));
        links.add(new Link("4Y", 218397));
        links.add(new Link("5Y", 218399));
        links.add(new Link("7Y", 218401));
        links.add(new Link("10Y", 218403));
        links.add(new Link("12Y", 218405));
        links.add(new Link("15Y", 218407));
        links.add(new Link("20Y", 218409));
        links.add(new Link("25Y", 218411));
        links.add(new Link("30Y", 218413));
        links.add(new Link("40Y", 218415));
        mapLinks.put("CAD", links);
    }
}
