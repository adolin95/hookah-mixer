// Experiment slots: each slot is a saved set of flavours, edited as a draft until "Зберегти".
import {$, api, debounce, el, reportError, sendJson, tobaccoRow} from './core.js';
import {tobaccoFilter} from './filters.js';

let slots = [];
let slotId = null;
let draft = new Map(); // tobacco id -> {tobacco, fromHome}
let dirty = false;
let syncNote = ''; // what the last "Оновити з дому" changed, or how home differs from the slot

const slotFilter = tobaccoFilter({onChange: () => renderSlot(), label: 'Пошук у слоті'});
$('#slot-filter').append(slotFilter.element);

export async function showSlots() {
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
        button.onclick = () => openSlot(slot.id).then(renderSlotTabs).catch(reportError);
        return button;
    });
    const add = el('button', {}, '+ Новий слот');
    add.onclick = async () => {
        if (!confirmDiscard()) return;
        try {
            const {id} = await sendJson('/slots', 'POST', {name: `Слот ${slots.length + 1}`});
            slotId = id;
            dirty = false;
            await showSlots();
            await openSlot(id, true);
        } catch (error) {
            reportError(error);
        }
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
    $('#slot-filter').hidden = draft.size === 0;
    slotFilter.setTobaccos([...draft.values()].map(item => item.tobacco));
    // home flavours first, then the added ones
    const items = [...draft.values()].sort((a, b) => b.fromHome - a.fromHome)
        .filter(item => slotFilter.matches(item.tobacco));
    $('#slot-none').hidden = items.length > 0 || draft.size === 0;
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

// ---- the catalog picker inside a slot ----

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

// ---- slot buttons ----

$('#slot-name').oninput = () => changed();

/**
 * Brings the slot's home flavours in line with home: adds the new ones, removes those no longer at home.
 * Flavours added by hand (friends' tobacco, something new) are never touched.
 */
$('#slot-home').onclick = async () => {
    try {
        const {added, removed} = homeChanges(await api('/shelves/MAIN'));
        added.forEach(tobacco => draft.set(tobacco.id, {tobacco, fromHome: true}));
        removed.forEach(item => draft.delete(item.tobacco.id));
        const any = added.length || removed.length;
        syncNote = any
            ? `З дому: додано ${added.length}, прибрано ${removed.length}. Не забудь «Зберегти».`
            : 'Смаки з дому вже актуальні.';
        if (any) changed();
        else renderSlot();
    } catch (error) {
        reportError(error);
    }
};

$('#slot-catalog').onclick = () => {
    const open = $('#slot-picker').hidden;
    $('#slot-picker').hidden = !open;
    $('#slot-catalog').setAttribute('aria-expanded', open);
    if (open) {
        $('#slot-search').focus();
        searchPicker().catch(reportError);
    }
};

$('#slot-search').oninput = debounce(() => searchPicker().catch(reportError));

$('#slot-clear').onclick = () => {
    if (draft.size && confirm('Прибрати всі смаки зі слота? Зміни збережуться після «Зберегти».')) {
        draft.clear();
        syncNote = '';
        changed();
    }
};

$('#slot-save').onclick = async () => {
    try {
        await sendJson(`/slots/${slotId}`, 'PUT', {
            name: $('#slot-name').value,
            items: [...draft.values()].map(({tobacco, fromHome}) => ({tobaccoId: tobacco.id, fromHome})),
        });
        dirty = false;
        syncNote = '';
        await showSlots();
        renderSlot();
    } catch (error) {
        reportError(error);
    }
};

$('#slot-delete').onclick = async () => {
    if (!confirm(`Видалити «${$('#slot-name').value}»? Смаки в каталозі й удома залишаться.`)) return;
    try {
        await api(`/slots/${slotId}`, {method: 'DELETE'});
        slotId = null;
        dirty = false;
        await showSlots();
    } catch (error) {
        reportError(error);
    }
};

window.addEventListener('beforeunload', event => {
    if (dirty) event.preventDefault();
});
