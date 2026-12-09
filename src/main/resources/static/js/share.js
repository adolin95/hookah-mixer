// Sending a mix to Telegram as text: the t.me share link opens Telegram with the message ready to send.
import {el, strengthWord} from './core.js';

/** The mix as a message: title, flavours with shares, strength, the guest's rating and note. */
export function mixText(mix) {
    const lines = [mix.slot ? `Мікс на кальян (${mix.slot})` : 'Мікс на кальян', ''];
    for (const {tobacco, percent} of mix.components) lines.push(`• ${tobacco.name} — ${percent}%`);
    const strength = strengthWord(mix);
    const rating = mix.rating ? '★'.repeat(mix.rating) + '☆'.repeat(5 - mix.rating) : null;
    const extra = [
        strength ? `Міцність: ${strength}` : null,
        rating ? `Оцінка: ${rating}` : null,
        mix.note?.trim() ? `Нотатка: ${mix.note.trim()}` : null,
    ].filter(Boolean);
    if (extra.length) lines.push('', ...extra);
    return lines.join('\n');
}

/**
 * A link that opens Telegram with the mix in a new message; the guest picks the chat there.
 * The text goes in the url parameter: Telegram needs one, and puts it in the message as it is.
 */
export function telegramButton(mix) {
    const link = el('a', {className: 'like telegram', target: '_blank', rel: 'noreferrer'}, 'Telegram');
    link.title = 'Надіслати мікс у Telegram';
    // built on click, so an edited note or a new rating goes too
    link.onclick = () => link.href = 'https://t.me/share/url?' + new URLSearchParams({url: mixText(mix)});
    link.href = 'https://t.me/share/url?' + new URLSearchParams({url: mixText(mix)});
    return link;
}
