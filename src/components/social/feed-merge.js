// What a quiet check of the feed shows, against what is on screen. The feed's timeline is a
// flat list of rows; a thread is a root row (a share, or a post at indent 1, or the end line)
// and the rows under it up to the next root, as NewsFeed's blocks group them. A thread is known
// by its root's link, which is also the key its card is drawn under.
//
// rootsOf(entries) -> the root links, in order
// merge(shownRoots, fresh, held) -> {display, held, newCount}: a fresh thread not on screen that
//   sorts above the first thread on screen is held back (as is one held already); every other
//   fresh row shows in place
// without(entries, held) -> the entries less the held threads, and less any thread whose root
//   came earlier in the list, so no two cards share a key

function isRoot(row) {
    if (row.isLastEntry)
        return true;
    if (row.isMedia)
        return false;
    return row.socialPost == null || row.indent == 1;
}

function rootOf(row) {
    return row.isLastEntry ? null : row.link;
}

function threadsOf(entries) {
    let threads = [];
    entries.forEach(row => {
        if (threads.length == 0 || isRoot(row))
            threads.push({root: rootOf(row), rows: [row]});
        else
            threads[threads.length - 1].rows.push(row);
    });
    return threads;
}

function rootsOf(entries) {
    return threadsOf(entries).map(t => t.root).filter(r => r != null);
}

function without(entries, held) {
    let seen = new Set();
    let out = [];
    threadsOf(entries).forEach(t => {
        if (t.root != null) {
            if (held.has(t.root) || seen.has(t.root))
                return;
            seen.add(t.root);
        }
        out.push(...t.rows);
    });
    return out;
}

function merge(shownRoots, fresh, held) {
    let shown = new Set(shownRoots);
    let roots = rootsOf(fresh);
    let firstShown = roots.findIndex(r => shown.has(r));
    let next = new Set();
    roots.forEach((r, i) => {
        if (shown.has(r))
            return;
        if (held.has(r) || (firstShown > -1 && i < firstShown))
            next.add(r);
    });
    return {display: without(fresh, next), held: next, newCount: next.size};
}

module.exports = {
    rootsOf,
    merge,
    without,
};
