// Search and brand filter for a list of flavours on the page, like the catalogue's but without the server.
import {debounce, el} from './core.js';

const normalize = text => (text ?? '').toLowerCase().replaceAll('ё', 'е');

/** The line in a flavour's name, as the catalogue sees it: "420 Classic Line" in "420 Classic Line Pomelo". */
const lineOf = tobacco => tobacco.name.match(/^(.*?\bLine)\b/)?.[1] ?? null;

/**
 * A search field (every word must occur in the name or the notes) and a brand or line choice
 * built from the flavours given to setTobaccos. onChange runs after every change.
 */
export function tobaccoFilter({onChange, label = 'Пошук смаків'}) {
    const search = el('input', {type: 'search', placeholder: 'Назва або нота: малина лід'});
    search.setAttribute('aria-label', label);
    const brand = el('select', {}, el('option', {value: ''}, 'Усі марки'));
    brand.setAttribute('aria-label', 'Марка');
    search.oninput = debounce(onChange, 150);
    brand.onchange = onChange;

    return {
        element: el('div', {className: 'toolbar tobacco-filter'}, search, brand),

        /** Fills the brand choice with the brands and lines of these flavours; a choice still there stays. */
        setTobaccos(tobaccos) {
            const brands = new Map();
            for (const tobacco of tobaccos) {
                if (!tobacco.brand) continue;
                const lines = brands.get(tobacco.brand) ?? new Set();
                const line = lineOf(tobacco);
                if (line) lines.add(line);
                brands.set(tobacco.brand, lines);
            }
            const selected = brand.value;
            const byName = (a, b) => a.localeCompare(b, 'uk');
            brand.replaceChildren(el('option', {value: ''}, 'Усі марки'),
                ...[...brands.keys()].sort(byName).flatMap(name => [
                    el('option', {value: JSON.stringify({brand: name})}, name),
                    ...[...brands.get(name)].sort(byName).map(line =>
                        el('option', {value: JSON.stringify({brand: name, line})}, '   ' + line)),
                ]));
            brand.value = [...brand.options].some(option => option.value === selected) ? selected : '';
        },

        matches(tobacco) {
            if (brand.value) {
                const chosen = JSON.parse(brand.value);
                if (tobacco.brand !== chosen.brand) return false;
                if (chosen.line && lineOf(tobacco) !== chosen.line) return false;
            }
            const text = normalize(tobacco.name + ' ' + (tobacco.notes ?? ''));
            return normalize(search.value).split(/\s+/).filter(Boolean).every(word => text.includes(word));
        },

        active: () => search.value.trim() !== '' || brand.value !== '',
    };
}
