import { useCallback, useEffect, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { Message } from 'primereact/message';
import { Splitter, SplitterPanel } from 'primereact/splitter';
import { Tag } from 'primereact/tag';
import { errorMessage } from '../api/client';
import { amendIrs, bookIrs, cancelTxn, fetchIrsCashFlows, fetchSwaps, fetchTxns } from '../api/services';
import type { FinancialTxnDto, HedgeProposal, IrsCashFlow, IrsDto } from '../api/types';
import { RegistrationPanel, type Registration } from '../components/RegistrationPanel';
import { TxnTable } from '../components/TxnTable';
import { useActions } from '../context/ActionContext';
import { IrsCashFlows } from '../fragments/IrsResults';
import { IrsFormTabs } from '../fragments/IrsTermsForm';
import { irsFormFromDto, irsFormFromRequest, irsRequest, newIrsForm } from '../model/irsForm';
import { isEditableTxn, registrationFromTxn } from '../model/txn';

const NEW_REGISTRATION: Registration = { side: 'BUY', counterpartyId: null, positionMdId: null, tradeDate: null };

/**
 * Deal capture degli interest rate swap: in alto il contratto, in basso le
 * transazioni registrate. Toolbar e comportamento come LoanTradeView.
 */
const IrsTradeView = () => {
    const { setAction, showToast } = useActions();
    const proposal = (useLocation().state as { proposal?: HedgeProposal } | null)?.proposal;
    const navigate = useNavigate();
    const [form, setForm] = useState(() => (proposal ? irsFormFromRequest(proposal.swap) : newIrsForm()));
    // cosa controllare dei termini proposti da Hedge Groups, finche' il contratto e' nuovo
    const [notes, setNotes] = useState(proposal?.notes ?? []);
    const [registration, setRegistration] = useState<Registration>(NEW_REGISTRATION);
    const [swaps, setSwaps] = useState<IrsDto[]>([]);
    const [txns, setTxns] = useState<FinancialTxnDto[]>([]);
    const [selectedTxn, setSelectedTxn] = useState<FinancialTxnDto | null>(null);
    const [error, setError] = useState<string | null>(null);
    const [tab, setTab] = useState('terms');
    // flussi salvati dello swap selezionato, con il codice a cui si riferiscono
    const [cashFlows, setCashFlows] = useState<{ code: string; items: IrsCashFlow[] } | null>(null);

    // anagrafica collegata alla transazione selezionata
    const selected = selectedTxn ? swaps.find((s) => s.code === selectedTxn.masterDataCode) ?? null : null;
    const selectedCode = selected?.code;
    // contratto nuovo, oppure transazione PENDING / EXECUTED
    const editable = !selectedTxn || isEditableTxn(selectedTxn);

    useEffect(() => {
        if (!selectedCode) {
            return;
        }
        let active = true;
        fetchIrsCashFlows(selectedCode)
            .then((items) => active && setCashFlows({ code: selectedCode, items }))
            .catch((e) => active && setError(errorMessage(e)));
        return () => {
            active = false;
        };
    }, [selectedCode]);

    const load = useCallback(async () => {
        const [allSwaps, allTxns] = await Promise.all([fetchSwaps(), fetchTxns('IRS')]);
        setSwaps(allSwaps);
        setTxns(allTxns);
    }, []);

    const refresh = useCallback(async () => {
        try {
            await load();
        } catch (e) {
            setError(errorMessage(e));
        }
    }, [load]);

    useEffect(() => {
        if (proposal) {
            // usata: ricaricando la pagina il form riparte vuoto
            navigate('.', { replace: true, state: null });
        }
    }, [proposal, navigate]);

    useEffect(() => {
        // caricamento iniziale di anagrafiche e transazioni dal server
        // eslint-disable-next-line react-hooks/set-state-in-effect
        refresh();
    }, [refresh]);

    const newDeal = () => {
        setSelectedTxn(null);
        setForm(newIrsForm());
        setRegistration(NEW_REGISTRATION);
        setCashFlows(null);
        setNotes([]);
        setError(null);
        setTab('terms');
    };

    const save = async () => {
        setError(null);
        try {
            if (selectedTxn) {
                const response = await amendIrs(selectedTxn.financialTxnId, irsRequest(form, registration));
                showToast({
                    severity: 'success', summary: selectedTxn.txnStatusId === 1 ? 'Trade updated' : 'Trade amended (To Amend)',
                    detail: response.swap.code,
                });
            } else {
                const response = await bookIrs(irsRequest(form, registration));
                showToast({ severity: 'success', summary: 'Swap booked', detail: response.swap.code });
            }
            await load();
            newDeal();
        } catch (e) {
            setError(errorMessage(e));
        }
    };

    const del = async () => {
        if (!selectedTxn) {
            return;
        }
        setError(null);
        try {
            await cancelTxn(selectedTxn.financialTxnId);
            showToast({ severity: 'success', summary: 'Trade deleted (To Cancel)', detail: selectedTxn.masterDataCode ?? '' });
            await load();
            newDeal();
        } catch (e) {
            setError(errorMessage(e));
        }
    };

    const select = (txn: FinancialTxnDto | null) => {
        if (!txn) {
            newDeal();
            return;
        }
        setSelectedTxn(txn);
        setNotes([]);
        setRegistration(registrationFromTxn(txn));
        const dto = swaps.find((s) => s.code === txn.masterDataCode);
        if (dto) {
            setForm((f) => irsFormFromDto(dto, txn.price, f));
            setError(null);
        } else {
            setError(`Master data ${txn.masterDataCode ?? '?'} of trade ${txn.financialTxnId} not found`);
        }
    };

    const canSave = editable && registration.counterpartyId !== null && registration.positionMdId !== null;
    const canDelete = !!selectedTxn && editable;

    useEffect(() => {
        setAction({ new: newDeal, save: canSave ? save : undefined, del: canDelete ? del : undefined, refresh });
        // le azioni della toolbar si aggiornano con lo stato del form
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [form, registration, selectedTxn, swaps, canSave, canDelete]);

    // toolbar vuota quando si lascia la vista
    // eslint-disable-next-line react-hooks/exhaustive-deps
    useEffect(() => () => setAction({}), []);

    return (
        <div style={{ height: 'calc(100vh - 45px)', padding: '1rem', boxSizing: 'border-box' }} className="flex flex-column">
            <Splitter layout="vertical" style={{ height: '100%' }} className="border-none">
                <SplitterPanel size={65} minSize={25} className="block overflow-auto bg-white p-2">
                    <div className="flex align-items-center gap-2 mb-2">
                        <span className="font-semibold">Interest Rate Swaps</span>
                        {selectedTxn
                            ? <Tag value={`Trade ${String(selectedTxn.financialTxnId).padStart(5, '0')} · ${selectedTxn.masterDataCode ?? ''} · ${selectedTxn.txnStatusDescription ?? ''}`} severity="info" />
                            : <Tag value="New contract" severity="success" />}
                    </div>
                    {error && <Message severity="error" text={error} className="w-full mb-2" />}
                    {notes.length > 0 && (
                        <Message severity="info" className="w-full mb-2 justify-content-start" content={(
                            <div>
                                <div className="font-semibold">Swap proposed by Hedge Groups: check the terms, complete Booking and save</div>
                                {notes.map((n) => <div key={n}>{n}</div>)}
                            </div>
                        )} />
                    )}
                    <IrsFormTabs value={form} onChange={setForm} readOnly={!editable} pricing={false} tab={tab} onTabChange={setTab}
                        booking={<RegistrationPanel value={registration} onChange={setRegistration} readOnly={!editable}
                            sideHint="BUY = the bank pays leg 1 and receives leg 2" />}
                        cashFlows={selected && cashFlows?.code === selected.code ? <IrsCashFlows items={cashFlows.items} /> : undefined} />
                </SplitterPanel>
                <SplitterPanel size={35} minSize={15} className="p-2 flex flex-column overflow-hidden">
                    <TxnTable data={txns} selection={selectedTxn} onSelectionChange={select} emptyMessage="No swap trades" />
                </SplitterPanel>
            </Splitter>
        </div>
    );
};

export default IrsTradeView;
