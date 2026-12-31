import axios from 'axios';

const BASE_URL = 'http://localhost:8080/api/v1';

// Richiesta di pricing unica (PricingRequest in mds_core): ogni endpoint legge
// solo i campi che gli servono.
export interface PricingRequest {
    isin: string;              // codice o ISIN dello strumento
    referencePrice?: number;   // bond: prezzo secco; bond future: prezzo quotato; FX future: spot
    referenceDate: Date;       // inviata come "yyyy-MM-dd"
    // bond
    yieldCurve?: string;       // curva di sconto del prezzo teorico; vuota = quella collegata al titolo
    fullCalc?: boolean;
    projectionCurve?: string;  // floating rate bond: curva delle cedole future; vuota = quella in anagrafica
    referenceRate?: number;    // floating rate bond: indice corrente (decimale); vuoto = dalla curva di proiezione
    // forward / future
    domesticRate?: number;     // bond future: tasso repo se domesticRCurve e' vuota
    domesticRCurve?: string;
    foreignRate?: number;
    foreignRCurve?: string;
    maturityDate?: Date;
    // bond future: copertura DV01 di una posizione in titoli (facoltativa)
    hedgeIsin?: string;        // titolo coperto; vuoto = nessuna copertura
    hedgeNominal?: number;     // positivo = posizione lunga (future da vendere)
    hedgePrice?: number;       // prezzo secco; vuoto = quotazione in anagrafica
    // bond future: volatilita' normale dei rendimenti (bp/anno) per l'opzione di qualita'; vuoto = non calcolata
    yieldVolatilityBp?: number;
    // bond: 'ANNUAL' (default, rendimento effettivo come Borsa Italiana) o 'COUPON_FREQUENCY' (semestrale per i BTP)
    yieldConvention?: 'ANNUAL' | 'COUPON_FREQUENCY';
    // opzioni: referencePrice = prezzo del sottostante (future, cambio, prezzo secco del titolo)
    volatility?: number;       // decimale (0.20 = 20%)
    optionPrice?: number;      // premio di mercato: se indicato il server calcola la vol implicita
}

// Risposta di pricing unica (PricingResponse in mds_core): il server invia
// solo i campi calcolati. Valori per 100 di nominale, tassi in decimale.
export interface PricingResponse {
    // bond
    accruedInterest?: number;
    yieldToMaturity?: number;
    macaulayDuration?: number;
    modifiedDuration?: number;
    convexity?: number;
    presentValue?: number;
    yieldToMaturityPV?: number;
    dv01?: number;
    discountCurve?: string;    // curva usata per theoreticalPrice
    priceDifference?: number;  // prezzo indicato - teorico: > 0 titolo caro, < 0 a buon mercato
    discountMargin?: number;
    shortBondYield?: number;
    marginDuration?: number;
    realMarginDuration?: number; // floating rate bond: sensibilita' ai tassi (cedole e sconto insieme)
    indexFixingDate?: string;    // CURRENT_INDEX: data del fixing, vuota se il livello e' scritto nel form
    projectionMethod?: string;   // floating rate bond: metodo usato per le cedole future
    projectionCurve?: string;    // floating rate bond: curva usata per le cedole future
    referenceRate?: number;      // floating rate bond: indice usato per il discount margin
    // forward / future
    theoreticalPrice?: number;
    forwardPoints?: number;
    termRepoRate?: number;
    ctd?: string;
    ctdYield?: number;
    ctdModifiedDuration?: number;
    ctdDv01?: number;
    ctdNetBasis?: number;
    ctdImpliedRepo?: number;
    futureDv01?: number;
    // bond future: opzione di qualita' del venditore (con yieldVolatilityBp)
    yieldVolatilityBp?: number;     // usata: dalla request o dalla superficie del contratto
    volatilitySource?: string;      // 'request', superficie e data (es. FV-VOL as of 2026-12-11) o motivo del mancato calcolo
    quoteWarnings?: string[];       // prezzi di quotazione di un giorno diverso dalla data di riferimento
    quotedFuturePrice?: number;     // prezzo del future usato: indicato o quotazione in anagrafica (campo vuoto)
    deliveryOptionValue?: number;
    optionAdjustedPrice?: number;
    optionAdjustedBasis?: number;   // quotato - corretto: > 0 future caro, < 0 a buon mercato
    futureDv01OptionAdjusted?: number;
    // formato del prezzo dello strumento in anagrafica: 'DECIMAL' o '32NDS'
    priceDisplay?: string;
    ctdProbabilities?: { isin: string; probability: number }[];
    // bond future: copertura del titolo hedgeIsin (yield semestrale come il CTD)
    hedgeIsin?: string;
    hedgePrice?: number;
    hedgeYield?: number;
    hedgeModifiedDuration?: number;
    hedgeDv01?: number;            // per 100 di nominale
    hedgeRatio?: number;
    hedgePositionDv01?: number;    // importo per +1 bp
    contractDv01?: number;         // importo per contratto per +1 bp
    contractValue?: number;
    hedgeContractsExact?: number;  // positivi = da vendere
    hedgeContracts?: number;
    hedgeResidualDv01?: number;
    // opzioni: premio unitario, vega per punto di vol, theta per giorno, rho per punto di tasso
    optionModel?: string;
    optionPremium?: number;
    optionValue?: number;      // premio x contract value x multiplier
    volatility?: number;       // usata: quella indicata o l'implicita del premio di mercato
    underlyingForward?: number;
    discountFactor?: number;
    timeToExpiry?: number;     // anni ACT/365
    delta?: number;
    gamma?: number;
    vega?: number;
    theta?: number;
    rho?: number;
}

export const DEFAULT_BOND_PRICING_REQUEST: PricingRequest = {
    isin: '',
    referencePrice: 100.00,
    referenceDate: new Date(),
    yieldCurve: '',
    fullCalc: false
};

export const DEFAULT_FWD_PRICING_REQUEST: PricingRequest = {
    isin: '',
    referencePrice: 1.00,
    referenceDate: new Date(),
    domesticRate: 0.01,
    domesticRCurve: '',
    foreignRate: 0.01,
    foreignRCurve: ''
};

// opzioni: senza prezzo del sottostante il server usa la quotazione in anagrafica
export const DEFAULT_OPTION_PRICING_REQUEST: PricingRequest = {
    isin: '',
    referenceDate: new Date(),
    volatility: 0.10,
    domesticRCurve: '',
    foreignRCurve: ''
};

export const DEFAULT_PRICING_RESPONSE: PricingResponse = {};

// Data locale in "yyyy-MM-dd": JSON.stringify di una Date la converte in UTC
// e a mezzanotte ora italiana darebbe il giorno precedente.
const toIsoDate = (d?: Date | null): string | undefined => {
    if (!d) return undefined;
    const date = new Date(d);
    const mm = String(date.getMonth() + 1).padStart(2, '0');
    const dd = String(date.getDate()).padStart(2, '0');
    return `${date.getFullYear()}-${mm}-${dd}`;
};

const toPayload = (request: PricingRequest) => ({
    ...request,
    referenceDate: toIsoDate(request.referenceDate),
    maturityDate: toIsoDate(request.maturityDate)
});

export const calculateBondPricing = async (request: PricingRequest): Promise<PricingResponse> => {
    const response = await axios.post(`${BASE_URL}/pricing/bond`, toPayload(request));
    return response.data;
};

export const calculateFwdBondPricing = async (request: PricingRequest): Promise<PricingResponse> => {
    const response = await axios.post(`${BASE_URL}/pricing/future`, toPayload(request));
    return response.data;
};
export const calculateFwdFxPricing = async (request: PricingRequest): Promise<PricingResponse> => {
    const response = await axios.post(`${BASE_URL}/pricing/fx-future`, toPayload(request));
    return response.data;
};

// Basis trade su bond future (BasisTradeRequest / BasisTradeResponse in mds_core):
// titolo finanziato al repo, future in copertura DV01, eventuale roll, scenari all'uscita
export interface BasisTradeRequest {
    futureIsin: string;
    bondIsin: string;
    nominal?: number;             // positivo = acquisto del titolo
    entryDate?: Date;             // date di negoziazione, inviate come "yyyy-MM-dd"
    exitDate?: Date;
    repoCurve?: string;           // se vuota si usa repoRate
    repoRate?: number;            // decimale, interesse semplice nella base della valuta
    bondPrice?: number;           // vuoti = quotazioni in anagrafica
    futurePrice?: number;
    rollFutureIsin?: string;
    rollDate?: Date;
    rollFutureRichness?: number;  // prezzo quotato - teorico della nuova scadenza al roll
    // costi: prezzi = mid, ogni compravendita paga meta' spread
    bondBidAsk?: number;          // punti di prezzo
    futureBidAsk?: number;        // punti di prezzo
    feePerContract?: number;      // per contratto e per lato
    yieldShiftsBp?: number[];
    spreadShiftsBp?: number[];
}

export interface BasisTradeScenario {
    yieldShiftBp: number;
    spreadShiftBp: number;
    bondExitPrice: number;
    exitCtdIsin?: string;
    futureExitPrice: number;
    rollFutureEntryPrice?: number;
    rollFutureExitPrice?: number;
    bondPricePnl: number;
    couponIncome: number;
    financingCost: number;
    carry: number;
    futurePnl: number;
    rollFuturePnl?: number;
    totalPnl: number;      // lordo
    costs?: number;
    netPnl?: number;
}

export interface BasisTradeResponse {
    entrySettlement?: string;
    exitSettlement?: string;
    rollSettlement?: string;
    bondIsin?: string;
    bondEntryPrice?: number;
    bondEntryYield?: number;
    bondDv01?: number;
    futureIsin?: string;
    futureEntryPrice?: number;
    futureTheoreticalPrice?: number;
    futureRichness?: number;
    ctdIsin?: string;
    ctdNetBasis?: number;
    ctdImpliedRepo?: number;
    contractValue?: number;
    contracts?: number;
    rollFutureIsin?: string;
    rollContractValue?: number;
    rollContracts?: number;
    rollFutureRichness?: number;
    termRepoRate?: number;
    quoteWarnings?: string[];       // prezzi di quotazione di un giorno diverso dalla data di ingresso
    expectedPnlFromNetBasis?: number;
    bondTradingCost?: number;
    futureTradingCost?: number;
    feeCost?: number;
    totalCosts?: number;
    scenarios?: BasisTradeScenario[];
}

export const calculateBasisTrade = async (request: BasisTradeRequest): Promise<BasisTradeResponse> => {
    const response = await axios.post(`${BASE_URL}/pricing/basis-trade`, {
        ...request,
        entryDate: toIsoDate(request.entryDate),
        exitDate: toIsoDate(request.exitDate),
        rollDate: toIsoDate(request.rollDate)
    });
    return response.data;
};

// opzioni di tutti i rami: il server sceglie il modello dalla serie
export const calculateOptionPricing = async (request: PricingRequest): Promise<PricingResponse> => {
    const response = await axios.post(`${BASE_URL}/pricing/option`, toPayload(request));
    return response.data;
};


// Rappresenta il DTO principale FinancialTxnDto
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
    refId: number;
    txnSide: number;
    tradeDate: Date;
    settlement: Date;
    quantity: number;
    price: number;
    fxRate: number;
    txnAcctPhase: number | null
};

export const DEFAULT_TXN_DTO: FinancialTxnDto = {
    financialTxnId: 0,
    description: '',
    counterpartyId: 0,
    counterpartyCode: '',
    counterpartyDesc: '',
    positionMdId: 0,
    positionMdCode: '',
    masterDataId: 0,
    masterDataCode: '',
    masterDataDesc: '',
    txnStatusId: 0,
    txnStatusCode: '',
    txnStatusDescription: '',
    refId: 0,
    txnSide: 1,
    tradeDate: new Date,
    settlement: new Date,
    quantity: 0,
    price: 0,
    fxRate: 1,
    txnAcctPhase: 1
};

export const createDefaultTxnDto = (): FinancialTxnDto => ({
    financialTxnId: 0,
    description: '',
    counterpartyId: 0,
    counterpartyCode: '',
    counterpartyDesc: '',
    positionMdId: 0,
    positionMdCode: '',
    masterDataId: 0,
    masterDataCode: '',
    masterDataDesc: '',
    txnStatusId: 0,
    txnStatusCode: '',
    txnStatusDescription: '',
    refId: 0,
    txnSide: 1,
    tradeDate: new Date,
    settlement: new Date,
    quantity: 0,
    price: 0,
    fxRate: 1,
    txnAcctPhase: 1
});

export interface YieldCurveDto {
    yieldCurveId: number;
    code: string;
    description: string;
    source?: string;    // tassi in uso: "Official 2026-12-18" o "Buffer"
}

// Curva di sconto: yield curve o spread curve (es. ITA_SPREADED, con la valuta e la fonte della curva base)
export interface DiscountCurveDto {
    code: string;
    description: string | null;
    kind: 'YIELD' | 'SPREAD';
    currency: string | null;
    source?: string;
}

// Prezzo proposto dalle finestre di pricing: ufficiale del giorno, altrimenti buffer
export interface QuoteInUseDto {
    code: string | null;        // strumento quotato: quello richiesto o il suo sottostante
    price: number | null;
    priceDate: string | null;
    official: boolean;
    source: string;
}

export const DEFAULT_YCURVE_DTO: YieldCurveDto = {
    yieldCurveId: 0,
    code: '',
    description: ''
}

export interface ProspectFilter {
    positionId: number | null;
    counterpartyId: number | null;
    assetClassId: number | null;
}

export interface PositionProspectDto {
    positionCode: number;
    assetCode: string;
    assetDescription: string;
    counterpartyCode: string;
    totalQuantity: number;
    averagePrice: number;
    marketPrice: number;
    marketValue: number;
    realizedPnL: number;
    unrealizedPnL: number;
}

export interface AccountDetailsBalanceDto {
    positionDetail: number;
    accountId: number;
    code: string;
    description: string;
    ccyCode: string;
    totalDebit: number;
    totalCredit: number;
}

export interface GenericMasterDataDto {
    genericMasterDataId: number;
    code: string;
    description: string;
    classIdentity: string;
}

export interface MasterDataDto extends GenericMasterDataDto {

    assetClass: string;
    currency: string;
    issuePrice: number;
    redempionPrice: number;
    interestRate: number;
    issueDate: Date;
    maturityDate: Date;
}

export interface SecurityMasterDataDto extends MasterDataDto {

    shortIssuerName: string;
    longIssuerName: string;
    frequency: string;
    country: string;
    firstCouponPaymentDate: Date;
    firstCouponRate: number;
    spread?: number | null;    // solo tasso variabile, decimale
}

