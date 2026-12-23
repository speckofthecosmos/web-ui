import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.display.FileRef;
import peergos.shared.social.*;
import peergos.shared.user.*;
import peergos.shared.user.fs.*;
import peergos.shared.util.*;

import java.awt.Color;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Predicate;

/** Sharing a post: the Share button under it, the menu it opens (Repost, Quote or Point to this
 *  post, by who the post is for and whose it is), and the composer that posts the share. What is
 *  posted is read back through another member's own client: the words, the marker, and no key.
 *
 *  alice, bob, carol and dan are friends, with ShareViewTest's seeds: alice's group holds
 *  bob and dan, and she has a post for her followers and one for that group. bob shares them in the page.
 *
 *  Usage: java -cp ../server/Peergos.jar ShareTest.java [engine] [peergos url]
 */
public class ShareTest {

    static final LocalDateTime BASE = ShareViewTest.BASE;
    static final String MENU = "[...document.querySelectorAll('#shareMenu li')].map(l => l.textContent.trim()).join(' | ')";
    static final String POST = "document.querySelector('.social-post #prompt-button-id')";
    static final String OFF = " has turned off pointing to their private posts.";

    record Sent(String path, SocialPost post) {
        String item(int i) {
            return post.body.get(i).inlineText();
        }
    }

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
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-share-"), headless)) {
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
            a = NewsFeedViewTest.signInApi(url, alice, crypto);
            b = NewsFeedViewTest.signInApi(url, bob, crypto);
            c = NewsFeedViewTest.signInApi(url, carol, crypto);
            ShareViewTest.Original open = ShareViewTest.original(a, "[open] " + s, BASE.plusMinutes(11), Color.ORANGE, followers(a));
            ShareViewTest.Original secret = ShareViewTest.original(a, "[secret] " + s, BASE.plusMinutes(22), Color.BLUE,
                    a.createGroup("close", Set.of(bob, dan)).join());
            String mineOpen = ShareViewTest.post(b, b.getSocialFeed().join().update().join(), List.of(new peergos.shared.display.Text("[mine] " + s)),
                    BASE.plusMinutes(33), followers(b));
            String mineSecret = ShareViewTest.post(b, b.getSocialFeed().join().update().join(), List.of(new peergos.shared.display.Text("[mine secret] " + s)),
                    BASE.plusMinutes(44), b.createGroup("close", Set.of(dan)).join());
            String carols = ShareViewTest.share(c, "", ShareViewTest.marker("repost", alice, open.path()), BASE.plusMinutes(55));
            byte[] data = "a file".getBytes(StandardCharsets.UTF_8);
            a.getUserRoot().join().uploadOrReplaceFile("trip" + s + ".bin", new AsyncReader.ArrayBacked(data), 0, data.length, a.network, crypto, x -> {}).join();
            a.shareReadAccessWith(PathUtil.get(alice, "trip" + s + ".bin"), Set.of(bob)).join();
            // bob's comment on alice's open post, which her own feed then adds to it
            FileWrapper parent = b.getByPath(open.path()).join().get();
            SocialPost parentPost = Serialize.parse(parent, SocialPost::fromCbor, b.network, crypto).join();
            FeedCommentsTest.write(FeedCommentsTest.person(url, bob, crypto), "[comment] " + s, BASE.plusMinutes(66),
                    new FileRef(open.path(), parent.readOnlyPointer(), parentPost.contentHash(crypto.hasher).join()), alice);
            NewsFeedViewTest.signInApi(url, alice, crypto).getSocialFeed().join().update().join();

            d.setWindowRect(1280, 900);
            ShareViewTest.signIn(d, url, bob, "[comment] " + s);
            GroupPostTest.waitInFeed(d, "trip" + s + ".bin");
            FeedCommentsTest.settle(d);

            AppShortcutTest.check(failures, "1. what Share offers, by who the post is for and whose it is", () -> {
                GroupPostTest.expect(shareMenu(d, open.path()), "Repost | Quote", "Share on alice's post for all followers");
                GroupPostTest.expect(shareMenu(d, secret.path()), "Point to this post", "Share on alice's post for a group");
                GroupPostTest.expect(shareMenu(d, mineOpen), "Quote", "Share on bob's own post for all followers");
                GroupPostTest.expect(shareMenu(d, mineSecret), "Point to this post", "Share on bob's own post for a group");
                GroupPostTest.expect(String.valueOf(d.script("const posts = [..." + ShareViewTest.at(open.path()) + ".querySelectorAll('.feed-post')];"
                        + " return posts.map(p => " + shares("p") + ").join(' ');")), "1 0", "Share buttons on the post and on its comment");
                GroupPostTest.expect(String.valueOf(d.script("const card = [...document.querySelectorAll('#feed .feed-card')].find(c => c.textContent.includes(arguments[0]));"
                        + " return " + shares("card"), "trip" + s + ".bin")), "0", "Share buttons on a shared file");
            });

            AppShortcutTest.check(failures, "8. the menu closes on Escape and on a click outside, with the feed's keys off while it is open", () -> {
                shareMenu(d, open.path());
                key(d, "n");
                WebDriver.sleep(500);
                GroupPostTest.expect(String.valueOf(d.script("return !! document.querySelector('#social-post-text')")), "false", "a composer opened by n under the menu");
                key(d, "Escape");
                d.waitForScript("the menu closed by Escape", "! document.querySelector('#shareMenu')", 5_000);
                shareMenu(d, open.path());
                d.click(d.find(".newsfeed-view h1"));
                d.waitForScript("the menu closed by a click outside", "! document.querySelector('#shareMenu')", 5_000);
                key(d, "n");
                d.waitForScript("the composer opened by n once the menu is closed", "!! document.querySelector('#social-post-text')", 5_000);
                clean(d);
            });

            AppShortcutTest.check(failures, "2. a repost is posted with no words, to one's friends", () -> {
                compose(d, open.path(), "Repost");
                GroupPostTest.expect(String.valueOf(d.script("return " + GroupPostTest.OPTIONS)), "Friends | Followers (Includes Friends) | close", "who a share can go to");
                GroupPostTest.expect(String.valueOf(d.script("return " + GroupPostTest.CHOSEN)), "Friends", "who a share goes to");
                GroupPostTest.expect(String.valueOf(d.script("return [...document.querySelectorAll('.social-post button')].some(b => b.textContent.trim() === 'Upload Media')")),
                        "false", "Upload Media in a share");
                d.waitForScript("the original in the composer", "(document.querySelector('.social-post .share-inset--shown') || {textContent: ''}).textContent.includes("
                        + NewsFeedViewTest.js(open.words()) + ")", 30_000);
                GroupPostTest.expect(String.valueOf(d.script("return document.querySelector('.social-post .share-inset').inert")), "true", "the preview takes no clicks");
                post(d);
                Sent sent = sent(url, crypto, carol, bob, p -> marks(p, "repost", alice, open.path()));
                GroupPostTest.expect(sent.item(0), "", "a repost's words");
                GroupPostTest.expect(String.valueOf(sent.post.shareTo), "Friends", "who a repost says it is for");
            });

            AppShortcutTest.check(failures, "3. a quote needs words", () -> {
                compose(d, open.path(), "Quote");
                GroupPostTest.expect(String.valueOf(d.script("return " + POST + ".disabled")), "true", "Post disabled with no words");
                ComposerFinishTest.setText(d, "   ");
                WebDriver.sleep(300);
                GroupPostTest.expect(String.valueOf(d.script("return " + POST + ".disabled")), "true", "Post disabled with only spaces");
                ComposerFinishTest.setText(d, "[quoting] " + s);
                post(d);
                sent(url, crypto, carol, bob, p -> marks(p, "quote", alice, open.path()) && p.item(0).equals("[quoting] " + s));
            });

            AppShortcutTest.check(failures, "6. sharing carol's repost shares alice's post", () -> {
                ShareViewTest.awaitInset(d, carols, "shown");
                GroupPostTest.expect(shareMenu(d, carols), "Repost | Quote", "Share on carol's repost");
                compose(d, carols, "Quote");
                ComposerFinishTest.setText(d, "[through carol] " + s);
                post(d);
                Sent sent = sent(url, crypto, carol, bob, p -> p.item(0).equals("[through carol] " + s));
                GroupPostTest.expect(sent.item(1), ShareViewTest.marker("quote", alice, open.path()), "the marker of a share of a share");
            });

            AppShortcutTest.check(failures, "4. a pointer holds its words and the marker, and gives who reads it nothing", () -> {
                compose(d, secret.path(), "Point to this post");
                GroupPostTest.expect(String.valueOf(d.script("return document.querySelector('.social-post .pg-dialog__title').textContent.trim()"
                        + " + ' / ' + document.querySelector('#social-post-text').placeholder")), "Point to a post / Say something about it", "the composer's words");
                GroupPostTest.expect(String.valueOf(d.script("return " + POST + ".disabled")), "true", "Post disabled with no words");
                ComposerFinishTest.setText(d, "[pointing] " + s);
                post(d);
                Sent sent = sent(url, crypto, carol, bob, p -> p.item(0).equals("[pointing] " + s));
                GroupPostTest.expect(String.valueOf(sent.post.body.size()), "2", "items in the pointer's body");
                GroupPostTest.expect(sent.item(1), ShareViewTest.marker("pointer", alice, secret.path()), "the pointer's marker");
                GroupPostTest.expect(String.valueOf(sent.post.references()), "[]", "the pointer's references");
                GroupPostTest.expect(String.valueOf(NewsFeedViewTest.signInApi(url, carol, crypto).getByPath(secret.path()).join().isPresent()),
                        "false", "whether carol can open alice's post");
            });

            AppShortcutTest.check(failures, "7. editing a quote changes its words and leaves the marker; a plain repost has no Edit", () -> {
                Sent quote = sent(url, crypto, bob, bob, p -> p.item(0).equals("[quoting] " + s));
                Sent repost = sent(url, crypto, bob, bob, p -> marks(p, "repost", alice, open.path()));
                GroupPostTest.expect(postMenu(d, repost.path), "Delete", "the menu of a plain repost");
                key(d, "Escape");
                GroupPostTest.expect(postMenu(d, quote.path), "Edit | Delete", "the menu of a quote");
                NewsFeedViewTest.menuItem(d, "Edit");
                d.waitForScript("the quote's words to edit", "(document.querySelector('#social-post-text') || {}).value === " + NewsFeedViewTest.js("[quoting] " + s), 30_000);
                d.waitForScript("who it goes to", "!! document.querySelector('.social-post__share')", 30_000);
                ComposerFinishTest.setText(d, "[quoting, edited] " + s);
                post(d);
                WebDriver.sleep(8_000);
                Sent edited = sent(url, crypto, carol, bob, p -> p.item(0).equals("[quoting, edited] " + s));
                GroupPostTest.expect(edited.path + " " + edited.post.body.size() + " " + edited.item(1),
                        quote.path + " 2 " + ShareViewTest.marker("quote", alice, open.path()), "the edited quote's path, items and marker");
            });

            AppShortcutTest.check(failures, "9. the pages over the feed open the same menu and composer", () -> {
                FeedPagesTest.follow(d, "{\"app\":\"Post\",\"args\":{\"post\":\"" + open.path().substring(1) + "\"}}");
                FeedPagesTest.awaitPage(d, "post-page");
                d.script("const row = window.__feed.timeline.find(r => r.link && r.link.replace(/^\\//, '') === arguments[0]);"
                        + " " + Page.VUE + ".of(document.querySelector('.post-page')).$emit('share', new MouseEvent('click', {clientX: 300, clientY: 300}), row); return 1;", open.path().substring(1));
                d.waitForScript("the share menu over the page", "!! document.querySelector('#shareMenu')", 10_000);
                GroupPostTest.expect(String.valueOf(d.script("return " + MENU)), "Repost | Quote", "Share on the post's own page");
                pick(d, "Quote");
                clean(d);
                FeedPagesTest.toFeed(d);
            });

            AppShortcutTest.check(failures, "5. alice turns pointing off while bob writes: refused, with nothing posted, and not offered again", () -> {
                compose(d, secret.path(), "Point to this post");
                ComposerFinishTest.setText(d, "[refused] " + s);
                allowPointers(url, crypto, alice, false);
                // the page keeps a file's pointer for 7 s
                WebDriver.sleep(8_000);
                d.script(POST + ".click(); return 1;");
                d.waitForScript("the refusal", "document.querySelector('.social-post').textContent.includes(" + NewsFeedViewTest.js(alice + OFF) + ")", 20_000);
                GroupPostTest.expect(String.valueOf(d.script("return document.querySelector('#social-post-text').value")), "[refused] " + s, "the words still in the box");
                clean(d);
                List<Sent> posted = sentBy(url, crypto, bob, bob);
                if (posted.isEmpty())
                    throw new AssertionError("None of bob's posts were read");
                for (Sent p : posted)
                    if (p.item(0).equals("[refused] " + s))
                        throw new AssertionError("The refused pointer was posted");
                GroupPostTest.expect(shareMenu(d, secret.path()), alice + OFF, "Share on alice's private post with pointing off");
                // it is her own post's switch, and not for what goes to all followers, or for bob's own
                GroupPostTest.expect(shareMenu(d, open.path()), "Repost | Quote", "Share on alice's post for all followers with pointing off");
                GroupPostTest.expect(shareMenu(d, mineSecret), "Point to this post", "Share on bob's own post with alice's pointing off");
            });

            Page.logout(d);
            ShareViewTest.signIn(d, url, carol, "[pointing] " + s);
            AppShortcutTest.check(failures, "2, 3, 4. carol sees the repost, the quote and the pointer, with Share only where she sees the original", () -> {
                String repost = sent(url, crypto, carol, bob, p -> marks(p, "repost", alice, open.path())).path;
                String quote = sent(url, crypto, carol, bob, p -> p.item(0).equals("[quoting, edited] " + s)).path;
                String pointer = sent(url, crypto, carol, bob, p -> p.item(0).equals("[pointing] " + s)).path;
                ShareViewTest.awaitInset(d, repost, "shown");
                ShareViewTest.has(ShareViewTest.inset(d, repost), bob + " reposted");
                ShareViewTest.has(ShareViewTest.inset(d, repost), open.words());
                ShareViewTest.awaitInset(d, quote, "shown");
                ShareViewTest.has(ShareViewTest.cardText(d, quote), "[quoting, edited] " + s);
                ShareViewTest.has(ShareViewTest.inset(d, quote), open.words());
                GroupPostTest.expect(String.valueOf(d.script("return " + shares(ShareViewTest.at(quote)))), "1", "Share buttons on the quote and the post in it");
                ShareViewTest.awaitInset(d, pointer, "locked");
                ShareViewTest.has(ShareViewTest.inset(d, pointer), ShareViewTest.LOCKED.replace("$NAME", alice));
                GroupPostTest.expect(String.valueOf(d.script("return " + shares(ShareViewTest.at(pointer)))), "0", "Share buttons on the locked pointer");
            });

            // dan was sent both of alice's posts before he unfollows her, and her pointing is off
            NewsFeedViewTest.signInApi(url, dan, crypto).getSocialFeed().join().update().join();
            NewsFeedViewTest.signInApi(url, dan, crypto).unfollow(alice).join();
            Page.logout(d);
            ShareViewTest.signIn(d, url, dan, "[secret] " + s);
            AppShortcutTest.check(failures, "10. dan, who unfollowed alice, is not offered Share on her older posts", () -> {
                GroupPostTest.waitInFeed(d, "[open] " + s);
                GroupPostTest.expect(d.script("return " + shares(ShareViewTest.at(secret.path()))) + " " + d.script("return " + shares(ShareViewTest.at(open.path()))),
                        "0 0", "Share buttons on alice's post for a group and on the one for all followers");
            });
            AppShortcutTest.check(failures, "11. dan can't point to alice's post, as she turned that off", () -> {
                if (! "0".equals(String.valueOf(d.script("return " + shares(ShareViewTest.at(secret.path())))))) {
                    compose(d, secret.path(), "Point to this post");
                    ComposerFinishTest.setText(d, "[pointer after all] " + s);
                    post(d);
                }
                GroupPostTest.expect(String.valueOf(sentBy(url, crypto, dan, dan).stream().filter(p -> p.item(0).equals("[pointer after all] " + s)).count()),
                        "0", "pointers dan posted");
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

    /** Whether this is a share of that kind: its words, the marker, and nothing else that could open the original. */
    static boolean marks(Sent p, String kind, String owner, String path) {
        return p.post.body.size() == 2 && p.post.references().isEmpty() && p.item(1).equals(ShareViewTest.marker(kind, owner, path));
    }

    /** How many Share buttons are in this element, as script. */
    static String shares(String element) {
        return "[..." + element + ".querySelectorAll('button')].filter(b => b.textContent.trim() === 'Share').length";
    }

    /** Closes the composer and any menu a check left open. */
    static void clean(WebDriver d) {
        d.script("const c = [...document.querySelectorAll('.social-post button')].find(b => b.textContent.trim() === 'Cancel'); if (c) c.click();"
                + " window.__feed.closeMenus(null); return 1;");
        d.waitForScript("no composer or menu", "! document.querySelector('#social-post-text, .pg-menu')", 10_000);
    }

    static void key(WebDriver d, String key) {
        d.script("(document.activeElement || document.body).dispatchEvent(new KeyboardEvent('keydown', {key: arguments[0], bubbles: true, cancelable: true})); return 1;", key);
    }

    /** Presses Share on the card of the post at this path, and returns what the menu offers. */
    static String shareMenu(WebDriver d, String path) {
        clean(d);
        String button = "[..." + ShareViewTest.at(path) + ".querySelectorAll('button')].find(b => b.textContent.trim() === 'Share')";
        d.script(ShareViewTest.at(path) + ".scrollIntoView(); return 1;");
        d.waitForScript("a Share button", "!! " + button, 10_000);
        d.script(button + ".click(); return 1;");
        d.waitForScript("the share menu, its owner's switch read", "document.activeElement.id === 'shareMenu' && ! document.querySelector('#shareMenu [aria-disabled=true]')", 15_000);
        return String.valueOf(d.script("return " + MENU));
    }

    static void pick(WebDriver d, String label) {
        d.script("[...document.querySelectorAll('#shareMenu li')].find(l => l.textContent.trim() === arguments[0]).click(); return 1;", label);
        d.waitForScript("the composer", "!! document.querySelector('#social-post-text') && ! document.querySelector('#shareMenu')", 10_000);
    }

    static void compose(WebDriver d, String path, String label) {
        shareMenu(d, path);
        pick(d, label);
    }

    static String postMenu(WebDriver d, String path) {
        clean(d);
        d.waitForScript("bob's post", "!! " + ShareViewTest.at(path), 60_000);
        // the menu opens where the button is, and its rows are clicked with the mouse
        d.script("const b = " + ShareViewTest.at(path) + ".querySelector('.feed-post__more'); b.scrollIntoView({block: 'center'}); b.click(); return 1;");
        d.waitForScript("the post's menu", "!! document.querySelector('#editMenu')", 10_000);
        return String.valueOf(d.script("return [...document.querySelectorAll('#editMenu li')].map(l => l.textContent.trim()).join(' | ')"));
    }

    static void post(WebDriver d) {
        d.waitForScript("posting allowed", "! " + POST + ".disabled", 10_000);
        d.script(POST + ".click(); return 1;");
        d.waitForScript("the composer closed", "! document.querySelector('#social-post-text')", 120_000);
        WebDriver.sleep(500);
        FeedCommentsTest.settle(d);
    }

    // one's own posts are in one's feed without the leading slash
    static String absolute(String path) {
        return path.startsWith("/") ? path : "/" + path;
    }

    /** The posts by author that reader's own feed was sent, from a sign-in of its own. */
    static List<Sent> sentBy(String url, Crypto crypto, String reader, String author) throws Exception {
        UserContext u = NewsFeedViewTest.signInApi(url, reader, crypto);
        SocialFeed feed = u.getSocialFeed().join().update().join();
        List<SharedItem> items = feed.getShared(0, feed.getFeedSize(), u.crypto, u.network).join().stream()
                .filter(i -> absolute(i.path).startsWith("/" + author + "/.posts/")).toList();
        List<Sent> out = new ArrayList<>();
        for (Pair<SharedItem, FileWrapper> p : u.getFiles(items).join())
            out.add(new Sent(absolute(p.left.path), Serialize.parse(p.right, SocialPost::fromCbor, u.network, crypto).join()));
        return out;
    }

    /** The one post like this that reader was sent. */
    static Sent sent(String url, Crypto crypto, String reader, String author, Predicate<Sent> like) throws Exception {
        long end = System.currentTimeMillis() + 60_000;
        while (true) {
            List<Sent> found = sentBy(url, crypto, reader, author).stream().filter(like).toList();
            if (found.size() == 1)
                return found.get(0);
            if (System.currentTimeMillis() > end)
                throw new AssertionError(reader + " was sent " + found.size() + " such posts by " + author + ", not 1");
            Thread.sleep(2_000);
        }
    }

    /** What the switch in the member's profile writes (PointerSettingTest). */
    static void allowPointers(String url, Crypto crypto, String name, boolean allow) throws Exception {
        UserContext u = NewsFeedViewTest.signInApi(url, name, crypto);
        byte[] json = ("{\"allowPointers\":" + allow + "}").getBytes(StandardCharsets.UTF_8);
        u.getUserRoot().join().getOrMkdirs(PathUtil.get(".profile"), u.network, true, u.ensureMirrorId().join(), crypto).join()
                .uploadOrReplaceFile(PointerSettingTest.FILE, new AsyncReader.ArrayBacked(json), 0, json.length, u.network, crypto, x -> {}).join();
        u.shareReadAccessWith(PathUtil.get(name, ".profile", PointerSettingTest.FILE), Set.of(followers(u))).join();
    }
}
