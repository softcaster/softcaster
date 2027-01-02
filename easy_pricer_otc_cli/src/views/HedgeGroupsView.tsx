import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Button } from 'primereact/button';
import { Calendar } from 'primereact/calendar';
import { Column } from 'primereact/column';
import { confirmDialog } from 'primereact/confirmdialog';
import { DataTable } from 'primereact/datatable';
import { Dropdown } from 'primereact/dropdown';
import { InputText } from 'primereact/inputtext';
import { Message } from 'primereact/message';
import { Splitter, SplitterPanel } from 'primereact/splitter';
import { Tag } from 'primereact/tag';
import { errorMessage, isoDate, parseDate } from '../api/client';
import { closeHedgeGroup, createHedgeGroup, fetchHedgeGroups, fetchLoans, fetchSwaps, proposeHedgeSwap, updateHedgeGroup, valueHedgeGroup } from '../api/services';
import type { HedgeGroupDto, HedgeGroupItem, HedgeGroupPricingResponse, HedgeGroupRequest, IrsDto, LoanDto } from '../api/types';
import { fmtDate, pct } from '../components/format';
import { Field, FormTabs, Grid, NumberInput } from '../components/ui';
import { useActions } from '../context/ActionContext';
import { HedgeGroupResults } from '../fragments/HedgeGroupResults';

interface HedgeGroupForm {
    description: string;
    swapCode: string;
    startDate: Date | null;
    items: HedgeGroupItem[];
}

const NEW_GROUP: HedgeGroupForm = { description: '', swapCode: '', startDate: null, items: [] };

const request = (f: HedgeGroupForm): HedgeGroupRequest => ({
    description: f.description || undefined,
    swapCode: f.swapCode,
    startDate: isoDate(f.startDate),
    items: f.items,
});

/**
 * Gruppi di copertura: uno swap e i mutui che copre. In alto il gruppo e la
 * sua valutazione (anche prima di salvare), in basso l'elenco. Toolbar: Nuovo,
 * Salva, Aggiorna, Calcola; la chiusura e' nel form.
 */
const HedgeGroupsView = () => {
    const { setAction, showToast } = useActions();
    const navigate = useNavigate();
    const [form, setForm] = useState<HedgeGroupForm>(NEW_GROUP);
    const [selected, setSelected] = useState<HedgeGroupDto | null>(null);
    const [groups, setGroups] = useState<HedgeGroupDto[]>([]);
    const [loans, setLoans] = useState<LoanDto[]>([]);
    const [swaps, setSwaps] = useState<IrsDto[]>([]);
    const [result, setResult] = useState<HedgeGroupPricingResponse | null>(null);
    const [error, setError] = useState<string | null>(null);
    const [tab, setTab] = useState('group');

    const readOnly = !!selected?.endDate;
    const complete = !!form.swapCode && form.items.length > 0;

    const load = useCallback(async () => {
        const [g, l, s] = await Promise.all([fetchHedgeGroups(), fetchLoans(), fetchSwaps()]);
        setGroups(g);
        setLoans(l);
        setSwaps(s);
    }, []);

    const refresh = useCallback(async () => {
        try {
            await load();
        } catch (e) {
            setError(errorMessage(e));
        }
    }, [load]);

    useEffect(() => {
        // caricamento iniziale delle liste dal server
        // eslint-disable-next-line react-hooks/set-state-in-effect
        refresh();
    }, [refresh]);

    const show = (group: HedgeGroupDto | null) => {
        setSelected(group);
        setForm(group ? {
            description: group.description, swapCode: group.swapCode, startDate: parseDate(group.startDate), items: group.items,
        } : NEW_GROUP);
        setResult(null);
        setError(null);
        setTab('group');
    };

    // una modifica ai termini rende vecchia la valutazione
    const change = (patch: Partial<HedgeGroupForm>) => {
        setForm((f) => ({ ...f, ...patch }));
        setResult(null);
    };

    const calculate = async () => {
        setError(null);
        try {
            setResult(await valueHedgeGroup(request(form)));
            setTab('results');
        } catch (e) {
            setError(errorMessage(e));
        }
    };

    const save = async () => {
        setError(null);
        try {
            const saved = selected ? await updateHedgeGroup(selected.hedgeGroupId, request(form)) : await createHedgeGroup(request(form));
            showToast({ severity: 'success', summary: selected ? 'Hedge group updated' : 'Hedge group created', detail: saved.code });
            await load();
            show(saved);
        } catch (e) {
            setError(errorMessage(e));
        }
    };

    const propose = async () => {
        setError(null);
        try {
            navigate('/irs', { state: { proposal: await proposeHedgeSwap(request(form)) } });
        } catch (e) {
            setError(errorMessage(e));
        }
    };

    const close = async () => {
        if (!selected) {
            return;
        }
        setError(null);
        try {
            const closed = await closeHedgeGroup(selected.hedgeGroupId);
            showToast({ severity: 'success', summary: 'Hedge group closed', detail: closed.code });
            await load();
            show(closed);
        } catch (e) {
            setError(errorMessage(e));
        }
    };

    useEffect(() => {
        setAction({
            new: () => show(null), save: complete && !readOnly ? save : undefined, refresh, calculate: complete ? calculate : undefined,
        });
        // le azioni della toolbar si aggiornano con lo stato del form
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [form, selected]);

    // toolbar vuota quando si lascia la vista
    // eslint-disable-next-line react-hooks/exhaustive-deps
    useEffect(() => () => setAction({}), []);

    const swap = swaps.find((s) => s.code === form.swapCode);
    const available = loans.filter((l) => !form.items.some((i) => i.code === l.code) && (!swap || l.currency === swap.currency));
    const loanOf = (i: HedgeGroupItem) => loans.find((l) => l.code === i.code);

    const terms = (
        <>
            <Grid>
                <Field label="Hedging swap" col={5}>
                    <Dropdown value={form.swapCode || null} disabled={readOnly} filter placeholder="Select a swap" emptyMessage="No swaps booked"
                        options={swaps.map((s) => ({ label: `${s.code} - ${s.description}`, value: s.code }))}
                        onChange={(e) => change({ swapCode: e.value ?? '' })} />
                </Field>
                <Field label="Description" col={4} hint="Empty = generated from the swap code">
                    <InputText value={form.description} disabled={readOnly} onChange={(e) => change({ description: e.target.value })} />
                </Field>
                <Field label="Start date" col={3} hint="Empty = official date">
                    <Calendar value={form.startDate} disabled={readOnly} onChange={(e) => change({ startDate: e.value ?? null })} dateFormat="dd/mm/yy" showIcon />
                </Field>
                <Field label="Add a contract" col={5} hint="Loans and deposits in the currency of the swap. Side and principal come from the position">
                    <Dropdown value={null} disabled={readOnly} filter placeholder="Select a loan or deposit" emptyMessage="No other contracts"
                        options={available.map((l) => ({ label: `${l.code} - ${l.description}`, value: l.code }))}
                        onChange={(e) => e.value && change({ items: [...form.items, { code: e.value, share: 100 }] })} />
                </Field>
            </Grid>
            <DataTable value={form.items} dataKey="code" size="small" stripedRows emptyMessage="No contracts yet" header={(
                <div className="flex align-items-center justify-content-between">
                    <span>{`Hedged contracts (${form.items.length})`}</span>
                    <Button label="Propose swap" icon="pi pi-sync" className="p-button-text p-1" disabled={readOnly || form.items.length === 0}
                        tooltip="Open the swap form with the terms that repeat these contracts. Nothing is booked" tooltipOptions={{ position: 'left', showOnDisabled: true }}
                        onClick={propose} />
                </div>
            )}>
                <Column field="code" header="Code" />
                <Column header="Description" body={(i: HedgeGroupItem) => loanOf(i)?.description ?? ''} />
                <Column header="Rate" body={(i: HedgeGroupItem) => pct(loanOf(i)?.annualRate, 3)} className="text-right" />
                <Column header="Maturity" body={(i: HedgeGroupItem) => fmtDate(loanOf(i)?.maturityDate)} />
                <Column header="Hedged share %" style={{ width: '10rem' }} body={(i: HedgeGroupItem) => (
                    <NumberInput value={i.share} disabled={readOnly} min={0}
                        onChange={(share) => change({ items: form.items.map((x) => (x.code === i.code ? { ...x, share } : x)) })} />
                )} />
                <Column style={{ width: '4rem' }} body={(i: HedgeGroupItem) => (
                    <Button icon="pi pi-times" className="p-button-text p-button-danger p-1" disabled={readOnly} aria-label={`Remove ${i.code}`}
                        tooltip="Remove" onClick={() => change({ items: form.items.filter((x) => x.code !== i.code) })} />
                )} />
            </DataTable>
        </>
    );

    return (
        <div style={{ height: 'calc(100vh - 45px)', padding: '1rem', boxSizing: 'border-box' }} className="flex flex-column">
            <Splitter layout="vertical" style={{ height: '100%' }} className="border-none">
                <SplitterPanel size={70} minSize={25} className="block overflow-auto bg-white p-2">
                    <div className="flex align-items-center gap-2 mb-2">
                        <span className="font-semibold">Hedge Groups</span>
                        {selected
                            ? <Tag value={`${selected.code} · ${selected.endDate ? `Closed on ${fmtDate(selected.endDate)}` : 'Active'}`} severity={selected.endDate ? 'warning' : 'info'} />
                            : <Tag value="New group" severity="success" />}
                        {selected && !readOnly && (
                            <Button label="Close group" className="p-button-text p-button-danger p-1" onClick={() => confirmDialog({
                                message: `Close ${selected.code} at the official date? It stays in the list, the swap and the contracts do not change.`,
                                header: 'Close hedge group', icon: 'pi pi-exclamation-triangle', acceptClassName: 'p-button-danger', accept: close,
                            })} />
                        )}
                    </div>
                    {error && <Message severity="error" text={error} className="w-full mb-2" />}
                    <FormTabs active={tab} onChange={setTab} tabs={[
                        { key: 'group', header: 'Group', content: terms },
                        { key: 'results', header: 'Hedge', disabled: !result, content: result && <HedgeGroupResults result={result} /> },
                    ]} />
                </SplitterPanel>
                <SplitterPanel size={30} minSize={15} className="p-2 flex flex-column overflow-hidden">
                    <DataTable value={groups} dataKey="hedgeGroupId" selectionMode="single" selection={selected}
                        onSelectionChange={(e) => show((e.value as HedgeGroupDto | null) ?? null)}
                        rowClassName={(g: HedgeGroupDto) => ({ 'font-italic opacity-60': !!g.endDate })}
                        stripedRows showGridlines className="p-datatable-sm shadow-2 w-full" scrollable scrollHeight="flex" emptyMessage="No hedge groups">
                        <Column field="code" header="Code" sortable />
                        <Column field="description" header="Description" sortable />
                        <Column field="swapCode" header="Swap" sortable />
                        <Column header="Contracts" body={(g: HedgeGroupDto) => g.items.map((i) => `${i.code}${i.share === 100 ? '' : ` (${pct(i.share, 2)})`}`).join(', ')} />
                        <Column header="Start" body={(g: HedgeGroupDto) => fmtDate(g.startDate)} />
                        <Column header="End" body={(g: HedgeGroupDto) => (g.endDate ? fmtDate(g.endDate) : 'Active')} />
                    </DataTable>
                </SplitterPanel>
            </Splitter>
        </div>
    );
};

export default HedgeGroupsView;
