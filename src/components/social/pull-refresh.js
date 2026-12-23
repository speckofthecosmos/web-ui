// Pull to refresh on a touch screen, done the way PulltoRefresh.js and its kind do it, without
// their own indicator and styles: a pull starts only with the window scrolled to its top, counts
// half the finger's travel, and refreshes on release once it has come THRESHOLD px; a shorter one
// does nothing, as does a swipe more sideways than down. While it is attached the page's own overscroll is contained, which keeps Chrome's
// pull-to-reload off the page (iOS Safari may still do its own).
const THRESHOLD = 64;
const RESISTANCE = 0.5;

/** Listens on target. canStart() says whether a pull may begin now; onMove(distance) follows the
 *  pull, in px after resistance; onEnd(pulled) ends it, pulled being whether it came far enough.
 *  Returns a function that takes it all off again. */
function attach(target, canStart, onMove, onEnd) {
    let startX = null;
    let startY = null;
    let distance = 0;
    const yOf = list => list != null && list.length > 0 ? list[0].clientY : null;
    const xOf = list => list != null && list.length > 0 ? list[0].clientX : null;
    const stop = pulled => {
        if (startY == null)
            return;
        startY = null;
        distance = 0;
        onEnd(pulled);
    };
    const start = e => {
        startY = null;
        if (e.touches == null || e.touches.length !== 1 || window.scrollY > 0 || ! canStart())
            return;
        startX = xOf(e.touches);
        startY = yOf(e.touches);
        distance = 0;
    };
    const move = e => {
        if (startY == null)
            return;
        // a second finger, or the page scrolling after all: no pull
        if (e.touches == null || e.touches.length !== 1 || window.scrollY > 0) {
            stop(false);
            return;
        }
        // more sideways than down, once it has gone far enough to tell: a swipe, not a pull
        const dx = xOf(e.touches) - startX, dy = yOf(e.touches) - startY;
        if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > 10) {
            stop(false);
            return;
        }
        distance = Math.max(0, dy * RESISTANCE);
        onMove(distance);
    };
    const end = () => stop(distance >= THRESHOLD);
    const cancel = () => stop(false);
    target.addEventListener("touchstart", start, {passive: true});
    target.addEventListener("touchmove", move, {passive: true});
    target.addEventListener("touchend", end);
    target.addEventListener("touchcancel", cancel);
    // the viewport takes it from the root, and some engines from the body
    const pages = [document.documentElement, document.body];
    const was = pages.map(el => el.style.overscrollBehaviorY);
    pages.forEach(el => { el.style.overscrollBehaviorY = "contain"; });
    return function detach() {
        target.removeEventListener("touchstart", start);
        target.removeEventListener("touchmove", move);
        target.removeEventListener("touchend", end);
        target.removeEventListener("touchcancel", cancel);
        pages.forEach((el, i) => { el.style.overscrollBehaviorY = was[i]; });
    };
}

module.exports = {attach, THRESHOLD};
