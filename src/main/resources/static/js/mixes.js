// The "Мікси" tab: what to mix from, strength, wish, and the suggested mixes.
import {$, api, el, sendJson, slotLabel} from './core.js';
import {loadVerdicts, verdictButtons} from './verdicts.js';
import {telegramButton} from './share.js';

const form = $('#mix-form');
const slotSelect = form.elements.slot;
const strength = form.elements.strength;

function mixCard(mix, index) {
    return el('article', {className: 'mix'},
        el('div', {className: 'mix-head'},
            el('h2', {}, `Мікс ${index + 1}`),
            slotLabel(mix),
            el('span', {className: 'confidence'}, `Впевненість ${mix.confidence}%`),
            ...verdictButtons(mix)),
        el('ul', {}, ...mix.components.map(({tobacco, percent}) =>
            el('li', {}, el('span', {}, tobacco.name), el('b', {}, percent + '%')))),
        el('div', {className: 'mix-actions'}, telegramButton(mix)));
}

function showMixes(mixes) {
    $('#mix-list').replaceChildren(...mixes.map(mixCard));
}

async function loadSlotChoice() {
    const slots = await api('/slots');
    const selected = slotSelect.value || localStorage.getItem('mixSlot') || '';
    slotSelect.replaceChildren(el('option', {value: ''}, 'Мої смаки'),
        ...slots.map(slot => el('option', {value: slot.id}, `Експеримент: ${slot.name} (${slot.size})`)));
    slotSelect.value = slots.some(slot => String(slot.id) === selected) ? selected : '';
}

export function showMixesTab() {
    loadSlotChoice();
    // the last suggestions stay until new ones come; verdicts first, so their buttons are right
    loadVerdicts().then(() => showMixes(JSON.parse(localStorage.getItem('mixes') || '[]')));
}

function postMixForm(path) {
    const data = new FormData(form);
    return sendJson(path, 'POST', {
        home: !data.get('slot'), // the home flavours, or an experiment slot instead
        slotId: data.get('slot') ? Number(data.get('slot')) : null,
        wish: data.get('wish'),
        strength: Number(data.get('strength')),
    });
}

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

slotSelect.onchange = () => localStorage.setItem('mixSlot', slotSelect.value);

// the strength slider keeps its last value between visits
strength.value = localStorage.getItem('strength') || 70;
const showStrength = () => $('#strength-value').textContent = strength.value;
strength.oninput = () => {
    localStorage.setItem('strength', strength.value);
    showStrength();
};
showStrength();

$('#copy-prompt').onclick = async () => {
    try {
        const {prompt} = await postMixForm('/mixes/prompt');
        await copy(prompt);
        $('#mix-message').textContent = 'Промпт скопійовано. Встав його в чат із Claude.';
    } catch (error) {
        $('#mix-message').textContent = error.message;
    }
};

form.onsubmit = async event => {
    event.preventDefault();
    const button = form.querySelector('button.primary');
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
