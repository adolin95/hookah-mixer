// Liked ("Збережені") and rejected ("Не підходять") mixes with the guest's notes.
import {$, api, el, isOpen, mixStrength, reportError, sendJson, slotLabel, strengthWord} from './core.js';
import {openEditor} from './editor.js';
import {telegramButton} from './share.js';
import {tobaccoFilter} from './filters.js';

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

/** A rating as the page writes it: 4.5 → "4,5". */
export const ratingText = rating => String(rating).replace('.', ',');

/**
 * The guest's own rating, 0.5 to 5 in half stars: the left half of a star gives half of it.
 * Pressing the current rating again removes it. From the keyboard a star gives the whole of it.
 */
function ratingStars(mix) {
    const box = el('span', {className: 'rating', role: 'group'});
    box.setAttribute('aria-label', 'Мій рейтинг');
    const value = el('span', {className: 'rating-value'});
    const stars = [1, 2, 3, 4, 5].map(whole => {
        const star = el('button', {type: 'button', className: 'star'}, '★');
        star.title = `${whole - 0.5} або ${whole} з 5: ліва половина зірки — половина`.replace('.', ',');
        star.setAttribute('aria-label', `Рейтинг ${whole} з 5`);
        star.onclick = async event => {
            // a click from the keyboard has no pointer position
            const left = event.detail > 0 && event.offsetX < star.offsetWidth / 2;
            const chosen = left ? whole - 0.5 : whole;
            const rating = mix.rating === chosen ? 0 : chosen;
            try {
                await sendJson('/saved-mixes/' + mix.id, 'PATCH', {rating});
                mix.rating = rating || null;
                render();
            } catch (error) {
                reportError(error);
            }
        };
        return star;
    });
    const render = () => {
        const rating = mix.rating ?? 0;
        stars.forEach((star, index) => {
            const fill = Math.max(0, Math.min(1, rating - index)); // 0, 0.5 or 1 of this star
            star.style.setProperty('--fill', fill * 100 + '%');
            star.setAttribute('aria-pressed', rating === index + 1);
        });
        value.textContent = mix.rating ? ratingText(mix.rating) : '';
    };
    render();
    box.append(...stars, value);
    return box;
}

// ---- the guest's order of saved mixes: drag by the handle, or the arrow buttons ----

const savedIds = () => [...$('#saved-list').children].map(card => Number(card.dataset.id));

/**
 * The guest's order of all saved mixes after moving cards in a filtered list:
 * the shown mixes take the places the shown mixes had, in their new order; the hidden ones stay put.
 */
function fullOrder() {
    const shown = savedIds();
    const isShown = new Set(shown);
    let next = 0;
    return likedMixes.map(mix => isShown.has(mix.id) ? shown[next++] : mix.id);
}

async function saveOrder() {
    try {
        const ids = fullOrder();
        await sendJson('/saved-mixes/order', 'PUT', {ids});
        const byId = new Map(likedMixes.map(mix => [mix.id, mix]));
        likedMixes = ids.map(id => byId.get(id));
    } catch (error) {
        reportError(error);
        refresh();
    }
}

function orderControls(card) {
    const handle = el('span', {className: 'drag-handle', title: 'Перетягни, щоб змінити порядок'}, '⠿');
    handle.setAttribute('aria-hidden', 'true');
    // pointer events, not HTML drag and drop: they work with a finger too
    handle.onpointerdown = event => {
        event.preventDefault();
        handle.setPointerCapture(event.pointerId);
        const before = savedIds().join();
        card.classList.add('dragging');
        handle.onpointermove = move => dragTo(card, move.clientY);
        handle.onpointerup = handle.onpointercancel = () => {
            handle.onpointermove = handle.onpointerup = handle.onpointercancel = null;
            card.classList.remove('dragging');
            if (savedIds().join() !== before) saveOrder();
        };
    };
    const step = (delta, label, symbol) => {
        const button = el('button', {type: 'button', className: 'order', title: label}, symbol);
        button.setAttribute('aria-label', label);
        button.onclick = () => {
            const sibling = delta < 0 ? card.previousElementSibling : card.nextElementSibling;
            if (!sibling) return;
            if (delta < 0) sibling.before(card);
            else sibling.after(card);
            button.focus();
            saveOrder();
        };
        return button;
    };
    return el('span', {className: 'order-controls'}, handle, step(-1, 'Вище', '↑'), step(1, 'Нижче', '↓'));
}

/** Moves the dragged card in front of the first card whose middle is below the pointer. */
function dragTo(dragged, y) {
    const list = $('#saved-list');
    const next = [...list.children].find(card =>
        card !== dragged && y < card.getBoundingClientRect().top + card.offsetHeight / 2);
    if (next) {
        if (next !== dragged.nextElementSibling) next.before(dragged);
    } else if (list.lastElementChild !== dragged) {
        list.append(dragged);
    }
}

/** A saved or rejected mix: title, confidence, components, note, buttons. */
function verdictCard(mix, {className, title, confidence, move, component, saved = false}) {
    const card = el('article', {className: 'mix ' + className});
    card.dataset.id = mix.id;
    card.append(
        el('div', {className: 'mix-head'},
            saved && reorderable() ? orderControls(card) : null,
            el('h2', {}, title),
            slotLabel(mix),
            saved ? ratingStars(mix) : null,
            el('span', {className: 'confidence' + (mix.confidence == null ? ' own' : '')}, confidence)),
        el('ul', {}, ...mix.components.map(component)),
        saved ? strengthLine(mix) : null,
        noteField(mix),
        el('div', {className: 'mix-actions'}, editButton(mix), duplicateButton(mix), saved ? telegramButton(mix) : null, move, removeButton(mix)));
    return card;
}

function savedCard(mix) {
    const missing = mix.components.filter(({tobacco}) => !atHome(tobacco)).length;
    return verdictCard(mix, {
        className: missing ? 'incomplete' : '',
        saved: true,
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

// ---- sorting and filters of saved mixes; the choice is remembered in the browser ----

function strengthLine(mix) {
    const word = strengthWord(mix);
    return word ? el('p', {className: 'mix-strength'}, `Міцність: ${word}`) : null;
}

const readyToSmoke = mix => mix.components.every(({tobacco}) => atHome(tobacco));
const savedTime = mix => new Date(mix.savedAt).getTime();

/** Compares two mixes for the chosen sort; mixes without a rating or strength go last. Ties keep the guest's order. */
const SORTS = {
    own: () => 0,
    new: (a, b) => savedTime(b) - savedTime(a),
    old: (a, b) => savedTime(a) - savedTime(b),
    rating: (a, b) => (b.rating ?? 0) - (a.rating ?? 0),
    strong: (a, b) => (mixStrength(b) ?? -1) - (mixStrength(a) ?? -1),
    light: (a, b) => (mixStrength(a) ?? 99) - (mixStrength(b) ?? 99),
};

const sortSelect = $('#saved-sort');
const tobaccoSelect = $('#saved-tobacco');
const readyBox = $('#saved-ready');
const slotSelect = $('#saved-slot');
const savedSearch = tobaccoFilter({onChange: () => renderSaved(), label: 'Пошук міксів за смаками'});
$('#saved-search').append(savedSearch.element);

sortSelect.value = SORTS[localStorage.getItem('savedSort')] ? localStorage.getItem('savedSort') : 'own';
readyBox.checked = localStorage.getItem('savedReady') === 'true';

/** Dragging and the arrows save the order of every card, so they work only on the full list in the guest's order. */
/** Dragging and the arrows change the guest's own order, so they are there only while the list is in it. */
const reorderable = () => sortSelect.value === 'own';

/** Where a mix came from: '' for the home flavours (and mixes made by hand), else the experiment slot's name. */
const origin = mix => mix.slot ?? '';
const HOME = 'home';
const ALL = 'all';

/** Home flavours first and by default, then each experiment slot the saved mixes came from. */
function fillSlotFilter() {
    const slots = [...new Set(likedMixes.map(origin).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'uk'));
    const count = value => likedMixes.filter(mix => origin(mix) === value).length;
    const wanted = slotSelect.value || localStorage.getItem('savedSlot') || HOME;
    slotSelect.replaceChildren(
        el('option', {value: HOME}, `Домашні смаки (${count('')})`),
        ...slots.map(slot => el('option', {value: 'slot:' + slot}, `Експеримент «${slot}» (${count(slot)})`)),
        el('option', {value: ALL}, `Усі (${likedMixes.length})`));
    slotSelect.value = [...slotSelect.options].some(option => option.value === wanted) ? wanted : HOME;
}

function fromChosenSlot(mix) {
    if (slotSelect.value === ALL) return true;
    if (slotSelect.value === HOME) return origin(mix) === '';
    return 'slot:' + origin(mix) === slotSelect.value;
}

let likedMixes = [];

/** The tobaccos of the saved mixes, with the number of mixes each is in. */
function fillTobaccoFilter() {
    const counts = new Map();
    for (const {tobacco} of likedMixes.flatMap(mix => mix.components)) {
        const entry = counts.get(tobacco.id) ?? {tobacco, count: 0};
        entry.count++;
        counts.set(tobacco.id, entry);
    }
    const wanted = tobaccoSelect.value || localStorage.getItem('savedTobacco') || '';
    const entries = [...counts.values()].sort((a, b) => a.tobacco.name.localeCompare(b.tobacco.name, 'uk'));
    tobaccoSelect.replaceChildren(el('option', {value: ''}, 'усі'),
        ...entries.map(({tobacco, count}) => el('option', {value: tobacco.id}, `${tobacco.name} (${count})`)));
    tobaccoSelect.value = counts.has(Number(wanted)) ? wanted : '';
}

/** What to buy for the mixes from the chosen home flavours or experiment slot. */
function renderToBuy() {
    const toBuy = new Map();
    for (const {tobacco} of likedMixes.filter(fromChosenSlot).flatMap(mix => mix.components)) {
        if (!atHome(tobacco)) toBuy.set(tobacco.id, tobacco);
    }
    $('#saved-buy').hidden = toBuy.size === 0;
    $('#saved-buy-list').replaceChildren(...[...toBuy.values()].map(tobacco =>
        el('li', {}, el('a', {href: tobacco.sourceUrl, target: '_blank', rel: 'noreferrer'}, tobacco.name))));
}

function renderSaved() {
    renderToBuy();
    const tobaccoId = Number(tobaccoSelect.value);
    const shown = likedMixes
        .filter(mix => !tobaccoId || mix.components.some(({tobacco}) => tobacco.id === tobaccoId))
        .filter(fromChosenSlot)
        .filter(mix => !savedSearch.active() || mix.components.some(({tobacco}) => savedSearch.matches(tobacco)))
        .filter(mix => !readyBox.checked || readyToSmoke(mix))
        .sort(SORTS[sortSelect.value]);
    $('#saved-none').hidden = shown.length > 0 || likedMixes.length === 0;
    $('#saved-order-note').hidden = reorderable() || likedMixes.length < 2;
    $('#saved-list').replaceChildren(...shown.map(savedCard));
}

const onFilterChange = () => {
    localStorage.setItem('savedSort', sortSelect.value);
    localStorage.setItem('savedTobacco', tobaccoSelect.value);
    localStorage.setItem('savedReady', readyBox.checked);
    localStorage.setItem('savedSlot', slotSelect.value);
    renderSaved();
};
sortSelect.onchange = tobaccoSelect.onchange = readyBox.onchange = slotSelect.onchange = onFilterChange;

export async function showSaved() {
    const mixes = (await loadVerdicts()).filter(mix => mix.verdict === 'LIKED');
    if (!isOpen('saved')) return;
    // the server sends them in the guest's order; Array.sort is stable, so ties keep it
    likedMixes = mixes;

    $('#saved-empty').hidden = mixes.length > 0;
    $('#saved-filters').hidden = $('#saved-search').hidden = mixes.length === 0;
    savedSearch.setTobaccos(mixes.flatMap(mix => mix.components.map(({tobacco}) => tobacco)));
    fillSlotFilter();
    fillTobaccoFilter();
    renderSaved();
}
