import { useEffect, useState } from 'react';
import { Message } from 'primereact/message';
import { errorMessage } from '../api/client';
import { priceAccumulator, priceIrs, priceLoan, priceOtcOption } from '../api/services';
import type { AccumulatorPricingResponse, IrsPricingResponse, LoanPricingResponse, OptionPricingResponse } from '../api/types';
import { useActions } from '../context/ActionContext';
import { AccumulatorResults } from '../fragments/AccumulatorResults';
import { AccumulatorFormTabs } from '../fragments/AccumulatorTermsForm';
import { IrsResults } from '../fragments/IrsResults';
import { IrsFormTabs } from '../fragments/IrsTermsForm';
import { LoanResults } from '../fragments/LoanResults';
import { LoanFormTabs } from '../fragments/LoanTermsForm';
import { OtcOptionFormTabs, OtcOptionResults } from '../fragments/OtcOptionTermsForm';
import { accumulatorRequest, newAccumulatorForm } from '../model/accumulatorForm';
import { irsRequest, newIrsForm } from '../model/irsForm';
import { loanRequest, newLoanForm } from '../model/loanForm';
import { newOtcOptionForm, otcOptionRequest, type OtcOptionAssetClass } from '../model/otcOptionForm';

const pageStyle = { height: 'calc(100vh - 45px)', padding: '1rem', boxSizing: 'border-box' as const };

/**
 * Pricing dei mutui: simulazione del piano e valutazione dei termini, senza
 * registrare. Toolbar: Nuovo, Calcola.
 */
export const LoanPricingView = () => {
    const { setAction } = useActions();
    const [form, setForm] = useState(() => newLoanForm());
    const [result, setResult] = useState<LoanPricingResponse | null>(null);
    const [error, setError] = useState<string | null>(null);
    const [tab, setTab] = useState('terms');

    const calculate = async () => {
        setError(null);
        try {
            setResult(await priceLoan(loanRequest(form)));
            setTab('results');
        } catch (e) {
            setError(errorMessage(e));
        }
    };

    const reset = () => {
        setForm(newLoanForm());
        setResult(null);
        setError(null);
        setTab('terms');
    };

    useEffect(() => {
        setAction({ new: reset, calculate });
        // le azioni della toolbar si aggiornano con lo stato del form
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [form]);

    // eslint-disable-next-line react-hooks/exhaustive-deps
    useEffect(() => () => setAction({}), []);

    return (
        <div style={pageStyle} className="overflow-auto">
            <div className="font-semibold mb-2">Pricing · Loans</div>
            {error && <Message severity="error" text={error} className="w-full mb-2" />}
            <LoanFormTabs value={form} onChange={setForm} tab={tab} onTabChange={setTab}
                results={result ? <LoanResults result={result} /> : undefined} />
        </div>
    );
};

/** Pricing degli interest rate swap, senza registrare. Toolbar: Nuovo, Calcola. */
export const IrsPricingView = () => {
    const { setAction } = useActions();
    const [form, setForm] = useState(() => newIrsForm());
    const [result, setResult] = useState<IrsPricingResponse | null>(null);
    const [error, setError] = useState<string | null>(null);
    const [tab, setTab] = useState('terms');

    const calculate = async () => {
        setError(null);
        try {
            setResult(await priceIrs(irsRequest(form)));
            setTab('results');
        } catch (e) {
            setError(errorMessage(e));
        }
    };

    const reset = () => {
        setForm(newIrsForm());
        setResult(null);
        setError(null);
        setTab('terms');
    };

    useEffect(() => {
        setAction({ new: reset, calculate });
        // le azioni della toolbar si aggiornano con lo stato del form
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [form]);

    // eslint-disable-next-line react-hooks/exhaustive-deps
    useEffect(() => () => setAction({}), []);

    return (
        <div style={pageStyle} className="overflow-auto">
            <div className="font-semibold mb-2">Pricing · Interest Rate Swaps</div>
            {error && <Message severity="error" text={error} className="w-full mb-2" />}
            <IrsFormTabs value={form} onChange={setForm} tab={tab} onTabChange={setTab}
                results={result ? <IrsResults result={result} /> : undefined} />
        </div>
    );
};

const AccumulatorPricingView = ({ assetClass }: { assetClass: 'FXA' | 'CMA' }) => {
    const { setAction } = useActions();
    const [form, setForm] = useState(() => newAccumulatorForm(assetClass));
    const [result, setResult] = useState<AccumulatorPricingResponse | null>(null);
    const [error, setError] = useState<string | null>(null);
    const [tab, setTab] = useState('terms');

    const calculate = async () => {
        setError(null);
        try {
            setResult(await priceAccumulator(accumulatorRequest(form)));
            setTab('results');
        } catch (e) {
            setError(errorMessage(e));
        }
    };

    const reset = () => {
        setForm(newAccumulatorForm(assetClass));
        setResult(null);
        setError(null);
        setTab('terms');
    };

    useEffect(() => {
        setAction({ new: reset, calculate });
        // le azioni della toolbar si aggiornano con lo stato del form
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [form]);

    // eslint-disable-next-line react-hooks/exhaustive-deps
    useEffect(() => () => setAction({}), []);

    return (
        <div style={pageStyle} className="overflow-auto">
            <div className="font-semibold mb-2">Pricing · {assetClass === 'FXA' ? 'FX Accumulators' : 'Commodity Accumulators'}</div>
            {error && <Message severity="error" text={error} className="w-full mb-2" />}
            <AccumulatorFormTabs value={form} onChange={setForm} assetClass={assetClass} tab={tab} onTabChange={setTab}
                results={result ? <AccumulatorResults result={result} strike={form.strike} /> : undefined} />
        </div>
    );
};

export const FxAccumulatorPricingView = () => <AccumulatorPricingView assetClass="FXA" />;
export const CmdAccumulatorPricingView = () => <AccumulatorPricingView assetClass="CMA" />;

const OtcOptionPricingView = ({ assetClass }: { assetClass: OtcOptionAssetClass }) => {
    const { setAction } = useActions();
    const [form, setForm] = useState(() => newOtcOptionForm(assetClass));
    const [result, setResult] = useState<OptionPricingResponse | null>(null);
    const [error, setError] = useState<string | null>(null);
    const [tab, setTab] = useState('terms');

    const calculate = async () => {
        setError(null);
        try {
            setResult(await priceOtcOption(otcOptionRequest(form)));
            setTab('results');
        } catch (e) {
            setError(errorMessage(e));
        }
    };

    const reset = () => {
        setForm(newOtcOptionForm(assetClass));
        setResult(null);
        setError(null);
        setTab('terms');
    };

    useEffect(() => {
        setAction({ new: reset, calculate });
        // le azioni della toolbar si aggiornano con lo stato del form
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [form]);

    // eslint-disable-next-line react-hooks/exhaustive-deps
    useEffect(() => () => setAction({}), []);

    return (
        <div style={pageStyle} className="overflow-auto">
            <div className="font-semibold mb-2">Pricing · {assetClass === 'OFX' ? 'FX Options' : 'Commodity Options'}</div>
            {error && <Message severity="error" text={error} className="w-full mb-2" />}
            <OtcOptionFormTabs value={form} onChange={setForm} assetClass={assetClass} tab={tab} onTabChange={setTab}
                results={result ? <OtcOptionResults result={result} notional={form.notional} strike={form.strike} /> : undefined} />
        </div>
    );
};

export const FxOptionPricingView = () => <OtcOptionPricingView assetClass="OFX" />;
export const CmdOptionPricingView = () => <OtcOptionPricingView assetClass="OCM" />;
