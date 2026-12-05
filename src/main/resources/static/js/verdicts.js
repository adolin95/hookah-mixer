// Liked ("Збережені") and rejected ("Не підходять") mixes with the guest's notes.
import {$, api, el, isOpen, reportError, sendJson, slotLabel} from './core.js';
import {openEditor} from './editor.js';

/** Liked and rejected mixes by their signature, so a suggested mix knows its verdict: {id, verdict}. */
let verdicts = new Map();

function signature(mix) {
    return mix.components.map(({tobacco, percent}) => [tobacco.id, percent])
        .sort((a, b) => a[0] - b[0]).map(pair => pair.join(':')).join(',');
}

export async function loadVerdicts() {
    const mixes = await api('/saved-mixes');
    verdicts = new Map(mixes.map(mix => [signature(mix), {id: mix.id, verdict: mix.verdict}]));
    return mixes;
}

/** Pressing the button of the current verdict takes it back; the other one switches it. */
async function setVerdict(mix, verdict) {
    const current = verdicts.get(signature(mix));
    if (current?.verdict === verdict) {
        await api('/saved-mixes/' + current.id, {method: 'DELETE'});
        verdicts.delete(signature(mix));
        return;
    }
    const components = mix.components.map(({tobacco, percent}) => ({tobaccoId: tobacco.id, percent}));
    const {id} = await sendJson('/saved-mixes', 'POST', {confidence: mix.confidence, components, verdict, slot: mix.slot});
    verdicts.set(signature(mix), {id, verdict});
}

/** "♡ Зберегти" and "✕" for a suggested mix. */
export function verdictButtons(mix) {
    const like = el('button', {className: 'like'});
    const reject = el('button', {className: 'like reject', title: 'Не підходить'});
    reject.setAttribute('aria-label', 'Не підходить');
    const render = () => {
        const verdict = verdicts.get(signature(mix))?.verdict;
        like.setAttribute('aria-pressed', verdict === 'LIKED');
        like.textContent = verdict === 'LIKED' ? '♥ Збережено' : '♡ Зберегти';
        reject.setAttribute('aria-pressed', verdict === 'REJECTED');
        reject.textContent = verdict === 'REJECTED' ? '✕ Не підходить' : '✕';
    };
    const handle = verdict => async () => {
        like.disabled = reject.disabled = true;
        try {
            await setVerdict(mix, verdict);
            render();
        } catch (error) {
            reportError(error);
        } finally {
            like.disabled = reject.disabled = false;
        }
    };
    like.onclick = handle('LIKED');
    reject.onclick = handle('REJECTED');
    render();
    return [like, reject];
}

const atHome = tobacco => tobacco.onMain;

function stockMark(tobacco) {
    return atHome(tobacco)
        ? el('span', {className: 'stock'}, 'є')
        : el('span', {className: 'stock missing'}, 'немає вдома');
}

/** The guest's note, saved when the field loses focus. Claude reads notes of rejected mixes. */
function noteField(mix) {
    const field = el('textarea', {
        className: 'note',
        rows: 1,
        maxLength: 500,
        value: mix.note || '',
        placeholder: mix.verdict === 'REJECTED' ? 'Нотатка: що не так (Claude це врахує)' : 'Нотатка: враження, як забивав',
    });
    field.setAttribute('aria-label', 'Нотатка до міксу');
    const status = el('span', {className: 'note-status', role: 'status'});
    field.onchange = async () => {
        try {
            await sendJson('/saved-mixes/' + mix.id, 'PATCH', {note: field.value});
            mix.note = field.value;
            status.textContent = 'Збережено';
            setTimeout(() => status.textContent = '', 2000);
        } catch (error) {
            status.textContent = error.message;
        }
    };
    return el('div', {className: 'note-row'}, field, status);
}

function refresh() {
    (isOpen('rejected') ? showRejected : showSaved)().catch(reportError);
}

function removeButton(mix) {
    const button = el('button', {className: 'like'}, 'Видалити');
    button.onclick = async () => {
        if (!confirm('Видалити мікс? Тоді Claude зможе запропонувати його знову.')) return;
        await api('/saved-mixes/' + mix.id, {method: 'DELETE'}).catch(reportError);
        refresh();
    };
    return button;
}

function moveButton(mix, verdict, label) {
    const button = el('button', {className: 'like'}, label);
    button.onclick = async () => {
        await sendJson('/saved-mixes/' + mix.id, 'PATCH', {verdict}).catch(reportError);
        refresh();
    };
    return button;
}

const toParts = mix => mix.components.map(({tobacco, percent}) => ({tobacco, percent}));

function editButton(mix) {
    const button = el('button', {className: 'like'}, 'Редагувати');
    button.onclick = async () => {
        const saved = await openEditor({
            title: 'Редагувати мікс',
            components: toParts(mix),
            save: components => sendJson(`/saved-mixes/${mix.id}/components`, 'PUT', {components}),
        });
        if (saved) refresh();
    };
    return button;
}

/** A copy to tweak: it lands next to the original, with the same verdict and slot label, without the note. */
function duplicateButton(mix) {
    const button = el('button', {className: 'like'}, 'Дублювати');
    button.title = 'Копія міксу, щоб змінити смаки чи пропорції';
    button.onclick = async () => {
        const saved = await openEditor({
            title: 'Копія міксу: зміни смаки чи пропорції',
            components: toParts(mix),
            save: components => sendJson('/saved-mixes', 'POST', {components, verdict: mix.verdict, slot: mix.slot}),
        });
        if (saved) refresh();
    };
    return button;
}

async function addMix(verdict) {
    const saved = await openEditor({
        title: verdict === 'REJECTED' ? 'Мікс, який не підходить' : 'Свій мікс',
        save: components => sendJson('/saved-mixes', 'POST', {components, verdict}),
    });
    if (saved) refresh();
}

$('#saved-add').onclick = () => addMix('LIKED');
$('#rejected-add').onclick = () => addMix('REJECTED');

/** Claude's confidence, or a mark that the guest made or changed the mix by hand. */
function confidenceLabel(mix, prefix) {
    return mix.confidence == null ? 'Свій мікс' : `${prefix} ${mix.confidence}%`;
}

/** A saved or rejected mix: title, confidence, components, note, buttons. */
function verdictCard(mix, {className, title, confidence, move, component}) {
    return el('article', {className: 'mix ' + className},
        el('div', {className: 'mix-head'},
            el('h2', {}, title),
            slotLabel(mix),
            el('span', {className: 'confidence' + (mix.confidence == null ? ' own' : '')}, confidence)),
        el('ul', {}, ...mix.components.map(component)),
        noteField(mix),
        el('div', {className: 'mix-actions'}, editButton(mix), duplicateButton(mix), move, removeButton(mix)));
}

function savedCard(mix) {
    const missing = mix.components.filter(({tobacco}) => !atHome(tobacco)).length;
    return verdictCard(mix, {
        className: missing ? 'incomplete' : '',
        title: missing ? `Бракує: ${missing}` : 'Можна забивати',
        confidence: confidenceLabel(mix, 'Впевненість'),
        move: moveButton(mix, 'REJECTED', '✕ Не підходить'),
        component: ({tobacco, percent}) => el('li', {className: atHome(tobacco) ? '' : 'missing'},
            el('span', {}, tobacco.name, ' ', stockMark(tobacco)), el('b', {}, percent + '%')),
    });
}

function rejectedCard(mix) {
    return verdictCard(mix, {
        className: 'rejected',
        title: 'Не підходить',
        confidence: confidenceLabel(mix, 'Впевненість була'),
        move: moveButton(mix, 'LIKED', '♡ У збережені'),
        component: ({tobacco, percent}) => el('li', {}, el('span', {}, tobacco.name), el('b', {}, percent + '%')),
    });
}

export async function showRejected() {
    const mixes = (await loadVerdicts()).filter(mix => mix.verdict === 'REJECTED');
    if (!isOpen('rejected')) return;
    $('#rejected-empty').hidden = mixes.length > 0;
    $('#rejected-list').replaceChildren(...mixes.map(rejectedCard));
}

export async function showSaved() {
    const mixes = (await loadVerdicts()).filter(mix => mix.verdict === 'LIKED');
    if (!isOpen('saved')) return;
    // mixes that can be made right now go first
    const ready = mix => mix.components.every(({tobacco}) => atHome(tobacco));
    mixes.sort((a, b) => ready(b) - ready(a));

    const toBuy = new Map();
    for (const {tobacco} of mixes.flatMap(mix => mix.components)) {
        if (!atHome(tobacco)) toBuy.set(tobacco.id, tobacco);
    }
    $('#saved-buy').hidden = toBuy.size === 0;
    $('#saved-buy-list').replaceChildren(...[...toBuy.values()].map(tobacco =>
        el('li', {}, el('a', {href: tobacco.sourceUrl, target: '_blank', rel: 'noreferrer'}, tobacco.name))));
    $('#saved-empty').hidden = mixes.length > 0;
    $('#saved-list').replaceChildren(...mixes.map(savedCard));
}
