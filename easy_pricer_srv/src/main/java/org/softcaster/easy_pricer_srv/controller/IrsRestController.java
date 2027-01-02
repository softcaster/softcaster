package org.softcaster.easy_pricer_srv.controller;

import java.util.List;
import java.util.NoSuchElementException;
import org.softcaster.easy_pricer_mds_core.MarketDataNotFoundException;
import org.softcaster.easy_pricer_mds_core.dto.IrsPricingResponse;
import org.softcaster.easy_pricer_srv.dto.IrsCashFlowDto;
import org.softcaster.easy_pricer_srv.dto.IrsCurrentRatesDto;
import org.softcaster.easy_pricer_srv.dto.IrsDealRequest;
import org.softcaster.easy_pricer_srv.dto.IrsDealResponse;
import org.softcaster.easy_pricer_srv.dto.IrsDto;
import org.softcaster.easy_pricer_srv.services.IrsDealService;
import org.softcaster.easy_pricer_srv.util.CommonData;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Interest rate swap OTC: valutazione dei termini, registrazione (anagrafica +
 * flussi + transazione), modifica, lista, dettaglio, flussi e valutazione di
 * uno swap registrato.
 */
@RestController
public class IrsRestController {

    @Autowired
    private IrsDealService service;

    @PostMapping(value = "/otc/irs/price", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<IrsPricingResponse> price(@RequestBody IrsDealRequest request) {
        return ResponseEntity.ok(service.price(request));
    }

    /**
     * Tasso corrente delle gambe variabili dal fixing dell'indice, quello usato
     * quando la richiesta non lo indica.
     */
    @PostMapping(value = "/otc/irs/current-rate", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<IrsCurrentRatesDto> currentRates(@RequestBody IrsDealRequest request) {
        return ResponseEntity.ok(service.currentRates(request));
    }

    @PostMapping(value = "/otc/irs/deal", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<IrsDealResponse> book(@RequestBody IrsDealRequest request) {
        return ResponseEntity.ok(service.book(request));
    }

    /**
     * Modifica di un deal registrato (anagrafica e transazione): PENDING
     * aggiornata, EXECUTED -> TO_AMEND.
     */
    @PutMapping(value = "/otc/irs/deal/{txnId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<IrsDealResponse> amend(@PathVariable("txnId") Integer txnId, @RequestBody IrsDealRequest request) {
        return ResponseEntity.ok(service.amend(txnId, request));
    }

    @GetMapping("/otc/irs/r01")
    public ResponseEntity<List<IrsDto>> findAll() {
        return ResponseEntity.ok(service.findAll());
    }

    @GetMapping("/otc/irs/r02/{code}")
    public ResponseEntity<IrsDto> findByCode(@PathVariable("code") String code) {
        return ResponseEntity.ok(service.findByCode(code));
    }

    /**
     * Flussi salvati (cash_flow_item) delle due gambe.
     */
    @GetMapping("/otc/irs/cashflows/{code}")
    public ResponseEntity<List<IrsCashFlowDto>> cashFlows(@PathVariable("code") String code) {
        return ResponseEntity.ok(service.cashFlows(code));
    }

    /**
     * Valutazione di uno swap registrato: dalla richiesta si usano solo
     * valuationDate, discountCurve e projectionCurve delle gambe.
     */
    @PostMapping(value = "/otc/irs/value/{code}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<IrsPricingResponse> value(@PathVariable("code") String code, @RequestBody IrsDealRequest pricing) {
        return ResponseEntity.ok(service.value(code, pricing));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<String> notFound(NoSuchElementException ex) {
        return new ResponseEntity<>(CommonData.getJsonError(message(ex)), HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class, ArithmeticException.class,
        MarketDataNotFoundException.class})
    public ResponseEntity<String> badRequest(RuntimeException ex) {
        return new ResponseEntity<>(CommonData.getJsonError(message(ex)), HttpStatus.BAD_REQUEST);
    }

    private static String message(Throwable e) {
        while (e.getCause() != null && e.getCause() != e) {
            e = e.getCause();
        }
        // il messaggio finisce in una stringa JSON costruita a mano
        return String.valueOf(e.getMessage()).replace('"', '\'');
    }
}
