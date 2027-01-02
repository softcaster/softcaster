// Tipi dei servizi REST OTC di easy_pricer_srv (date in formato yyyy-MM-dd)

export interface Option {
    label: string;
    value: string;
    icon?: string;
}

/** Transazione (FinancialTxnDto di easy_pricer_srv, /financial_txn/r03/{assetClass}). */
export interface FinancialTxnDto {
    financialTxnId: number;
    description: string;
    counterpartyId: number | null;
    counterpartyCode: string | null;
    counterpartyDesc: string | null;
    positionMdId: number | null;
    positionMdCode: string | null;
    masterDataId: number | null;
    masterDataCode: string | null;
    masterDataDesc: string | null;
    txnStatusId: number | null;
    txnStatusCode: string | null;
    txnStatusDescription: string | null;
    refId: number | null;
    txnSide: number;
    tradeDate: string | null;
    settlement: string | null;
    quantity: number;
    price: number;
    fxRate: number | null;
    txnAcctPhase: number | null;
}

/** Rata del piano salvato di un mutuo (cash_flow_item), LoanCashFlowDto. */
export interface LoanCashFlow {
    number: number;
    startDate: string;
    endDate: string;
    principal: number;
    interest: number;
    total: number;
    outstanding: number;
    status: string;
}

/** Voce di un enum del server (EnumDto): code nelle richieste, description come etichetta. */
export interface EnumDto {
    id: number;
    code: string;
    description: string;
}

export interface GenericMasterDataDto {
    genericMasterDataId: number;
    code: string;
    description: string;
}

// ---------------------------------------------------------------------------
// Mutui
// ---------------------------------------------------------------------------

export interface LoanFeeInput {
    type: string;      // PROCESSING, UNDERWRITING, TAX, INCIDENTAL, MANAGEMENT, INSURANCE
    basis: string;     // AMOUNT, PERCENT (punti: 0.25 = 0,25%)
    timing: string;    // UPFRONT, PER_INSTALLMENT
    value: number | null;
}

export interface LoanDealRequest {
    rateType: string;
    currency: string;
    principalAmount: number | null;
    annualRate: number | null;          // punti percentuali
    disbursementDate?: string;
    firstPaymentDate?: string;
    maturityDate?: string;
    frequency: string;
    amortization: string;
    daycount: string;
    rollConvention: string;
    preAmortizationPeriods: number;
    description?: string;
    fees: LoanFeeInput[];
    defaultInterest?: number | null;
    latePaymentFee?: number | null;
    spread?: number | null;             // decimale
    floor?: number | null;
    cap?: number | null;
    indexCode?: string;
    indexMonths?: number | null;
    tradeDate?: string;
    side?: string;
    counterpartyId?: number | null;
    positionMdId?: number | null;
    valuationDate?: string;
    discountCurve?: string;
    discountRate?: number | null;       // decimale continuo
    creditSpread?: number | null;       // decimale continuo
}

/** Tasso corrente di un mutuo o di una gamba variabile dal fixing dell'indice (CurrentRateDto). */
export interface CurrentRate {
    annualRate: number;                 // punti percentuali
    index: string;
    indexFixing: number;                // decimale
    fixingDate: string;
    estimated: boolean;                 // nessun periodo fissato: ultimo fixing pubblicato
}

export interface LoanInstallment {
    number: number;
    startDate: string;
    endDate: string;
    paymentDate: string;
    principal: number;
    interest: number;
    fees: number;
    total: number;
    outstanding: number;
}

export interface LoanPricingResponse {
    code: string | null;
    valuationDate: string;
    discountSource: string;
    projectionCurve: string | null;     // mutuo variabile: curva dell'indice
    principal: number;
    annualRate: number;
    installment: number;
    outstandingPrincipal: number;
    accruedInterest: number;
    nextPaymentDate: string | null;
    nextPaymentAmount: number;
    fairValue: number;
    fairValuePercent: number;
    yield: number;
    modifiedDuration: number;
    dv01: number;
    taeg: number;
    upfrontFees: number;
    totalInterest: number;
    totalFees: number;
    schedule: LoanInstallment[];
}

/** Valuta dell'anagrafica (/currency/r01: si usano solo codice e descrizione). */
export interface CurrencyDto {
    idCurrency: number;
    isoCode: string;
    description: string | null;
}

/** Curva di sconto (yield_curve o spread_curve), DiscountCurveDto. */
export interface DiscountCurveDto {
    code: string;
    description: string | null;
    kind: 'YIELD' | 'SPREAD';
    currency: string | null;
}

export interface LoanDto {
    masterDataId: number;
    code: string;
    description: string;
    assetClass: string;
    currency: string;
    principalAmount: number;
    annualRate: number;
    disbursementDate: string;
    firstPaymentDate: string | null;
    maturityDate: string;
    frequency: string;
    amortization: string;
    daycount: string;
    rollConvention: string | null;
    preAmortizationPeriods: number;
    installments: number;
    fees: { type: string; basis: string; timing: string; value: number }[];
    spread: number | null;
    floor: number | null;
    cap: number | null;
    indexCode: string | null;
    indexMonths: number | null;
}

// ---------------------------------------------------------------------------
// Accumulator
// ---------------------------------------------------------------------------

export interface AccumulatorDealRequest {
    underlyingCode: string;
    accumulatorType: string;
    settlementType: string;
    settlementFrequency: string;
    strike: number | null;
    koBarrier: number | null;
    koObservation: string;
    kiBarrier?: number | null;
    kiEffect?: string | null;
    leverage: number | null;
    dailyQuantity?: number | null;
    maxQuantity?: number | null;
    firstFixingDate?: string;
    lastFixingDate?: string;
    guaranteedPeriods: number;
    guaranteeType?: string | null;
    koAccrual: boolean;
    description?: string;
    tradeDate?: string;
    side?: string;
    counterpartyId?: number | null;
    positionMdId?: number | null;
    premium?: number | null;
    premiumPercent?: number | null;
    spot?: number | null;
    volatility?: number | null;         // decimale; vuota = superficie
    paths?: number | null;
    domesticRCurve?: string;            // vuota = curva di default
    foreignRCurve?: string;             // solo FXA
}

export interface AccumulatorPricingResponse {
    code: string | null;
    model: string;
    valuationDate: string;
    spot: number;
    volatility: number;
    volatilitySource: string;
    value: number;
    standardError: number;
    pendingValue: number;
    unitValue: number;
    maxQuantity: number;
    expectedQuantity: number;
    knockOutProbability: number;
    totalFixings: number;
    futureFixings: number;
    delta: number;
    gamma: number;
    vega: number;
    paths: number;
}

export interface AccumulatorDto {
    masterDataId: number;
    code: string;
    description: string;
    assetClass: string;
    underlyingCode: string;
    currency: string;
    accumulatorType: string;
    settlementType: string;
    settlementFrequency: string;
    strike: number;
    koBarrier: number;
    koObservation: string;
    kiBarrier: number | null;
    kiEffect: string | null;
    leverage: number;
    dailyQuantity: number;
    guaranteedPeriods: number;
    guaranteeType: string;
    guaranteedFixings: number;
    koAccrual: boolean;
    issueDate: string;
    firstFixingDate: string;
    lastFixingDate: string;
    maturityDate: string;
    koDate: string | null;
    kiDate: string | null;
    totalFixings: number;
    maxQuantity: number;
}

export interface AccumulatorDealResponse {
    contract: AccumulatorDto;
    side: string;
    quantity: number;
    premium: number;
    pricing: AccumulatorPricingResponse | null;
}

// ---------------------------------------------------------------------------
// Opzioni OTC (OFX su cambio, OCM su commodity)
// ---------------------------------------------------------------------------

export interface OtcOptionDealRequest {
    underlyingCode: string;
    optionType: string;                 // CALL, PUT
    exerciseStyle: string;              // EUROPEAN, AMERICAN
    settlementType: string;             // PHYSICAL, CASH
    strike: number | null;
    notional: number | null;            // valuta base (OFX) o unita' della commodity (OCM)
    expiryDate?: string;
    deliveryDate?: string;              // vuota = scadenza + spot lag
    spotLag?: number | null;
    expiryTime?: string | null;         // HH:mm:ss
    expiryTimeZone?: string | null;
    description?: string;
    tradeDate?: string;
    side?: string;
    counterpartyId?: number | null;
    positionMdId?: number | null;
    premium?: number | null;            // totale, valuta di regolamento
    premiumUnit?: number | null;        // per unita' di sottostante
    premiumPercent?: number | null;     // % di nozionale x strike
    spot?: number | null;
    volatility?: number | null;         // decimale; vuota = superficie
    optionPrice?: number | null;        // premio unitario di mercato -> volatilita' implicita
    domesticRCurve?: string;
    foreignRCurve?: string;
}

/** Valutazione di un'opzione (PricingResponse di mds_core, campi delle opzioni). */
export interface OptionPricingResponse {
    optionModel: string;
    optionPremium: number;              // per unita' di sottostante
    optionValue: number;                // contratto: premio x nozionale
    volatility: number;
    volatilitySource: string;
    underlyingForward: number;
    discountFactor: number;
    timeToExpiry: number;
    delta: number;
    gamma: number;
    vega: number;
    theta: number;
    rho: number;
}

export interface OtcOptionDto {
    masterDataId: number;
    code: string;
    description: string;
    assetClass: string;
    underlyingCode: string;
    currency: string;
    optionType: string;
    exerciseStyle: string;
    settlementType: string;
    strike: number;
    notional: number;
    tradeDate: string | null;
    expiryDate: string;
    expiryTime: string | null;
    expiryTimeZone: string | null;
    deliveryDate: string | null;
    spotLag: number | null;
}

export interface OtcOptionDealResponse {
    contract: OtcOptionDto;
    side: string;
    quantity: number;
    premium: number;
    pricing: OptionPricingResponse | null;
}

// ---------------------------------------------------------------------------
// Interest rate swap (IRS)
// ---------------------------------------------------------------------------

export interface IrsLegInput {
    rateType: string;                   // FIXED, FLOATING
    rate?: number | null;               // punti percentuali; variabile: spread compreso, vuoto = dal fixing
    frequency: string;
    daycount: string;
    rollConvention: string;
    spread?: number | null;             // decimale
    indexCode?: string;
    indexMonths?: number | null;        // scadenza dell'indice
    fixingLagDays?: number | null;
    projectionCurve?: string;           // vuota = curva di default
}

/** Tasso corrente delle gambe variabili (IrsCurrentRatesDto); null per una gamba fissa. */
export interface IrsCurrentRates {
    leg1: CurrentRate | null;
    leg2: CurrentRate | null;
}

export interface IrsDealRequest {
    currency: string;
    notional: number | null;
    amortization?: string;              // come nei mutui; IOL = nozionale costante
    amortizationLeg?: string | null;    // LEG_1, LEG_2: gamba da cui dipende il piano
    preAmortizationPeriods?: number | null;
    startDate?: string;                 // vuota = data operazione + spot lag
    maturityDate?: string;              // vuota = partenza + tenorMonths
    tenorMonths?: number | null;
    spotLag?: number | null;
    description?: string;
    leg1: IrsLegInput;
    leg2: IrsLegInput;
    tradeDate?: string;
    side?: string;                      // BUY = la banca paga la gamba 1
    counterpartyId?: number | null;
    positionMdId?: number | null;
    upfront?: number | null;            // pagato da chi compra
    valuationDate?: string;
    discountCurve?: string;
}

export interface IrsLegDto {
    rateType: string;
    rate: number;
    frequency: string;
    daycount: string;
    rollConvention: string;
    spread: number | null;
    indexCode: string | null;
    indexMonths: number | null;
    fixingLagDays: number | null;
    projectionCurve: string | null;
    flows: number;
}

export interface IrsDto {
    masterDataId: number;
    code: string;
    description: string;
    assetClass: string;
    currency: string;
    notional: number;
    amortization: string;
    amortizationLeg: string | null;
    preAmortizationPeriods: number;
    startDate: string;
    maturityDate: string;
    spotLag: number;
    leg1: IrsLegDto;
    leg2: IrsLegDto;
}

export interface IrsFlow {
    startDate: string;
    endDate: string;
    paymentDate: string;
    status: string;
    notional: number;
    rate: number;                       // punti percentuali, spread compreso
    interest: number;
    discountFactor: number;
    presentValue: number;
}

export interface IrsLegPricing {
    typeOfInterest: string;
    projectionCurve: string | null;
    presentValue: number;
    accruedInterest: number;
    parRate: number | null;             // punti percentuali
    parSpread: number | null;           // decimale
    projectionDv01: number;
    flows: IrsFlow[];
}

/** Valutazione per chi compra: riceve la gamba 2 e paga la gamba 1. */
export interface IrsPricingResponse {
    code: string | null;
    valuationDate: string;
    discountCurve: string;
    notional: number;
    npv: number;
    accruedInterest: number;
    cleanValue: number;
    dv01: number;
    discountDv01: number;
    leg1: IrsLegPricing;
    leg2: IrsLegPricing;
}

/** Flusso salvato (cash_flow_item), IrsCashFlowDto. */
export interface IrsCashFlow {
    leg: string;                        // LEG_1, LEG_2
    startDate: string;
    endDate: string;
    paymentDate: string;
    notional: number;
    interest: number;
    status: string;
}

export interface IrsDealResponse {
    swap: IrsDto;
    side: string;
    upfront: number;
    valuation: IrsPricingResponse | null;
}

/** Indice di un tasso variabile (/ref_rate_index/r01: si usano codice, descrizione e scadenza). */
export interface RefRateIndexDto {
    refRateIndexId: number;
    code: string;
    description: string | null;
    tenor: string | null;             // 3M, 6M ...
}

// ---------------------------------------------------------------------------
// Gruppi di copertura
// ---------------------------------------------------------------------------

/** Contratto coperto; share in punti percentuali (null = 100). */
export interface HedgeGroupItem {
    code: string;
    share: number | null;
}

export interface HedgeGroupRequest {
    description?: string;
    swapCode: string;
    startDate?: string;
    items: HedgeGroupItem[];
}

/** Swap che replica i contratti scelti, da controllare e registrare (HedgeProposalDto). */
export interface HedgeProposal {
    swap: IrsDealRequest;
    notes: string[];
}

export interface HedgeGroupDto {
    hedgeGroupId: number;
    code: string;
    description: string;
    swapCode: string;
    startDate: string;
    endDate: string | null;             // null = attivo
    items: HedgeGroupItem[];
}

export interface HedgeContractPricing {
    code: string;
    description: string;
    rateType: string;                   // FIXED, FLOATING, SWAP
    principal: number;                  // con il segno della posizione
    share: number;
    value: number;
    dv01: number;
}

export interface HedgeFlow {
    paymentDate: string;
    principal: number;
    interest: number;
    swap: number;
    total: number;
}

export interface HedgeGroupPricingResponse {
    valuationDate: string;
    currency: string;
    contracts: HedgeContractPricing[];
    swap: HedgeContractPricing;
    valueBefore: number;
    valueAfter: number;
    dv01Before: number;
    dv01After: number;
    floatingBefore: number;
    floatingAfter: number;
    neutralNotional: number | null;     // > 0 in acquisto, < 0 in vendita
    swapNotional: number;
    uncoveredPrincipal: number;         // differenza massima fra contratti e swap nel tempo
    uncoveredDate: string | null;
    marginNextYear: number;
    marginToMaturity: number;
    flows: HedgeFlow[];
    warnings: string[];
}