const $ = selector => document.querySelector(selector);
const SCALES = {sweetness: 'Солодкість', sourness: 'Кислотність', spiciness: 'Пряність', freshness: 'Свіжість'};
const PAGE_SIZE = 60;

let tab;
let page = 0;
let searchId = 0;

async function api(path, options) {
    const response = await fetch('/api' + path, options);
    const text = await response.text();
    const body = text ? JSON.parse(text) : null;
    if (!response.ok) throw new Error(body?.detail || 'Помилка сервера');
    return body;
}

/** Builds an element; strings become text nodes, so data from the shop is never treated as HTML. */
function el(tag, props = {}, ...children) {
    const node = Object.assign(document.createElement(tag), props);
    node.append(...children.filter(child => child != null));
    return node;
}

/** extra: more buttons for the row, for example "Прибрати" in a slot. */
function tobaccoRow(tobacco, {onChange, extra = []} = {}) {
    const profile = el('div', {className: 'profile'});
    for (const [key, label] of Object.entries(SCALES)) {
        if (tobacco[key] == null) continue;
        const meter = el('meter', {max: 5, value: tobacco[key], title: `${tobacco[key]} з 5`});
        meter.setAttribute('aria-label', label);
        profile.append(el('span', {}, label), meter);
    }

    const home = el('button', {}, 'Є вдома');
    home.setAttribute('aria-pressed', tobacco.onMain);
    home.onclick = async () => {
        home.disabled = true;
        try {
            await api(`/shelves/MAIN/${tobacco.id}`, {method: tobacco.onMain ? 'DELETE' : 'PUT'});
            tobacco.onMain = !tobacco.onMain;
            home.setAttribute('aria-pressed', tobacco.onMain);
            onChange?.();
        } catch (error) {
            alert(error.message);
        } finally {
            home.disabled = false;
        }
    };
    const actions = el('div', {className: 'actions'}, home, ...extra);

    return el('article', {className: 'tobacco'},
        el('img', {src: tobacco.imageUrl || 'data:,', alt: '', loading: 'lazy'}),
        el('div', {},
            el('a', {href: tobacco.sourceUrl, target: '_blank', rel: 'noreferrer'}, tobacco.name),
            el('div', {className: 'notes'}, [tobacco.notes, tobacco.strength].filter(Boolean).join(' · '))),
        profile, actions);
}

async function loadShelf() {
    const items = await api('/shelves/MAIN');
    if (tab !== 'MAIN') return;
    $('#shelf-empty').hidden = items.length > 0;
    $('#shelf-list').replaceChildren(...items.map(item => tobaccoRow(item, {onChange: loadShelf})));
}

// ---- experiment slots: each slot is a saved set of flavours, edited as a draft until "Зберегти" ----

let slots = [];
let slotId = null;
let draft = new Map(); // tobacco id -> {tobacco, fromHome}
let dirty = false;
let syncNote = ''; // what the last "Оновити з дому" changed, or how home differs from the slot

async function loadSlots() {
    slots = await api('/slots');
    if (!slots.some(slot => slot.id === slotId)) {
        slotId = null;
        if (slots.length) await openSlot(slots[0].id, true);
    }
    renderSlotTabs();
    $('#slot').hidden = slotId == null;
}

function renderSlotTabs() {
    const buttons = slots.map(slot => {
        const button = el('button', {}, `${slot.name} (${slot.size})`);
        button.toggleAttribute('aria-current', slot.id === slotId);
        button.onclick = () => openSlot(slot.id).then(renderSlotTabs);
        return button;
    });
    const add = el('button', {}, '+ Новий слот');
    add.onclick = async () => {
        if (!confirmDiscard()) return;
        const {id} = await api('/slots', {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify({name: `Слот ${slots.length + 1}`}),
        });
        slotId = id;
        dirty = false;
        await loadSlots();
        await openSlot(id, true);
    };
    $('#slot-tabs').replaceChildren(...buttons, add);
}

function confirmDiscard() {
    return !dirty || confirm('У слоті є незбережені зміни. Скасувати їх?');
}

async function openSlot(id, force = false) {
    if (!force && id !== slotId && !confirmDiscard()) return;
    const [items, home] = await Promise.all([api(`/slots/${id}/items`), api('/shelves/MAIN')]);
    slotId = id;
    draft = new Map(items.map(item => [item.tobacco.id, item]));
    dirty = false;
    const {added, removed} = homeChanges(home);
    const hasHome = items.some(item => item.fromHome);
    syncNote = hasHome && (added.length || removed.length)
        ? `Вдома змінилося: +${added.length} −${removed.length}. Натисни «Оновити з дому».`
        : '';
    $('#slot-name').value = slots.find(slot => slot.id === id)?.name ?? '';
    $('#slot').hidden = false;
    renderSlot();
}

/** Home flavours missing from the slot, and flavours copied from home that are no longer there. */
function homeChanges(home) {
    const homeIds = new Set(home.map(tobacco => tobacco.id));
    return {
        added: home.filter(tobacco => !draft.has(tobacco.id)),
        removed: [...draft.values()].filter(item => item.fromHome && !homeIds.has(item.tobacco.id)),
    };
}

function changed() {
    dirty = true;
    renderSlot();
}

function renderSlot() {
    const fromHome = [...draft.values()].filter(item => item.fromHome).length;
    $('#slot-status').textContent = (dirty ? 'Є незбережені зміни. ' : '')
        + `Смаків у слоті: ${draft.size} (з дому ${fromHome}, додано ${draft.size - fromHome})`;
    $('#slot-status').classList.toggle('dirty', dirty);
    $('#slot-sync-note').textContent = syncNote;
    $('#slot-empty').hidden = draft.size > 0;
    // home flavours first, then the added ones
    const items = [...draft.values()].sort((a, b) => b.fromHome - a.fromHome);
    $('#slot-list').replaceChildren(...items.map(({tobacco, fromHome}) => {
        const origin = el('span', {className: 'origin' + (fromHome ? '' : ' added')}, fromHome ? 'з дому' : 'додано');
        const remove = el('button', {}, 'Прибрати');
        remove.onclick = () => {
            draft.delete(tobacco.id);
            changed();
        };
        return tobaccoRow(tobacco, {extra: [origin, remove]});
    }));
    if (!$('#slot-picker').hidden) renderPicker();
}

let pickerItems = [];
let pickerSearch = 0;

async function searchPicker() {
    const id = ++pickerSearch;
    const items = await api('/tobaccos?' + new URLSearchParams({q: $('#slot-search').value, page: 0}));
    if (id !== pickerSearch) return;
    pickerItems = items;
    renderPicker();
}

function renderPicker() {
    $('#slot-results').replaceChildren(...pickerItems.map(tobacco => {
        const inSlot = draft.has(tobacco.id);
        const toggle = el('button', {}, inSlot ? 'У слоті ✓' : 'Додати в слот');
        toggle.setAttribute('aria-pressed', inSlot);
        toggle.onclick = () => {
            if (draft.has(tobacco.id)) draft.delete(tobacco.id);
            else draft.set(tobacco.id, {tobacco, fromHome: false});
            changed();
        };
        return tobaccoRow(tobacco, {extra: [toggle]});
    }));
}

$('#slot-name').oninput = () => changed();
/**
 * Brings the slot's home flavours in line with home: adds the new ones, removes those no longer at home.
 * Flavours added by hand (friends' tobacco, something new) are never touched.
 */
$('#slot-home').onclick = async () => {
    try {
        const home = await api('/shelves/MAIN');
        const {added, removed} = homeChanges(home);
        added.forEach(tobacco => draft.set(tobacco.id, {tobacco, fromHome: true}));
        removed.forEach(item => draft.delete(item.tobacco.id));
        syncNote = added.length || removed.length
            ? `З дому: додано ${added.length}, прибрано ${removed.length}. Не забудь «Зберегти».`
            : 'Смаки з дому вже актуальні.';
        if (added.length || removed.length) changed();
        else renderSlot();
    } catch (error) {
        alert(error.message);
    }
};
$('#slot-catalog').onclick = () => {
    const open = $('#slot-picker').hidden;
    $('#slot-picker').hidden = !open;
    $('#slot-catalog').setAttribute('aria-expanded', open);
    if (open) {
        $('#slot-search').focus();
        searchPicker();
    }
};
$('#slot-search').oninput = () => {
    clearTimeout(searchPicker.timer);
    searchPicker.timer = setTimeout(searchPicker, 250);
};
$('#slot-clear').onclick = () => {
    if (draft.size && confirm('Прибрати всі смаки зі слота? Зміни збережуться після «Зберегти».')) {
        draft.clear();
        syncNote = '';
        changed();
    }
};
$('#slot-save').onclick = async () => {
    try {
        await api(`/slots/${slotId}`, {
            method: 'PUT',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify({
                name: $('#slot-name').value,
                items: [...draft.values()].map(({tobacco, fromHome}) => ({tobaccoId: tobacco.id, fromHome})),
            }),
        });
        dirty = false;
        syncNote = '';
        await loadSlots();
        renderSlot();
    } catch (error) {
        alert(error.message);
    }
};
$('#slot-delete').onclick = async () => {
    if (!confirm(`Видалити «${$('#slot-name').value}»? Смаки в каталозі й удома залишаться.`)) return;
    await api(`/slots/${slotId}`, {method: 'DELETE'});
    slotId = null;
    dirty = false;
    await loadSlots();
};
window.addEventListener('beforeunload', event => {
    if (dirty) event.preventDefault();
});

/** The slot choice in the mix form. */
async function loadSlotChoice() {
    const list = await api('/slots');
    const select = $('#mix-form [name="slot"]');
    const selected = select.value || localStorage.getItem('mixSlot') || '';
    select.replaceChildren(el('option', {value: ''}, 'без експерименту'),
        ...list.map(slot => el('option', {value: slot.id}, `${slot.name} (${slot.size})`)));
    select.value = list.some(slot => String(slot.id) === selected) ? selected : '';
}

async function loadCatalog(reset = true) {
    const id = ++searchId;
    page = reset ? 0 : page + 1;
    const {brand = '', line = ''} = $('#brand').value ? JSON.parse($('#brand').value) : {};
    const items = await api('/tobaccos?' + new URLSearchParams({q: $('#search').value, brand, line, page}));
    if (id !== searchId) return; // a newer search has started
    const rows = items.map(item => tobaccoRow(item));
    if (reset) $('#catalog-list').replaceChildren(...rows);
    else $('#catalog-list').append(...rows);
    $('#more').hidden = items.length < PAGE_SIZE;
}

async function loadBrands() {
    const brands = await api('/brands');
    const selected = $('#brand').value;
    // a brand is followed by its lines: "420", then "420 Classic Line", "420 Light Line"
    const options = brands.flatMap(({name, lines}) => [
        el('option', {value: JSON.stringify({brand: name})}, name),
        ...lines.map(line => el('option', {value: JSON.stringify({brand: name, line})}, '   ' + line)),
    ]);
    $('#brand').replaceChildren(el('option', {value: ''}, 'Усі марки'), ...options);
    $('#brand').value = selected;
}

async function watchSync(method = 'GET') {
    const {sync, tobaccoCount} = await api('/sync', {method});
    $('#sync-start').disabled = sync.running;
    $('#sync-status').textContent = `Смаків у базі: ${tobaccoCount}.`
        + (sync.running ? ` Оновлюю: ${sync.done} з ${sync.total || '…'}` : '')
        + (sync.error ? ` ${sync.error}` : '');
    clearTimeout(watchSync.timer);
    if (sync.running && tab === 'catalog') watchSync.timer = setTimeout(watchSync, 3000);
}

/** Liked and rejected mixes by their signature, so a suggested mix knows its verdict: {id, verdict}. */
let verdicts = new Map();

function signature(mix) {
    return mix.components.map(({tobacco, percent}) => [tobacco.id, percent])
        .sort((a, b) => a[0] - b[0]).map(pair => pair.join(':')).join(',');
}

async function loadSaved() {
    const mixes = await api('/saved-mixes');
    verdicts = new Map(mixes.map(mix => [signature(mix), {id: mix.id, verdict: mix.verdict}]));
    return mixes;
}

const JSON_HEADERS = {'Content-Type': 'application/json'};

/** Pressing the button of the current verdict takes it back; the other one switches it. */
async function setVerdict(mix, verdict) {
    const current = verdicts.get(signature(mix));
    if (current?.verdict === verdict) {
        await api('/saved-mixes/' + current.id, {method: 'DELETE'});
        verdicts.delete(signature(mix));
        return;
    }
    const parts = mix.components.map(({tobacco, percent}) => ({tobaccoId: tobacco.id, percent}));
    const {id} = await api('/saved-mixes', {
        method: 'POST',
        headers: JSON_HEADERS,
        body: JSON.stringify({confidence: mix.confidence, components: parts, verdict}),
    });
    verdicts.set(signature(mix), {id, verdict});
}

function verdictButtons(mix) {
    const like = el('button', {className: 'like'});
    const reject = el('button', {className: 'like reject'});
    const render = () => {
        const verdict = verdicts.get(signature(mix))?.verdict;
        like.setAttribute('aria-pressed', verdict === 'LIKED');
        like.textContent = verdict === 'LIKED' ? '♥ Збережено' : '♡ Зберегти';
        reject.setAttribute('aria-pressed', verdict === 'REJECTED');
        reject.textContent = verdict === 'REJECTED' ? '✕ Не підходить' : '✕';
        reject.title = 'Не підходить';
        reject.setAttribute('aria-label', 'Не підходить');
    };
    const handle = verdict => async () => {
        like.disabled = reject.disabled = true;
        try {
            await setVerdict(mix, verdict);
            render();
        } catch (error) {
            alert(error.message);
        } finally {
            like.disabled = reject.disabled = false;
        }
    };
    like.onclick = handle('LIKED');
    reject.onclick = handle('REJECTED');
    render();
    return [like, reject];
}

function mixCard(mix, index) {
    return el('article', {className: 'mix'},
        el('div', {className: 'mix-head'},
            el('h2', {}, `Мікс ${index + 1}`),
            el('span', {className: 'confidence'}, `Впевненість ${mix.confidence}%`),
            ...verdictButtons(mix)),
        el('ul', {}, ...mix.components.map(({tobacco, percent}) =>
            el('li', {}, el('span', {}, tobacco.name), el('b', {}, percent + '%')))));
}

const atHome = tobacco => tobacco.onMain;

function stockMark(tobacco) {
    return tobacco.onMain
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
            await api('/saved-mixes/' + mix.id, {method: 'PATCH', headers: JSON_HEADERS, body: JSON.stringify({note: field.value})});
            mix.note = field.value;
            status.textContent = 'Збережено';
            setTimeout(() => status.textContent = '', 2000);
        } catch (error) {
            status.textContent = error.message;
        }
    };
    return el('div', {className: 'note-row'}, field, status);
}

function mixActions(mix, ...buttons) {
    const remove = el('button', {className: 'like'}, 'Видалити');
    remove.onclick = async () => {
        if (!confirm('Видалити мікс? Тоді Claude зможе запропонувати його знову.')) return;
        await api('/saved-mixes/' + mix.id, {method: 'DELETE'});
        refreshVerdictTab();
    };
    return [...buttons, remove];
}

function moveButton(mix, verdict, label) {
    const button = el('button', {className: 'like'}, label);
    button.onclick = async () => {
        await api('/saved-mixes/' + mix.id, {method: 'PATCH', headers: JSON_HEADERS, body: JSON.stringify({verdict})});
        refreshVerdictTab();
    };
    return button;
}

function refreshVerdictTab() {
    (tab === 'rejected' ? showRejected : showSaved)().catch(error => alert(error.message));
}

function savedCard(mix) {
    const missing = mix.components.filter(({tobacco}) => !atHome(tobacco)).length;
    return el('article', {className: 'mix' + (missing ? ' incomplete' : '')},
        el('div', {className: 'mix-head'},
            el('h2', {}, missing ? `Бракує: ${missing}` : 'Можна забивати'),
            el('span', {className: 'confidence'}, `Впевненість ${mix.confidence}%`),
            ...mixActions(mix, moveButton(mix, 'REJECTED', '✕ Не підходить'))),
        el('ul', {}, ...mix.components.map(({tobacco, percent}) =>
            el('li', {className: atHome(tobacco) ? '' : 'missing'},
                el('span', {}, tobacco.name, ' ', stockMark(tobacco)), el('b', {}, percent + '%')))),
        noteField(mix));
}

function rejectedCard(mix) {
    return el('article', {className: 'mix rejected'},
        el('div', {className: 'mix-head'},
            el('h2', {}, 'Не підходить'),
            el('span', {className: 'confidence'}, `Впевненість була ${mix.confidence}%`),
            ...mixActions(mix, moveButton(mix, 'LIKED', '♡ У збережені'))),
        el('ul', {}, ...mix.components.map(({tobacco, percent}) =>
            el('li', {}, el('span', {}, tobacco.name), el('b', {}, percent + '%')))),
        noteField(mix));
}

async function showRejected() {
    const mixes = (await loadSaved()).filter(mix => mix.verdict === 'REJECTED');
    if (tab !== 'rejected') return;
    $('#rejected-empty').hidden = mixes.length > 0;
    $('#rejected-list').replaceChildren(...mixes.map(rejectedCard));
}

async function showSaved() {
    const mixes = (await loadSaved()).filter(mix => mix.verdict === 'LIKED');
    if (tab !== 'saved') return;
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

function showMixes(mixes) {
    $('#mix-list').replaceChildren(...mixes.map(mixCard));
}

function postMixForm(path) {
    const form = new FormData($('#mix-form'));
    return api(path, {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({
            home: form.has('home'),
            slotId: form.get('slot') ? Number(form.get('slot')) : null,
            wish: form.get('wish'),
            strength: Number(form.get('strength')),
        }),
    });
}

$('#mix-form [name="slot"]').onchange = event => localStorage.setItem('mixSlot', event.target.value);

// the strength slider keeps its last value between visits
const strength = $('#mix-form [name="strength"]');
strength.value = localStorage.getItem('strength') || 70;
const showStrength = () => $('#strength-value').textContent = strength.value;
strength.oninput = () => {
    localStorage.setItem('strength', strength.value);
    showStrength();
};
showStrength();

async function copy(text) {
    try {
        await navigator.clipboard.writeText(text);
    } catch {
        // some embedded browsers deny the clipboard API but allow copying a selection
        const area = el('textarea', {value: text});
        document.body.append(area);
        area.select();
        const copied = document.execCommand('copy');
        area.remove();
        if (!copied) throw new Error('Браузер не дозволив копіювання');
    }
}

$('#copy-prompt').onclick = async () => {
    try {
        const {prompt} = await postMixForm('/mixes/prompt');
        await copy(prompt);
        $('#mix-message').textContent = 'Промпт скопійовано. Встав його в чат із Claude.';
    } catch (error) {
        $('#mix-message').textContent = error.message;
    }
};

$('#mix-form').onsubmit = async event => {
    event.preventDefault();
    const button = event.target.querySelector('button');
    button.disabled = true;
    $('#mix-message').textContent = 'Підбираю мікси, це може тривати до хвилини…';
    try {
        const mixes = await postMixForm('/mixes');
        localStorage.setItem('mixes', JSON.stringify(mixes));
        showMixes(mixes);
        $('#mix-message').textContent = '';
    } catch (error) {
        $('#mix-message').textContent = error.message;
    } finally {
        button.disabled = false;
    }
};

function openTab(name) {
    tab = name;
    $('#mixes').hidden = name !== 'mixes';
    $('#shelf').hidden = name !== 'MAIN';
    $('#experiments').hidden = name !== 'EXPERIMENT';
    $('#catalog').hidden = name !== 'catalog';
    $('#saved').hidden = name !== 'saved';
    $('#rejected').hidden = name !== 'rejected';
    document.querySelectorAll('nav button').forEach(button =>
        button.toggleAttribute('aria-current', button.dataset.tab === name));
    if (name === 'MAIN') loadShelf();
    if (name === 'EXPERIMENT') loadSlots().catch(error => alert(error.message));
    if (name === 'saved') showSaved().catch(error => alert(error.message));
    if (name === 'rejected') showRejected().catch(error => alert(error.message));
    if (name === 'mixes') {
        loadSlotChoice();
        loadSaved().then(() => showMixes(JSON.parse(localStorage.getItem('mixes') || '[]')));
    }
    if (name === 'catalog') {
        loadCatalog();
        loadBrands();
        watchSync();
    }
}

document.querySelectorAll('nav button').forEach(button => button.onclick = () => openTab(button.dataset.tab));
$('#search').oninput = () => {
    clearTimeout(loadCatalog.timer);
    loadCatalog.timer = setTimeout(loadCatalog, 250);
};
$('#brand').onchange = () => loadCatalog();
$('#more').onclick = () => loadCatalog(false);
$('#sync-start').onclick = () => watchSync('POST');

function setTheme(theme) {
    document.documentElement.dataset.theme = theme;
    localStorage.setItem('theme', theme);
    $('#theme').textContent = theme === 'dark' ? 'Світла тема' : 'Темна тема';
}

$('#theme').onclick = () => setTheme(document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark');
setTheme(document.documentElement.dataset.theme);

openTab('mixes');
