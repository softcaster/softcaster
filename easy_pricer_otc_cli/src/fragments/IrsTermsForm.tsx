import { useEffect, useState, type ReactNode } from 'react';
import { Calendar } from 'primereact/calendar';
import { Dropdown } from 'primereact/dropdown';
import { InputText } from 'primereact/inputtext';
import { fetchCurrencies, fetchRefRateIndexes } from '../api/services';
import type { Option } from '../api/types';
import { CurveDropdown } from '../components/CurveDropdown';
import { Choice, Field, FormTabs, Grid, NumberInput, Section, type TabDef } from '../components/ui';
import { useEnums, type EnumOptions } from '../model/enums';
import type { IrsFormState, IrsLegForm } from '../model/irsForm';
import { RATE_TYPES } from '../model/options';

// il valore del form resta visibile anche se la lista non e' caricata
const withValue = (options: Option[], value: string): Option[] =>
    !value || options.some((o) => o.value === value) ? options : [{ label: value, value }, ...options];

const LegSection = ({ title, value, onChange, currency, indexes, enums, readOnly }: {
    title: string;
    value: IrsLegForm;
    onChange: (v: IrsLegForm) => void;
    currency: string;
    indexes: Option[];
    enums: EnumOptions;
    readOnly: boolean;
}) => {
    const set = <K extends keyof IrsLegForm>(key: K, v: IrsLegForm[K]) => onChange({ ...value, [key]: v });
    return (
        <Section title={title}>
            <Field label="Rate" col={3}>
                <Choice value={value.rateType} options={RATE_TYPES} disabled={readOnly} onChange={(v) => set('rateType', v)} />
            </Field>
            <Field label="Frequency" col={3} hint="For a floating leg also the index tenor">
                <Dropdown value={value.frequency} options={enums.loanFrequency} disabled={readOnly} onChange={(e) => set('frequency', e.value)} />
            </Field>
            <Field label="Daycount" col={3}>
                <Dropdown value={value.daycount} options={enums.daycountBasis} disabled={readOnly} onChange={(e) => set('daycount', e.value)} />
            </Field>
            <Field label="Payment dates" col={3}>
                <Dropdown value={value.rollConvention} options={enums.rollConvention} disabled={readOnly} onChange={(e) => set('rollConvention', e.value)} />
            </Field>
            {value.rateType === 'FIXED' ? (
                <Field label="Fixed rate %" col={3}>
                    <NumberInput value={value.ratePct} disabled={readOnly} onChange={(v) => set('ratePct', v)} digits={4} maxDigits={6} />
                </Field>
            ) : (
                <>
                    <Field label="Index" col={3} hint="The tenor is the leg frequency. Empty = fixings entered by hand only">
                        <Dropdown value={value.indexCode || null} options={withValue(indexes, value.indexCode)} disabled={readOnly} showClear
                            placeholder="No index" onChange={(e) => set('indexCode', e.value ?? '')} />
                    </Field>
                    <Field label="Spread (bp)" col={2}>
                        <NumberInput value={value.spreadBp} disabled={readOnly} onChange={(v) => set('spreadBp', v)} digits={2} maxDigits={4} />
                    </Field>
                    <Field label="Fixing lag" col={2} hint="Business days before the start of the period">
                        <NumberInput value={value.fixingLagDays} disabled={readOnly} onChange={(v) => set('fixingLagDays', v)} digits={0} min={0} />
                    </Field>
                    <Field label="Projection curve" col={3} hint="Empty = curve configured for the currency">
                        <CurveDropdown value={value.projectionCurve} currency={currency} placeholder="Configured curve" disabled={readOnly}
                            onChange={(code) => set('projectionCurve', code)} />
                    </Field>
                    <Field label="Current fixing %" col={2}
                        hint="Index fixing of the current period, without spread: needed for a swap already started when the fixing is not in the market quotes">
                        <NumberInput value={value.currentFixingPct} disabled={readOnly} onChange={(v) => set('currentFixingPct', v)} digits={4} maxDigits={6} />
                    </Field>
                </>
            )}
        </Section>
    );
};

/**
 * Form a schede di un interest rate swap: termini e gambe, registrazione,
 * flussi salvati, valutazione e risultati. pricing = false toglie valutazione
 * e risultati (data entry dei trade: il pricing ha la sua pagina).
 */
export const IrsFormTabs = ({ value, onChange, readOnly = false, pricing = true, booking, cashFlows, results, tab, onTabChange }: {
    value: IrsFormState;
    onChange: (v: IrsFormState) => void;
    readOnly?: boolean;
    pricing?: boolean;
    booking?: ReactNode;
    /** flussi salvati, solo per uno swap registrato */
    cashFlows?: ReactNode;
    results?: ReactNode;
    tab: string;
    onTabChange: (key: string) => void;
}) => {
    const set = <K extends keyof IrsFormState>(key: K, v: IrsFormState[K]) => onChange({ ...value, [key]: v });
    const enums = useEnums('loanFrequency', 'daycountBasis', 'rollConvention');
    const [currencies, setCurrencies] = useState<Option[]>([]);
    const [indexes, setIndexes] = useState<Option[]>([]);

    useEffect(() => {
        fetchCurrencies()
            .then((list) => setCurrencies(list.map((c) => ({ label: c.isoCode, value: c.isoCode })).sort((a, b) => a.label.localeCompare(b.label))))
            .catch(() => setCurrencies([]));
        fetchRefRateIndexes()
            // un solo EURIBOR in lista: la scadenza e' la frequenza della gamba
            .then((list) => setIndexes([...new Set(list.map((i) => i.code))].map((code) => ({ label: code, value: code }))))
            .catch(() => setIndexes([]));
    }, []);

    const terms = (
        <>
            <Grid>
                <Field label="Notional" col={3}>
                    <NumberInput value={value.notional} disabled={readOnly} onChange={(v) => set('notional', v)} />
                </Field>
                <Field label="Currency" col={2}>
                    <Dropdown value={value.currency} options={withValue(currencies, value.currency)} disabled={readOnly} filter
                        onChange={(e) => set('currency', e.value)} />
                </Field>
                <Field label="Start" col={2} hint="Empty = trade date + 2 business days">
                    <Calendar value={value.startDate} disabled={readOnly} onChange={(e) => set('startDate', e.value ?? null)} dateFormat="dd/mm/yy" showIcon showButtonBar />
                </Field>
                <Field label="Tenor (years)" col={2} hint="Used when the maturity is empty">
                    <NumberInput value={value.tenorYears} disabled={readOnly || !!value.maturityDate} onChange={(v) => set('tenorYears', v)} digits={0} min={1} />
                </Field>
                <Field label="Maturity" col={3} hint="Empty = start + tenor; the swap must last a whole number of periods">
                    <Calendar value={value.maturityDate} disabled={readOnly} onChange={(e) => set('maturityDate', e.value ?? null)} dateFormat="dd/mm/yy" showIcon showButtonBar />
                </Field>
                <Field label="Description" col={12} hint="Empty = generated from the terms">
                    <InputText value={value.description} disabled={readOnly} onChange={(e) => set('description', e.target.value)} />
                </Field>
            </Grid>
            <LegSection title="Leg 1 (paid by the buyer)" value={value.leg1} onChange={(v) => set('leg1', v)} currency={value.currency}
                indexes={indexes} enums={enums} readOnly={readOnly} />
            <LegSection title="Leg 2 (received by the buyer)" value={value.leg2} onChange={(v) => set('leg2', v)} currency={value.currency}
                indexes={indexes} enums={enums} readOnly={readOnly} />
        </>
    );

    const bookingTab = (
        <>
            {booking}
            <Section title="Upfront">
                <Field label="Upfront amount" col={3} hint="Paid by the buyer to the seller; negative = received by the buyer">
                    <NumberInput value={value.upfront} disabled={readOnly} onChange={(v) => set('upfront', v)} />
                </Field>
            </Section>
        </>
    );

    const valuation = (
        <Grid>
            <Field label="Date" col={3} hint="Empty = official date">
                <Calendar value={value.valuationDate} onChange={(e) => set('valuationDate', e.value ?? null)} dateFormat="dd/mm/yy" showIcon showButtonBar />
            </Field>
            <Field label="Discount curve" col={3} hint="Empty = curve configured for the currency">
                <CurveDropdown value={value.discountCurve} currency={value.currency} placeholder="Configured curve"
                    onChange={(code) => set('discountCurve', code)} />
            </Field>
        </Grid>
    );

    const tabs: TabDef[] = [
        { key: 'terms', header: 'Terms', icon: 'pi pi-file-edit', content: terms },
        ...(booking ? [{ key: 'booking', header: 'Booking', icon: 'pi pi-book', content: bookingTab }] : []),
        ...(cashFlows ? [{ key: 'cashflows', header: 'Cash flows', icon: 'pi pi-list', content: cashFlows }] : []),
        ...(pricing ? [
            { key: 'valuation', header: 'Valuation', icon: 'pi pi-sliders-h', content: valuation },
            { key: 'results', header: 'Results', icon: 'pi pi-chart-bar', content: results, disabled: !results },
        ] : []),
    ];

    return <FormTabs tabs={tabs} active={tab} onChange={onTabChange} />;
};
