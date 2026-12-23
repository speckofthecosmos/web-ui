import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.display.FileRef;
import peergos.shared.display.Reference;
import peergos.shared.display.Text;
import peergos.shared.io.ipfs.Multihash;
import peergos.shared.social.SocialPost;
import peergos.shared.user.UserContext;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Pair;

import java.awt.Color;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

/** The pages over the feed: a post's own and a member's profile, opened from a card or by their
 *  address, and Back to the same place in the list. And two old faults of the feed: a deleted
 *  post that left its pictures and comments behind, and a refresh that failed at its first read
 *  and left the spinner on, which stopped every refresh after it.
 *
 *  alice and bob are friends; alice has twelve posts, the tenth with a picture and two
 *  comments of bob's.
 *
 *  Usage: java -cp ../server/Peergos.jar FeedPagesTest.java [engine] [peergos url]
 */
public class FeedPagesTest {

    // old and fixed, so everything seeded sorts below what is posted while the test runs
    static final LocalDateTime BASE = LocalDateTime.of(2025, 11, 15, 9, 0, 0);
    static final String FEED_SHOWN = "(() => { const f = document.querySelector('#feed'); return !! f && f.getClientRects().length > 0; })()";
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
        List<String> failures = new ArrayList<>();
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-feed-pages-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s;
            Crypto crypto = Builder.initCrypto();
            String path = seed(url, crypto, alice, bob, s);
            String withPicture = words("post10", s);
            d.setWindowRect(1280, 900);
            NewsFeedViewTest.signIn(d, url, bob);
            NewsFeedViewTest.openFeed(d);
            waitForAll(d, s);

            String[] encrypted = {null};
            AppShortcutTest.check(failures, "a time opens the post's page and Back returns to the same card", () -> {
                d.script("window.scrollBy(0, " + CARDS + "[8].getBoundingClientRect().top - 120); return 1;");
                WebDriver.sleep(500);
                String link = String.valueOf(d.script("return window.__link = " + CARDS + "[8].getAttribute('data-entry-link')"));
                double before = top(d);
                d.script(CARDS + "[8].querySelector('.feed-time').click(); return 1;");
                awaitPage(d, "post-page");
                GroupPostTest.expect(String.valueOf(d.script("return Math.round(window.scrollY)")), "0", "scrollY on the page");
                encrypted[0] = String.valueOf(d.script("return location.hash.substring(1)"));
                GroupPostTest.expect(String.valueOf(d.script("return JSON.stringify(" + Page.VUE + ".root().getPropsFromUrl().args) === JSON.stringify({post: arguments[0]})", link)),
                        "true", "the address names the post");
                back(d);
                near(before, top(d), "after Back");
                // and with the three-minute check run while the page is open
                d.script(CARDS + "[8].querySelector('.feed-time').click(); return 1;");
                awaitPage(d, "post-page");
                NewPostsPillTest.check(d);
                back(d);
                near(before, top(d), "after Back from a page a quiet check ran under");
            });

            AppShortcutTest.check(failures, "a name opens the profile page", () -> {
                toFeed(d);
                d.script(CARDS + "[1].querySelector('.feed-author').click(); return 1;");
                awaitPage(d, "profile-page");
                GroupPostTest.expect(String.valueOf(d.script("return document.querySelector('.profile-page').getAttribute('data-name')")), alice, "the page's name");
                back(d);
            });

            AppShortcutTest.check(failures, "an unencrypted address opens the post, signed in and through sign-in, and so does an encrypted one", () -> {
                String post = "{\"app\":\"Post\",\"args\":{\"post\":\"" + path + "\"}}";
                toFeed(d);
                follow(d, post);
                awaitPage(d, "post-page");
                follow(d, "{\"app\":\"Profile\",\"args\":{\"name\":\"" + alice + "\"}}");
                awaitPage(d, "profile-page");
                through(d, url, bob, fragment(post));
                awaitPage(d, "post-page");
                if (encrypted[0] == null)
                    throw new AssertionError("no encrypted address to try");
                through(d, url, bob, encrypted[0]);
                awaitPage(d, "post-page");
            });

            AppShortcutTest.check(failures, "a bad address opens the feed", () -> {
                for (String bad : List.of("{\"app\":\"Post\",\"args\":{}}", "{\"app\":\"Post\",\"args\":{\"post\":\"../x\"}}",
                        "{\"app\":\"Post\"}", "{\"app\":\"Profile\",\"args\":{\"name\":\"../x\"}}")) {
                    d.script("document.querySelectorAll('.Vue-Toastification__close-button').forEach(b => b.click()); return 1;");
                    follow(d, bad);
                    d.waitForScript("the feed for " + bad, FEED_SHOWN + " && !document.querySelector('.post-page, .profile-page')", 30_000);
                    WebDriver.sleep(500);
                    GroupPostTest.expect(String.valueOf(d.script("return document.querySelectorAll('.Vue-Toastification__toast--error').length")), "0", "error toasts for " + bad);
                }
            });

            // what the pages and the shares read a post with, before either is built
            AppShortcutTest.check(failures, "a post read by itself has its picture and comments, and nothing of a blocked member's", () -> {
                toFeed(d);
                NewsFeedViewTest.openFeed(d); // a new page since the sign-ins above
                waitForAll(d, s);
                String c1 = words("comment1", s), c2 = words("comment2", s);
                GroupPostTest.expect(thread(d, withPicture, true), "1 " + withPicture + " | pictures 1 | 2 " + c1 + " | 2 " + c2 + " | pictures 0", "the thread");
                GroupPostTest.expect(thread(d, withPicture, false), "1 " + withPicture + " | pictures 1", "the post without its comments");
                String kept = String.valueOf(d.script("return window.__feed.$store.state.socialData.blocked.join()"));
                try {
                    d.script("window.__feed.$store.commit('SET_BLOCKED', [arguments[0]]); return 1;", alice);
                    GroupPostTest.expect(thread(d, withPicture, true), "1 hidden | 2 " + c1 + " | 2 " + c2 + " | pictures 0", "the thread, its author blocked");
                } finally {
                    d.script("window.__feed.$store.commit('SET_BLOCKED', arguments[0] ? arguments[0].split(',') : []); return 1;", kept);
                }
                GroupPostTest.expect(String.valueOf(d.script("return window.__items = null, window.__feed.$.provides.feedHost.feedItems().then(l => { window.__items = l; }), 1")), "1", "asked");
                d.waitForScript("the member's own list", "window.__items != null", 30_000);
                GroupPostTest.expect(String.valueOf(d.script("return window.__items.filter(i => i.path.includes(arguments[0])).length === 1"
                        + " && window.__items.findIndex(i => i.path.includes(arguments[0])) < window.__items.findIndex(i => i.path.includes(arguments[1]))",
                        path, linkOf(d, withPicture))), "true", "the newest post once, before the older one, in the list");
            });

            // as alice, with the feed's timer in hand: what it runs every three minutes, run when asked
            follow(d, "{\"app\":\"NewsFeed\",\"args\":{}}");
            Page.logout(d);
            d.navigate(url + "/");
            d.waitForScript("login form", "document.querySelector('input[name=username]')", 60_000);
            d.script("const real = window.setInterval; window.__ticks = [];"
                    + " window.setInterval = function(f, ms) { if (ms === 3 * 60 * 1000 && String(f).includes('refresh(')) window.__ticks.push(f); return real.apply(window, arguments); };"
                    + " return 1;");
            Page.login(d, alice, NewsFeedViewTest.PASSWORD);
            NewsFeedViewTest.openFeed(d);
            waitForAll(d, s);

            AppShortcutTest.check(failures, "a deleted post leaves with its pictures and comments", () -> {
                d.script("const f = window.__feed; window.__refresh = f.refresh; f.refresh = () => Promise.resolve(0); return 1;");
                try {
                    long cards = FeedCardTest.count(d, "#feed .feed-card");
                    long rows = ((Number) d.script("return window.__feed.timeline.length")).longValue();
                    NewsFeedViewTest.openPostMenu(d, withPicture);
                    NewsFeedViewTest.menuItem(d, "Delete");
                    d.waitForScript("the deletion to confirm", "!!document.querySelector('.pg-dialog')", 30_000);
                    d.script("[...document.querySelectorAll('.pg-dialog button')].find(b => b.textContent.trim() === 'Yes').click(); return 1;");
                    d.waitForScript("the post gone", "!document.querySelector('#feed').textContent.includes(" + NewsFeedViewTest.js(withPicture) + ")", 60_000);
                    WebDriver.sleep(500);
                    String feed = NewsFeedViewTest.feedText(d);
                    for (String c : List.of(words("comment1", s), words("comment2", s)))
                        if (feed.contains(c))
                            throw new AssertionError("A comment on the deleted post is still in the feed: " + c);
                    GroupPostTest.expect(FeedCardTest.count(d, "#feed .feed-media") + " pictures, " + FeedCardTest.count(d, "#feed .feed-card") + " cards",
                            "0 pictures, " + (cards - 1) + " cards", "the feed after the deletion");
                    // the post, its picture and its two comments
                    GroupPostTest.expect(String.valueOf(d.script("return window.__feed.timeline.length")), String.valueOf(rows - 4), "the rows of the kept list");
                } finally {
                    d.script("window.__feed.refresh = window.__refresh; return 1;");
                }
            });

            AppShortcutTest.check(failures, "a failed refresh does not stop the feed", () -> {
                d.script("document.querySelectorAll('.Vue-Toastification__close-button').forEach(b => b.click()); return 1;");
                d.waitForScript("no toasts left", "!document.querySelector('.Vue-Toastification__toast')", 10_000);
                FeedCommentsTest.settle(d);
                // the read a refresh begins with, failing once
                d.script("const feed = window.__feed.socialFeed; window.__failed = 0;"
                        + " feed.update = function() { delete feed.update; window.__failed++;"
                        + "   const f = peergos.shared.util.Futures.incomplete(); f.completeExceptionally({getMessage: () => 'the read failed'}); return f; };"
                        + " document.querySelector('[aria-label=Refresh]').click(); return 1;");
                d.waitForScript("the failed refresh to end", "window.__failed === 1 && window.__feed.refreshRun == null", 30_000);
                WebDriver.sleep(1000);
                GroupPostTest.expect(String.valueOf(d.script("return window.__feed.showSpinner + ' ' + document.querySelectorAll('.Vue-Toastification__toast--error').length")),
                        "false 1", "the spinner, and the errors shown");
                String news = words("news", s);
                // signed in again, as the browser has written to bob's account since
                FeedCommentsTest.write(FeedCommentsTest.person(url, bob, crypto), news, LocalDateTime.now(ZoneOffset.UTC), null);
                d.waitUntil("a tick of the timer that finds bob's new post", () -> {
                    d.script("window.__ticks.forEach(f => f()); return 1;");
                    WebDriver.sleep(3000);
                    return "1 new post".equals(String.valueOf(d.script("return " + NewPostsPillTest.PILL))) ? true : null;
                }, 60_000);
            });
        } finally {
            if (own != null)
                own.close();
        }
        if (! failures.isEmpty())
            throw new AssertionError("FAIL: " + failures.size() + " check(s) failed: " + failures);
        System.out.println("PASS");
    }

    static String words(String name, String s) {
        return "[" + name + "] " + s;
    }

    static String linkOf(WebDriver d, String words) {
        return String.valueOf(d.script("return window.__feed.timeline.find(r => r.name === arguments[0]).link", words));
    }

    /** feedHost.loadThread of the post with these words: each row as its indent and its words, or
     *  hidden, and each row of pictures as how many it holds. */
    static String thread(WebDriver d, String words, boolean withComments) {
        d.script("const f = window.__feed, path = arguments[0], all = arguments[1]; window.__thread = null;"
                + " f.context.getByPath(path).thenApply(o => { f.$.provides.feedHost.loadThread(o.ref, path, all).then(b => {"
                + "   window.__thread = b == null ? 'null' : b.map(r => r.mediaList ? 'pictures ' + r.mediaList.length"
                + "     : r.indent + ' ' + (r.hiddenBlocked ? 'hidden' + r.name : r.name)).join(' | '); }); return null; }); return 1;",
                linkOf(d, words), withComments);
        d.waitForScript("the post read by itself", "window.__thread != null", 60_000);
        return String.valueOf(d.script("return window.__thread"));
    }

    static double top(WebDriver d) {
        return ((Number) d.script("return " + CARDS + ".find(c => c.getAttribute('data-entry-link') === window.__link).getBoundingClientRect().top")).doubleValue();
    }

    static void near(double before, double after, String when) {
        if (Math.abs(after - before) > 4)
            throw new AssertionError("The card moved from " + before + " to " + after + " " + when);
    }

    /** The page over the feed, and the feed not on screen. */
    static void awaitPage(WebDriver d, String name) {
        d.waitForScript("." + name, "!!document.querySelector('." + name + "') && ! " + FEED_SHOWN, 60_000);
        WebDriver.sleep(300);
    }

    static void back(WebDriver d) {
        d.script("history.back(); return 1;");
        d.waitForScript("the feed after Back", FEED_SHOWN + " && !document.querySelector('.post-page, .profile-page')", 30_000);
        WebDriver.sleep(500);
    }

    static void toFeed(WebDriver d) {
        follow(d, "{\"app\":\"NewsFeed\",\"args\":{}}");
        d.waitForScript("the feed", FEED_SHOWN + " && !document.querySelector('.post-page, .profile-page')", 30_000);
    }

    static String fragment(String props) {
        return java.net.URLEncoder.encode(props, StandardCharsets.UTF_8).replace("+", "%20");
    }

    static void follow(WebDriver d, String props) {
        d.script("window.location.hash = '#' + arguments[0]; return 1;", fragment(props));
    }

    /** Signed out, the address opened, and signed in there. */
    static void through(WebDriver d, String url, String user, String fragment) {
        Page.logout(d);
        d.navigate("about:blank");
        d.navigate(url + "/#" + fragment);
        d.waitForScript("login form", "document.querySelector('input[name=username]')", 60_000);
        Page.login(d, user, NewsFeedViewTest.PASSWORD);
    }

    static void waitForAll(WebDriver d, String s) {
        List<String> all = new ArrayList<>(List.of(words("comment1", s), words("comment2", s)));
        for (int i = 1; i <= 12; i++)
            all.add(words("post" + i, s));
        d.waitUntil("alice's twelve posts, the picture and bob's comments", () -> {
            String text = NewsFeedViewTest.feedText(d);
            if (all.stream().allMatch(text::contains) && Boolean.TRUE.equals(d.script("return document.querySelectorAll('#feed .feed-media img').length === 1")))
                return true;
            GroupPostTest.refresh(d);
            return null;
        }, 180_000);
        FeedCommentsTest.settle(d);
    }

    /** Returns the path of alice's newest post. */
    static String seed(String url, Crypto crypto, String alice, String bob, String s) throws Exception {
        NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
        for (String name : List.of(alice, bob))
            UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
        SocialViewTest.People.follow(NewsFeedViewTest.signInApi(url, alice, crypto), NewsFeedViewTest.signInApi(url, bob, crypto), true);
        FeedCommentsTest.Person a = FeedCommentsTest.person(url, alice, crypto), b = FeedCommentsTest.person(url, bob, crypto);
        String path = null;
        for (int i = 1; i <= 12; i++) {
            LocalDateTime at = BASE.plusHours(i);
            if (i != 10) {
                path = FeedCommentsTest.write(a, words("post" + i, s), at, null).path().toString();
                continue;
            }
            FileRef pic = FeedCardTest.picture(a.u(), a.feed(), at, Color.ORANGE);
            SocialPost post = new SocialPost(alice, List.of(new Text(words("post" + i, s)), new Reference(pic)), at,
                    SocialPost.Resharing.Friends, Optional.empty(), List.of(), List.of());
            Pair<Path, FileWrapper> made = a.feed().createNewPost(post).join();
            a.u().shareReadAccessWith(made.left, Set.of(a.u().getSocialState().join().getFriendsGroupUid())).join();
            Multihash hash = post.contentHash(crypto.hasher).join();
            FileRef parent = new FileRef("/" + made.left, made.right.readOnlyPointer(), hash);
            for (int c = 1; c <= 2; c++)
                FeedCommentsTest.write(b, words("comment" + c, s), at.plusMinutes(c), parent, alice);
        }
        // alice's feed adds bob's comments to her post
        NewsFeedViewTest.signInApi(url, alice, crypto).getSocialFeed().join().update().join();
        return path;
    }
}
