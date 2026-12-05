export const $ = selector => document.querySelector(selector);
export const JSON_HEADERS = {'Content-Type': 'application/json'};

const SCALES = {sweetness: 'Солодкість', sourness: 'Кислотність', spiciness: 'Пряність', freshness: 'Свіжість'};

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

export const reportError = error => alert(error.message);

/** extra: more buttons for the row, for example "Прибрати" in a slot. */
export function tobaccoRow(tobacco, {onChange, extra = []} = {}) {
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
            reportError(error);
        } finally {
            home.disabled = false;
        }
    };

    return el('article', {className: 'tobacco'},
        el('img', {src: tobacco.imageUrl || 'data:,', alt: '', loading: 'lazy'}),
        el('div', {},
            el('a', {href: tobacco.sourceUrl, target: '_blank', rel: 'noreferrer'}, tobacco.name),
            el('div', {className: 'notes'}, [tobacco.notes, tobacco.strength].filter(Boolean).join(' · '))),
        profile,
        el('div', {className: 'actions'}, home, ...extra));
}
