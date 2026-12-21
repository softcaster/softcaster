package org.softcaster.easy_pricer_srv.controller;

import java.util.List;
import org.softcaster.core.data.YieldCurveEntity;
import org.softcaster.core.data.YieldCurveEntityDAO;
import org.softcaster.core.dto.YieldCurveDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class YieldCurveRestController {

    @Autowired
    private YieldCurveEntityDAO dao;

    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("marketDataService")
    private org.softcaster.easy_pricer_mds_core.MarketDataService marketDataService;

    @GetMapping("/yield_curve/r01")
    public ResponseEntity findAll() {
        List<YieldCurveEntity> listaYieldCurve = dao.findAll();
        if (listaYieldCurve == null) {
            return new ResponseEntity(null, HttpStatus.NOT_FOUND);
        }
        return new ResponseEntity(listaYieldCurve, HttpStatus.OK);
    }

    @GetMapping("/yield_curve/r02")
    public ResponseEntity findAllDto() {
        List<YieldCurveDto> listaYieldCurve = dao.findAllDto();
        if (listaYieldCurve == null) {
            return new ResponseEntity(null, HttpStatus.NOT_FOUND);
        }
        for (YieldCurveDto curve : listaYieldCurve) {
            curve.setSource(marketDataService.describeCurveSource(curve.getCode()));
        }
        return new ResponseEntity(listaYieldCurve, HttpStatus.OK);
    }

    @GetMapping("/yield_curve/r1/{id}")
    public ResponseEntity findByIdYieldCurve(@PathVariable("id") Integer idYieldCurve) {
        YieldCurveEntity yieldCurve = dao.findByIdYieldCurve(idYieldCurve);
        if (yieldCurve == null) {
            return new ResponseEntity(null, HttpStatus.NOT_FOUND);
        }
        return new ResponseEntity(yieldCurve, HttpStatus.OK);
    }

    @GetMapping("/yield_curve/r2/{id}")
    public ResponseEntity findByCode(@PathVariable("id") String code) {
        YieldCurveEntity yieldCurve = dao.findByCode(code);
        if (yieldCurve == null) {
            return new ResponseEntity(null, HttpStatus.NOT_FOUND);
        }
        return new ResponseEntity(yieldCurve, HttpStatus.OK);
    }
}
