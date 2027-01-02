import { Column } from 'primereact/column';
import { DataTable } from 'primereact/datatable';
import { Message } from 'primereact/message';
import type { HedgeContractPricing, HedgeFlow, HedgeGroupPricingResponse } from '../api/types';
import { fmt, fmtDate, pct, tone } from '../components/format';
import { KpiGrid } from '../components/ui';

const RATE_TYPES: Record<string, string> = { FIXED: 'Fixed', FLOATING: 'Floating', SWAP: 'Swap' };

const side = (r: HedgeContractPricing): string => {
    if (r.principal === 0) return 'No position';
    if (r.rateType === 'SWAP') return r.principal > 0 ? 'Buy' : 'Sell';
    return r.principal > 0 ? 'Lent' : 'Borrowed';
};

const signedNotional = (value: number | null): string =>
    value === null ? '-' : `${fmt(Math.abs(value), 0)}${value === 0 ? '' : value > 0 ? ' Buy' : ' Sell'}`;

/** Avvisi, sintesi con e senza lo swap, contratti e flussi netti di un gruppo di copertura. */
export const HedgeGroupResults = ({ result: r }: { result: HedgeGroupPricingResponse }) => (
    <>
        {r.warnings.map((w) => <Message key={w} severity="warn" text={w} className="w-full mb-2 justify-content-start" />)}
        <KpiGrid items={[
            { label: 'Date', value: fmtDate(r.valuationDate) },
            { label: 'DV01 without swap', value: fmt(r.dv01Before), hint: 'Value change of the hedged contracts for +1 bp on all curves' },
            { label: 'DV01 with swap', value: fmt(r.dv01After) },
            { label: 'Value without swap', value: fmt(r.valueBefore), hint: 'Accrued interest included' },
            { label: 'Value with swap', value: fmt(r.valueAfter), hint: 'Accrued interest included' },
            { label: 'Net margin, 12 months', value: `${fmt(r.marginNextYear)} ${r.currency}`, tone: tone(r.marginNextYear), hint: 'Net interest of the contracts and the swap paid in the next 12 months, fees excluded; periods not fixed yet are projected' },
            { label: 'Net margin to maturity', value: fmt(r.marginToMaturity), tone: tone(r.marginToMaturity) },
            { label: 'Floating principal', value: fmt(r.floatingBefore, 0), hint: 'Principal whose interest follows the index, without the swap; negative = paid by the bank' },
            { label: 'Floating with swap', value: fmt(r.floatingAfter, 0), hint: '0 = the interest margin no longer depends on the index' },
            { label: 'Swap notional', value: signedNotional(r.swapNotional) },
            { label: 'Largest uncovered principal', value: r.uncoveredDate ? `${fmt(Math.abs(r.uncoveredPrincipal), 0)} on ${fmtDate(r.uncoveredDate)}` : '0', hint: 'Largest difference between the principal of the contracts and the notional of the swap, period by period' },
            { label: 'Notional for zero DV01', value: signedNotional(r.neutralNotional), hint: 'It also covers the sensitivity of the margin itself, so it can differ slightly from the principal' },
        ]} />
        <DataTable value={[...r.contracts, r.swap]} size="small" stripedRows className="mt-3" header="Contracts">
            <Column field="code" header="Code" />
            <Column header="Type" body={(c: HedgeContractPricing) => RATE_TYPES[c.rateType] ?? c.rateType} />
            <Column header="Side" body={side} />
            <Column header="Principal" body={(c: HedgeContractPricing) => fmt(Math.abs(c.principal))} className="text-right" />
            <Column header="Hedged" body={(c: HedgeContractPricing) => (c.rateType === 'SWAP' ? '' : pct(c.share, 2))} className="text-right" />
            <Column header="Value" body={(c: HedgeContractPricing) => fmt(c.value)} className="text-right" />
            <Column header="DV01" body={(c: HedgeContractPricing) => fmt(c.dv01)} className="text-right" />
        </DataTable>
        <DataTable value={r.flows} paginator rows={12} size="small" stripedRows className="mt-3"
            header={`Net cash flows (${r.flows.length})`} emptyMessage="No cash flows">
            <Column header="Payment" body={(f: HedgeFlow) => fmtDate(f.paymentDate)} />
            <Column header="Principal" body={(f: HedgeFlow) => fmt(f.principal)} className="text-right" />
            <Column header="Interest" body={(f: HedgeFlow) => fmt(f.interest)} className="text-right" />
            <Column header="Swap" body={(f: HedgeFlow) => fmt(f.swap)} className="text-right" />
            <Column header="Net margin" body={(f: HedgeFlow) => fmt(f.interest + f.swap)} className="text-right" />
            <Column header="Total" body={(f: HedgeFlow) => fmt(f.total)} className="text-right" />
        </DataTable>
    </>
);
