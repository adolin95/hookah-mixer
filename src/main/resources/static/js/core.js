export const $ = selector => document.querySelector(selector);
export const JSON_HEADERS = {'Content-Type': 'application/json'};

const SCALES = {sweetness: 'Солодкість', sourness: 'Кислотність', spiciness: 'Пряність', freshness: 'Свіжість', strengthLevel: 'Міцність'};

export async function api(path, options) {
    const response = await fetch('/api' + path, options);
    const text = await response.text();
    const body = text ? JSON.parse(text) : null;
    if (!response.ok) throw new Error(body?.detail || 'Помилка сервера');
    return body;
}

export const sendJson = (path, method, body) => api(path, {method, headers: JSON_HEADERS, body: JSON.stringify(body)});

/** Builds an element; strings become text nodes, so data from the shop is never treated as HTML. */
export function el(tag, props = {}, ...children) {
    const node = Object.assign(document.createElement(tag), props);
    node.append(...children.filter(child => child != null));
    return node;
}

/** Whether a tab's section is on screen: a slow answer for a tab the user already left is dropped. */
export const isOpen = id => !document.getElementById(id).hidden;

/** Runs fn at most once per pause in typing. */
export function debounce(fn, ms = 250) {
    let timer;
    return (...args) => {
        clearTimeout(timer);
        timer = setTimeout(() => fn(...args), ms);
    };
}

/** The experiment slot a mix was suggested from, or nothing for a mix from home or made by hand. */
export function slotLabel(mix) {
    if (!mix.slot) return null;
    return el('span', {className: 'slot-label', title: 'Мікс зі слота експериментів'}, mix.slot);
}

/** Catalogue strength words on a 0 to 4 scale. */
const STRENGTH = {'Без нікотину': 0, 'Легкий': 1, 'Середній': 2, 'Міцний': 3, 'Дуже міцний': 4};
const STRENGTH_WORDS = ['без нікотину', 'легкий', 'легкий–середній', 'середній', 'середній–міцний', 'міцний', 'міцний–дуже міцний', 'дуже міцний'];

/** The share-weighted strength of a mix on the 0 to 4 scale, or null when no flavour has a known strength. */
export function mixStrength(mix) {
    const known = mix.components.filter(({tobacco}) => tobacco.strength in STRENGTH);
    const share = known.reduce((sum, {percent}) => sum + percent, 0);
    if (!share) return null;
    return known.reduce((sum, {tobacco, percent}) => sum + STRENGTH[tobacco.strength] * percent, 0) / share;
}

/** The strength of a mix in words, in half steps of the catalogue scale, or null when it is unknown. */
export function strengthWord(mix) {
    const strength = mixStrength(mix);
    if (strength == null) return null;
    return strength === 0 ? STRENGTH_WORDS[0] : STRENGTH_WORDS[Math.min(7, Math.max(1, Math.round(strength * 2) - 1))];
}

export const reportError = error => alert(error.message);

/**
 * Shows a spinner, the text and the seconds spent in a message element while a slow request runs.
 * Returns a function that stops it and shows the given text instead (or nothing).
 */
export function showLoading(message, text) {
    const started = Date.now();
    const seconds = el('span', {className: 'loading-time'});
    const tick = () => seconds.textContent = ` ${Math.round((Date.now() - started) / 1000)} с`;
    tick();
    const timer = setInterval(tick, 1000);
    message.replaceChildren(el('span', {className: 'spinner'}), text, seconds);
    message.classList.add('loading');
    return (done = '') => {
        clearInterval(timer);
        message.classList.remove('loading');
        message.textContent = done;
    };
}

export async function copy(text) {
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

/** Toggles whether a flavour is at home ("Мої смаки"). */
export function homeButton(tobacco, onChange, label = 'Є вдома') {
    const home = el('button', {}, label);
    home.setAttribute('aria-pressed', tobacco.onMain);
    home.onclick = async () => {
        home.disabled = true;
        try {
            await api(`/shelves/MAIN/${tobacco.id}`, {method: tobacco.onMain ? 'DELETE' : 'PUT'});
            tobacco.onMain = !tobacco.onMain;
            home.setAttribute('aria-pressed', tobacco.onMain);
            onChange?.();
        } catch (error) {
            reportError(error);
        } finally {
            home.disabled = false;
        }
    };
    return home;
}

/** extra: more buttons for the row, for example "Прибрати" in a slot. */
export function tobaccoRow(tobacco, {onChange, extra = []} = {}) {
    const profile = el('div', {className: 'profile'});
    for (const [key, label] of Object.entries(SCALES)) {
        if (tobacco[key] == null) continue;
        const meter = el('meter', {max: 5, value: tobacco[key], title: `${tobacco[key]} з 5`});
        meter.setAttribute('aria-label', label);
        profile.append(el('span', {}, label), meter);
    }

    const home = homeButton(tobacco, onChange);

    return el('article', {className: 'tobacco'},
        el('img', {src: tobacco.imageUrl || 'data:,', alt: '', loading: 'lazy'}),
        el('div', {},
            el('a', {href: tobacco.sourceUrl, target: '_blank', rel: 'noreferrer'}, tobacco.name),
            el('div', {className: 'notes'}, [tobacco.notes, tobacco.strength].filter(Boolean).join(' · '))),
        profile,
        el('div', {className: 'actions'}, home, ...extra));
}
