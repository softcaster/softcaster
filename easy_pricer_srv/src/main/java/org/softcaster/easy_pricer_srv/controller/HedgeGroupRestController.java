package org.softcaster.easy_pricer_srv.controller;

import java.util.List;
import java.util.NoSuchElementException;
import org.softcaster.easy_pricer_mds_core.MarketDataNotFoundException;
import org.softcaster.easy_pricer_mds_core.dto.HedgeGroupPricingResponse;
import org.softcaster.easy_pricer_srv.dto.HedgeGroupDto;
import org.softcaster.easy_pricer_srv.dto.HedgeGroupRequest;
import org.softcaster.easy_pricer_srv.dto.HedgeProposalDto;
import org.softcaster.easy_pricer_srv.services.HedgeGroupService;
import org.softcaster.easy_pricer_srv.services.HedgeProposalService;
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
 * Gruppi di copertura: elenco, valutazione (anche prima di salvare), nuovo,
 * modifica e chiusura.
 */
@RestController
public class HedgeGroupRestController {

    @Autowired
    private HedgeGroupService service;
    @Autowired
    private HedgeProposalService proposalService;

    @GetMapping("/otc/hedge-group/r01")
    public ResponseEntity<List<HedgeGroupDto>> findAll() {
        return ResponseEntity.ok(service.findAll());
    }

    @PostMapping(value = "/otc/hedge-group/value", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<HedgeGroupPricingResponse> value(@RequestBody HedgeGroupRequest request) {
        return ResponseEntity.ok(service.value(request));
    }

    /**
     * Swap che replica i contratti della richiesta (swapCode non serve): termini
     * da controllare e registrare, non salvati.
     */
    @PostMapping(value = "/otc/hedge-group/propose-swap", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<HedgeProposalDto> proposeSwap(@RequestBody HedgeGroupRequest request) {
        return ResponseEntity.ok(proposalService.propose(request));
    }

    @PostMapping(value = "/otc/hedge-group", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<HedgeGroupDto> create(@RequestBody HedgeGroupRequest request) {
        return ResponseEntity.ok(service.create(request));
    }

    @PutMapping(value = "/otc/hedge-group/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<HedgeGroupDto> update(@PathVariable("id") Integer id, @RequestBody HedgeGroupRequest request) {
        return ResponseEntity.ok(service.update(id, request));
    }

    @PostMapping(value = "/otc/hedge-group/{id}/close", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<HedgeGroupDto> close(@PathVariable("id") Integer id) {
        return ResponseEntity.ok(service.close(id));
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
