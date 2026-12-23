// When a post or comment was made, as the feed says it: a short label that follows the clock, and
// the full time for its title. Plain module; the clock is shared by every header on the page.

const TICK_MILLIS = 30000;

/** What time it is for the feed: ticked every half minute while a post's header is on the page,
 *  and at once when the page comes back into view, so a label is never a minute stale. */
const clock = Vue.reactive({now: Date.now()});

let users = 0;
let timer = null;

function tick() {
    clock.now = Date.now();
}

function onVisible() {
    if (document.visibilityState == 'visible')
        tick();
}

/** A header is about to draw: a clock that has stood still since the last header went is set
 *  right first, so the header's first frame is not stale. */
function freshen() {
    if (Date.now() - clock.now >= TICK_MILLIS)
        tick();
}

/** A header is on the page: the clock runs until the last one has gone. */
function start() {
    users++;
    if (users == 1) {
        tick();
        timer = setInterval(tick, TICK_MILLIS);
        document.addEventListener('visibilitychange', onVisible);
    }
}

function stop() {
    users = Math.max(0, users - 1);
    if (users == 0) {
        clearInterval(timer);
        timer = null;
        document.removeEventListener('visibilitychange', onVisible);
    }
}

// a post's time is UTC, as java prints it, e.g. 2021-12-03T10:25:30
function fromUTC(postTime) {
    return new Date(postTime.toString() + "+00:00");
}

/** When the post was first made: the first version's time when it has been edited. */
function createdAt(socialPost) {
    let previous = socialPost.previousVersions.toArray([]);
    return fromUTC(previous.length > 0 ? previous[0].postTime : socialPost.postTime);
}

/** When the post was last edited, or null when it has not been. */
function editedAt(socialPost) {
    return socialPost.previousVersions.toArray([]).length > 0 ? fromUTC(socialPost.postTime) : null;
}

/** now, 17m, 2h, Dec 19, or Dec 19, 2025 for a year ago or more. */
function shortTime(date, now, nowLabel) {
    let ago = Number(now) - Number(date);
    if (ago < 60 * 1000)
        return nowLabel || 'now';
    if (ago < 60 * 60 * 1000)
        return Math.floor(ago / (60 * 1000)) + 'm';
    if (ago < 24 * 60 * 60 * 1000)
        return Math.floor(ago / (60 * 60 * 1000)) + 'h';
    let options = new Date(date).getFullYear() == new Date(now).getFullYear()
        ? {month: 'short', day: 'numeric'}
        : {month: 'short', day: 'numeric', year: 'numeric'};
    return new Intl.DateTimeFormat('en-US', options).format(date);
}

/** Dec 19, 2026, 2:05 PM, in the reader's time zone. */
function fullTime(date) {
    return new Intl.DateTimeFormat('en-US', {dateStyle: 'medium', timeStyle: 'short'}).format(date);
}

module.exports = {clock, freshen, start, stop, createdAt, editedAt, shortTime, fullTime};
