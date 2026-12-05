// The mix editor: a dialog for making a mix by hand, changing a saved one or tweaking a copy.
import {$, api, debounce, el} from './core.js';

const dialog = $('#editor');
const form = $('#editor-form');

let parts = []; // [{tobacco, percent}] in the order they were added
let onSave = null; // async parts => void; throws to keep the dialog open with the message
let finish = null; // resolves the promise of openEditor
let changed = false;
let results = [];
let searchRun = 0;

const total = () => parts.reduce((sum, part) => sum + (Number(part.percent) || 0), 0);

/** What is wrong with the mix, or '' when it can be saved. */
function problem() {
    if (parts.length < 2) return 'У міксі має бути хоча б два смаки.';
    if (parts.some(part => !Number.isInteger(part.percent) || part.percent <= 0)) return 'У кожного смаку частка має бути більше 0%.';
    const sum = total();
    if (sum !== 100) return sum < 100 ? `Бракує ${100 - sum}% до 100%.` : `Зайві ${sum - 100}%: разом має бути 100%.`;
    return '';
}

function renderSum() {
    const issue = parts.length < 2 ? '' : problem();
    $('#editor-sum').textContent = parts.length ? `Разом ${total()}%` + (issue ? `. ${issue}` : parts.length > 1 ? ' ✓' : '') : '';
    $('#editor-sum').classList.toggle('off', issue !== '');
    $('#editor-even').hidden = parts.length < 2;
    $('#editor-save').disabled = problem() !== '';
    $('#editor-save').title = problem();
}

function renderParts() {
    $('#editor-empty').hidden = parts.length >= 2;
    $('#editor-parts').replaceChildren(...parts.map(part => {
        const percent = el('input', {type: 'number', min: 1, max: 99, step: 5, value: part.percent, className: 'percent'});
        percent.setAttribute('aria-label', `Частка: ${part.tobacco.name}, %`);
        percent.oninput = () => {
            part.percent = percent.value === '' ? 0 : Number(percent.value);
            changed = true;
            renderSum();
        };
        const remove = el('button', {type: 'button', className: 'remove', title: 'Прибрати з міксу'}, '✕');
        remove.setAttribute('aria-label', `Прибрати ${part.tobacco.name}`);
        remove.onclick = () => {
            parts = parts.filter(other => other !== part);
            changed = true;
            render();
        };
        return el('li', {},
            el('span', {className: 'name'}, part.tobacco.name, ' ',
                part.tobacco.onMain ? el('span', {className: 'stock'}, 'є') : el('span', {className: 'stock missing'}, 'немає вдома')),
            el('label', {className: 'share'}, percent, '%'),
            remove);
    }));
    renderSum();
}

function renderResults() {
    const query = $('#editor-search').value.trim();
    $('#editor-hint').textContent = query
        ? (results.length ? '' : 'Нічого не знайдено.')
        : (results.length ? 'Смаки, які є вдома:' : 'Удома поки немає смаків. Пошукай у каталозі.');
    $('#editor-results').replaceChildren(...results.map(tobacco => {
        const inMix = parts.some(part => part.tobacco.id === tobacco.id);
        const toggle = el('button', {type: 'button'}, inMix ? 'У міксі ✓' : 'Додати');
        toggle.setAttribute('aria-pressed', inMix);
        toggle.onclick = () => {
            if (parts.some(part => part.tobacco.id === tobacco.id)) {
                parts = parts.filter(part => part.tobacco.id !== tobacco.id);
            } else {
                // the new flavour takes what is left of 100%; with nothing left, the bowl is split evenly
                const left = 100 - total();
                parts.push({tobacco, percent: Math.max(0, left)});
                if (left <= 0) splitEvenly();
            }
            changed = true;
            render();
        };
        return el('li', {},
            el('div', {},
                el('div', {className: 'name'}, tobacco.name),
                el('div', {className: 'notes'}, [tobacco.notes, tobacco.onMain ? 'є вдома' : null].filter(Boolean).join(' · '))),
            toggle);
    }));
}

function render() {
    renderParts();
    renderResults();
}

/** An empty search shows the home flavours, the usual material for a mix. */
async function search() {
    const run = ++searchRun;
    const query = $('#editor-search').value.trim();
    const found = query
        ? await api('/tobaccos?' + new URLSearchParams({q: query, page: 0}))
        : await api('/shelves/MAIN');
    if (run !== searchRun) return;
    results = found.slice(0, 40);
    renderResults();
}

function showSearchError(error) {
    $('#editor-hint').textContent = error.message;
}

$('#editor-search').oninput = debounce(() => search().catch(showSearchError));

/** Splits 100% evenly in steps of 5; the first flavours get what does not divide. */
function splitEvenly() {
    const step = 100 / parts.length >= 5 ? 5 : 1;
    const base = Math.floor(100 / parts.length / step) * step;
    let left = 100 - base * parts.length;
    for (const part of parts) {
        const extra = Math.min(step, left);
        part.percent = base + extra;
        left -= extra;
    }
}

$('#editor-even').onclick = () => {
    splitEvenly();
    changed = true;
    renderParts();
};

form.noValidate = true; // the sum check below says more than the browser would
form.onsubmit = async event => {
    event.preventDefault();
    if (problem()) return;
    $('#editor-save').disabled = true;
    $('#editor-error').textContent = '';
    try {
        await onSave(parts.map(({tobacco, percent}) => ({tobaccoId: tobacco.id, percent})));
        changed = false;
        close(true);
    } catch (error) {
        $('#editor-error').textContent = error.message;
        renderSum();
    }
};

function close(saved) {
    const done = finish;
    finish = null;
    dialog.close();
    done?.(saved);
}

const mayLeave = () => !changed || confirm('Скасувати зміни в міксі?');

$('#editor-cancel').onclick = () => {
    if (mayLeave()) close(false);
};

dialog.addEventListener('cancel', event => {
    event.preventDefault();
    if (mayLeave()) close(false);
});

/**
 * Opens the editor with the given components and resolves to true once save(parts) succeeded,
 * false when the guest cancelled. parts sent to save: [{tobaccoId, percent}].
 */
export function openEditor({title, components = [], save}) {
    parts = components.map(({tobacco, percent}) => ({tobacco, percent}));
    onSave = save;
    changed = false;
    results = [];
    $('#editor-title').textContent = title;
    $('#editor-search').value = '';
    $('#editor-error').textContent = '';
    render();
    search().catch(showSearchError);
    dialog.showModal();
    return new Promise(resolve => finish = resolve);
}
