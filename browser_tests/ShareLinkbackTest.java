import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.display.FileRef;
import peergos.shared.display.Text;
import peergos.shared.social.*;
import peergos.shared.user.*;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.*;

import java.awt.Color;
import java.net.URI;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/** The line under a post saying who shared it, "Reposted by dan, carol, bob" or "Pointed to by bob",
 *  as each reader sees it: only the shares they were sent, none by anyone they blocked or unfollowed,
 *  and past three names a count that opens the rest. Also deleting a share, which leaves the
 *  original as it was, and the card of a unfollowed author's post inside a share, from then on.
 *
 *  alice, bob, carol and dan are friends with each other; erin, frank and gina to alice alone.
 *  alice's group holds bob and dan, and bob's own holds dan.
 *
 *  Usage: java -cp ../server/Peergos.jar ShareLinkbackTest.java [engine] [peergos url]
 */
public class ShareLinkbackTest {

    static final LocalDateTime BASE = ShareViewTest.BASE;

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
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-share-linkback-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s, carol = "carol" + s, dan = "dan" + s, erin = "erin" + s, frank = "frank" + s, gina = "gina" + s;
            Crypto crypto = Builder.initCrypto();
            NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
            Map<String, UserContext> first = new HashMap<>();
            for (String name : List.of(alice, bob, carol, dan, erin, frank, gina)) {
                UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
                first.put(name, NewsFeedViewTest.signInApi(url, name, crypto));
            }
            for (String[] pair : new String[][]{{alice, bob}, {alice, carol}, {alice, dan}, {bob, carol}, {bob, dan}, {carol, dan},
                    {alice, erin}, {alice, frank}, {alice, gina}})
                SocialViewTest.People.follow(first.get(pair[0]), first.get(pair[1]), true);
            // signed in again, as each connection knows only the followers there were when it began
            UserContext a = NewsFeedViewTest.signInApi(url, alice, crypto), b = NewsFeedViewTest.signInApi(url, bob, crypto);
            ShareViewTest.Original open = ShareViewTest.original(a, "[open] " + s, BASE.plusMinutes(11), Color.ORANGE, followers(a));
            ShareViewTest.Original secret = ShareViewTest.original(a, "[secret] " + s, BASE.plusMinutes(22), Color.BLUE,
                    a.createGroup("close", Set.of(bob, dan)).join());
            FileWrapper parent = b.getByPath(open.path()).join().get();
            SocialPost parentPost = Serialize.parse(parent, SocialPost::fromCbor, b.network, crypto).join();
            FeedCommentsTest.write(FeedCommentsTest.person(url, bob, crypto), "[comment] " + s, BASE.plusMinutes(33),
                    new FileRef(open.path(), parent.readOnlyPointer(), parentPost.contentHash(crypto.hasher).join()), alice);
            // alice's own feed adds the comment to her post
            NewsFeedViewTest.signInApi(url, alice, crypto).getSocialFeed().join().update().join();
            String bobs = repost(url, crypto, bob, alice, open.path(), 1);
            String carols = repost(url, crypto, carol, alice, open.path(), 2);
            String dans = ShareViewTest.share(NewsFeedViewTest.signInApi(url, dan, crypto), "[dan quotes] " + s,
                    ShareViewTest.marker("quote", alice, open.path()), BASE.plusHours(3));
            // a connection of its own, as bob has written through others since
            UserContext p = NewsFeedViewTest.signInApi(url, bob, crypto);
            ShareViewTest.post(p, p.getSocialFeed().join().update().join(), List.of(new Text("[bob points] " + s),
                    new Text(ShareViewTest.marker("pointer", alice, secret.path()))), BASE.plusHours(4), p.createGroup("close", Set.of(dan)).join());

            d.setWindowRect(1280, 900);
            ShareViewTest.signIn(d, url, alice, "[dan quotes] " + s);
            AppShortcutTest.check(failures, "1. alice sees who reposted and quoted her post, newest first", () ->
                    awaitLines(d, open.path(), "Reposted by " + dan + ", " + carol + ", " + bob));

            AppShortcutTest.check(failures, "2. alice sees no line for a pointer she was not sent", () ->
                    GroupPostTest.expect(lines(d, secret.path()), "", "the lines under her private post"));

            AppShortcutTest.check(failures, "1a. the post's own page names those whose shares the feed has not loaded, and its profile page those it has", () -> {
                d.script("const paths = arguments[0].split(' '); const f = window.__feed;"
                        + " f.timeline = f.timeline.filter(r => ! r.link || ! paths.includes(r.link.replace(/^\\//, ''))); return 1;",
                        String.join(" ", bobs.substring(1), carols.substring(1), dans.substring(1)));
                awaitLines(d, open.path(), "");
                d.script(ShareViewTest.at(open.path()) + ".querySelector('.feed-time').click(); return 1;");
                FeedPagesTest.awaitPage(d, "post-page");
                d.waitForScript("the page's line", "(document.querySelector('.post-page .share-linkback') || {textContent: ''}).textContent.trim() === "
                        + NewsFeedViewTest.js("Reposted by " + dan + ", " + carol + ", " + bob), 60_000);
            });

            AppShortcutTest.check(failures, "7. when a refresh ends, a page without its post reads it again, and one showing it does not", () -> {
                String page = Page.VUE + ".of(document.querySelector('.post-page'))";
                d.script("const p = " + page + "; window.__page = p; window.__was = p.reading; return 1;");
                NewPostsPillTest.check(d);
                WebDriver.sleep(500);
                GroupPostTest.expect(String.valueOf(d.script("return window.__page.state + ' ' + (window.__page.reading - window.__was)")), "shown 0", "the page, and its reads after a refresh");
                d.script("window.__page.state = 'locked'; return 1;");
                NewPostsPillTest.check(d);
                d.waitForScript("the post", "window.__page.state === 'shown'", 30_000);
                FeedPagesTest.back(d);
                awaitLines(d, open.path(), "Reposted by " + dan + ", " + carol + ", " + bob);
                d.script(ShareViewTest.at(open.path()) + ".querySelector('.feed-author').click(); return 1;");
                FeedPagesTest.awaitPage(d, "profile-page");
                d.waitForScript("the line on her profile page", "[...document.querySelectorAll('.profile-page .share-linkback')].some(l => l.textContent.trim() === "
                        + NewsFeedViewTest.js("Reposted by " + dan + ", " + carol + ", " + bob) + ")", 60_000);
                FeedPagesTest.back(d);
            });

            Page.logout(d);
            ShareViewTest.signIn(d, url, carol, "[dan quotes] " + s);
            AppShortcutTest.check(failures, "1. carol is you in her own place", () ->
                    awaitLines(d, open.path(), "Reposted by " + dan + ", you, " + bob));

            Page.logout(d);
            ShareViewTest.signIn(d, url, dan, "[bob points] " + s);
            AppShortcutTest.check(failures, "2. dan, who was sent bob's pointer, sees who pointed", () ->
                    awaitLines(d, secret.path(), "Pointed to by " + bob));

            Page.logout(d);
            ShareViewTest.signIn(d, url, bob, "[dan quotes] " + s);
            AppShortcutTest.check(failures, "3. bob deletes his repost: his name goes, and alice's post, picture and comment stay", () -> {
                awaitLines(d, open.path(), "Reposted by " + dan + ", " + carol + ", you");
                ShareTest.postMenu(d, bobs);
                NewsFeedViewTest.menuItem(d, "Delete");
                d.waitForScript("the deletion to confirm", "!! document.querySelector('.pg-dialog')", 30_000);
                d.script("[...document.querySelectorAll('.pg-dialog button')].find(b => b.textContent.trim() === 'Yes').click(); return 1;");
                d.waitForScript("the repost gone", "! " + ShareViewTest.at(bobs), 60_000);
                awaitLines(d, open.path(), "Reposted by " + dan + ", " + carol);
                // a client keeps a file's pointer for 7 s
                WebDriver.sleep(8_000);
                UserContext u = NewsFeedViewTest.signInApi(url, dan, crypto);
                GroupPostTest.expect(String.valueOf(u.getByPath(bobs).join().isPresent()), "false", "bob's repost is there");
                SocialPost post = Serialize.parse(u.getByPath(open.path()).join().get(), SocialPost::fromCbor, u.network, crypto).join();
                GroupPostTest.expect(post.body.get(0).inlineText() + " / " + post.comments.size(), open.words() + " / 1", "alice's words and comments");
                GroupPostTest.expect(String.valueOf(u.getFile(post.references().get(0)).join().isPresent()), "true", "alice's picture is there");
                UserContext author = NewsFeedViewTest.signInApi(url, alice, crypto);
                GroupPostTest.expect(String.valueOf(author.getFile(post.comments.get(0)).join().isPresent()), "true", "bob's comment is there");
            });

            // before she signs in, as her page would not see a post of her own made elsewhere meanwhile
            ShareViewTest.Original again = ShareViewTest.original(NewsFeedViewTest.signInApi(url, alice, crypto), "[again] " + s,
                    BASE.plusHours(10), Color.GREEN, followers(a));
            Page.logout(d);
            ShareViewTest.signIn(d, url, alice, "[dan quotes] " + s);
            AppShortcutTest.check(failures, "3. a share deleted by its sharer leaves alice's line at the next refresh", () -> {
                awaitLines(d, open.path(), "Reposted by " + dan + ", " + carol);
                UserContext c = NewsFeedViewTest.signInApi(url, carol, crypto);
                c.getByPath(carols).join().get().remove(c.getByPath(carols.substring(0, carols.lastIndexOf('/'))).join().get(), PathUtil.get(carols), c).join();
                WebDriver.sleep(8_000);
                NewPostsPillTest.check(d);
                awaitLines(d, open.path(), "Reposted by " + dan);
            });

            AppShortcutTest.check(failures, "6. three names in full, then a count, which a tap opens in place", () -> {
                int hour = 11;
                for (String name : List.of(bob, dan, erin))
                    repost(url, crypto, name, alice, again.path(), hour++);
                GroupPostTest.waitInFeed(d, "[again] " + s);
                awaitLines(d, again.path(), "Reposted by " + erin + ", " + dan + ", " + bob);
                GroupPostTest.expect(tappable(d, again.path()), "", "what can be tapped with three names");
                repost(url, crypto, frank, alice, again.path(), hour++);
                awaitLines(d, again.path(), "Reposted by " + frank + ", " + erin + ", " + dan + " and 1 other");
                GroupPostTest.expect(tappable(d, again.path()), "and 1 other", "what can be tapped with four names");
                repost(url, crypto, gina, alice, again.path(), hour++);
                awaitLines(d, again.path(), "Reposted by " + gina + ", " + frank + ", " + erin + " and 2 others");
                GroupPostTest.expect(tappable(d, again.path()), "and 2 others", "what can be tapped with five names");
                d.script(ShareViewTest.at(again.path()) + ".querySelector('.share-linkback button').click(); return 1;");
                String all = "Reposted by " + String.join(", ", gina, frank, erin, dan, bob);
                d.waitForScript("every name", linesOf(again.path()) + " === " + NewsFeedViewTest.js(all), 5_000);
                GroupPostTest.expect(tappable(d, again.path()), "", "what can be tapped with every name shown");
                GroupPostTest.expect(String.valueOf(d.script("return window.__feed.$store.state.feedPage")), "null", "a page opened by the tap");
                // and a refresh leaves them open
                NewPostsPillTest.check(d);
                WebDriver.sleep(300);
                GroupPostTest.expect(lines(d, again.path()), all, "the line after a refresh");
            });

            // carol has read both of alice's posts before that
            NewsFeedViewTest.signInApi(url, carol, crypto).getSocialFeed().join().update().join();
            NewsFeedViewTest.signInApi(url, carol, crypto).unfollow(alice).join();
            ShareViewTest.Original later = ShareViewTest.original(NewsFeedViewTest.signInApi(url, alice, crypto), "[later] " + s,
                    BASE.plusHours(20), Color.RED, followers(a));
            String since = repost(url, crypto, bob, alice, later.path(), 21);
            Page.logout(d);
            ShareViewTest.signIn(d, url, carol, bob + " reposted");
            AppShortcutTest.check(failures, "5. carol, who unfollowed alice, sees that in bob's repost, the post when she asks, and the same again after a reload", () -> {
                d.waitForScript("bob's repost", "!! " + ShareViewTest.at(since), 60_000);
                expectUnfollowed(d, since, alice, later.words());
                ShareViewTest.show(d, since);
                ShareViewTest.awaitInset(d, since, "shown");
                ShareViewTest.has(ShareViewTest.inset(d, since), later.words());
                Page.logout(d);
                ShareViewTest.signIn(d, url, carol, bob + " reposted");
                d.waitForScript("bob's repost", "!! " + ShareViewTest.at(since), 60_000);
                expectUnfollowed(d, since, alice, later.words());
                GroupPostTest.expect(String.valueOf(NewsFeedViewTest.signInApi(url, carol, crypto).getUnfollowed().join()), "[" + alice + "]", "who carol has unfollowed");
            });

            AppShortcutTest.check(failures, "4. nobody carol unfollowed or blocked is in her line", () -> {
                // erin is no friend of carol's, so was never in it
                awaitLines(d, again.path(), "Reposted by " + dan + ", " + bob);
                d.script("const store = window.__feed.$store; window.__kept = store.state.socialData.unfollowed;"
                        + " store.commit('SET_UNFOLLOWED', [...window.__kept, arguments[0]]); return 1;", dan);
                awaitLines(d, again.path(), "Reposted by " + bob);
                d.script("window.__feed.$store.commit('SET_UNFOLLOWED', window.__kept); return 1;");
                NewsFeedViewTest.signInApi(url, carol, crypto).block(bob).join();
                Page.logout(d);
                ShareViewTest.signIn(d, url, carol, "[again] " + s);
                awaitLines(d, again.path(), "Reposted by " + dan);
            });
        } finally {
            if (own != null)
                own.close();
        }
        if (! failures.isEmpty())
            throw new AssertionError("FAIL: " + failures.size() + " check(s) failed: " + failures);
        System.out.println("PASS");
    }

    static String followers(UserContext u) {
        return u.getSocialState().join().getFollowersGroupUid();
    }

    static String repost(String url, Crypto crypto, String sharer, String owner, String path, int hour) throws Exception {
        return ShareViewTest.share(NewsFeedViewTest.signInApi(url, sharer, crypto), "", ShareViewTest.marker("repost", owner, path), BASE.plusHours(hour));
    }

    static void expectUnfollowed(WebDriver d, String share, String author, String words) {
        ShareViewTest.awaitInset(d, share, "unfollowed");
        ShareViewTest.has(ShareViewTest.inset(d, share), "You unfollowed " + author + ".");
        ShareViewTest.hasNot(ShareViewTest.inset(d, share), words);
    }

    /** The lines under the post at this path, as script; empty for none. */
    static String linesOf(String path) {
        return "[..." + ShareViewTest.at(path) + ".querySelectorAll('.share-linkback > *')].map(l => l.textContent.replace(/\\s+/g, ' ').trim()).join(' | ')";
    }

    static String lines(WebDriver d, String path) {
        return String.valueOf(d.script("return " + linesOf(path)));
    }

    static String tappable(WebDriver d, String path) {
        return String.valueOf(d.script("return [..." + ShareViewTest.at(path) + ".querySelectorAll('.share-linkback button')].map(b => b.textContent.trim()).join(' | ')"));
    }

    /** Waits for exactly these lines, refreshing the feed as it does. */
    static void awaitLines(WebDriver d, String path, String expected) {
        long end = System.currentTimeMillis() + 40_000;
        while (true) {
            String shown = String.valueOf(d.script("return " + ShareViewTest.at(path) + " == null ? 'no such card' : " + linesOf(path)));
            if (shown.equals(expected))
                return;
            if (System.currentTimeMillis() > end)
                throw new AssertionError("The lines should be \"" + expected + "\" but are \"" + shown + "\"");
            WebDriver.sleep(1_000);
            if (! expected.isEmpty()) {
                GroupPostTest.refresh(d);
                FeedCommentsTest.settle(d);
            }
        }
    }
}
