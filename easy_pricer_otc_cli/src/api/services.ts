import { apiDelete, apiGet, apiPost, apiPut } from './client';
import type {
    AccumulatorDealRequest, AccumulatorDealResponse, AccumulatorDto, AccumulatorPricingResponse, CurrencyDto, DiscountCurveDto, FinancialTxnDto,
    CurrentRate, GenericMasterDataDto, HedgeGroupDto, HedgeGroupPricingResponse, HedgeGroupRequest, HedgeProposal, IrsCashFlow, IrsCurrentRates, IrsDealRequest, IrsDealResponse, IrsDto, IrsPricingResponse, LoanCashFlow, LoanDealRequest, LoanDto, LoanPricingResponse,
    OptionPricingResponse, OtcOptionDealRequest, OtcOptionDealResponse, OtcOptionDto, RefRateIndexDto,
} from './types';

// Mutui
export const priceLoan = (r: LoanDealRequest) => apiPost<LoanPricingResponse>('/otc/loan/price', r);
export const fetchLoanCurrentRate = (r: LoanDealRequest) => apiPost<CurrentRate>('/otc/loan/current-rate', r);
export const bookLoan = (r: LoanDealRequest) => apiPost<LoanPricingResponse>('/otc/loan/deal', r);
/** Modifica di un deal registrato: PENDING aggiornato, EXECUTED -> TO_AMEND. */
export const amendLoan = (txnId: number, r: LoanDealRequest) => apiPut<LoanDto>(`/otc/loan/deal/${txnId}`, r);
export const fetchLoans = () => apiGet<LoanDto[]>('/otc/loan/r01');
export const fetchLoanCashFlows = (code: string) => apiGet<LoanCashFlow[]>(`/otc/loan/cashflows/${encodeURIComponent(code)}`);
export const valueLoan =(code: string, r: Partial<LoanDealRequest>) =>
    apiPost<LoanPricingResponse>(`/otc/loan/value/${encodeURIComponent(code)}`, r);

// Accumulator
export const priceAccumulator = (r: AccumulatorDealRequest) => apiPost<AccumulatorPricingResponse>('/otc/accumulator/price', r);
export const bookAccumulator = (r: AccumulatorDealRequest) => apiPost<AccumulatorDealResponse>('/otc/accumulator/deal', r);
/** Modifica di un deal registrato: PENDING aggiornato, EXECUTED -> TO_AMEND. */
export const amendAccumulator = (txnId: number, r: AccumulatorDealRequest) =>
    apiPut<AccumulatorDealResponse>(`/otc/accumulator/deal/${txnId}`, r);
export const fetchAccumulators = () => apiGet<AccumulatorDto[]>('/otc/accumulator/r01');
/** date (yyyy-MM-dd) vuota = data ufficiale. */
export const valueAccumulator = (code: string, r: Partial<AccumulatorDealRequest>, date?: string) =>
    apiPost<AccumulatorPricingResponse>(`/otc/accumulator/value/${encodeURIComponent(code)}${date ? `?date=${date}` : ''}`, r);

// Opzioni OTC
export const priceOtcOption = (r: OtcOptionDealRequest) => apiPost<OptionPricingResponse>('/otc/option/price', r);
export const bookOtcOption = (r: OtcOptionDealRequest) => apiPost<OtcOptionDealResponse>('/otc/option/deal', r);
/** Modifica di un deal registrato: PENDING aggiornato, EXECUTED -> TO_AMEND. */
export const amendOtcOption = (txnId: number, r: OtcOptionDealRequest) =>
    apiPut<OtcOptionDealResponse>(`/otc/option/deal/${txnId}`, r);
export const fetchOtcOptions = () => apiGet<OtcOptionDto[]>('/otc/option/r01');
/** date (yyyy-MM-dd) vuota = data ufficiale. */
export const valueOtcOption = (code: string, r: Partial<OtcOptionDealRequest>, date?: string) =>
    apiPost<OptionPricingResponse>(`/otc/option/value/${encodeURIComponent(code)}${date ? `?date=${date}` : ''}`, r);

// Interest rate swap
export const priceIrs = (r: IrsDealRequest) => apiPost<IrsPricingResponse>('/otc/irs/price', r);
export const fetchIrsCurrentRates = (r: IrsDealRequest) => apiPost<IrsCurrentRates>('/otc/irs/current-rate', r);
export const bookIrs = (r: IrsDealRequest) => apiPost<IrsDealResponse>('/otc/irs/deal', r);
/** Modifica di un deal registrato: PENDING aggiornato, EXECUTED -> TO_AMEND. */
export const amendIrs = (txnId: number, r: IrsDealRequest) => apiPut<IrsDealResponse>(`/otc/irs/deal/${txnId}`, r);
export const fetchSwaps = () => apiGet<IrsDto[]>('/otc/irs/r01');
export const fetchIrsCashFlows = (code: string) => apiGet<IrsCashFlow[]>(`/otc/irs/cashflows/${encodeURIComponent(code)}`);
export const valueIrs = (code: string) => apiPost<IrsPricingResponse>(`/otc/irs/value/${encodeURIComponent(code)}`, {});

// Gruppi di copertura
export const fetchHedgeGroups = () => apiGet<HedgeGroupDto[]>('/otc/hedge-group/r01');
/** Valutazione alla data ufficiale, anche di un gruppo non ancora salvato. */
export const valueHedgeGroup = (r: HedgeGroupRequest) => apiPost<HedgeGroupPricingResponse>('/otc/hedge-group/value', r);
export const proposeHedgeSwap = (r: HedgeGroupRequest) => apiPost<HedgeProposal>('/otc/hedge-group/propose-swap', r);
export const createHedgeGroup = (r: HedgeGroupRequest) => apiPost<HedgeGroupDto>('/otc/hedge-group', r);
export const updateHedgeGroup = (id: number, r: HedgeGroupRequest) => apiPut<HedgeGroupDto>(`/otc/hedge-group/${id}`, r);
export const closeHedgeGroup = (id: number) => apiPost<HedgeGroupDto>(`/otc/hedge-group/${id}/close`, {});

// Indici dei tassi variabili
export const fetchRefRateIndexes = () => apiGet<RefRateIndexDto[]>('/ref_rate_index/r01');

// Transazioni di una asset class (come il client ET)
export const fetchTxns = (assetClass: string) => apiGet<FinancialTxnDto[]>(`/financial_txn/r03/${encodeURIComponent(assetClass)}`);
/** Cancellazione logica: la transazione passa a TO_CANCEL (l'anagrafica resta). */
export const cancelTxn = (txnId: number) => apiDelete<FinancialTxnDto | null>(`/financial_txn/d02/${txnId}`);

// Valute
export const fetchCurrencies = () => apiGet<CurrencyDto[]>('/currency/r01');

// Curve di sconto: yield_curve e spread_curve
export const fetchDiscountCurves = () => apiGet<DiscountCurveDto[]>('/discount_curve/r01');

// Anagrafiche per la registrazione
export const fetchCounterparties = () => apiGet<GenericMasterDataDto[]>('/counterparty/r11');
export const fetchPositions = () => apiGet<GenericMasterDataDto[]>('/position_master_data/r11');
export const fetchOfficialDate = () => apiGet<string>('/internal/system/official_date');
