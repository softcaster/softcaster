import { useEffect, useState } from 'react';
import { isAxiosError } from 'axios';
import { Calendar } from 'primereact/calendar';
import { InputNumber } from 'primereact/inputnumber';
import { InputText } from 'primereact/inputtext';
import { DataTable } from 'primereact/datatable';
import { Column } from 'primereact/column';
import { Message } from 'primereact/message';
import { InstrumentField, YCurveField } from '../fragments/FormFields';
import { useActions } from '../../context/ActionContext';
import { useSystemDate } from '../../context/SystemDateContext';
import { fetchBondFutureMasterDataDto, fetchXRBMasterDataDto2, fetchYieldCurveDto } from '../services/services';
import {
    calculateBasisTrade,
    type BasisTradeRequest, type BasisTradeResponse, type BasisTradeScenario,
    type GenericMasterDataDto, type YieldCurveDto
} from '../services/dto';

/*
 * Basis trade su bond future: acquisto del titolo finanziato al repo, vendita dei
 * future in copertura DV01, eventuale roll sulla scadenza successiva, P&L all'uscita
 * per scenari di rendimento (shift parallelo) e di spread del titolo sul paniere.
 */

const DEFAULT_REQUEST: BasisTradeRequest = {
    futureIsin: '',
    bondIsin: '',
    nominal: 10_000_000,
    repoRate: 0.02,
    repoCurve: '',
    rollFutureIsin: ''
};

// "-20, -10, 0" -> [-20, -10, 0]
const parseList = (text: string): number[] | undefined => {
    const values = text.split(/[;\s]+|,(?=\s*-?\d)/)
        .map(s => s.trim().replace(',', '.'))
        .filter(s => s !== '')
        .map(Number)
        .filter(n => !Number.isNaN(n));
    return values.length > 0 ? values : undefined;
};

const fmt = (v: number | undefined | null, digits = 2) =>
    v == null ? '' : v.toLocaleString('en-US', { minimumFractionDigits: digits, maximumFractionDigits: digits });

const pnlBody = (field: keyof BasisTradeScenario) => (row: BasisTradeScenario) => {
    const v = row[field] as number | undefined;
    if (v == null) return '';
    return <span className={v < 0 ? 'text-red-600' : undefined}>{fmt(v, 0)}</span>;
};

const OutputField = ({ label, value }: { label: string; value: string }) => (
    <div className="col-12 md:col-3">
        <label className="block mb-2 font-bold text-sm">{label}</label>
        <InputText value={value} readOnly disabled className="w-full text-right" />
    </div>
);

const BasisTradeView = () => {
    const { setAction, showToast } = useActions();
    const { businessDate } = useSystemDate();

    const [futures, setFutures] = useState<GenericMasterDataDto[]>([]);
    const [bonds, setBonds] = useState<GenericMasterDataDto[]>([]);
    const [curves, setCurves] = useState<YieldCurveDto[]>([]);
    const [request, setRequest] = useState<BasisTradeRequest>(DEFAULT_REQUEST);
    const [yieldShifts, setYieldShifts] = useState('-20 -10 0 10 20');
    const [spreadShifts, setSpreadShifts] = useState('-2 0 2');
    const [result, setResult] = useState<BasisTradeResponse>({});

    useEffect(() => {
        Promise.all([fetchBondFutureMasterDataDto(), fetchXRBMasterDataDto2(), fetchYieldCurveDto()])
            .then(([f, b, c]) => { setFutures(f); setBonds(b); setCurves(c); })
            .catch(err => console.error(err));
    }, []);

    // data di ingresso: quella scelta, altrimenti la data ufficiale di sistema
    const systemDate = businessDate ? new Date(`${businessDate}T00:00:00`) : undefined;
    const entryDate = request.entryDate ?? systemDate;

    const update = <K extends keyof BasisTradeRequest>(field: K, value: BasisTradeRequest[K]) =>
        setRequest(r => ({ ...r, [field]: value }));

    useEffect(() => {
        const handleCalculate = async () => {
            if (!request.futureIsin || !request.bondIsin) return;
            try {
                const data = await calculateBasisTrade({
                    ...request,
                    entryDate,
                    yieldShiftsBp: parseList(yieldShifts),
                    spreadShiftsBp: parseList(spreadShifts)
                });
                setResult(data);
                showToast({ severity: 'success', summary: 'Basis trade', detail: `Calculated for ${request.bondIsin}`, life: 3000 });
            } catch (err: unknown) {
                const detail = isAxiosError(err) ? (err.response?.data?.Error ?? err.message) : String(err);
                showToast({ severity: 'error', summary: 'Basis trade', detail, life: 6000 });
            }
        };
        setAction({
            calculate: handleCalculate,
            new: () => { setRequest(DEFAULT_REQUEST); setResult({}); }
        });
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [request, yieldShifts, spreadShifts, businessDate]);

    const hasRoll = !!request.rollFutureIsin;
    const hasRepoCurve = !!request.repoCurve;
    const scenarios = result.scenarios ?? [];
    const rollUsed = scenarios.some(s => s.rollFuturePnl != null);

    return (
        <div className="flex flex-column h-full bg-white overflow-auto">
            <div className="surface-ground p-3 border-bottom-1 surface-border">
                <h4 className="mt-0 mb-2">Basis trade: long bond, short futures</h4>
                <div className="grid p-fluid align-items-end">
                    <InstrumentField label="Bond" value={bonds.find(b => b.code === request.bondIsin) ?? null}
                        options={bonds} onChange={(v) => update('bondIsin', v ? v.code : '')} />
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Nominal</label>
                        <InputNumber value={request.nominal ?? null} onValueChange={(e) => update('nominal', e.value ?? undefined)}
                            mode="decimal" maxFractionDigits={0} inputStyle={{ textAlign: 'right' }} />
                    </div>
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Bond clean price (empty = quote)</label>
                        <InputNumber value={request.bondPrice ?? null} onValueChange={(e) => update('bondPrice', e.value ?? undefined)}
                            mode="decimal" minFractionDigits={2} maxFractionDigits={5} inputStyle={{ textAlign: 'right' }} />
                    </div>
                    <div className="col-12 md:col-3" />

                    <InstrumentField label="Hedge future" value={futures.find(f => f.code === request.futureIsin) ?? null}
                        options={futures} onChange={(v) => update('futureIsin', v ? v.code : '')} />
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Future price (empty = quote)</label>
                        <InputNumber value={request.futurePrice ?? null} onValueChange={(e) => update('futurePrice', e.value ?? undefined)}
                            mode="decimal" minFractionDigits={2} maxFractionDigits={5} inputStyle={{ textAlign: 'right' }} />
                    </div>
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Entry date</label>
                        <Calendar value={entryDate ?? null} onChange={(e) => update('entryDate', e.value as Date)}
                            showIcon dateFormat="dd/mm/yy" />
                    </div>
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Exit date</label>
                        <Calendar value={request.exitDate ?? null} onChange={(e) => update('exitDate', e.value as Date)}
                            showIcon dateFormat="dd/mm/yy" />
                    </div>

                    <YCurveField label="Repo curve" value={curves.find(c => c.code === request.repoCurve) ?? null}
                        options={curves} onChange={(v) => update('repoCurve', v ? v.code : '')} showClear />
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Repo rate % (without curve)</label>
                        <InputNumber value={request.repoRate != null ? request.repoRate * 100 : null}
                            onValueChange={(e) => update('repoRate', e.value != null ? e.value / 100 : undefined)}
                            disabled={hasRepoCurve} mode="decimal" minFractionDigits={3} maxFractionDigits={5}
                            inputStyle={{ textAlign: 'right' }} />
                    </div>
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Yield shifts bp (at exit)</label>
                        <InputText value={yieldShifts} onChange={(e) => setYieldShifts(e.target.value)} />
                    </div>
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Bond spread shifts bp (at exit)</label>
                        <InputText value={spreadShifts} onChange={(e) => setSpreadShifts(e.target.value)} />
                    </div>

                    <InstrumentField label="Roll to future (optional)" value={futures.find(f => f.code === request.rollFutureIsin) ?? null}
                        options={futures} onChange={(v) => update('rollFutureIsin', v ? v.code : '')} />
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Roll date</label>
                        <Calendar value={request.rollDate ?? null} onChange={(e) => update('rollDate', e.value as Date)}
                            disabled={!hasRoll} showIcon dateFormat="dd/mm/yy" />
                    </div>
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Roll future rich/cheap (price)</label>
                        <InputNumber value={request.rollFutureRichness ?? null}
                            onValueChange={(e) => update('rollFutureRichness', e.value ?? undefined)}
                            disabled={!hasRoll} mode="decimal" minFractionDigits={2} maxFractionDigits={5}
                            inputStyle={{ textAlign: 'right' }} />
                    </div>
                    <div className="col-12 md:col-3">
                        {hasRoll && (
                            <button type="button" className="p-link text-sm"
                                onClick={() => { update('rollFutureIsin', ''); update('rollDate', undefined); }}>
                                Remove roll
                            </button>
                        )}
                    </div>

                    {/* costi: i prezzi sono mid, ogni compravendita paga meta' spread */}
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Bond bid/ask (price)</label>
                        <InputNumber value={request.bondBidAsk ?? null} onValueChange={(e) => update('bondBidAsk', e.value ?? undefined)}
                            mode="decimal" minFractionDigits={2} maxFractionDigits={4} min={0} inputStyle={{ textAlign: 'right' }} />
                    </div>
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Future bid/ask (price)</label>
                        <InputNumber value={request.futureBidAsk ?? null} onValueChange={(e) => update('futureBidAsk', e.value ?? undefined)}
                            mode="decimal" minFractionDigits={2} maxFractionDigits={4} min={0} inputStyle={{ textAlign: 'right' }} />
                    </div>
                    <div className="col-12 md:col-3">
                        <label className="block mb-2 font-bold text-sm">Fee per contract per side</label>
                        <InputNumber value={request.feePerContract ?? null} onValueChange={(e) => update('feePerContract', e.value ?? undefined)}
                            mode="decimal" minFractionDigits={2} maxFractionDigits={2} min={0} inputStyle={{ textAlign: 'right' }} />
                    </div>
                </div>
            </div>

            {result.contracts != null && (
                <div className="p-3">
                    {/* prezzi di quotazione usati all'ingresso di un giorno diverso dalla data di ingresso */}
                    {(result.quoteWarnings ?? []).length > 0 && (
                        <Message severity="warn" className="w-full justify-content-start mb-3"
                            text={'Prices not of the entry date: ' + result.quoteWarnings!.join('; ')} />
                    )}
                    <div className="grid p-fluid">
                        <OutputField label="Settlement entry / exit" value={`${result.entrySettlement} / ${result.exitSettlement}`} />
                        <OutputField label="Bond price / yield % (semi-annual)"
                            value={`${fmt(result.bondEntryPrice, 3)} / ${fmt((result.bondEntryYield ?? 0) * 100, 4)}`} />
                        <OutputField label="Bond DV01 (per 100)" value={fmt(result.bondDv01, 5)} />
                        <OutputField label="Term repo % (entry to exit)" value={fmt((result.termRepoRate ?? 0) * 100, 4)} />
                        <OutputField label="Future price / theoretical"
                            value={`${fmt(result.futureEntryPrice, 3)} / ${fmt(result.futureTheoreticalPrice, 3)}`} />
                        <OutputField label="CTD / net basis" value={`${result.ctdIsin} / ${fmt(result.ctdNetBasis, 4)}`} />
                        <OutputField label="CTD implied repo %"
                            value={result.ctdImpliedRepo != null ? fmt(result.ctdImpliedRepo * 100, 4) : ''} />
                        <OutputField label={`Contracts sold (${fmt(result.contractValue, 0)} each)`} value={fmt(result.contracts, 0)} />
                        {result.rollFutureIsin && (
                            <>
                                <OutputField label="Roll settlement" value={result.rollSettlement ?? ''} />
                                <OutputField label="Roll future" value={result.rollFutureIsin} />
                                <OutputField label="Roll contracts sold" value={fmt(result.rollContracts, 0)} />
                                <div className="col-12 md:col-3" />
                            </>
                        )}
                        {result.expectedPnlFromNetBasis != null && (
                            <OutputField label="Expected P&L from net basis" value={fmt(result.expectedPnlFromNetBasis, 0)} />
                        )}
                        <OutputField label="Costs: bond / future / fees"
                            value={`${fmt(result.bondTradingCost, 0)} / ${fmt(result.futureTradingCost, 0)} / ${fmt(result.feeCost, 0)}`} />
                        <OutputField label="Total costs" value={fmt(result.totalCosts, 0)} />
                    </div>

                    <DataTable value={scenarios} size="small" stripedRows className="mt-3">
                        <Column field="spreadShiftBp" header="Spread bp" />
                        <Column field="yieldShiftBp" header="Yield bp" />
                        <Column header="Bond exit" body={(r: BasisTradeScenario) => fmt(r.bondExitPrice, 3)} />
                        <Column header={rollUsed ? 'Roll future exit' : 'Future exit'}
                            body={(r: BasisTradeScenario) => fmt(rollUsed ? r.rollFutureExitPrice : r.futureExitPrice, 3)} />
                        <Column field="exitCtdIsin" header="CTD at exit" />
                        <Column header="Bond price P&L" body={pnlBody('bondPricePnl')} />
                        <Column header="Coupon + accrual" body={pnlBody('couponIncome')} />
                        <Column header="Repo cost" body={pnlBody('financingCost')} />
                        <Column header="Future P&L" body={pnlBody('futurePnl')} />
                        {rollUsed && <Column header="Roll future P&L" body={pnlBody('rollFuturePnl')} />}
                        <Column header="Gross P&L" body={pnlBody('totalPnl')} />
                        <Column header="Costs" body={pnlBody('costs')} />
                        <Column header="Net P&L" body={pnlBody('netPnl')} className="font-bold" />
                    </DataTable>
                    <p className="text-sm text-600 mt-2">
                        Yields stay at entry levels until exit (roll included); shifts and spread apply at exit.
                        The future's quoted rich/cheap at entry fades linearly to delivery. Prices are taken as mid:
                        each trade pays half the bid/ask; fees are charged per contract on every open and close.
                        Margin funding is ignored.
                    </p>
                </div>
            )}
        </div>
    );
};

export default BasisTradeView;
