// Tabs and theme. Every nav button's data-tab is the id of its section.
import {$, reportError} from './core.js';
import {showCatalog, showShelf} from './catalog.js';
import {showMixesTab} from './mixes.js';
import {showShop} from './shop.js';
import {showSlots} from './slots.js';
import {showRejected, showSaved} from './verdicts.js';

const TABS = {
    mixes: showMixesTab,
    shelf: showShelf,
    experiments: showSlots,
    saved: showSaved,
    rejected: showRejected,
    shop: showShop,
    catalog: showCatalog,
};

function openTab(name) {
    for (const id of Object.keys(TABS)) document.getElementById(id).hidden = id !== name;
    document.querySelectorAll('nav button').forEach(button =>
        button.toggleAttribute('aria-current', button.dataset.tab === name));
    Promise.resolve(TABS[name]()).catch(reportError);
}

document.querySelectorAll('nav button').forEach(button => button.onclick = () => openTab(button.dataset.tab));

function setTheme(theme) {
    document.documentElement.dataset.theme = theme;
    localStorage.setItem('theme', theme);
    $('#theme').textContent = theme === 'dark' ? 'Світла тема' : 'Темна тема';
}

$('#theme').onclick = () => setTheme(document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark');
setTheme(document.documentElement.dataset.theme);

openTab('mixes');
