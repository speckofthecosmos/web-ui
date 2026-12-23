/** The words of a post or a comment cut into plain text and web links, for PostText to draw as
 *  text nodes and <a> elements, never as markup. Finding the addresses is linkifyjs's
 *  (vendor/common/linkify.min.js, the global `linkify`): bare domains, and the punctuation
 *  after an address left out. Only web addresses become links: one written with http:// or
 *  https:// links to itself as written, one written without a scheme to https:// and itself,
 *  and one with any other scheme (mailto:, ftp:, javascript:, data:) stays text. */

const LONGEST = 48, HEAD = 30, TAIL = 15;

/** The address as shown: whole up to LONGEST characters, longer ones cut in the middle, between
 *  characters so an emoji is never split in two. */
function shorten(address) {
    const chars = Array.from(address);
    return chars.length > LONGEST ? chars.slice(0, HEAD).join('') + '\u2026' + chars.slice(-TAIL).join('') : address;
}

/** Where a found address links to, or null when it is not a web address. */
function hrefOf(found) {
    if (/^https?:\/\//i.test(found.value))
        return found.value;
    // linkify gives an address written without a scheme its default one, http
    if (found.href === 'http://' + found.value)
        return 'https://' + found.value;
    return null;
}

/** [{text}, {text, href, title}, ...]: the whole of text, in order, the links among it. */
function segments(text) {
    const out = [];
    let at = 0;
    for (const found of linkify.find(text, 'url')) {
        const href = hrefOf(found);
        if (href == null)
            continue;
        if (found.start > at)
            out.push({text: text.slice(at, found.start)});
        out.push({text: shorten(found.value), href: href, title: href});
        at = found.end;
    }
    if (at < text.length)
        out.push({text: text.slice(at)});
    return out;
}

module.exports = {segments};
