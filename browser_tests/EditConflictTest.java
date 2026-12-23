import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.social.SocialPost;
import peergos.shared.user.UserContext;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Serialize;

import java.awt.Color;
import java.net.URI;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/** An edit of a post while a new comment on it arrives: the feed's refresh adds the comment to the
 *  post's file, and the edit writes that same file. The edit is saved, and the comment stays.
 *
 *  alice and bob are friends. alice has a post with a picture and one comment for each case. For
 *  each, bob comments again, and alice, editing the post on its page, presses Post so many
 *  milliseconds into the refresh that brings the comment. In the last case the refresh begins and
 *  ends while the composer is open. What the post holds is read by a session of its own.
 *
 *  Usage: java -cp ../server/Peergos.jar EditConflictTest.java [engine] [peergos url]
 */
public class EditConflictTest {

    static final LocalDateTime BASE = LocalDateTime.of(2025, 11, 15, 9, 0, 0);
    static final int[] DELAYS = {0, 200, 500, 1000};
    static final int AFTER = -1;
    static final String BUTTON = "document.querySelector('.social-post #prompt-button-id')";

    record Seeded(FeedCommentsTest.Person bob, UserContext reader, List<FeedCommentsTest.Posted> posts) {}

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
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-edit-conflict-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s;
            Seeded seeded = seed(url, Builder.initCrypto(), alice, bob, s);
            d.setWindowRect(1280, 900);
            NewsFeedViewTest.signIn(d, url, alice);
            NewsFeedViewTest.openFeed(d);
            for (int i = 0; i <= DELAYS.length; i++)
                GroupPostTest.waitInFeed(d, words("post" + i, s));
            for (int i = 0; i <= DELAYS.length; i++) {
                int post = i, delay = i < DELAYS.length ? DELAYS[i] : AFTER;
                String when = delay == AFTER ? "after a refresh that ran while it was written" : delay + " ms into a refresh";
                AppShortcutTest.check(failures, "an edit sent " + when + " is saved, and the comment that refresh brought stays", () ->
                        edit(d, seeded, post, delay, s, alice));
            }
        } finally {
            if (own != null)
                own.close();
        }
        if (! failures.isEmpty())
            throw new AssertionError("FAIL: " + failures.size() + " check(s) failed: " + failures);
        System.out.println("PASS");
    }

    static void edit(WebDriver d, Seeded seeded, int i, int delay, String s, String alice) {
        FeedCommentsTest.Posted post = seeded.posts.get(i);
        String path = post.path().toString(), words = words("post" + i, s), edited = words("edited" + i, s);
        open(d, path, words);
        idle(d);
        FeedCommentsTest.write(seeded.bob, words("late" + i, s), BASE.plusHours(i).plusMinutes(30), post.ref(), alice);
        WebDriver.sleep(8000); // a client keeps a file's pointer for 7 s
        NewsFeedViewTest.openPostMenu(d, words);
        NewsFeedViewTest.menuItem(d, "Edit");
        d.waitForScript("the composer", "!!document.querySelector('#social-post-text')", 30_000);
        d.script("const t = document.querySelector('#social-post-text'); t.value = arguments[0];"
                + " t.dispatchEvent(new Event('input', {bubbles: true})); return 1;", edited);
        d.waitForScript("posting allowed", "!" + BUTTON + ".disabled", 30_000);
        idle(d);
        // keeps what the page says from here on, and when each step ended: an edit that was refused
        // and taken again closes the composer a second or more after the press
        d.script("window.__said = []; if (window.__sayWatch) window.__sayWatch.disconnect();"
                + " document.querySelectorAll('.Vue-Toastification__close-button').forEach(b => b.click());"
                + " window.__sayWatch = new MutationObserver(ms => { ms.forEach(m => m.addedNodes.forEach(n => {"
                + "   const t = n.querySelector && (n.matches('.Vue-Toastification__toast') ? n : n.querySelector('.Vue-Toastification__toast'));"
                + "   if (t) window.__said.push(t.textContent.trim()); }));"
                + "   if (window.__times.pressed != null && window.__times.closed == null && ! document.querySelector('#social-post-text'))"
                + "     window.__times.closed = since(); });"
                + " window.__sayWatch.observe(document.body, {childList: true, subtree: true});"
                + " const feed = window.__feed.socialFeed, t0 = performance.now(), since = () => Math.round(performance.now() - t0);"
                + " window.__times = {}; window.__refreshed = false;"
                + " feed.update = function() { const r = Object.getPrototypeOf(feed).update.call(feed); delete feed.update;"
                + "   r.thenApply(x => { window.__times.updated = since(); return x; }); return r; };"
                + " const press = () => { window.__times.pressed = since(); " + BUTTON + ".click(); };"
                + " window.__feed.refresh(true).then(() => { window.__times.refreshed = since(); window.__refreshed = true; });"
                + " if (arguments[0] == 0) press(); else if (arguments[0] > 0) setTimeout(press, arguments[0]); return 1;", delay);
        if (delay == AFTER) {
            d.waitForScript("the refresh", "window.__refreshed", 60_000);
            d.script("window.__times.pressed = window.__times.refreshed; " + BUTTON + ".click(); return 1;");
        }
        String shut = "!document.querySelector('#social-post-text')";
        d.waitForScript("the edit to end", "window.__times.pressed != null && (" + shut + " || ! " + BUTTON + ".disabled)", 120_000);
        d.waitForScript("the refresh", "window.__refreshed", 60_000);
        boolean saved = Boolean.TRUE.equals(d.script("return " + shut));
        String said = String.valueOf(d.script("return window.__said.join(' | ')"));
        SocialPost first = read(seeded.reader, path);
        System.out.println("  " + (delay == AFTER ? "after" : delay + " ms") + ": " + d.script("return JSON.stringify(window.__times)")
                + (saved ? " saved" : " NOT saved, saying: " + said) + "; the post holds " + describe(first));
        if (! saved) {
            d.script(BUTTON + ".click(); return 1;");
            d.waitForScript("the second press to end", shut + " || ! " + BUTTON + ".disabled", 120_000);
            System.out.println("    pressed again: " + (Boolean.TRUE.equals(d.script("return " + shut)) ? "saved" : "NOT saved")
                    + "; the post holds " + describe(read(seeded.reader, path)));
            d.script("const c = [...document.querySelectorAll('.social-post button')].find(b => b.textContent.trim() === 'Cancel'); if (c) c.click(); return 1;");
            throw new AssertionError("The edit was refused: " + said);
        }
        GroupPostTest.expect(describe(first), "2 comments, 2 body items, 1 earlier version, " + edited, "what the post holds");
    }

    /** The post on its page. */
    static void open(WebDriver d, String path, String words) {
        FeedPagesTest.follow(d, PostPageTest.address(path));
        PostPageTest.awaitWords(d, words);
    }

    /** No refresh is running, the first after a sign-in included. */
    static void idle(WebDriver d) {
        d.waitForScript("the feed's refresh to end", "window.__feed.hasLoadedInitialResults && ! window.__feed.showSpinner && window.__feed.refreshRun == null", 120_000);
    }

    static String describe(SocialPost post) {
        int versions = post.previousVersions.size();
        return post.comments.size() + " comments, " + post.body.size() + " body items, " + versions + " earlier version" + (versions == 1 ? "" : "s")
                + ", " + post.body.get(0).inlineText();
    }

    static SocialPost read(UserContext reader, String path) {
        WebDriver.sleep(8000); // as above
        FileWrapper file = reader.getByPath(path).join().get();
        return Serialize.parse(file, SocialPost::fromCbor, reader.network, reader.crypto).join();
    }

    static String words(String name, String s) {
        return "[" + name + "] " + s;
    }

    static Seeded seed(String url, Crypto crypto, String alice, String bob, String s) throws Exception {
        NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
        for (String name : List.of(alice, bob))
            UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
        SocialViewTest.People.follow(NewsFeedViewTest.signInApi(url, alice, crypto), NewsFeedViewTest.signInApi(url, bob, crypto), true);
        // signed in again, as each connection knows only the friends there were when it began
        FeedCommentsTest.Person a = FeedCommentsTest.person(url, alice, crypto), b = FeedCommentsTest.person(url, bob, crypto);
        String followers = a.u().getSocialState().join().getFollowersGroupUid();
        List<FeedCommentsTest.Posted> posts = new ArrayList<>();
        for (int i = 0; i <= DELAYS.length; i++) {
            LocalDateTime at = BASE.plusHours(i);
            posts.add(PostPageTest.withPicture(a, words("post" + i, s), at, SocialPost.Resharing.Followers, followers, Color.ORANGE));
            FeedCommentsTest.write(b, words("early" + i, s), at.plusMinutes(10), posts.get(i).ref(), alice);
        }
        // alice's feed adds bob's comments to her posts
        NewsFeedViewTest.signInApi(url, alice, crypto).getSocialFeed().join().update().join();
        return new Seeded(b, NewsFeedViewTest.signInApi(url, alice, crypto), posts);
    }
}
