import { useEffect, useState } from 'react';
import { Dropdown } from 'primereact/dropdown';
import { fetchRefRateIndexes } from '../api/services';
import type { Option } from '../api/types';

/**
 * Indice di un tasso variabile, scelto per codice e scadenza: lo stesso codice
 * (EURIBOR) puo' averne piu' di una. Obbligatorio: la durata del tasso e' la sua.
 */
export const IndexDropdown = ({ code, months, disabled, onChange }: {
    code: string;
    months: number | null;
    disabled?: boolean;
    onChange: (code: string, months: number) => void;
}) => {
    const [indexes, setIndexes] = useState<Option[]>([]);

    useEffect(() => {
        // solo scadenze in mesi: overnight e settimanali non sono gestiti
        fetchRefRateIndexes()
            .then((list) => setIndexes(list.filter((i) => /^\d+M$/.test(i.tenor ?? ''))
                .map((i) => ({ label: i.description ?? `${i.code} ${i.tenor}`, value: `${i.code} ${i.tenor}` }))))
            .catch(() => setIndexes([]));
    }, []);

    // l'indice del form resta visibile anche se la lista non e' caricata
    const current = code ? `${code} ${months ?? '?'}M` : '';
    const options = !current || indexes.some((o) => o.value === current) ? indexes : [{ label: current, value: current }, ...indexes];
    const select = (key: string) => {
        const m = /^(.*) (\d+)M$/.exec(key);
        if (m) onChange(m[1], Number(m[2]));
    };

    return (
        <Dropdown value={current || null} options={options} disabled={disabled} placeholder="Select an index"
            onChange={(e) => select(e.value)} />
    );
};
