import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.display.Text;
import peergos.shared.social.SocialFeed;
import peergos.shared.social.SocialPost;
import peergos.shared.user.UserContext;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Pair;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** How the feed says when: a short label (now, 17m, 2h, Dec 19, Dec 19, 2025), the full time on
 *  hover, the post's own page on a click, an edited post by the time it was first made, and no "posted at".
 *
 *  Two friends. The friend posts one now, one 400 days old, and one that was made 5 days ago and
 *  edited since; the signed-in one posts one too. The page's clock is set by the test where a
 *  label depends on how long ago, as the seeding and the sign-in take longer than a minute.
 *
 *  Usage: java -cp ../server/Peergos.jar FeedTimeTest.java [engine] [peergos url]
 */
public class FeedTimeTest {

    static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'");

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-feed-time-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String me = "maria" + s, friend = "anna" + s, folder = "Trip" + s;
            String fresh = "fresh " + s, old = "old " + s, edited = "edited " + s, mine = "mine " + s;
            LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
            LocalDateTime made = now.minusDays(5);
            NewsFeedViewTest.seed(url, me, friend, folder);
            seedPosts(url, me, friend, fresh, old, edited, mine, now, made);
            d.setWindowRect(1280, 900);

            NewsFeedViewTest.signIn(d, url, me);
            NewsFeedViewTest.openFeed(d);
            for (String text : List.of(fresh, old, edited, mine))
                GroupPostTest.waitInFeed(d, text);
            d.waitForScript("the feed to hold still", "!window.__feed.buildingFeed && !window.__feed.showSpinner", 60_000);

            // 1. the rules
            String rules = String.valueOf(d.script("const h = " + Page.VUE + ".of(" + META.formatted(js(fresh)) + ");"
                    + " const now = Date.parse('2026-12-21T12:00:00'); const at = ms => new Date(now - ms);"
                    + " const s = 1000, m = 60 * s, hr = 60 * m;"
                    + " return [h.shortTime(at(30 * s), now), h.shortTime(at(-5 * s), now), h.shortTime(at(17 * m), now),"
                    + "   h.shortTime(at(59 * m + 59 * s), now), h.shortTime(at(2 * hr), now), h.shortTime(at(23 * hr + 59 * m), now),"
                    + "   h.shortTime(new Date('2026-12-19T09:00:00'), now), h.shortTime(new Date('2025-12-19T09:00:00'), now)].join(' | ');"));
            GroupPostTest.expect(rules, "now | now | 17m | 59m | 2h | 23h | Dec 19 | Dec 19, 2025", "the short times");
            System.out.println("  ok   the short time is now, minutes, hours, the day, or the day and year");

            // 2. a new post
            String created = String.valueOf(d.script("return " + TIME.formatted(js(fresh)) + ".getAttribute('datetime');"));
            GroupPostTest.expect(created, now.format(ISO), "the datetime of the new post");
            setClock(d, fresh, "Date.parse(" + js(created) + ") + 5000", "now");
            String title = String.valueOf(d.script("return " + TIME.formatted(js(fresh)) + ".getAttribute('title');"));
            if (! title.matches("^[A-Z][a-z]{2} \\d{1,2}, \\d{4}, \\d{1,2}:\\d{2} (AM|PM)$"))
                throw new AssertionError("The new post's time has a full time as its title, not: " + title);
            System.out.println("  ok   a new post reads now, with its creation time and its full time for the datetime and the title");

            // 3. an old post
            String oldText = text(d, old);
            if (! oldText.matches("^[A-Z][a-z]{2} \\d{1,2}, \\d{4}$"))
                throw new AssertionError("A post 400 days old reads its day and year, not: " + oldText);
            System.out.println("  ok   an old post reads its day and year: " + oldText);

            // 4. an edited post
            String editedText = text(d, edited);
            String editedTitle = String.valueOf(d.script("return " + TIME.formatted(js(edited)) + ".getAttribute('title');"));
            String editedDate = String.valueOf(d.script("return " + TIME.formatted(js(edited)) + ".getAttribute('datetime');"));
            GroupPostTest.expect(editedDate, made.format(ISO), "the datetime of the edited post");
            if (! editedText.matches("^[A-Z][a-z]{2} \\d{1,2}$"))
                throw new AssertionError("A post made 5 days ago, edited since, reads the day it was made, not: " + editedText);
            if (! editedTitle.contains(" edited ") || editedTitle.length() < 40)
                throw new AssertionError("The edited post's title tells when it was edited, not: " + editedTitle);
            String card = String.valueOf(d.script("return " + CARD.formatted(js(edited)) + ".textContent;"));
            if (! card.contains("[edited]"))
                throw new AssertionError("The edited post still says [edited]: " + card);
            System.out.println("  ok   an edited post reads when it was made, still says [edited], and its title gives both times");

            // 5. the clock moving on
            setClock(d, fresh, "Date.parse(" + js(created) + ") + 2 * 3600000 + 5000", "2h");
            System.out.println("  ok   a label follows the page's clock without a reload");

            // 6. a click
            d.script("const t = " + TIME.formatted(js(fresh)) + "; t.click(); return 1;");
            d.waitForScript("the post's own page", "!!document.querySelector('.post-page')", 10_000);
            d.script("history.back(); return 1;");
            d.waitForScript("the feed again", "!document.querySelector('.post-page') && document.querySelector('#feed').getClientRects().length > 0", 10_000);
            d.waitUntil("the short label still", () -> "2h".equals(text(d, fresh)) ? true : null, 10_000);
            System.out.println("  ok   a click on the time opens the post's page, and Back shows the short label as it was");

            // 7. no "posted at", names on every post
            String feed = NewsFeedViewTest.feedText(d);
            for (String words : List.of("posted at", "commented at"))
                if (feed.contains(words))
                    throw new AssertionError("The feed still says \"" + words + "\"");
            String line = String.valueOf(d.script("return " + CARD.formatted(js(mine)) + ".querySelector('.feed-post .feed-meta').textContent;"));
            if (! line.contains(me))
                throw new AssertionError("One's own post names the one who wrote it: " + line);
            System.out.println("  ok   no \"posted at\" or \"commented at\", and one's own post carries one's name");
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    static final String CARD = "[...document.querySelectorAll('#feed .feed-card')].find(c => c.textContent.includes(%s))";
    static final String META = CARD + ".querySelector('.feed-post .feed-meta')";
    static final String TIME = CARD + ".querySelector('.feed-post .feed-meta time')";

    static String js(String s) {
        return NewsFeedViewTest.js(s);
    }

    static String text(WebDriver d, String post) {
        return String.valueOf(d.script("return " + TIME.formatted(js(post)) + ".textContent.trim();"));
    }

    /** Sets the page's clock and waits for the post's label to be the one given. The clock ticks
     *  by itself every half minute, so the setting is repeated until the label has followed. */
    static void setClock(WebDriver d, String post, String ms, String label) {
        d.waitUntil("the label " + label, () -> {
            d.script("const h = " + Page.VUE + ".of(" + META.formatted(js(post)) + "); h.clock.now = " + ms + "; return 1;");
            WebDriver.sleep(300);
            return label.equals(text(d, post)) ? true : null;
        }, 15_000);
    }

    /** The friend's posts, and one of one's own, all to friends. */
    static void seedPosts(String url, String me, String friend, String fresh, String old, String edited, String mine,
                          LocalDateTime now, LocalDateTime made) throws Exception {
        Crypto crypto = Builder.initCrypto();
        UserContext b = NewsFeedViewTest.signInApi(url, friend, crypto);
        SocialFeed theirs = b.getSocialFeed().join().update().join();
        post(b, theirs, friend, fresh, now);
        post(b, theirs, friend, old, now.minusDays(400));
        Pair<Path, FileWrapper> original = post(b, theirs, friend, edited, made);
        SocialPost first = new SocialPost(friend, List.of(new Text(edited)), made, SocialPost.Resharing.Friends,
                Optional.empty(), List.of(), List.of());
        SocialPost second = first.edit(List.of(new Text(edited + " again")), now);
        theirs.updatePost(original.left.getFileName().toString(), second).join();

        UserContext a = NewsFeedViewTest.signInApi(url, me, crypto);
        post(a, a.getSocialFeed().join().update().join(), me, mine, now);
        NewsFeedViewTest.signInApi(url, friend, crypto).getSocialFeed().join().update().join();
    }

    static Pair<Path, FileWrapper> post(UserContext u, SocialFeed feed, String author, String text, LocalDateTime when) {
        SocialPost post = new SocialPost(author, List.of(new Text(text)), when, SocialPost.Resharing.Friends,
                Optional.empty(), List.of(), List.of());
        Pair<Path, FileWrapper> posted = feed.createNewPost(post).join();
        u.shareReadAccessWith(posted.left, Set.of(u.getSocialState().join().getFriendsGroupUid())).join();
        return posted;
    }
}
