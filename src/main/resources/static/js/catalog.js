import {$, api, debounce, el, isOpen, tobaccoRow} from './core.js';
import {tobaccoFilter} from './filters.js';

const PAGE_SIZE = 60;

let page = 0;
let searchId = 0;
let syncTimer;

let shelfItems = [];
const shelfFilter = tobaccoFilter({onChange: renderShelf, label: 'Пошук у моїх смаках'});
$('#shelf-filter').append(shelfFilter.element);

export async function showShelf() {
    const items = await api('/shelves/MAIN');
    if (!isOpen('shelf')) return;
    shelfItems = items;
    shelfFilter.setTobaccos(items);
    renderShelf();
}

function renderShelf() {
    const shown = shelfItems.filter(shelfFilter.matches);
    $('#shelf-filter').hidden = shelfItems.length === 0;
    $('#shelf-empty').hidden = shelfItems.length > 0;
    $('#shelf-none').hidden = shown.length > 0 || shelfItems.length === 0;
    $('#shelf-list').replaceChildren(...shown.map(item => tobaccoRow(item, {onChange: showShelf})));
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
        ...lines.map(line => el('option', {value: JSON.stringify({brand: name, line})}, '   ' + line)),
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
    clearTimeout(syncTimer);
    if (sync.running && isOpen('catalog')) syncTimer = setTimeout(watchSync, 3000);
}

export function showCatalog() {
    loadCatalog();
    loadBrands();
    watchSync();
}

$('#search').oninput = debounce(() => loadCatalog());
$('#brand').onchange = () => loadCatalog();
$('#more').onclick = () => loadCatalog(false);
$('#sync-start').onclick = () => watchSync('POST');
