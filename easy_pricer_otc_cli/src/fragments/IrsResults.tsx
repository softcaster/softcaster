import { Column } from 'primereact/column';
import { DataTable } from 'primereact/datatable';
import type { IrsCashFlow, IrsFlow, IrsLegPricing, IrsPricingResponse } from '../api/types';
import { fmt, fmtDate, pct } from '../components/format';
import { KpiGrid } from '../components/ui';
import { irsKpis } from '../model/irsForm';

const LegFlows = ({ title, leg }: { title: string; leg: IrsLegPricing }) => (
    <DataTable value={leg.flows} paginator rows={10} size="small" stripedRows className="mt-3"
        header={`${title} · ${leg.typeOfInterest === 'FIXED' ? 'Fixed' : 'Floating'} (${leg.flows.length})`} emptyMessage="No cash flows">
        <Column header="Start" body={(r: IrsFlow) => fmtDate(r.startDate)} />
        <Column header="End" body={(r: IrsFlow) => fmtDate(r.endDate)} />
        <Column header="Payment" body={(r: IrsFlow) => fmtDate(r.paymentDate)} />
        <Column header="Notional" body={(r: IrsFlow) => fmt(r.notional)} className="text-right" />
        <Column header="Rate" body={(r: IrsFlow) => pct(r.rate)} className="text-right" />
        <Column header="Interest" body={(r: IrsFlow) => fmt(r.interest)} className="text-right" />
        <Column header="Discount factor" body={(r: IrsFlow) => fmt(r.discountFactor, 6)} className="text-right" />
        <Column header="Present value" body={(r: IrsFlow) => fmt(r.presentValue)} className="text-right" />
        <Column field="status" header="Status" />
    </DataTable>
);

/** Valutazione di uno swap e flussi proiettati delle due gambe. */
export const IrsResults = ({ result }: { result: IrsPricingResponse }) => (
    <>
        <KpiGrid items={irsKpis(result)} />
        <LegFlows title="Leg 1" leg={result.leg1} />
        <LegFlows title="Leg 2" leg={result.leg2} />
    </>
);

/** Flussi salvati di uno swap registrato (cash_flow_item). */
export const IrsCashFlows = ({ items, rows = 12 }: { items: IrsCashFlow[]; rows?: number }) => (
    <DataTable value={items} paginator rows={rows} size="small" stripedRows
        header={`Booked cash flows (${items.length})`} emptyMessage="No cash flows">
        <Column header="Leg" body={(r: IrsCashFlow) => (r.leg === 'LEG_1' ? 'Leg 1' : 'Leg 2')} />
        <Column header="Start" body={(r: IrsCashFlow) => fmtDate(r.startDate)} />
        <Column header="End" body={(r: IrsCashFlow) => fmtDate(r.endDate)} />
        <Column header="Payment" body={(r: IrsCashFlow) => fmtDate(r.paymentDate)} />
        <Column header="Notional" body={(r: IrsCashFlow) => fmt(r.notional)} className="text-right" />
        <Column header="Interest" body={(r: IrsCashFlow) => fmt(r.interest)} className="text-right" />
        <Column field="status" header="Status" />
    </DataTable>
);
