import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.display.FileRef;
import peergos.shared.display.Reference;
import peergos.shared.display.Text;
import peergos.shared.social.SocialPost;
import peergos.shared.user.UserContext;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Pair;

import java.awt.Color;
import java.net.URI;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

/** New posts held back under a pill: the feed's quiet check shows new comments in place and
 *  holds a friend's new posts above the list, counted on a pill, until the member taps it. The
 *  list does not move under the reader while it waits, nor when a card above them grows.
 *
 *  Two friends. Forty-five old filler posts of ben's first, so the feed has a second page, then
 *  three posts of ben's (the oldest of the three with a picture) and two of ada's, which ben
 *  comments on as the test goes; ada's own feed adds those comments to her posts. The quiet
 *  check is called as window.__feed.refresh(true), the timer's own call.
 *
 *  Usage: java -cp ../server/Peergos.jar NewPostsPillTest.java [engine] [peergos url]
 */
public class NewPostsPillTest {

    // old and fixed, so everything seeded sorts below what is posted while the test runs
    static final LocalDateTime BASE = LocalDateTime.of(2025, 11, 15, 9, 0, 0);
    static final String PILL = "(() => { const p = document.querySelector('.feed-new-posts'); return p ? p.textContent.trim() : null; })()";

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-new-posts-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String me = "ada" + s, ben = "ben" + s;
            Crypto crypto = Builder.initCrypto();
            Seeded seeded = seed(url, crypto, me, ben, s);
            FeedCommentsTest.Person b = seeded.ben;
            String followers = b.u().getSocialState().join().getFollowersGroupUid();
            String a1 = words("A1", s), a2 = words("A2", s);
            d.setWindowRect(1280, 900);

            NewsFeedViewTest.signIn(d, url, me);
            NewsFeedViewTest.openFeed(d);
            List<String> first = List.of(a1, a2, words("B1", s), words("B2", s), words("B3", s));
            d.waitUntil("the seeded posts and the picture", () -> {
                String text = NewsFeedViewTest.feedText(d);
                if (first.stream().allMatch(text::contains) && Boolean.TRUE.equals(d.script(
                        "const imgs = [...document.querySelectorAll('#feed .feed-media img')];"
                        + " return imgs.length > 0 && imgs.every(i => i.complete && i.naturalWidth > 0);")))
                    return true;
                GroupPostTest.refresh(d);
                return null;
            }, 180_000);
            FeedCommentsTest.settle(d);

            // 1. three new posts of ben's: held, counted, and the list where it was
            d.script("window.scrollTo(0, 300); return 1;");
            WebDriver.sleep(500);
            d.script("window.__first = document.querySelector('#feed .feed-card'); window.__y = window.scrollY; return 1;");
            long y = Math.round(((Number) d.script("return window.__y")).doubleValue());
            LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
            List<String> news = List.of(words("new1", s), words("new2", s), words("new3", s));
            for (int i = 0; i < news.size(); i++)
                FeedCommentsTest.write(b, news.get(i), now.plusSeconds(i), null, followers);
            int found = d.waitUntil("a check that finds the three", () -> {
                int n = check(d);
                String text = NewsFeedViewTest.feedText(d);
                return n == 3 || news.stream().allMatch(text::contains) ? n : null;
            }, 120_000);
            for (String t : news)
                if (NewsFeedViewTest.feedText(d).contains(t))
                    throw new AssertionError("The feed shows a new post the pill should hold: " + t);
            GroupPostTest.expect(String.valueOf(found), "3", "what the quiet check resolves to");
            GroupPostTest.expect(String.valueOf(d.script("return " + PILL)), "3 new posts", "the pill");
            GroupPostTest.expect(String.valueOf(d.script("return document.querySelector('#feed .feed-card') === window.__first")), "true",
                    "the first card the same element");
            double y1 = ((Number) d.script("return window.scrollY")).doubleValue();
            if (Math.abs(y1 - y) > 1)
                throw new AssertionError("The list moved under the reader: scrollY " + y + " before the check, " + y1 + " after");
            GroupPostTest.expect(String.valueOf(d.script("const b = document.querySelector('.feed-new-posts').getBoundingClientRect();"
                    + " return Math.round(b.top) + ' ' + Math.round(b.height)")), "12 44", "the pill's top and height");
            System.out.println("  ok   a check holds three new posts under a 3 new posts pill, 12 px below the top, and the list stays where it was");

            // 2. the pill: to the top, the three newest first, the first card focused. And a held
            // thread already on screen (forced here: no path is known to make one) is not shown twice
            d.script("const cards = [...document.querySelectorAll('#feed .feed-card')];"
                    + " window.__kept = cards[0]; window.__keptLink = cards[0].getAttribute('data-entry-link');"
                    + " window.__feed.held.add(window.__keptLink); return 1;");
            d.script("document.querySelector('.feed-new-posts').click(); return 1;");
            d.waitForScript("the pill gone", "!document.querySelector('.feed-new-posts')", 10_000);
            WebDriver.sleep(500);
            GroupPostTest.expect(String.valueOf(d.script("return Math.round(window.scrollY)")), "0", "scrollY after the pill");
            @SuppressWarnings("unchecked")
            List<String> top = (List<String>) d.script("return [...document.querySelectorAll('#feed .feed-card')].slice(0, 3)"
                    + ".map(c => { const p = c.querySelector('.post-content'); return p ? p.textContent.trim() : ''; });");
            GroupPostTest.expect(String.valueOf(top), String.valueOf(List.of(news.get(2), news.get(1), news.get(0))), "the first three cards");
            GroupPostTest.expect(String.valueOf(d.script("return document.activeElement === document.querySelector('#feed .feed-card')")), "true",
                    "the first card focused");
            System.out.println("  ok   the pill scrolls to the top, shows the three newest first with the first focused, and goes");
            GroupPostTest.expect(String.valueOf(d.script("const links = [...document.querySelectorAll('#feed .feed-card')].map(c => c.getAttribute('data-entry-link'));"
                    + " const cards = [...document.querySelectorAll('#feed .feed-card')];"
                    + " return (new Set(links).size === links.length) + ' ' + cards.indexOf(window.__kept) + ' '"
                    + "   + links.filter(l => l === window.__keptLink).length;")), "true 3 1",
                    "every card's link once, and the card held while on screen the same element, fourth");
            System.out.println("  ok   a held thread already on screen is not shown twice: its card stays, the same element, where it was");

            // 3. one more
            FeedCommentsTest.write(b, words("new4", s), now.plusSeconds(10), null, followers);
            d.waitUntil("a check that finds the fourth", () -> check(d) == 1 ? true : null, 120_000);
            GroupPostTest.expect(String.valueOf(d.script("return " + PILL)), "1 new post", "the pill for one");
            System.out.println("  ok   one more post reads 1 new post");

            // 4. Show more with one held: it stays held
            d.script("document.querySelector('.feed__more button').click(); return 1;");
            d.waitUntil("the second page", () -> NewsFeedViewTest.feedText(d).contains(words("filler0", s))
                    && Boolean.FALSE.equals(d.script("return window.__feed.requestingMoreResults")) ? true : null, 120_000);
            FeedCommentsTest.settle(d);
            if (NewsFeedViewTest.feedText(d).contains(words("new4", s)))
                throw new AssertionError("Show more showed the post the pill holds");
            GroupPostTest.expect(String.valueOf(d.script("return " + PILL)), "1 new post", "the pill after Show more");
            System.out.println("  ok   Show more leaves the held post held and the pill as it was");

            // 5. a comment on a post on screen: in place, not counted, the same card
            d.script(FeedCommentsTest.CARD + " window.__a1 = card; return 1;", a1);
            String c1 = words("comment1", s);
            FeedCommentsTest.write(b, c1, LocalDateTime.now(ZoneOffset.UTC), seeded.a1, me);
            d.waitUntil("a check that finds the comment", () -> {
                int n = check(d);
                return FeedCommentsTest.cardText(d, a1).contains(c1) ? n : null;
            }, 120_000);
            GroupPostTest.expect(String.valueOf(d.script("return " + PILL)), "1 new post", "the pill after a comment");
            GroupPostTest.expect(String.valueOf(d.script(FeedCommentsTest.CARD + " return card === window.__a1;", a1)), "true",
                    "the commented card the same element");
            System.out.println("  ok   a comment on a post on screen shows under it, uncounted, in the same card");

            // 6. a card above the screen grows: the one at the top stays put
            d.script(FeedCommentsTest.CARD + " const cards = [...document.querySelectorAll('#feed .feed-card')];"
                    + " window.__anchor = cards[cards.indexOf(card) + 1]; window.__above = card.getBoundingClientRect().height;"
                    + " window.scrollBy(0, window.__anchor.getBoundingClientRect().top - 20); return 1;", a2);
            WebDriver.sleep(500);
            double before = ((Number) d.script("return window.__anchor.getBoundingClientRect().top")).doubleValue();
            String c2 = words("comment2", s);
            FeedCommentsTest.write(b, c2, LocalDateTime.now(ZoneOffset.UTC), seeded.a2, me);
            d.waitUntil("a check that finds the second comment", () -> {
                check(d);
                return FeedCommentsTest.cardText(d, a2).contains(c2) ? true : null;
            }, 120_000);
            WebDriver.sleep(500);
            double after = ((Number) d.script("return window.__anchor.getBoundingClientRect().top")).doubleValue();
            double grew = ((Number) d.script(FeedCommentsTest.CARD + " return card.getBoundingClientRect().height - window.__above;", a2)).doubleValue();
            if (grew < 10)
                throw new AssertionError("The card above did not grow (by " + grew + " px), so this proves nothing");
            if (Math.abs(after - before) > 1)
                throw new AssertionError("The card at the top moved from " + before + " to " + after + " as the card above grew by " + grew);
            System.out.println("  ok   a card above the screen grows by " + Math.round(grew) + " px and the card at the top stays within 1 px");

            // 7. a check with nothing new: every picture the same element with the same source
            d.waitUntil("the pictures settled", () -> {
                String states = String.valueOf(d.script("return [...document.querySelectorAll('#feed .feed-media__item')].map(t => t.dataset.full).join(',')"));
                WebDriver.sleep(1000);
                String again = String.valueOf(d.script("return [...document.querySelectorAll('#feed .feed-media__item')].map(t => t.dataset.full).join(',')"));
                return ! states.contains("loading") && states.equals(again) ? true : null;
            }, 60_000);
            long imgs = ((Number) d.script("window.__imgs = [...document.querySelectorAll('#feed .feed-media__item img')].map(i => [i, i.getAttribute('src')]);"
                    + " return window.__imgs.length;")).longValue();
            if (imgs == 0)
                throw new AssertionError("No pictures in the feed to compare");
            GroupPostTest.expect(String.valueOf(check(d)), "1", "a check with nothing new");
            GroupPostTest.expect(String.valueOf(d.script("const now = [...document.querySelectorAll('#feed .feed-media__item img')];"
                    + " return now.length === window.__imgs.length && window.__imgs.every(([i, src], k) => now[k] === i && i.getAttribute('src') === src);")),
                    "true", "every picture the same element with the same src");
            System.out.println("  ok   a check with nothing new leaves all " + imgs + " pictures the same elements with the same sources");

            // 8. the Refresh button shows everything and clears the pill; one's own post shows at once
            GroupPostTest.refresh(d);
            FeedCommentsTest.settle(d);
            d.waitForScript("the pill cleared", "!document.querySelector('.feed-new-posts')", 30_000);
            GroupPostTest.expect(String.valueOf(d.script("const p = document.querySelector('#feed .feed-card .post-content'); return p ? p.textContent.trim() : ''")),
                    words("new4", s), "the first card after Refresh");
            String mine = "ada's own " + s;
            NewsFeedViewTest.post(d, mine, true);
            FeedCommentsTest.settle(d);
            GroupPostTest.expect(String.valueOf(d.script("const p = document.querySelector('#feed .feed-card .post-content'); return p ? p.textContent.trim() : ''")),
                    mine, "the first card after one's own post");
            GroupPostTest.expect(String.valueOf(d.script("return " + PILL)), "null", "the pill after one's own post");
            System.out.println("  ok   Refresh shows the held post and clears the pill, and one's own new post shows at once");

            // 9. a quiet check that hangs in its build does not hold up the member's refresh, and
            // what it brings when it does end is dropped
            String new5 = words("new5", s);
            FeedCommentsTest.write(b, new5, LocalDateTime.now(ZoneOffset.UTC), null, followers);
            // read once, held, so that the member's refresh has it to draw
            d.waitUntil("a check that finds the fifth", () -> check(d) == 1 ? true : null, 120_000);
            d.script("const f = window.__feed, orig = f.buildTimeline; window.__hung = null; window.__quietDone = null;"
                    + " f.buildTimeline = function(items) { f.buildTimeline = orig; window.__hung = peergos.shared.util.Futures.incomplete(); return window.__hung; };"
                    + " Promise.resolve(f.refresh(true)).then(n => { window.__quietDone = n === undefined ? -1 : n; }); return 1;");
            d.waitForScript("the quiet check hung in its build", "window.__hung != null", 60_000);
            d.script("window.__memberDone = null; Promise.resolve(window.__feed.refresh()).then(n => { window.__memberDone = n === undefined ? -1 : n; }); return 1;");
            try {
                d.waitForScript("the member's refresh, over the hung check", "window.__memberDone !== null", 90_000);
            } catch (RuntimeException e) {
                throw new AssertionError("The member's refresh waited on a quiet check that hangs");
            }
            FeedCommentsTest.settle(d);
            if (! NewsFeedViewTest.feedText(d).contains(new5))
                throw new AssertionError("The member's refresh over a hung check did not draw the new post; the feed: "
                        + d.script("const f = window.__feed, has = l => (l || []).some(e => e.name === arguments[0]);"
                        + " return 'data ' + has(f.data) + ', timeline ' + has(f.timeline) + ', held ' + f.held.size + ', memberDone ' + window.__memberDone"
                        + "   + ', lastSeen ' + f.socialFeed.getLastSeenIndex() + ', pageEnd ' + f.pageEndIndex + ', spinner ' + f.showSpinner;", new5));
            long cardsBefore = FeedCardTest.count(d, "#feed .feed-card");
            d.script("window.__hung.complete([]); return 1;");
            d.waitForScript("the hung check ended", "window.__quietDone !== null", 30_000);
            WebDriver.sleep(1000);
            GroupPostTest.expect(String.valueOf(FeedCardTest.count(d, "#feed .feed-card")), String.valueOf(cardsBefore),
                    "the cards after the hung check's late, empty, result");
            GroupPostTest.expect(String.valueOf(d.script("return " + PILL + " === null && window.__feed.quietRefreshSince == null")), "true",
                    "no pill, and the timer free to check again");
            System.out.println("  ok   a quiet check hung in its build: the member's refresh runs at once and draws, and the hung one's late result is dropped");

            // 10. one's own post while a refresh the member asked for is still reading: it shows,
            // and the next check does not hold it
            d.script("const f = window.__feed, orig = f.buildTimeline; window.__gate = null; window.__built = null;"
                    + " f.buildTimeline = function(items) { f.buildTimeline = orig; const gate = peergos.shared.util.Futures.incomplete();"
                    + "   window.__gate = gate; orig(items).thenApply(v => { window.__built = v; return v; }); return gate; };"
                    + " f.refresh(); return 1;");
            d.waitForScript("the member's refresh held in its build", "window.__gate != null && window.__built != null", 60_000);
            String mine2 = "ada's second " + s;
            d.script("[...document.querySelectorAll('button')].find(b => b.textContent.trim() === 'New Post').click(); return 1;");
            NewsFeedViewTest.composer(d, mine2, false);
            d.script("window.__gate.complete(window.__built); return 1;");
            try {
                d.waitUntil("one's own post, posted during a refresh", () -> NewsFeedViewTest.feedText(d).contains(mine2) ? true : null, 90_000);
            } catch (RuntimeException e) {
                throw new AssertionError("One's own post, made while a refresh was reading, is not on screen");
            }
            FeedCommentsTest.settle(d);
            GroupPostTest.expect(String.valueOf(check(d)), "0", "a check after one's own post");
            GroupPostTest.expect(String.valueOf(d.script("return " + PILL)), "null", "the pill after one's own post during a refresh");
            if (! NewsFeedViewTest.feedText(d).contains(mine2))
                throw new AssertionError("The check took one's own post off the screen");
            System.out.println("  ok   one's own post made while a refresh is reading shows once it ends, and the next check does not hold it");
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    static String words(String name, String s) {
        return "[" + name + "] " + s;
    }

    /** The quiet check, as the timer calls it; what it resolves to, -1 where it resolves to nothing. */
    static int check(WebDriver d) {
        d.script("window.__check = null; Promise.resolve(window.__feed.refresh(true))"
                + ".then(n => { window.__check = n === undefined ? -1 : n; }, e => { window.__check = 'failed: ' + e; }); return 1;");
        Object r = d.waitUntil("the quiet check", () -> d.script("const f = window.__feed;"
                + " return window.__check !== null && f.quietRefreshSince == null ? window.__check : null;"), 120_000);
        if (! (r instanceof Number))
            throw new AssertionError("The quiet check did not resolve to a number: " + r);
        return ((Number) r).intValue();
    }

    record Seeded(FeedCommentsTest.Person ben, FileRef a1, FileRef a2) {}

    /** The two, friends; ben's fillers, then his three posts and ada's two. */
    static Seeded seed(String url, Crypto crypto, String me, String ben, String s) throws Exception {
        NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
        for (String name : List.of(me, ben))
            UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
        SocialViewTest.People.follow(NewsFeedViewTest.signInApi(url, me, crypto), NewsFeedViewTest.signInApi(url, ben, crypto), true);
        FeedCommentsTest.Person a = FeedCommentsTest.person(url, me, crypto), b = FeedCommentsTest.person(url, ben, crypto);
        for (int i = 0; i < 45; i++)
            FeedCommentsTest.write(b, words("filler" + i, s), BASE.minusHours(45 - i), null);
        FeedCommentsTest.write(b, words("B1", s), BASE.plusHours(1), null);
        FeedCommentsTest.write(b, words("B2", s), BASE.plusHours(2), null);
        // B3 with a picture
        LocalDateTime at3 = BASE.plusHours(3);
        FileRef pic = FeedCardTest.picture(b.u(), b.feed(), at3, Color.ORANGE);
        SocialPost withPicture = new SocialPost(ben, List.of(new Text(words("B3", s)), new Reference(pic)), at3,
                SocialPost.Resharing.Friends, Optional.empty(), List.of(), List.of());
        Pair<Path, FileWrapper> made = b.feed().createNewPost(withPicture).join();
        b.u().shareReadAccessWith(made.left, Set.of(b.u().getSocialState().join().getFriendsGroupUid())).join();
        FileRef a2 = FeedCommentsTest.write(a, words("A2", s), BASE.plusHours(4), null).ref();
        FileRef a1 = FeedCommentsTest.write(a, words("A1", s), BASE.plusHours(5), null).ref();
        return new Seeded(b, a1, a2);
    }
}
