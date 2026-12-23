import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.user.UserContext;

import java.net.URI;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

/** The feed's finish: placeholder cards until the first page is shown, tap targets a finger can
 *  hit on a phone, pull to refresh at the top of the list, and the keys n, j, k, r and ?.
 *
 *  ada and ben are friends; ben has five posts, and ada five comments on his newest, so the card
 *  has a fold button and ada's own comments their menus. cy has nothing at all.
 *
 *  Usage: java -cp ../server/Peergos.jar FeedFinishTest.java [engine] [peergos url]
 */
public class FeedFinishTest {

    // old and fixed, so everything seeded sorts below what is posted while the test runs
    static final LocalDateTime BASE = LocalDateTime.of(2025, 11, 15, 9, 0, 0);
    static final String FIRST = "(() => { const c = document.querySelector('#feed .feed-card .post-content'); return c ? c.textContent.trim() : ''; })()";
    static final String CARDS = "[...document.querySelectorAll('#feed .feed-card[data-entry-link]')]";

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-feed-finish-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String me = "ada" + s, ben = "ben" + s, cy = "cy" + s;
            Crypto crypto = Builder.initCrypto();
            FeedCommentsTest.Person b = seed(url, crypto, me, ben, cy, s);
            List<String> posts = new ArrayList<>();
            for (int i = 1; i <= 5; i++)
                posts.add(words("post" + i, s));
            d.setWindowRect(1280, 900);

            // 1. an account with nothing: the empty card, no placeholder left
            NewsFeedViewTest.signIn(d, url, cy);
            NewsFeedViewTest.openFeed(d);
            d.waitForScript("the empty feed's card", "(() => { const h = document.querySelector('.newsfeed-view .pg-empty h2');"
                    + " return h && h.textContent.trim() === 'This is your news feed.' && ! document.querySelector('.feed-skeleton'); })()", 120_000);
            System.out.println("  ok   an account with no posts ends on the This is your news feed. card, no placeholder left");
            Page.logout(d);

            // the feed is the first page: read once, then left and opened again under a watch
            NewsFeedViewTest.signIn(d, url, me);
            NewsFeedViewTest.openFeed(d);
            waitForAll(d, posts);
            FeedCommentsTest.settle(d);
            Page.gotoDrive(d);
            d.script("window.__seen = {skeletons: 0, status: '', spinnerBeforeCard: false, card: false};"
                    + " const look = () => { const seen = window.__seen;"
                    + "   const sk = document.querySelectorAll('.newsfeed-view .feed-card.feed-skeleton[aria-hidden=true]');"
                    + "   if (sk.length > seen.skeletons) { seen.skeletons = sk.length;"
                    + "     seen.status = [...document.querySelectorAll('.newsfeed-view [role=status]')].map(e => e.textContent.trim()).join('|'); }"
                    + "   if (document.querySelector('#feed .feed-card')) seen.card = true;"
                    + "   if (! seen.card && document.querySelector('.newsfeed-view #spinner')) seen.spinnerBeforeCard = true; };"
                    + " if (window.__watch) window.__watch.disconnect();"
                    + " window.__watch = new MutationObserver(look);"
                    + " window.__watch.observe(document.body, {childList: true, subtree: true, attributes: true}); return 1;");
            Page.gotoView(d, "Newsfeed", "addNewPost", "__feed");
            d.waitForScript("the feed", "!window.__feed.buildingFeed && !!document.querySelector('#feed .feed-card')", 120_000);
            waitForAll(d, posts);
            FeedCommentsTest.settle(d);
            d.waitForScript("no placeholder left", "!document.querySelector('.feed-skeleton')", 30_000);
            d.script("window.__watch.disconnect(); return 1;");
            GroupPostTest.expect(String.valueOf(d.script("const s = window.__seen; return s.skeletons + ' ' + s.status + ' ' + s.spinnerBeforeCard;")),
                    "3 Loading posts false", "placeholders seen, what the status said, and a spinner before the first card");
            System.out.println("  ok   three placeholder cards and Loading posts until the first card, no spinner before it, none left after");
            // a first load still running past an empty first slice, with real cards already shown
            d.script("window.__feed.firstPageShown = false; return 1;");
            WebDriver.sleep(500);
            GroupPostTest.expect(String.valueOf(d.script("return document.querySelectorAll('.feed-skeleton').length + ' ' + document.querySelectorAll('#feed .feed-card').length")),
                    "0 " + d.script("return document.querySelectorAll('#feed .feed-card').length"), "placeholders and cards while the first load runs on with cards shown");
            d.script("window.__feed.firstPageShown = true; return 1;");
            System.out.println("  ok   no placeholder beside real cards while the first load is still running");

            // 2. a phone: every control a finger needs at least 44 by 44
            d.setWindowRect(390, 844);
            WebDriver.sleep(1000);
            long width = ((Number) d.script("return window.innerWidth")).longValue();
            @SuppressWarnings("unchecked")
            List<String> small = (List<String>) d.script("const out = [];"
                    + " const check = (what, els) => { if (els.length === 0) out.push('no ' + what);"
                    + "   els.forEach(e => { const r = e.getBoundingClientRect();"
                    + "     if (r.width < 43.99 || r.height < 43.99) out.push(what + ' ' + (e.textContent.trim() || e.getAttribute('aria-label')) + ' ' + r.width + 'x' + r.height); }); };"
                    + " check('.feed-post__more', [...document.querySelectorAll('#feed .feed-post__more')]);"
                    + " check('.feed-action', [...document.querySelectorAll('#feed .feed-action')]);"
                    + " check('Show 2 more comments', [...document.querySelectorAll('#feed button')].filter(b => b.textContent.trim() === 'Show 2 more comments'));"
                    + " return out;");
            if (! small.isEmpty())
                throw new AssertionError("Under 44 by 44 at " + width + " px wide: " + small);
            System.out.println("  ok   at " + width + " px wide (390 asked) the post menus, every action and Show 2 more comments are at least 44 by 44");

            // 3. pull to refresh, at that width
            d.script("window.__calls = []; const f = window.__feed; if (! window.__refresh) { window.__refresh = f.refresh;"
                    + " f.refresh = function() { window.__calls.push(arguments[0]); return window.__refresh.apply(this, arguments); }; } return 1;");
            String pulled = words("pulled", s);
            FeedCommentsTest.write(b, pulled, LocalDateTime.now(ZoneOffset.UTC), null);
            boolean real = Boolean.TRUE.equals(d.scriptQuiet(GridSelectionTest.canSynthesiseTouch()));
            if (! real)
                System.out.println("  ok   pull to refresh: n/a in this engine");
            // with no Touch to build, the same pull from events made by hand, which the feed reads alike
            d.waitUntil("a pull that shows " + pulled, () -> {
                d.script("window.scrollTo(0, 0); window.__calls = []; return 1;");
                WebDriver.sleep(300);
                pull(d, real, "touchstart", 100);
                pull(d, real, "touchmove", 180);
                pull(d, real, "touchmove", 260);
                d.waitForScript("the pull's circle", "!!document.querySelector('.feed-pull')", 5_000);
                pull(d, real, "touchend", 260);
                d.waitUntil("the pull's refresh to end", () -> Boolean.TRUE.equals(d.script("const f = window.__feed;"
                        + " return window.__calls.length > 0 && f.refreshRun == null && ! document.querySelector('.feed-pull');")) ? true : null, 120_000);
                GroupPostTest.expect(String.valueOf(d.script("return JSON.stringify(window.__calls)")), "[true]", "what the pull called refresh with");
                WebDriver.sleep(500);
                return pulled.equals(String.valueOf(d.script("return " + FIRST))) ? true : null;
            }, 180_000);
            GroupPostTest.expect(String.valueOf(d.script("return !!document.querySelector('.feed-new-posts')")), "false", "a pill after the pull");
            System.out.println("  ok   a pull of 160 px at the top shows the circle, refreshes quietly and puts the new post first, with no pill"
                    + (real ? "" : " (touch events built by hand)"));
            d.script("window.scrollTo(0, 200); return 1;");
            WebDriver.sleep(300);
            GroupPostTest.expect(String.valueOf(d.script("return Math.round(window.scrollY)")), "200", "scrollY before the second pull");
            d.script("window.__calls = []; return 1;");
            pull(d, real, "touchstart", 100);
            pull(d, real, "touchmove", 180);
            pull(d, real, "touchmove", 260);
            WebDriver.sleep(300);
            boolean shown = Boolean.TRUE.equals(d.script("return !!document.querySelector('.feed-pull')"));
            pull(d, real, "touchend", 260);
            WebDriver.sleep(1000);
            GroupPostTest.expect(shown + " " + d.script("return JSON.stringify(window.__calls)"), "false []", "the circle and the calls of a pull from scrollY 200");
            System.out.println("  ok   the same pull from 200 px down shows nothing and calls nothing");
            // sideways more than down: a swipe, not a pull
            d.script("window.scrollTo(0, 0); window.__calls = []; return 1;");
            WebDriver.sleep(300);
            pull(d, real, "touchstart", 200, 100);
            pull(d, real, "touchmove", 380, 140);
            pull(d, real, "touchmove", 380, 260);
            WebDriver.sleep(300);
            boolean sideways = Boolean.TRUE.equals(d.script("return !!document.querySelector('.feed-pull')"));
            pull(d, real, "touchend", 380, 260);
            WebDriver.sleep(1000);
            GroupPostTest.expect(sideways + " " + d.script("return JSON.stringify(window.__calls)"), "false []", "the circle and the calls of a sideways swipe");
            System.out.println("  ok   a swipe more sideways than down shows nothing and calls nothing");
            // a pull while the server cannot be reached says so, as the Refresh button does
            d.script("document.querySelectorAll('.Vue-Toastification__close-button').forEach(b => b.click()); return 1;");
            d.waitForScript("no toasts left", "!document.querySelector('.Vue-Toastification__toast')", 10_000);
            d.script("if (! window.__online) { const open = window.__online = XMLHttpRequest.prototype.open;"
                    + "   XMLHttpRequest.prototype.open = function(method, u, ...rest) {"
                    + "     if (window.__offline) u = 'http://127.0.0.1:1/' + String(u).replace(/^https?:\\/\\/[^/]+\\//, '').replace(/^\\//, '');"
                    + "     return open.call(this, method, u, ...rest); }; }"
                    + " window.__offline = true; return 1;");
            try {
                pull(d, real, "touchstart", 100);
                pull(d, real, "touchmove", 180);
                pull(d, real, "touchmove", 260);
                pull(d, real, "touchend", 260);
                d.waitForScript("a failed pull to say so", "!!document.querySelector('.Vue-Toastification__toast--error') && !document.querySelector('.feed-pull')", 60_000);
            } finally {
                d.script("window.__offline = false; return 1;");
            }
            d.script("document.querySelectorAll('.Vue-Toastification__close-button').forEach(b => b.click()); return 1;");
            System.out.println("  ok   a pull while the server cannot be reached shows an error toast and the circle goes");
            // a pull whose refresh never ends gives up: the circle goes, it says so, and pull works again
            d.waitForScript("no toasts left", "!document.querySelector('.Vue-Toastification__toast')", 10_000);
            d.script("const f = window.__feed; window.__refreshing = f.refresh; f.pullGiveUpMs = 1500; window.__calls = [];"
                    + " f.refresh = function() { window.__calls.push(arguments[0]); return new Promise(() => {}); }; return 1;");
            String gaveUp;
            try {
                pull(d, real, "touchstart", 100);
                pull(d, real, "touchmove", 180);
                pull(d, real, "touchmove", 260);
                pull(d, real, "touchend", 260);
                long pulledAt = System.currentTimeMillis();
                GroupPostTest.expect(String.valueOf(d.script("return window.__feed.pullSpinning + ' ' + JSON.stringify(window.__calls)")),
                        "true [true]", "the circle and the calls just after a pull whose refresh never ends");
                d.waitForScript("the pull to give up", "!window.__feed.pullSpinning && !document.querySelector('.feed-pull')", 10_000);
                long spun = System.currentTimeMillis() - pulledAt;
                if (spun < 1000)
                    throw new AssertionError("The pull gave up after " + spun + " ms, before its 1500");
                d.waitForScript("the give-up's toast", "!!document.querySelector('.Vue-Toastification__toast--error')", 5_000);
                gaveUp = String.valueOf(d.script("return document.querySelector('.Vue-Toastification__toast--error').textContent.trim()"));
            } finally {
                d.script("const f = window.__feed; f.refresh = window.__refreshing; f.pullGiveUpMs = null; return 1;");
            }
            GroupPostTest.expect(gaveUp.contains("Couldn't refresh. Check your connection and try again.") + "", "true", "the give-up's toast says so: " + gaveUp);
            d.script("document.querySelectorAll('.Vue-Toastification__close-button').forEach(b => b.click()); window.__calls = []; return 1;");
            d.waitForScript("no toasts left", "!document.querySelector('.Vue-Toastification__toast')", 10_000);
            pull(d, real, "touchstart", 100);
            pull(d, real, "touchmove", 180);
            pull(d, real, "touchmove", 260);
            d.waitForScript("the next pull's circle", "!!document.querySelector('.feed-pull')", 5_000);
            pull(d, real, "touchend", 260);
            d.waitUntil("the next pull's refresh to end", () -> Boolean.TRUE.equals(d.script("const f = window.__feed;"
                    + " return window.__calls.length > 0 && f.refreshRun == null && ! f.pullSpinning && ! document.querySelector('.feed-pull');")) ? true : null, 120_000);
            GroupPostTest.expect(String.valueOf(d.script("const t = document.querySelector('.Vue-Toastification__toast--error');"
                    + " return JSON.stringify(window.__calls) + ' ' + (t ? t.textContent.trim() : 'no error')")),
                    "[true] no error", "what the next pull called refresh with, and an error after it");
            System.out.println("  ok   a pull whose refresh never ends stops turning after its 1.5 s, says Couldn't refresh, and the next pull refreshes");

            // 4. the keys
            d.setWindowRect(1280, 900);
            WebDriver.sleep(500);
            d.script("window.scrollTo(0, 0); if (document.activeElement) document.activeElement.blur(); return 1;");
            WebDriver.sleep(300);
            press(d, "n");
            d.waitForScript("the composer from n", "!!document.querySelector('#social-post-text')", 10_000);
            press(d, "\uE00C");
            d.waitForScript("the composer closed by escape", "!document.querySelector('#social-post-text')", 10_000);
            d.script("if (document.activeElement) document.activeElement.blur(); return 1;");
            press(d, "j");
            expectFocused(d, 0, "after j");
            press(d, "j");
            expectFocused(d, 1, "after j j");
            press(d, "k");
            expectFocused(d, 0, "after j j k");
            System.out.println("  ok   n opens the composer and escape closes it; j, j, k focus the first, second and first card");

            press(d, "r");
            d.waitForScript("the composer from r", "!!document.querySelector('#social-post-text')", 10_000);
            GroupPostTest.expect(String.valueOf(d.script("return document.querySelector('.social-post .pg-dialog__title').textContent.trim()")),
                    "Post a Reply", "the composer's title from r");
            d.waitForScript("the composer's box focused", "document.activeElement === document.querySelector('#social-post-text')", 10_000);
            press(d, "j");
            GroupPostTest.expect(String.valueOf(d.script("const t = document.querySelector('#social-post-text');"
                    + " return t.value + ' ' + (document.activeElement === t) + ' ' + document.querySelectorAll('.pg-dialog').length;")),
                    "j true 1", "the box's value, its focus and the dialogs open after j in it");
            d.script("[...document.querySelectorAll('.social-post button')].find(b => b.textContent.trim() === 'Cancel').click(); return 1;");
            d.waitForScript("the composer closed", "!document.querySelector('#social-post-text')", 10_000);
            System.out.println("  ok   r opens Post a Reply, and j typed in its box is the box's");

            d.script("if (document.activeElement) document.activeElement.blur(); return 1;");
            press(d, "?");
            d.waitForScript("the shortcuts", "!!document.querySelector('.pg-dialog')", 10_000);
            GroupPostTest.expect(String.valueOf(d.script("return document.querySelector('.pg-dialog .pg-dialog__title').textContent.trim()")),
                    "Keyboard shortcuts", "the shortcuts' title");
            GroupPostTest.expect(String.valueOf(d.script("return [...document.querySelectorAll('.pg-dialog .keyboard-help__row')]"
                    + ".map(r => [...r.children].map(c => c.textContent.trim()).join(' ')).join(' | ')")),
                    "n New post | j Next post | k Previous post | r Reply | ? Show shortcuts", "the shortcuts' rows");
            press(d, "\uE00C");
            d.waitForScript("the shortcuts closed by escape", "!document.querySelector('.pg-dialog')", 10_000);
            System.out.println("  ok   ? opens Keyboard shortcuts with its five rows, and escape closes it");

            d.script("if (document.activeElement) document.activeElement.blur(); return 1;");
            press(d, "j");
            expectFocused(d, 0, "j before Ctrl+j");
            WebDriver.sleep(1000);
            String before = String.valueOf(d.script("return Math.round(window.scrollY) + ' ' + " + CARDS + ".indexOf(document.activeElement)"));
            d.performActions(List.of(Map.of("type", "key", "id", "keyboard", "actions", List.of(
                    Map.of("type", "keyDown", "value", "\uE009"), Map.of("type", "keyDown", "value", "j"),
                    Map.of("type", "keyUp", "value", "j"), Map.of("type", "keyUp", "value", "\uE009")))));
            WebDriver.sleep(300);
            press(d, "l");
            WebDriver.sleep(700);
            GroupPostTest.expect(String.valueOf(d.script("return Math.round(window.scrollY) + ' ' + " + CARDS + ".indexOf(document.activeElement)"
                    + " + ' ' + document.querySelectorAll('.pg-dialog').length")), before + " 0", "scrollY, the focused card and the dialogs after Ctrl+j and l");
            System.out.println("  ok   Ctrl+j and l change nothing");
            // the post's own menu open: no key opens anything over it
            NewsFeedViewTest.openPostMenu(d, words("comment1", s));
            press(d, "n");
            press(d, "?");
            WebDriver.sleep(700);
            GroupPostTest.expect(String.valueOf(d.script("return !!document.querySelector('#social-post-text') + ' ' + document.querySelectorAll('.pg-dialog').length")),
                    "false 0", "the composer and the dialogs after n and ? with the post's menu open");
            d.script("const m = document.querySelector('#editMenu'); if (m) m.focus(); return 1;");
            press(d, "\uE00C");
            d.waitForScript("the menu closed by escape", "!document.querySelector('#editMenu')", 10_000);
            System.out.println("  ok   with a post's menu open, n and ? open nothing");
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    static String words(String name, String s) {
        return "[" + name + "] " + s;
    }

    static void waitForAll(WebDriver d, List<String> posts) {
        d.waitUntil("ben's five posts", () -> {
            String text = NewsFeedViewTest.feedText(d);
            if (posts.stream().allMatch(text::contains) && text.contains("Show 2 more comments"))
                return true;
            GroupPostTest.refresh(d);
            return null;
        }, 180_000);
    }

    static void press(WebDriver d, String key) {
        DriveMenuKeyboardTest.press(d, key);
    }

    static void expectFocused(WebDriver d, int index, String when) {
        d.waitUntil("card " + index + " focused " + when, () -> Boolean.TRUE.equals(d.script("return " + CARDS + ".indexOf(document.activeElement) === arguments[0]", index)) ? true : null, 5_000);
    }

    /** One touch event on #feed, built as the engine allows: a real TouchEvent, or a plain event
     *  carrying the same touch lists. */
    static void pull(WebDriver d, boolean real, String type, int y) {
        pull(d, real, type, 200, y);
    }

    static void pull(WebDriver d, boolean real, String type, int x0, int y) {
        d.script(GridSelectionTest.touchHelpers()
                + "const el = document.querySelector('#feed'); const x = arguments[3], y = arguments[1];"
                + "if (arguments[0]) { touch(el, arguments[2], x, y); return 1; }"
                + "const t = {identifier: 1, target: el, clientX: x, clientY: y};"
                + "const empty = arguments[2] === 'touchend' || arguments[2] === 'touchcancel';"
                + "const e = new Event(arguments[2], {bubbles: true, cancelable: true});"
                + "Object.defineProperty(e, 'touches', {value: empty ? [] : [t]});"
                + "Object.defineProperty(e, 'targetTouches', {value: empty ? [] : [t]});"
                + "Object.defineProperty(e, 'changedTouches', {value: [t]});"
                + "el.dispatchEvent(e); return 1;", real, y, type, x0);
    }

    /** The three; ada and ben friends, ben's five posts and ada's five comments on the newest. */
    static FeedCommentsTest.Person seed(String url, Crypto crypto, String me, String ben, String cy, String s) throws Exception {
        NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
        for (String name : List.of(me, ben, cy))
            UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
        SocialViewTest.People.follow(NewsFeedViewTest.signInApi(url, me, crypto), NewsFeedViewTest.signInApi(url, ben, crypto), true);
        FeedCommentsTest.Person a = FeedCommentsTest.person(url, me, crypto), b = FeedCommentsTest.person(url, ben, crypto);
        FeedCommentsTest.Posted newest = null;
        for (int i = 1; i <= 5; i++)
            newest = FeedCommentsTest.write(b, words("post" + i, s), BASE.plusHours(i), null);
        for (int i = 1; i <= 5; i++)
            FeedCommentsTest.write(a, words("comment" + i, s), BASE.plusHours(5).plusMinutes(i), newest.ref());
        // ben's feed adds ada's comments to his post; signed in again after, as a session whose
        // feed another one has moved on hangs on its next post
        return FeedCommentsTest.person(url, ben, crypto);
    }
}
