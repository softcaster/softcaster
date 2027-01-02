import { useEffect, useState, type ReactNode } from 'react';
import { Calendar } from 'primereact/calendar';
import { Dropdown } from 'primereact/dropdown';
import { InputText } from 'primereact/inputtext';
import { fetchCurrencies, fetchIrsCurrentRates } from '../api/services';
import type { CurrentRate, Option } from '../api/types';
import { CurveDropdown } from '../components/CurveDropdown';
import { fmt } from '../components/format';
import { IndexDropdown } from '../components/IndexDropdown';
import { Choice, Field, FormTabs, Grid, NumberInput, Section, type TabDef } from '../components/ui';
import { useEnums, type EnumOptions } from '../model/enums';
import { irsRequest, type IrsFormState, type IrsLegForm } from '../model/irsForm';
import { RATE_TYPES } from '../model/options';
import { currentRateNote, useServerResult } from './currentRate';

// il valore del form resta visibile anche se la lista non e' caricata
const withValue = (options: Option[], value: string): Option[] =>
    !value || options.some((o) => o.value === value) ? options : [{ label: value, value }, ...options];

const LegSection = ({ title, value, onChange, currency, enums, readOnly, currentRate, currentRateError }: {
    title: string;
    value: IrsLegForm;
    onChange: (v: IrsLegForm) => void;
    currency: string;
    enums: EnumOptions;
    readOnly: boolean;
    /** tasso calcolato dal server quando quello della gamba variabile e' vuoto */
    currentRate?: CurrentRate | null;
    currentRateError?: string;
}) => {
    const set = <K extends keyof IrsLegForm>(key: K, v: IrsLegForm[K]) => onChange({ ...value, [key]: v });
    return (
        <Section title={title}>
            <Field label="Rate" col={3}>
                <Choice value={value.rateType} options={RATE_TYPES} disabled={readOnly}
                    onChange={(v) => onChange({ ...value, rateType: v, ratePct: null })} />
            </Field>
            <Field label="Frequency" col={3}>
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
                    <Field label="Current rate %" col={2}
                        hint="Index + spread of the current period. Empty = index fixing of that period + spread; later periods get their own fixing"
                        note={value.ratePct !== null ? undefined : value.indexCode ? currentRateNote(currentRate, currentRateError) : 'Choose the index'}>
                        <NumberInput value={value.ratePct} disabled={readOnly} onChange={(v) => set('ratePct', v)} digits={4} maxDigits={6}
                            placeholder={currentRate ? fmt(currentRate.annualRate, 4) : undefined} />
                    </Field>
                    <Field label="Index" col={3} hint="Required. Fixed once per period, whatever its tenor; independent of the leg frequency">
                        <IndexDropdown code={value.indexCode} months={value.indexMonths} disabled={readOnly}
                            onChange={(indexCode, indexMonths) => onChange({ ...value, indexCode, indexMonths })} />
                    </Field>
                    <Field label="Spread (bp)" col={2}>
                        <NumberInput value={value.spreadBp} disabled={readOnly} onChange={(v) => set('spreadBp', v)} digits={2} maxDigits={4} />
                    </Field>
                    <Field label="Fixing lag" col={1} hint="Business days before the start of the period">
                        <NumberInput value={value.fixingLagDays} disabled={readOnly} onChange={(v) => set('fixingLagDays', v)} digits={0} min={0} />
                    </Field>
                    <Field label="Projection curve" col={4} hint="Empty = curve configured for the currency">
                        <CurveDropdown value={value.projectionCurve} currency={currency} placeholder="Configured curve" disabled={readOnly}
                            onChange={(code) => set('projectionCurve', code)} />
                    </Field>
                </>
            )}
        </Section>
    );
};

const legOption = (leg: string, value: IrsLegForm): Option => ({
    label: `${leg === 'LEG_1' ? 'Leg 1' : 'Leg 2'} (${value.rateType === 'FIXED' ? 'fixed' : 'floating'})`, value: leg,
});

const amortizationNote = (value: IrsFormState): string | undefined => {
    if (value.amortization !== 'SAS' || !value.amortizationLeg) {
        return undefined;
    }
    return (value.amortizationLeg === 'LEG_1' ? value.leg1 : value.leg2).rateType === 'FIXED'
        ? 'Plan known from the start' : 'Plan recalculated at every index fixing';
};

// una gamba variabile senza tasso, con quello che serve per trovare il fixing
const needsCurrentRate = (value: IrsFormState): boolean => {
    const legs = [value.leg1, value.leg2].filter((l) => l.rateType === 'FLOATING');
    return legs.some((l) => l.ratePct === null) && legs.every((l) => l.indexCode && l.indexMonths)
        && !!value.notional && (!!value.maturityDate || !!value.tenorYears) && (value.amortization === 'IOL' || !!value.amortizationLeg);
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
    const amortizing = value.amortization !== 'IOL';
    const { data: currentRates, error: currentRateError } = useServerResult(needsCurrentRate(value) ? irsRequest(value) : null, fetchIrsCurrentRates);
    const enums = useEnums('amortizationSchedule', 'loanFrequency', 'daycountBasis', 'rollConvention');
    const [currencies, setCurrencies] = useState<Option[]>([]);

    useEffect(() => {
        fetchCurrencies()
            .then((list) => setCurrencies(list.map((c) => ({ label: c.isoCode, value: c.isoCode })).sort((a, b) => a.label.localeCompare(b.label))))
            .catch(() => setCurrencies([]));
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
                <Field label="Amortization" col={3} hint="Plan of the notional, as for a loan. The notional is never exchanged, it only sizes the interest. Bullet = constant">
                    <Dropdown value={value.amortization} options={enums.amortizationSchedule} disabled={readOnly} onChange={(e) => set('amortization', e.value)} />
                </Field>
                {amortizing && (
                    <>
                        <Field label="Amortization based on" col={5}
                            hint="Leg that gives the payment dates and, for a French plan, the rate of the plan. The other leg follows the same notional"
                            note={amortizationNote(value)}>
                            <Dropdown value={value.amortizationLeg || null} disabled={readOnly} placeholder="Choose the leg"
                                options={[legOption('LEG_1', value.leg1), legOption('LEG_2', value.leg2)]} onChange={(e) => set('amortizationLeg', e.value)} />
                        </Field>
                        <Field label="Pre-amortization" col={2} hint="Initial periods at constant notional">
                            <NumberInput value={value.preAmortizationPeriods} disabled={readOnly} onChange={(v) => set('preAmortizationPeriods', v ?? 0)}
                                digits={0} grouping={false} min={0} />
                        </Field>
                    </>
                )}
                <Field label="Description" col={12} hint="Empty = generated from the terms">
                    <InputText value={value.description} disabled={readOnly} onChange={(e) => set('description', e.target.value)} />
                </Field>
            </Grid>
            <LegSection title="Leg 1 (paid by the buyer)" currentRate={currentRates?.leg1} currentRateError={currentRateError} value={value.leg1} onChange={(v) => set('leg1', v)} currency={value.currency}
                enums={enums} readOnly={readOnly} />
            <LegSection title="Leg 2 (received by the buyer)" currentRate={currentRates?.leg2} currentRateError={currentRateError} value={value.leg2} onChange={(v) => set('leg2', v)} currency={value.currency}
                enums={enums} readOnly={readOnly} />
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
