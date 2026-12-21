/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_srv.controller.helper;

import org.softcaster.commons.utils.LoggerMgr;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ValuationStartup {

    @Autowired
    private ValuationInitializer valuationInitializer;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        valuationInitializer.init();
    }

    /**
     * Prezzi e curve salvati da MDS (buffer o ufficiali) dopo l'avvio: ogni
     * minuto, come il MtM. Se una curva non si costruisce restano i dati in uso.
     */
    @Scheduled(initialDelay = 60000, fixedDelay = 60000)
    public void refreshMarketData() {
        try {
            valuationInitializer.init();
        } catch (RuntimeException ex) {
            LoggerMgr.logError("Market data not refreshed: " + ex.getLocalizedMessage());
        }
    }
}