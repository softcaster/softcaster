package org.softcaster.easy_pricer_srv.controller;

import java.util.List;
import org.softcaster.core.data.InstrumentQuote;
import org.softcaster.core.data.InstrumentQuoteDAO;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_srv.dto.QuoteInUseDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InstrumentQuoteRestController {

    @Autowired
    private InstrumentQuoteDAO dao;

    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;

    @GetMapping("/instrument_quote/r0")
    public ResponseEntity findAll() {
        List<InstrumentQuote> listaInstrumentQuote = dao.findAll();
        if (listaInstrumentQuote == null) {
            return new ResponseEntity(null, HttpStatus.NOT_FOUND);
        }
        return new ResponseEntity(listaInstrumentQuote, HttpStatus.OK);
    }

    @GetMapping("/instrument_quote/r1/{id}")
    public ResponseEntity findByIdInstrumentQuote(@PathVariable("id") Integer idInstrumentQuote) {
        InstrumentQuote instrumentQuote = dao.findByIdInstrumentQuote(idInstrumentQuote);
        if (instrumentQuote == null) {
            return new ResponseEntity(null, HttpStatus.NOT_FOUND);
        }
        return new ResponseEntity(instrumentQuote, HttpStatus.OK);
    }

    /**
     * Prezzo da proporre nella finestra di pricing di uno strumento: il suo o,
     * per opzioni e future su cambi, quello del sottostante.
     *
     * @param code codice dell'anagrafica
     */
    @GetMapping("/instrument_quote/in_use/{code}")
    public ResponseEntity<QuoteInUseDto> findInUse(@PathVariable("code") String code) {
        String quoted = dao.findPricingCode(code);
        InstrumentQuote quote = quoted == null ? null : marketDataService.findQuote(quoted);
        if (quote == null || quote.getBid() == null || quote.getAsk() == null || quote.getBid() <= 0.) {
            return ResponseEntity.ok(new QuoteInUseDto(quoted, null, null, false, "No quote"));
        }
        boolean official = marketDataService.isOfficial(quote);
        // la data del prezzo si mostra se non e' quella ufficiale
        String source = (official ? "Official " + marketDataService.getOfficialDate() : "Buffer")
                + (official && marketDataService.getOfficialDate().equals(quote.getPriceDate()) ? ""
                : ", " + quote.describePriceDate());
        // come i calcolatori: bid per titoli e future, medio per i sottostanti
        double price = quoted.equals(code) ? quote.getBid() : (quote.getBid() + quote.getAsk()) / 2.;
        return ResponseEntity.ok(new QuoteInUseDto(quoted, price, quote.getPriceDate(),
                official, source));
    }

}
