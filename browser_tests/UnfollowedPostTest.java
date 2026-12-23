import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.display.Text;
import peergos.shared.social.*;
import peergos.shared.user.UserContext;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Pair;

import java.net.URI;
import java.nio.file.*;
import java.util.*;

/** One post by someone the reader unfollowed, opened by its path and with nothing written: one the
 *  reader's feed already held, one made for all followers since, one made since for a group
 *  that holds the reader, and none for a group that does not.
 *
 *  alice, bob and carol follow each other, and carol, whose page this is, unfollows alice.
 *
 *  Usage: java -cp ../server/Peergos.jar UnfollowedPostTest.java [engine] [peergos url]
 */
public class UnfollowedPostTest {

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-unfollowed-post-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s, carol = "carol" + s;
            Crypto crypto = Builder.initCrypto();
            NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
            for (String name : List.of(alice, bob, carol))
                UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
            UserContext a = NewsFeedViewTest.signInApi(url, alice, crypto), b = NewsFeedViewTest.signInApi(url, bob, crypto),
                    c = NewsFeedViewTest.signInApi(url, carol, crypto);
            SocialViewTest.People.follow(a, b, true);
            SocialViewTest.People.follow(a, c, true);
            SocialViewTest.People.follow(b, c, true);
            // signed in again, as each connection knows only the followers there were when it began
            a = NewsFeedViewTest.signInApi(url, alice, crypto);
            String withCarol = a.createGroup("with", Set.of(bob, carol)).join();
            String withoutCarol = a.createGroup("without", Set.of(bob)).join();
            String followers = a.getSocialState().join().getFollowersGroupUid();
            String before = post(a, "Before that " + s, followers);

            d.setWindowRect(1280, 900);
            NewsFeedViewTest.signIn(d, url, carol);
            NewsFeedViewTest.openFeed(d);
            GroupPostTest.waitInFeed(d, "Before that " + s);
            // every write the page makes ends in a commit, or in a new pointer sent by itself
            d.script("window.__writes = 0; const open = XMLHttpRequest.prototype.open;"
                    + " XMLHttpRequest.prototype.open = function(method, u) {"
                    + "   if (/bulk\\/commit|mutable\\/setPointer/.test(String(u))) window.__writes++; return open.apply(this, arguments); }; return 1;");
            BlockRefriendTest.openSocial(d);
            BlockRefriendTest.awaitListed(d, "Friends", alice);
            d.script("const s = [...document.querySelectorAll('.social-section')].find(s => s.querySelector('h2').textContent.trim() === 'Friends');"
                    + " const row = [...s.querySelectorAll('.social-person')].find(r => r.textContent.includes(arguments[0]));"
                    + " [...row.querySelectorAll('button')].find(b => b.textContent.trim() === 'Unfollow').click(); return 1;", alice);
            BlockRefriendTest.settled(d, "unfollowing " + alice);
            BlockRefriendTest.awaitListed(d, "Unfollowed", alice);
            if (((Number) d.script("return window.__writes")).intValue() == 0)
                throw new AssertionError("The unfollow was not counted as a write, so the check for writes would see none");
            NewsFeedViewTest.openFeed(d);
            FeedCommentsTest.settle(d);

            String after = post(a, "After that " + s, followers);
            String group = post(a, "To a group with carol " + s, withCarol);
            String notHers = post(a, "To a group without carol " + s, withoutCarol);
            Set<String> unfollowedBefore = NewsFeedViewTest.signInApi(url, carol, crypto).getUnfollowed().join();
            Set<String> followersBefore = NewsFeedViewTest.signInApi(url, alice, crypto).getSocialState().join().getFollowers();
            GroupPostTest.expect(unfollowedBefore.toString(), Set.of(alice).toString(), "whom carol has unfollowed");
            // the page keeps a file's pointer for 7 s
            WebDriver.sleep(8_000);
            // no check for new posts, which writes, while the writes are counted
            d.script("const f = window.__feed; f.refresh = () => Promise.resolve(); window.__asked = [];"
                    + " ['followAgain', 'sendFollowRequest'].forEach(n => { const was = f.context[n];"
                    + "   Object.defineProperty(f.context, n, {configurable: true, value: function() { window.__asked.push(n); return was.apply(this, arguments); }}); });"
                    + " return 1;");
            WebDriver.sleep(3_000);
            d.script("window.__writes = 0; return 1;");

            // each is asked for before any is judged, so one run says which of the two ways in works
            List<String> wrong = new ArrayList<>();
            check(wrong, open(d, alice, before), "Before that " + s, "a post alice made before that");
            check(wrong, open(d, alice, after), "After that " + s, "a post alice made for all followers since");
            check(wrong, open(d, alice, group), "To a group with carol " + s, "a post since for a group that holds carol");
            check(wrong, open(d, alice, notHers), "null", "a post for a group without carol");
            check(wrong, open(d, bob, after), "null", "alice's post asked for as bob's");
            check(wrong, open(d, alice, "/" + alice + "/shared/" + withCarol), "null", "a folder of alice's");
            if (! wrong.isEmpty())
                throw new AssertionError(String.join("\n  ", wrong));

            // the list carol's feed keeps was not what found the two made since
            String listed = String.valueOf(d.script("window.__listed = null; const f = window.__feed;"
                    + " f.socialFeed.getShared(0, f.socialFeed.getFeedSize(), f.context.crypto, f.context.network).thenApply(l => {"
                    + "   window.__listed = l.toArray([]).map(i => i.path).join(' '); }); return 1;")) + d.waitUntil("the feed's list",
                    () -> d.script("return window.__listed"), 30_000);
            GroupPostTest.expect(listed.contains(name(before)) + " " + listed.contains(name(after)) + " " + listed.contains(name(group)),
                    "true false false", "which of the three are in the feed's own list");

            // 5. nothing written, nobody told
            GroupPostTest.expect(String.valueOf(d.script("return window.__writes + ' ' + JSON.stringify(window.__asked)")), "0 []",
                    "writes, and calls of followAgain or sendFollowRequest");
            d.script("window.__byPath = null; window.__feed.context.getByPath(arguments[0]).thenApply(o => { window.__byPath = String(o.isPresent()); }); return 1;", after);
            GroupPostTest.expect(String.valueOf(d.waitUntil("getByPath", () -> d.script("return window.__byPath"), 30_000)), "false",
                    "whether getByPath finds the post afterwards");
            GroupPostTest.expect(NewsFeedViewTest.signInApi(url, carol, crypto).getUnfollowed().join().toString(), unfollowedBefore.toString(),
                    "whom carol has unfollowed afterwards");
            GroupPostTest.expect(new TreeSet<>(NewsFeedViewTest.signInApi(url, alice, crypto).getSocialState().join().getFollowers()).toString(),
                    new TreeSet<>(followersBefore).toString(), "alice's followers afterwards");
            System.out.println("  ok   nothing is written and nobody asked: alice stays unfollowed, her followers are the same, and getByPath still finds nothing");

            // reads that die, on a page of their own making: null, and within 30 s
            d.script("const f = window.__feed, never = () => peergos.shared.util.Futures.incomplete();"
                    + " const list = {feedRead: Promise.resolve(), feedItems: f.$options.methods.feedItems};"
                    + " const dead = {...list, context: {username: 'x', network: {}, crypto: {}, getByPath: never, getFiles: never},"
                    + "   socialFeed: {getFeedSize: () => 1, getShared: never}};"
                    + " const broken = {...list, context: {username: 'x', network: {}, crypto: {}, getByPath: () => { throw new Error('broken'); }}, socialFeed: null};"
                    + " window.__dead = {}; const at = Date.now();"
                    + " for (const [k, on] of [['dead', dead], ['broken', broken]])"
                    + "   f.$options.methods.openUnfollowedPost.call(on, 'x', '/x/.posts/2026/1/y.cbor').then("
                    + "     r => { window.__dead[k] = String(r) + ' ' + (Date.now() - at <= (k === 'dead' ? 30000 : 5000)); window.__dead.ms = Date.now() - at; }, e => { window.__dead[k] = 'rejected ' + e; });"
                    + " return 1;");
            d.waitForScript("both to settle", "window.__dead.dead && window.__dead.broken", 45_000);
            GroupPostTest.expect(String.valueOf(d.script("return window.__dead.dead + ' ' + window.__dead.broken")), "null true null true",
                    "what reads that never answer, and reads that throw, come to, and in time (the last after " + d.script("return window.__dead.ms") + " ms)");
            System.out.println("  ok   reads that never answer give null within 30 s, and reads that throw give null at once");
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    static void check(List<String> wrong, String actual, String expected, String what) {
        if (actual.equals(expected))
            System.out.println("  ok   " + what + ": " + actual);
        else
            wrong.add(what + " gave " + actual + ", not " + expected);
    }

    static String name(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** The words of the post the page opens, or null. */
    static String open(WebDriver d, String owner, String path) {
        d.script("window.__opened = null; const f = window.__feed;"
                + " Promise.resolve().then(() => f.openUnfollowedPost(arguments[0], arguments[1])).then(file => {"
                + "   if (file == null) { window.__opened = 'null'; return; }"
                + "   const post = peergos.shared.util.Futures.incomplete(); f.loadPost(file, post);"
                + "   post.thenApply(p => { window.__opened = p.socialPost.body.toArray([])[0].inlineText(); }); })"
                + " .catch(e => { window.__opened = 'rejected: ' + e; }); return 1;", owner, path);
        return String.valueOf(d.waitUntil("the post " + path, () -> d.script("return window.__opened"), 40_000));
    }

    /** A post shared with one group, and its path. */
    static String post(UserContext u, String words, String group) {
        SocialFeed feed = u.getSocialFeed().join().update().join();
        Pair<Path, FileWrapper> posted = feed.createNewPost(SocialPost.createInitialPost(u.username, List.of(new Text(words)),
                group.equals(u.getSocialState().join().getFollowersGroupUid()) ? SocialPost.Resharing.Followers : SocialPost.Resharing.Friends)).join();
        u.shareReadAccessWith(posted.left, Set.of(group)).join();
        return "/" + posted.left;
    }
}
