package org.softcaster.easy_pricer_srv.services;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.softcaster.core.data.HedgeGroup;
import org.softcaster.core.data.HedgeGroupDAO;
import org.softcaster.core.data.HedgeGroupItem;
import org.softcaster.core.data.IrsMasterData;
import org.softcaster.core.data.IrsMasterDataDAO;
import org.softcaster.core.data.LoanMasterData;
import org.softcaster.core.data.LoanMasterDataDAO;
import org.softcaster.core.data.MasterDataDAO;
import org.softcaster.core.data.PositionDetailDAO;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.calc.HedgeGroupCalculator;
import org.softcaster.easy_pricer_mds_core.dto.HedgeGroupPricingResponse;
import org.softcaster.easy_pricer_srv.dto.HedgeGroupDto;
import org.softcaster.easy_pricer_srv.dto.HedgeGroupRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gruppi di copertura: uno swap e i mutui che copre. Si valutano anche senza
 * salvarli; lato e quantita' vengono sempre dalle posizioni.
 */
@Service
public class HedgeGroupService {

    @Autowired
    private HedgeGroupDAO hedgeGroupDAO;
    @Autowired
    private LoanMasterDataDAO loanDAO;
    @Autowired
    private IrsMasterDataDAO irsDAO;
    @Autowired
    private MasterDataDAO masterDataDAO;
    @Autowired
    private PositionDetailDAO positionDetailDAO;
    @Autowired
    private HedgeGroupCalculator calculator;
    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;

    /**
     * Termini verificati: swap e contratti con la quota.
     */
    private record Terms(IrsMasterData swap, List<Hedged> loans) {
    }

    private record Hedged(LoanMasterData loan, double share) {
    }

    @Transactional(readOnly = true)
    public HedgeGroupPricingResponse value(HedgeGroupRequest request) {
        Terms terms = terms(request);
        List<HedgeGroupCalculator.HedgedLoan> loans = terms.loans().stream()
                .map(h -> new HedgeGroupCalculator.HedgedLoan(h.loan(), netQuantity(h.loan().getIdMasterData()), h.share()))
                .toList();
        return calculator.valuation(loans, terms.swap(), netQuantity(terms.swap().getIdMasterData()));
    }

    @Transactional(readOnly = true)
    public List<HedgeGroupDto> findAll() {
        return hedgeGroupDAO.findAll().stream().map(this::dto).toList();
    }

    @Transactional
    public HedgeGroupDto create(HedgeGroupRequest request) {
        HedgeGroup group = new HedgeGroup();
        fill(group, request);
        return dto(hedgeGroupDAO.create(group));
    }

    @Transactional
    public HedgeGroupDto update(Integer id, HedgeGroupRequest request) {
        HedgeGroup group = active(id);
        fill(group, request);
        return dto(group);
    }

    /**
     * Chiude il gruppo alla data ufficiale: resta in elenco, lo swap e i
     * contratti tornano liberi.
     */
    @Transactional
    public HedgeGroupDto close(Integer id) {
        HedgeGroup group = active(id);
        LocalDate official = marketDataService.getOfficialDate();
        if (official.isBefore(group.getStartDate())) {
            throw new IllegalArgumentException("Hedge group " + group.getCode() + " starts on " + group.getStartDate()
                    + ", after the official date " + official);
        }
        group.setEndDate(official);
        return dto(group);
    }

    private HedgeGroup active(Integer id) {
        HedgeGroup group = hedgeGroupDAO.getById(id);
        if (!group.isActive()) {
            throw new IllegalArgumentException("Hedge group " + group.getCode() + " was closed on " + group.getEndDate());
        }
        return group;
    }

    private void fill(HedgeGroup group, HedgeGroupRequest request) {
        Terms terms = terms(request);
        checkOtherGroups(group, terms);
        group.setHedgingSwap(terms.swap().getIdMasterData());
        group.setDescription(request.description() == null || request.description().isBlank()
                ? "Hedge with " + terms.swap().getCode() : request.description().trim());
        if (request.startDate() != null) {
            group.setStartDate(request.startDate());
        } else if (group.getStartDate() == null) {
            group.setStartDate(marketDataService.getOfficialDate());
        }
        Set<HedgeGroupItem> items = new HashSet<>();
        terms.loans().forEach(h -> items.add(new HedgeGroupItem(h.loan().getIdMasterData(), h.share())));
        group.getItems().retainAll(items);
        group.getItems().addAll(items);
    }

    private Terms terms(HedgeGroupRequest request) {
        if (request.swapCode() == null || request.swapCode().isBlank()) {
            throw new IllegalArgumentException("Choose the hedging swap");
        }
        if (request.items() == null || request.items().isEmpty()) {
            throw new IllegalArgumentException("Add at least one contract");
        }
        IrsMasterData swap = irsDAO.getByCode(request.swapCode());
        List<Hedged> loans = new ArrayList<>();
        Set<String> codes = new HashSet<>();
        for (HedgeGroupRequest.Item item : request.items()) {
            LoanMasterData loan = loanDAO.getByCode(item.code());
            double share = item.share() == null ? 100. : item.share();
            if (!codes.add(loan.getCode())) {
                throw new IllegalArgumentException(loan.getCode() + " is given twice");
            }
            if (!(share > 0. && share <= 100.)) {
                throw new IllegalArgumentException("The hedged share of " + loan.getCode() + " must be above 0 and up to 100%");
            }
            if (!Objects.equals(loan.getCurrency().getIdCurrency(), swap.getCurrency().getIdCurrency())) {
                throw new IllegalArgumentException(loan.getCode() + " is in " + loan.getCurrency().getIsoCode()
                        + ", the swap in " + swap.getCurrency().getIsoCode());
            }
            loans.add(new Hedged(loan, share));
        }
        return new Terms(swap, loans);
    }

    /**
     * Uno swap in un solo gruppo attivo; un contratto anche in piu' gruppi,
     * fino al 100% in totale.
     */
    private void checkOtherGroups(HedgeGroup group, Terms terms) {
        List<HedgeGroup> others = hedgeGroupDAO.findActive().stream().filter(g -> !g.equals(group)).toList();
        for (HedgeGroup other : others) {
            if (other.getHedgingSwap().equals(terms.swap().getIdMasterData())) {
                throw new IllegalArgumentException(terms.swap().getCode() + " already hedges the active group " + other.getCode());
            }
        }
        for (Hedged hedged : terms.loans()) {
            double used = others.stream().flatMap(g -> g.getItems().stream())
                    .filter(i -> i.getMasterData().equals(hedged.loan().getIdMasterData()))
                    .mapToDouble(HedgeGroupItem::getHedgedShare).sum();
            if (used + hedged.share() > 100. + 1e-9) {
                throw new IllegalArgumentException(String.format(java.util.Locale.US,
                        "%s is already hedged for %.2f%% in other active groups: at most %.2f%% is left",
                        hedged.loan().getCode(), used, 100. - used));
            }
        }
    }

    /**
     * Quantita' netta in posizione: > 0 comprata (la banca presta), < 0 venduta.
     */
    public double netQuantity(Integer masterData) {
        return positionDetailDAO.findByMasterData(masterData).stream().mapToDouble(p -> p.getBuyQty() - p.getSellQty()).sum();
    }

    private HedgeGroupDto dto(HedgeGroup g) {
        List<HedgeGroupRequest.Item> items = g.getItems().stream()
                .sorted(Comparator.comparing(HedgeGroupItem::getMasterData))
                .map(i -> new HedgeGroupRequest.Item(code(i.getMasterData()), i.getHedgedShare())).toList();
        return new HedgeGroupDto(g.getHedgeGroupId(), g.getCode(), g.getDescription(), code(g.getHedgingSwap()),
                g.getStartDate(), g.getEndDate(), items);
    }

    private String code(Integer masterData) {
        return masterDataDAO.findByIdMasterData(masterData).getCode();
    }
}