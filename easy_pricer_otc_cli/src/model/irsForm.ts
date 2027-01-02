import { isoDate, parseDate } from '../api/client';
import type { IrsDealRequest, IrsDto, IrsLegDto, IrsLegInput, IrsPricingResponse } from '../api/types';
import { fmt, fmtDate, tone } from '../components/format';
import type { Registration } from '../components/RegistrationPanel';
import type { KpiItem } from '../components/ui';

/** Gamba nel form: tassi in punti percentuali, spread in punti base. */
export interface IrsLegForm {
    rateType: string;
    /** variabile: indice + spread del periodo in corso, null = calcolato dal server sul fixing */
    ratePct: number | null;
    frequency: string;
    daycount: string;
    rollConvention: string;
    spreadBp: number | null;
    indexCode: string;
    /** scadenza dell'indice, indipendente dalla frequenza; null finche' non si sceglie */
    indexMonths: number | null;
    fixingLagDays: number | null;
    projectionCurve: string;
}

export interface IrsFormState {
    currency: string;
    notional: number | null;
    /** piano del nozionale, come nei mutui (IOL = costante) */
    amortization: string;
    /** gamba da cui dipende il piano; vuota finche' non si sceglie */
    amortizationLeg: string;
    preAmortizationPeriods: number | null;
    startDate: Date | null;
    maturityDate: Date | null;
    tenorYears: number | null;
    spotLag: number | null;
    upfront: number | null;
    description: string;
    leg1: IrsLegForm;
    leg2: IrsLegForm;
    valuationDate: Date | null;
    discountCurve: string;
}

/** Convenzioni EUR: fisso annuale 30/360 contro Euribor 6M act/360. */
export const newIrsForm = (): IrsFormState => ({
    currency: 'EUR',
    notional: 10000000,
    amortization: 'IOL',
    amortizationLeg: '',
    preAmortizationPeriods: 0,
    startDate: null,
    maturityDate: null,
    tenorYears: 5,
    spotLag: 2,
    upfront: 0,
    description: '',
    leg1: {
        rateType: 'FIXED', ratePct: 3, frequency: 'ANNUAL', daycount: 'EUR_30_360', rollConvention: 'FORWARD-MODIFIED',
        spreadBp: 0, indexCode: '', indexMonths: null, fixingLagDays: 2, projectionCurve: '',
    },
    leg2: {
        rateType: 'FLOATING', ratePct: null, frequency: 'SEMI-ANNUAL', daycount: 'ACT_360', rollConvention: 'FORWARD-MODIFIED',
        spreadBp: 0, indexCode: 'EURIBOR', indexMonths: 6, fixingLagDays: 2, projectionCurve: '',
    },
    valuationDate: null,
    discountCurve: '',
});

const legFromDto = (dto: IrsLegDto): IrsLegForm => ({
    rateType: dto.rateType,
    ratePct: dto.rateType === 'FIXED' ? dto.rate : null,
    frequency: dto.frequency,
    daycount: dto.daycount,
    rollConvention: dto.rollConvention,
    // arrotondato: 0.0007 * 10000 non e' esattamente 7
    spreadBp: dto.spread === null ? 0 : Math.round(dto.spread * 1e8) / 1e4,
    indexCode: dto.indexCode ?? '',
    indexMonths: dto.indexMonths,
    fixingLagDays: dto.fixingLagDays ?? 2,
    projectionCurve: dto.projectionCurve ?? '',
});

/** Form di uno swap registrato: l'upfront e' il prezzo della transazione. */
export const irsFormFromDto = (dto: IrsDto, upfront: number, current: IrsFormState): IrsFormState => ({
    ...current,
    currency: dto.currency,
    notional: dto.notional,
    amortization: dto.amortization,
    amortizationLeg: dto.amortizationLeg ?? '',
    preAmortizationPeriods: dto.preAmortizationPeriods,
    startDate: parseDate(dto.startDate),
    maturityDate: parseDate(dto.maturityDate),
    tenorYears: null,
    spotLag: dto.spotLag,
    upfront,
    description: dto.description,
    leg1: legFromDto(dto.leg1),
    leg2: legFromDto(dto.leg2),
});

const legRequest = (l: IrsLegForm): IrsLegInput => ({
    rateType: l.rateType,
    frequency: l.frequency,
    daycount: l.daycount,
    rollConvention: l.rollConvention,
    ...(l.rateType === 'FLOATING' ? {
        spread: (l.spreadBp ?? 0) / 10000,
        indexCode: l.indexCode || undefined,
        indexMonths: l.indexMonths,
        fixingLagDays: l.fixingLagDays,
        projectionCurve: l.projectionCurve || undefined,
    } : {}),
    rate: l.ratePct,
});

const legFromRequest = (l: IrsLegInput): IrsLegForm => ({
    rateType: l.rateType,
    ratePct: l.rate ?? null,
    frequency: l.frequency,
    daycount: l.daycount,
    rollConvention: l.rollConvention,
    spreadBp: Math.round((l.spread ?? 0) * 1e8) / 1e4,
    indexCode: l.indexCode ?? '',
    indexMonths: l.indexMonths ?? null,
    fixingLagDays: l.fixingLagDays ?? 2,
    projectionCurve: l.projectionCurve ?? '',
});

/** Form di uno swap nuovo dai termini proposti per una copertura. */
export const irsFormFromRequest = (r: IrsDealRequest): IrsFormState => ({
    ...newIrsForm(),
    currency: r.currency,
    notional: r.notional,
    amortization: r.amortization ?? 'IOL',
    amortizationLeg: r.amortizationLeg ?? '',
    preAmortizationPeriods: r.preAmortizationPeriods ?? 0,
    startDate: parseDate(r.startDate ?? null),
    maturityDate: parseDate(r.maturityDate ?? null),
    tenorYears: null,
    leg1: legFromRequest(r.leg1),
    leg2: legFromRequest(r.leg2),
});

export const irsRequest = (f: IrsFormState, reg?: Registration): IrsDealRequest => ({
    currency: f.currency,
    notional: f.notional,
    amortization: f.amortization,
    ...(f.amortization === 'IOL' ? {} : {
        amortizationLeg: f.amortizationLeg || undefined,
        preAmortizationPeriods: f.preAmortizationPeriods ?? 0,
    }),
    startDate: isoDate(f.startDate),
    maturityDate: isoDate(f.maturityDate),
    tenorMonths: f.tenorYears === null ? null : f.tenorYears * 12,
    spotLag: f.spotLag,
    description: f.description || undefined,
    leg1: legRequest(f.leg1),
    leg2: legRequest(f.leg2),
    valuationDate: isoDate(f.valuationDate),
    discountCurve: f.discountCurve || undefined,
    ...(reg ? {
        side: reg.side,
        counterpartyId: reg.counterpartyId,
        positionMdId: reg.positionMdId,
        tradeDate: isoDate(reg.tradeDate),
        upfront: f.upfront ?? 0,
    } : {}),
});

const par = (leg: IrsPricingResponse['leg1']): string =>
    leg.parRate !== null ? `${fmt(leg.parRate, 4)}%` : leg.parSpread !== null ? `${fmt(leg.parSpread * 10000, 2)} bp` : '—';

/** Sintesi della valutazione, per chi compra (riceve la gamba 2 e paga la gamba 1). */
export const irsKpis = (r: IrsPricingResponse): KpiItem[] => [
    { label: 'Date', value: fmtDate(r.valuationDate) },
    { label: 'NPV (buyer)', value: fmt(r.npv), tone: tone(r.npv), hint: 'PV leg 2 - PV leg 1, accrued included; opposite sign for the seller' },
    { label: 'Accrued', value: fmt(r.accruedInterest) },
    { label: 'Clean value', value: fmt(r.cleanValue) },
    { label: 'DV01', value: fmt(r.dv01), hint: 'NPV change for +1 bp on all curves' },
    { label: 'Discount DV01', value: fmt(r.discountDv01), hint: 'NPV change for +1 bp on the discount curve only' },
    { label: 'PV leg 1', value: fmt(r.leg1.presentValue) },
    { label: 'PV leg 2', value: fmt(r.leg2.presentValue) },
    { label: 'Par leg 1', value: par(r.leg1), hint: 'Rate (fixed) or spread (floating) that sets the NPV to zero' },
    { label: 'Par leg 2', value: par(r.leg2), hint: 'Rate (fixed) or spread (floating) that sets the NPV to zero' },
    { label: 'Discount curve', value: r.discountCurve },
    { label: 'Projection', value: [r.leg1.projectionCurve, r.leg2.projectionCurve].filter(Boolean).join(' / ') || '—' },
];
