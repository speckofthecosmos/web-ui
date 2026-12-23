import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.display.*;
import peergos.shared.social.*;
import peergos.shared.user.*;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.*;

import java.awt.Color;
import java.net.URI;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/** The original inside a share: a share is a post whose second item is a marker naming another
 *  post by its path, and each reader's page opens that post with the reader's own access. So one
 *  marker shows the post to who can read it, a line naming alice to who can't, and that it is gone,
 *  unfollowed, blocked or not read to those it is; and a marker that is not one is just a post.
 *
 *  alice, bob, carol and dan are friends; alice's group holds bob and dan. alice has
 *  two posts for her followers and one for that group, each with a picture; bob shares them.
 *
 *  Usage: java -cp ../server/Peergos.jar ShareViewTest.java [engine] [peergos url]
 */
public class ShareViewTest {

    static final LocalDateTime BASE = LocalDateTime.of(2025, 11, 15, 9, 0, 0);
    static final String LOCKED = "You can't see this post. Only the people $NAME shared it with can.";
    static final String GONE = "This post is no longer available.";
    static final String UNREAD = "This post could not be loaded.";

    record Original(String path, String words, String picture, LocalDateTime at) {}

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
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-share-view-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s, carol = "carol" + s, dan = "dan" + s;
            Crypto crypto = Builder.initCrypto();
            NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
            for (String name : List.of(alice, bob, carol, dan))
                UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
            UserContext a = NewsFeedViewTest.signInApi(url, alice, crypto), b = NewsFeedViewTest.signInApi(url, bob, crypto),
                    c = NewsFeedViewTest.signInApi(url, carol, crypto), e = NewsFeedViewTest.signInApi(url, dan, crypto);
            for (UserContext[] pair : new UserContext[][]{{a, b}, {a, c}, {a, e}, {b, c}, {b, e}, {c, e}})
                SocialViewTest.People.follow(pair[0], pair[1], true);
            // signed in again, as each connection knows only the followers there were when it began
            a = NewsFeedViewTest.signInApi(url, alice, crypto);
            b = NewsFeedViewTest.signInApi(url, bob, crypto);
            String close = a.createGroup("close", Set.of(bob, dan)).join();
            String aFollowers = a.getSocialState().join().getFollowersGroupUid();
            Original open = original(a, "[open] " + s, BASE.plusMinutes(11), Color.ORANGE, aFollowers);
            Original secret = original(a, "[secret] " + s, BASE.plusMinutes(22), Color.BLUE, close);
            Original kept = original(a, "[kept] " + s, BASE.plusMinutes(33), Color.GREEN, aFollowers);

            Map<String, String> bad = new LinkedHashMap<>();
            String file = name(open.path);
            bad.put("bad JSON", "feed:share:v1:{\"kind\":\"quote\"");
            bad.put("an unknown kind", marker("boost", alice, open.path));
            bad.put("an owner who is not the path's", marker("quote", bob, open.path));
            bad.put("a path outside .posts", marker("quote", alice, "/" + alice + "/secret/2025/11/" + file));
            bad.put("a path with ..", marker("quote", alice, "/" + alice + "/.posts/2025/11/../11/" + file));
            bad.put("an empty owner", marker("quote", "", open.path));
            Map<String, String> badLinks = new LinkedHashMap<>();
            int hour = 1;
            for (Map.Entry<String, String> m : bad.entrySet())
                badLinks.put(m.getKey(), share(b, "[" + m.getKey() + "] " + s, m.getValue(), BASE.plusHours(hour++)));
            String quoteKept = share(b, "[quotes kept] " + s, marker("quote", alice, kept.path), BASE.plusHours(hour++));
            String pointer = share(b, "[points] " + s, marker("pointer", alice, secret.path), BASE.plusHours(hour++));
            String quote = share(b, "[quotes] " + s, marker("quote", alice, open.path), BASE.plusHours(hour++));
            String repost = share(b, "", marker("repost", alice, open.path), BASE.plusHours(hour++));

            d.setWindowRect(1280, 900);
            signIn(d, url, carol, "[quotes] " + s);

            AppShortcutTest.check(failures, "1. a repost shows who reposted and the original, with nothing to press but the post", () -> {
                awaitInset(d, repost, "shown");
                String text = inset(d, repost);
                has(text, bob + " reposted");
                has(text, alice);
                has(text, open.words);
                d.waitForScript("the original's picture", at(repost) + ".querySelectorAll('.share-inset .feed-media img').length === 1", 30_000);
                GroupPostTest.expect(String.valueOf(d.script("return " + at(repost) + ".querySelectorAll('.share-inset .feed-action, .share-inset .feed-post__more').length")),
                        "0", "Reply, Share and menu buttons in the inset");
                GroupPostTest.expect(String.valueOf(d.script("return document.querySelectorAll('#feed .feed-card .feed-card[data-entry-link], #feed .feed-card .feed-card[tabindex]').length")),
                        "0", "originals the feed's keys would stop at");
                awaitInset(d, quote, "shown");
                has(cardText(d, quote), "[quotes] " + s);
                has(inset(d, quote), open.words);
                hasNot(inset(d, quote), "reposted");
            });

            AppShortcutTest.check(failures, "10. the feed keeps its place with two originals shown, over Back and a quiet check", () -> {
                awaitInset(d, repost, "shown");
                awaitInset(d, quote, "shown");
                // the second share's own top is off the screen, and its original's is on it
                String original = at(quote) + ".querySelector('.share-inset .feed-card')";
                d.script("window.scrollBy(0, " + original + ".getBoundingClientRect().top - 40); return 1;");
                WebDriver.sleep(500);
                GroupPostTest.expect(String.valueOf(d.script("return (" + at(quote) + ".getBoundingClientRect().top < 0) + ' ' + (" + original + ".getBoundingClientRect().top >= 0)")),
                        "true true", "the share above the window's top, and its original below it");
                double before = scrollY(d);
                d.script(at(quote) + ".querySelector('.feed-time').click(); return 1;");
                FeedPagesTest.awaitPage(d, "post-page");
                FeedPagesTest.back(d);
                double back = scrollY(d);
                d.script("window.scrollTo({top: arguments[0], left: 0, behavior: 'instant'}); return 1;", before);
                WebDriver.sleep(300);
                NewPostsPillTest.check(d);
                WebDriver.sleep(300);
                double quiet = scrollY(d);
                if (Math.abs(back - before) > 4 || Math.abs(quiet - before) > 4)
                    throw new AssertionError("The feed was at " + before + ", at " + back + " after Back and at " + quiet + " after a quiet check");
            });

            AppShortcutTest.check(failures, "2. a pointer to a post she may not read is locked, with nothing of the post in the page", () -> {
                awaitInset(d, pointer, "locked");
                has(cardText(d, pointer), "[points] " + s);
                String text = inset(d, pointer);
                has(text, alice);
                has(text, LOCKED.replace("$NAME", alice));
                String page = String.valueOf(d.script("return document.documentElement.outerHTML"));
                for (String no : List.of(secret.words, secret.picture, secret.at.toString(), name(secret.path)))
                    if (page.contains(no))
                        throw new AssertionError("The page holds " + no + " of the private post");
            });

            AppShortcutTest.check(failures, "7. a marker that is not one leaves an ordinary post", () -> {
                for (Map.Entry<String, String> m : badLinks.entrySet()) {
                    has(cardText(d, m.getValue()), "[" + m.getKey() + "] " + s);
                    GroupPostTest.expect(String.valueOf(d.script("return " + at(m.getValue()) + ".querySelectorAll('.share-inset').length")), "0", "insets for " + m.getKey());
                }
                GroupPostTest.expect(String.valueOf(d.script("return document.querySelectorAll('.Vue-Toastification__toast').length")), "0", "toasts");
                // and a comment is never a share, whatever it holds
                GroupPostTest.expect(String.valueOf(d.script("const m = arguments[0], card = " + Page.VUE + ".of(" + at(quote) + "), post = parent => ({parent: {ref: parent},"
                        + " body: {toArray: () => ['words', m].map(t => ({inlineText: () => t}))}});"
                        + " const inset = parent => card.insetOf({hidden: false, row: {indent: 1, socialPost: post(parent)}});"
                        + " return (inset(null) != null) + ' ' + (inset({}) != null);", marker("quote", alice, open.path))), "true false", "a post and a comment with the same marker");
            });

            AppShortcutTest.check(failures, "9. a read that fails says so, and never that the post is gone or locked", () -> {
                count(d);
                // the server out of reach, with the browser none the wiser
                d.script("const open = XMLHttpRequest.prototype.open; XMLHttpRequest.prototype.open = function(method, u, ...rest) {"
                        + "   if (window.__cut) u = 'http://127.0.0.1:1/' + String(u).replace(/^https?:\\/\\/[^/]+\\//, '').replace(/^\\//, '');"
                        + "   return open.call(this, method, u, ...rest); }; window.__cut = true; return 1;");
                try {
                    again(d, pointer);
                    awaitInset(d, pointer, "unread");
                    has(inset(d, pointer), UNREAD);
                } finally {
                    d.script("window.__cut = false; return 1;");
                }
                // what the app says when it knows
                d.script("window.__feed.$store.commit('SET_OFFLINE', true); return 1;");
                again(d, pointer);
                awaitInset(d, pointer, "unread");
                d.script("window.__feed.$store.commit('SET_OFFLINE', false); return 1;");
                // a read that never answers
                d.script("window.__instead = () => peergos.shared.util.Futures.incomplete(); return 1;");
                long asked = System.currentTimeMillis();
                again(d, repost);
                awaitInset(d, repost, "unread");
                long took = System.currentTimeMillis() - asked;
                if (took < 15_000 || took > 25_000)
                    throw new AssertionError("A read that never answers was given up after " + took + " ms, not 20 s");
                d.script("window.__instead = null; return 1;");
                // before the people are known nobody looks followed, and nobody blocked
                d.script("const people = window.__feed.$store.state.socialData; window.__people = Object.assign({}, people);"
                        + " people.friends = []; people.following = []; people.groupsNameToUid = {}; window.__reads = 0; return 1;");
                again(d, pointer);
                WebDriver.sleep(3_000);
                GroupPostTest.expect(state(d, pointer) + " " + d.script("return window.__reads"), "loading 0", "the pointer, and reads of it, before the people are known");
                // and when they come only after the read was given up, it is read then
                awaitInset(d, pointer, "unread");
                d.script("Object.assign(window.__feed.$store.state.socialData, window.__people); return 1;");
                awaitInset(d, pointer, "locked");
                again(d, repost);
                awaitInset(d, repost, "shown");
                // a card is drawn again at every refresh, and its share is a new object each time
                d.script("window.__reads = 0; " + Page.VUE + ".of(" + at(repost) + ").$forceUpdate(); return 1;");
                WebDriver.sleep(1_000);
                GroupPostTest.expect(state(d, repost) + " " + d.script("return window.__reads"), "shown 0", "the repost, and reads of it, after its card is drawn again");
            });

            AppShortcutTest.check(failures, "6a. unfollowing or blocking its author while it shows takes the original away, with nothing read", () -> {
                d.script("window.__reads = 0; window.__feed.$store.commit('SET_BLOCKED', [arguments[0]]); return 1;", alice);
                awaitInset(d, repost, "blocked");
                has(inset(d, repost), NewsFeedBlockTest.HIDDEN);
                hasNot(inset(d, repost), open.words);
                GroupPostTest.expect(String.valueOf(d.script("return window.__reads")), "0", "reads of a blocked member's post");
                d.script("window.__feed.$store.commit('SET_BLOCKED', []); return 1;");
                awaitInset(d, repost, "shown");
                d.script("window.__reads = 0; window.__feed.$store.commit('SET_UNFOLLOWED', [arguments[0]]); return 1;", alice);
                awaitInset(d, repost, "unfollowed");
                hasNot(inset(d, repost), open.words);
                GroupPostTest.expect(String.valueOf(d.script("return window.__reads")), "0", "reads of an unfollowed member's post");
                d.script("window.__feed.$store.commit('SET_UNFOLLOWED', []); return 1;");
                awaitInset(d, repost, "shown");
            });

            Page.logout(d);
            signIn(d, url, dan, "[quotes] " + s);
            AppShortcutTest.check(failures, "3. dan, who was sent the private post, sees it in the pointer, and a click opens its page", () -> {
                awaitInset(d, pointer, "shown");
                has(inset(d, pointer), secret.words);
                d.script(at(pointer) + ".querySelector('.share-inset .post-content').click(); return 1;");
                FeedPagesTest.awaitPage(d, "post-page");
                GroupPostTest.expect("/" + d.script("return window.__feed.$store.state.feedPage.path"), secret.path, "the page's post");
                FeedPagesTest.back(d);
                // her name and her photo open her profile, and not the post after it
                for (String her : List.of(".feed-author", ".feed-avatar-link")) {
                    d.script(at(pointer) + ".querySelector('.share-inset " + her + "').click(); return 1;");
                    FeedPagesTest.awaitPage(d, "profile-page");
                    WebDriver.sleep(500);
                    GroupPostTest.expect(String.valueOf(d.script("return window.__feed.$store.state.feedPage.kind")), "profile", "the page after a click on " + her);
                    FeedPagesTest.back(d);
                }
            });

            edit(url, crypto, alice, open, "[edited open] " + s);
            WebDriver.sleep(8_000);
            Page.logout(d);
            signIn(d, url, carol, "[quotes] " + s);
            AppShortcutTest.check(failures, "8. an edited original shows its new words, marked as edited", () -> {
                awaitInset(d, repost, "shown");
                has(inset(d, repost), "[edited open] " + s);
                has(inset(d, repost), "[edited]");
                hasNot(inset(d, repost), open.words);
            });

            for (Original gone : List.of(open, secret))
                delete(url, crypto, alice, gone);
            // the page keeps a file's pointer for 7 s
            WebDriver.sleep(8_000);
            Page.logout(d);
            signIn(d, url, carol, "[quotes] " + s);
            AppShortcutTest.check(failures, "4, 5. deleted: carol sees the shares of the followers' post say so, and the pointer still locked", () -> {
                for (String share : List.of(repost, quote)) {
                    awaitInset(d, share, "gone");
                    has(inset(d, share), GONE);
                }
                awaitInset(d, pointer, "locked");
                has(inset(d, pointer), LOCKED.replace("$NAME", alice));
                awaitInset(d, quoteKept, "shown");
            });

            Page.logout(d);
            signIn(d, url, dan, "[quotes] " + s);
            AppShortcutTest.check(failures, "5. deleted: dan, who had been sent the private post, sees that it is gone", () -> {
                awaitInset(d, pointer, "gone");
                has(inset(d, pointer), GONE);
            });

            NewsFeedViewTest.signInApi(url, dan, crypto).block(alice).join();
            NewsFeedViewTest.signInApi(url, carol, crypto).unfollow(alice).join();
            Page.logout(d);
            signIn(d, url, dan, "[quotes] " + s);
            AppShortcutTest.check(failures, "6. dan, who blocked alice, sees the hidden line and none of her words", () -> {
                awaitInset(d, quoteKept, "blocked");
                has(inset(d, quoteKept), NewsFeedBlockTest.HIDDEN);
                hasNot(NewsFeedViewTest.feedText(d), kept.words);
            });

            Page.logout(d);
            signIn(d, url, carol, "[quotes] " + s);
            AppShortcutTest.check(failures, "6. carol, who unfollowed alice, sees that, and the post only when she asks for it", () -> {
                awaitInset(d, quoteKept, "unfollowed");
                has(inset(d, quoteKept), "You unfollowed " + alice + ".");
                hasNot(inset(d, quoteKept), kept.words);
                // one that can't be found leaves the line, without the button
                d.script("const host = window.__feed.$.provides.feedHost; window.__kept = host.openUnfollowedPost; host.openUnfollowedPost = () => Promise.resolve(null); return 1;");
                show(d, quoteKept);
                d.waitForScript("the plain line", at(quoteKept) + ".querySelector('.share-inset button') == null", 10_000);
                GroupPostTest.expect(state(d, quoteKept) + " " + inset(d, quoteKept), "unfollowed You unfollowed " + alice + ".", "the inset");
                d.script("window.__feed.$.provides.feedHost.openUnfollowedPost = window.__kept; return 1;");
                again(d, quoteKept);
                awaitInset(d, quoteKept, "unfollowed");
                show(d, quoteKept);
                awaitInset(d, quoteKept, "shown");
                has(inset(d, quoteKept), kept.words);
            });
        } finally {
            if (own != null)
                own.close();
        }
        if (! failures.isEmpty())
            throw new AssertionError("FAIL: " + failures.size() + " check(s) failed: " + failures);
        System.out.println("PASS");
    }

    static String marker(String kind, String owner, String path) {
        return "feed:share:v1:{\"kind\":\"" + kind + "\",\"owner\":\"" + owner + "\",\"path\":\"" + path + "\"}";
    }

    static String name(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    static Original original(UserContext u, String words, LocalDateTime at, Color colour, String group) throws Exception {
        SocialFeed feed = u.getSocialFeed().join().update().join();
        FileRef pic = FeedCardTest.picture(u, feed, at, colour);
        String path = post(u, feed, List.of(new Text(words), new Reference(pic)), at, group);
        return new Original(path, words, name(pic.path), at);
    }

    /** A share for one's followers: the sharer's words, then the marker. Returns its path. */
    static String share(UserContext u, String words, String marker, LocalDateTime at) {
        return post(u, u.getSocialFeed().join().update().join(), List.of(new Text(words), new Text(marker)), at,
                u.getSocialState().join().getFollowersGroupUid());
    }

    static String post(UserContext u, SocialFeed feed, List<? extends Content> body, LocalDateTime at, String group) {
        boolean toFollowers = group.equals(u.getSocialState().join().getFollowersGroupUid());
        Pair<Path, FileWrapper> made = feed.createNewPost(new SocialPost(u.username, body, at,
                toFollowers ? SocialPost.Resharing.Followers : SocialPost.Resharing.Friends, Optional.empty(), List.of(), List.of())).join();
        u.shareReadAccessWith(made.left, Set.of(group)).join();
        return "/" + made.left;
    }

    static void edit(String url, Crypto crypto, String author, Original o, String words) throws Exception {
        UserContext u = NewsFeedViewTest.signInApi(url, author, crypto);
        SocialFeed feed = u.getSocialFeed().join().update().join();
        SocialPost was = Serialize.parse(u.getByPath(o.path).join().get(), SocialPost::fromCbor, u.network, crypto).join();
        feed.updatePost(name(o.path), was.edit(List.of(new Text(words)), o.at.plusMinutes(1))).join();
    }

    static void delete(String url, Crypto crypto, String author, Original o) throws Exception {
        UserContext u = NewsFeedViewTest.signInApi(url, author, crypto);
        FileWrapper parent = u.getByPath(o.path.substring(0, o.path.lastIndexOf('/'))).join().get();
        u.getByPath(o.path).join().get().remove(parent, PathUtil.get(o.path), u).join();
    }

    static void signIn(WebDriver d, String url, String user, String until) {
        NewsFeedViewTest.signIn(d, url, user);
        NewsFeedViewTest.openFeed(d);
        GroupPostTest.waitInFeed(d, until);
        FeedCommentsTest.settle(d);
    }

    /** The card of the post at this path, as script. */
    static String at(String path) {
        return "[...document.querySelectorAll('#feed .feed-card[data-entry-link]')].find(c => c.getAttribute('data-entry-link').replace(/^\\//, '') === '"
                + path.substring(1) + "')";
    }

    static String state(WebDriver d, String path) {
        return String.valueOf(d.script("const i = " + at(path) + ".querySelector('.share-inset');"
                + " return i == null ? 'no inset' : [...i.classList].filter(c => c.startsWith('share-inset--')).map(c => c.substring(13)).join(' ');"));
    }

    static void awaitInset(WebDriver d, String path, String state) {
        // read only once it comes near the screen
        d.script(at(path) + ".scrollIntoView(); return 1;");
        try {
            d.waitForScript("the inset " + state, "!!" + at(path) + ".querySelector('.share-inset--" + state + "')", 40_000);
        } catch (RuntimeException t) {
            throw new AssertionError("The inset is not " + state + " but " + state(d, path), t);
        }
    }

    static double scrollY(WebDriver d) {
        return ((Number) d.script("return window.scrollY")).doubleValue();
    }

    static String cardText(WebDriver d, String path) {
        return String.valueOf(d.script("return " + at(path) + ".textContent.replace(/\\s+/g, ' ').trim()"));
    }

    static String inset(WebDriver d, String path) {
        return String.valueOf(d.script("return " + at(path) + ".querySelector('.share-inset').textContent.replace(/\\s+/g, ' ').trim()"));
    }

    static void again(WebDriver d, String path) {
        d.script(Page.VUE + ".of(" + at(path) + ".querySelector('.share-inset')).resolve(); return 1;");
    }

    static void show(WebDriver d, String path) {
        d.script("[..." + at(path) + ".querySelectorAll('.share-inset button')].find(b => b.textContent.trim() === 'Show this post').click(); return 1;");
    }

    /** Counts the page's reads by path of anyone's posts, and lets a test answer them itself. */
    static void count(WebDriver d) {
        d.script("const context = window.__feed.context, was = context.getByPath; window.__reads = 0; window.__instead = null;"
                + " Object.defineProperty(context, 'getByPath', {configurable: true, value: function(path) {"
                + "   if (String(path).includes('/.posts/')) { window.__reads++; if (window.__instead) return window.__instead(); }"
                + "   return was.apply(this, arguments); }}); return 1;");
    }

    static void has(String text, String part) {
        if (! text.contains(part))
            throw new AssertionError("\"" + part + "\" is not in: " + text);
    }

    static void hasNot(String text, String part) {
        if (text.contains(part))
            throw new AssertionError("\"" + part + "\" is in: " + text);
    }
}
