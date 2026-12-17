// The "Покупки" tab: scan what the shop has in stock, then ask Claude what to buy to go with home or a slot.
import {$, api, copy, el, homeButton, isOpen, sendJson, showLoading} from './core.js';

const form = $('#shop-form');
const slotSelect = form.elements.slot;
const wish = form.elements.wish;
let scanTimer;

const DATE = new Intl.DateTimeFormat('uk-UA', {day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit'});

async function watchScan(method = 'GET') {
    const {scan, stock} = await api('/shop' + (method === 'POST' ? '/scan' : ''), {method});
    $('#scan-start').disabled = scan.running;
    $('#scan-spinner').hidden = !scan.running;
    $('#scan-status').textContent = scan.running
        ? `Сканую: сторінка ${scan.pages}, у наявності ${scan.found} пачок…`
        : (stock.packs
            ? `Останнє сканування ${DATE.format(new Date(stock.scannedAt))}: у наявності ${stock.packs} пачок,`
              + ` ${stock.known} з них є в каталозі.`
            : 'Магазин ще не скановано.')
          + (scan.error ? ` ${scan.error}` : '');
    clearTimeout(scanTimer);
    if (scan.running && isOpen('shop')) scanTimer = setTimeout(watchScan, 2000);
}

async function loadSlotChoice() {
    const slots = await api('/slots');
    const selected = slotSelect.value || localStorage.getItem('shopSlot') || '';
    slotSelect.replaceChildren(el('option', {value: ''}, 'Мої смаки'),
        ...slots.map(slot => el('option', {value: slot.id}, `Мої смаки + експеримент «${slot.name}»`)));
    slotSelect.value = slots.some(slot => String(slot.id) === selected) ? selected : '';
}

const price = packs => packs
    .map(pack => [pack.name.match(/(\d+)\s*(гр|г|кг)\.?\s*$/i)?.[0], pack.price != null && `${pack.price} грн`]
        .filter(Boolean).join(' — '))
    .join(' · ');

function pickCard({offer, reason, mixes}) {
    const tobacco = offer.tobacco;
    return el('article', {className: 'tobacco shop-pick'},
        tobacco?.imageUrl ? el('img', {src: tobacco.imageUrl, alt: '', loading: 'lazy'}) : el('span', {className: 'no-image'}),
        el('div', {},
            el('a', {href: offer.packs[0].url, target: '_blank', rel: 'noreferrer'}, offer.name),
            el('div', {className: 'notes'}, [tobacco?.notes, tobacco?.strength].filter(Boolean).join(' · ')),
            el('div', {className: 'shop-price'}, price(offer.packs)),
            el('p', {className: 'shop-reason'}, reason),
            mixes.length ? el('ul', {className: 'shop-mixes'}, ...mixes.map(mix => el('li', {}, mix))) : null,
            tobacco ? addHome(tobacco) : el('p', {className: 'notes'}, 'Цього смаку ще немає в каталозі: онови каталог, щоб додати його додому.')));
}

/** Adds a bought flavour to "Мої смаки"; pressed again, takes it back off. */
function addHome(tobacco) {
    const label = () => tobacco.onMain ? '✓ Є вдома' : '+ До моїх смаків';
    const button = homeButton(tobacco, () => {
        button.textContent = label();
        localStorage.setItem('shopPicks', JSON.stringify(picks));
    }, label());
    button.classList.add('shop-home');
    return el('div', {className: 'shop-actions'}, button);
}

let picks = [];

function showPicks(shown) {
    picks = shown;
    $('#shop-list').replaceChildren(...picks.map(pickCard));
}

export async function showShop() {
    loadSlotChoice();
    watchScan();
    const saved = JSON.parse(localStorage.getItem('shopPicks') || '[]');
    // the picks are kept in the browser; whether a flavour is at home may have changed since
    const home = new Set((await api('/shelves/MAIN')).map(tobacco => tobacco.id));
    saved.forEach(({offer}) => offer.tobacco && (offer.tobacco.onMain = home.has(offer.tobacco.id)));
    if (isOpen('shop')) showPicks(saved);
}

const request = () => ({slotId: slotSelect.value ? Number(slotSelect.value) : null, wish: wish.value});

wish.value = localStorage.getItem('shopWish') || '';
wish.oninput = () => localStorage.setItem('shopWish', wish.value);
slotSelect.onchange = () => localStorage.setItem('shopSlot', slotSelect.value);
$('#scan-start').onclick = () => watchScan('POST').catch(error => $('#scan-status').textContent = error.message);

$('#shop-copy').onclick = async () => {
    try {
        const {prompt} = await sendJson('/shop/prompt', 'POST', request());
        await copy(prompt);
        $('#shop-message').textContent = 'Промпт скопійовано. Встав його в чат із Claude.';
    } catch (error) {
        $('#shop-message').textContent = error.message;
    }
};

form.onsubmit = async event => {
    event.preventDefault();
    const button = form.querySelector('button.primary');
    button.disabled = true;
    const stop = showLoading($('#shop-message'), 'Підбираю покупки, зазвичай пів хвилини–хвилина…');
    try {
        const picks = await sendJson('/shop/picks', 'POST', request());
        localStorage.setItem('shopPicks', JSON.stringify(picks));
        showPicks(picks);
        stop();
    } catch (error) {
        stop(error.message);
    } finally {
        button.disabled = false;
    }
};
