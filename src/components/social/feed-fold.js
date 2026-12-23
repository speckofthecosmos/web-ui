// Comments folded under a post. A card shows the post and its first three comments; the rest
// wait behind one button, and each comment's replies behind a button of its own. What a member
// opens stays open for as long as the page does, over the feed's redraws and refreshes, as the
// sets here belong to the page rather than to a card. A comment of the member's own written
// since the page loaded always shows, with the comments it answers.

// links of the posts (or shares) whose comments are all open
const openThreads = Vue.reactive(new Set());
// links of the comments whose replies are open
const openComments = Vue.reactive(new Set());
// a comment created after this was written since the page loaded
const loadedAt = Date.now();

const SHOWN_COMMENTS = 3;
// a comment on the post itself, rather than a reply to a comment
const TOP_INDENT = 2;

/** The thread of an entry as units: a post or a comment, the row of its pictures and whether it
 *  has a Reply, each drawn in one place. rules holds the card's own display rules (displayPost,
 *  displayMedia, displayCommentButton, isHidden, each taking the arguments the card's do), so a
 *  thread with everything open draws the rows the card drew before comments folded. */
function units(entry, rules) {
    let out = [];
    for (let i = 0; i < entry.length; i++) {
        let row = entry[i];
        if (row.isMedia || !rules.displayPost(entry, i, row)) {
            continue;
        }
        let next = entry[i + 1];
        let hasMediaRow = next != null && next.isMedia;
        let mediaShown = hasMediaRow && rules.displayMedia(entry, i + 1, next);
        let hidden = rules.isHidden(row);
        out.push({
            key: row.link,
            row: row,
            index: i,
            hidden: hidden,
            // the thread's last row of pictures is there even when it holds none
            media: !hidden && mediaShown && next.mediaList.length > 0 ? next : null,
            // as before: under the pictures when there is a row of them, else under the words
            reply: !hidden && (!hasMediaRow || mediaShown) && rules.displayCommentButton(entry, row),
        });
    }
    return out;
}

/** When a post was first written, in milliseconds: an edit keeps the first version's time. */
function createdAt(socialPost) {
    let first = socialPost.previousVersions.isEmpty() ? socialPost.postTime : socialPost.previousVersions.toArray([])[0].postTime;
    return new Date(first.toString() + "+00:00").getTime(); // the time is UTC, as the feed shows it
}

/** The links of the units that are comments by me written since the page loaded. */
function pinned(list, me) {
    return new Set(list.filter(u => u.row.indent >= TOP_INDENT && u.row.socialPost != null
        && u.row.author == me && createdAt(u.row.socialPost) > loadedAt).map(u => u.key));
}

/** Every comment in the thread, those of blocked people left out. */
function commentCount(list) {
    return list.filter(u => u.row.indent >= TOP_INDENT && !u.hidden).length;
}

/** What of the thread shows. state: {thread: whether all comments are open, comments: the set of
 *  comments whose replies are open}; pinnedLinks: links always shown, with the comments above
 *  them. Returns the units shown, in order; how many comments the Show more button opens; and, by
 *  the link of each comment shown, how many of the replies under it are hidden. Blocked people's
 *  comments are not counted. A blocked person's comment has no replies button of its own once
 *  all comments are open: what others replied to it shows under it then, as it did before
 *  comments folded, and counts towards Show more until then. */
function fold(list, state, pinnedLinks) {
    let show = new Set();
    let parentOf = new Map(), topOf = new Map();
    let chain = [];
    let tops = 0;
    list.forEach(u => {
        let indent = u.row.indent;
        while (chain.length > 0 && chain[chain.length - 1].row.indent >= indent) {
            chain.pop();
        }
        let parent = chain.length > 0 ? chain[chain.length - 1] : null;
        parentOf.set(u.key, parent);
        chain.push(u);
        if (indent < TOP_INDENT) {
            show.add(u.key);
        } else if (indent == TOP_INDENT) {
            topOf.set(u.key, u);
            if (state.thread || tops < SHOWN_COMMENTS) {
                show.add(u.key);
            }
            tops++;
        } else {
            let top = parent == null ? null : topOf.get(parent.key);
            topOf.set(u.key, top);
            if (top != null && show.has(top.key) && (state.comments.has(top.key) || (state.thread && top.hidden))) {
                show.add(u.key);
            }
        }
    });
    list.forEach(u => {
        if (pinnedLinks.has(u.key)) {
            for (let n = u; n != null; n = parentOf.get(n.key)) {
                show.add(n.key);
            }
        }
    });
    let moreCount = 0;
    let repliesHidden = {};
    list.forEach(u => {
        if (show.has(u.key) || u.hidden) {
            return;
        }
        if (u.row.indent == TOP_INDENT) {
            moreCount++;
        } else if (u.row.indent > TOP_INDENT) {
            let top = topOf.get(u.key);
            if (top != null && show.has(top.key)) {
                repliesHidden[top.key] = (repliesHidden[top.key] || 0) + 1;
            } else if (top != null && top.hidden) {
                moreCount++;
            }
        }
    });
    return {shown: list.filter(u => show.has(u.key)), moreCount: moreCount, repliesHidden: repliesHidden};
}

module.exports = {
    openThreads,
    openComments,
    units,
    fold,
    pinned,
    commentCount,
};
