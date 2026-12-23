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
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/** A post's own page: the whole of it with every comment open, a link to it that carries no key,
 *  a reply, an edit and a deletion made on it, and what it says to someone who may not see the
 *  post or comes after it was deleted.
 *
 *  alice, bob and carol are friends. alice has a post to her followers with a picture and five
 *  comments, the second with two replies, and one with a picture to a group of hers, which has
 *  bob and not carol.
 *
 *  Usage: java -cp ../server/Peergos.jar PostPageTest.java [engine] [peergos url]
 */
public class PostPageTest {

    // old and fixed, so nothing of the posts' own time can be the day the test runs
    static final LocalDateTime BASE = LocalDateTime.of(2025, 11, 15, 9, 0, 0);
    static final String GONE = "This post is no longer available.";

    record Seeded(String open, String close) {}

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
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-post-page-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s, carol = "carol" + s;
            Crypto crypto = Builder.initCrypto();
            Seeded posts = seed(url, crypto, alice, bob, carol, s);
            String open = words("open", s), close = words("close", s);
            List<String> thread = new ArrayList<>(List.of(open));
            for (String c : List.of("c1", "c2", "r1", "r2", "c3", "c4", "c5"))
                thread.add(words(c, s));
            d.setWindowRect(1280, 900);
            NewsFeedViewTest.signIn(d, url, bob);
            NewsFeedViewTest.openFeed(d);
            GroupPostTest.waitInFeed(d, open);
            GroupPostTest.waitInFeed(d, close);
            FeedCommentsTest.settle(d);

            AppShortcutTest.check(failures, "the page shows the words, the picture, every comment and reply, and the full date, and its Back returns to the card", () -> {
                String card = "[...document.querySelectorAll('#feed .feed-card')].find(c => c.textContent.includes(" + NewsFeedViewTest.js(open) + "))";
                long top = ((Number) d.script("return Math.round(" + card + ".getBoundingClientRect().top)")).longValue();
                d.script(card + ".querySelector('.feed-time').click(); return 1;");
                awaitWords(d, open);
                d.waitForScript("the picture", "document.querySelectorAll('.post-page .feed-media img').length === 1", 30_000);
                awaitThread(d, thread);
                GroupPostTest.expect(String.valueOf(d.script("return [...document.querySelectorAll('.post-page button')].filter(b => /Show|repl(y|ies)$/.test(b.textContent.trim())).length")), "0", "the fold buttons");
                GroupPostTest.expect(String.valueOf(d.script("return [...document.querySelectorAll('.post-page .feed-time time')].map(t => t.textContent.trim() === t.title).join()")),
                        "true,false,false,false,false,false,false,false", "which times show the full date");
                GroupPostTest.expect(String.valueOf(d.script("return /2025.*:/.test(document.querySelector('.post-page .feed-time').textContent)")), "true", "a date with its year and time");
                click(d, "Back");
                awaitFeed(d);
                long after = ((Number) d.script("return Math.round(" + card + ".getBoundingClientRect().top)")).longValue();
                if (Math.abs(after - top) > 4)
                    throw new AssertionError("The card moved from " + top + " to " + after);
            });

            String[] link = {null};
            AppShortcutTest.check(failures, "Copy link gives an address with the post's path and nothing else", () -> {
                FeedPagesTest.follow(d, address(posts.open));
                awaitWords(d, open);
                d.script("window.__copied = null; navigator.clipboard.writeText = t => { window.__copied = t; return Promise.resolve(); }; return 1;");
                click(d, "Copy link");
                d.waitForScript("the page to say so", "[...document.querySelectorAll('.Vue-Toastification__toast')].some(t => t.textContent.includes('Link copied'))", 10_000);
                GroupPostTest.expect(String.valueOf(d.script("return window.__copied.startsWith(location.origin + '/#') && decodeURIComponent(window.__copied.split('#')[1]) === arguments[0]",
                        address(posts.open))), "true", "the link is the site and " + address(posts.open));
                link[0] = String.valueOf(d.script("return window.__copied"));
            });

            AppShortcutTest.check(failures, "the link opens the post after a sign-in, and a reply made there shows there and in the feed", () -> {
                if (link[0] == null)
                    throw new AssertionError("no link was copied");
                FeedPagesTest.through(d, url, bob, link[0].substring(link[0].indexOf('#') + 1));
                awaitThread(d, thread);
                NewsFeedViewTest.openFeed(d);
                String mine = words("mine", s);
                d.script("document.querySelector('.post-page [data-root-reply]').click(); return 1;");
                NewsFeedViewTest.composer(d, mine, false);
                List<String> withMine = new ArrayList<>(thread);
                withMine.add(mine);
                awaitThread(d, withMine);
                click(d, "Back");
                awaitFeed(d);
                d.waitForScript("the reply in the feed", "document.querySelector('#feed').textContent.includes(" + NewsFeedViewTest.js(mine) + ")", 60_000);
            });

            AppShortcutTest.check(failures, "a post not for the reader shows the locked words and nothing of the post", () -> {
                String fragment = FeedPagesTest.fragment(address(posts.close));
                // someone it is for, by the same address
                FeedPagesTest.follow(d, address(posts.close));
                awaitWords(d, close);
                FeedPagesTest.through(d, url, carol, fragment);
                String locked = "You can't see this post. Only the people " + alice + " shared it with can.";
                awaitText(d, locked);
                GroupPostTest.expect(String.valueOf(d.script("return document.querySelector('.post-page').innerText.replace(/\\s+/g, ' ').trim().replace(/^Back /, '')"
                                + ".replace(/^A /, '')")), alice + " " + locked, "all the page says");
                GroupPostTest.expect(String.valueOf(d.script("const all = document.documentElement.outerHTML, page = document.querySelector('.post-page');"
                        + " return [all.includes(arguments[0]), page.outerHTML.includes(arguments[1]), page.outerHTML.includes('2025'),"
                        + "   page.querySelectorAll('[data-entry-link], .post-content, .feed-media, time, img').length].join()",
                        close, posts.close.substring(posts.close.lastIndexOf('/') + 1).replace(".cbor", ""))), "false,false,false,0", "words, name, year and pictures of the post");
            });

            AppShortcutTest.check(failures, "an edit on the page shows there, and a deletion returns to the feed without the post", () -> {
                FeedPagesTest.through(d, url, alice, FeedPagesTest.fragment(address(posts.open)));
                awaitWords(d, open);
                NewsFeedViewTest.openFeed(d);
                // the first refresh after a sign-in writes the replies it brings into this same post,
                // and an edit sent meanwhile is EditConflictTest's to check, not this page's
                d.waitForScript("the first refresh to end", "window.__feed.hasLoadedInitialResults && ! window.__feed.showSpinner"
                        + " && window.__feed.refreshRun == null", 60_000);
                String edited = words("edited", s);
                NewsFeedViewTest.openPostMenu(d, open);
                NewsFeedViewTest.menuItem(d, "Edit");
                NewsFeedViewTest.composer(d, edited, false);
                awaitWords(d, edited);
                NewsFeedViewTest.openPostMenu(d, edited);
                NewsFeedViewTest.menuItem(d, "Delete");
                d.waitForScript("the deletion to confirm", "!!document.querySelector('.pg-dialog')", 30_000);
                d.script("[...document.querySelectorAll('.pg-dialog button')].find(b => b.textContent.trim() === 'Yes').click(); return 1;");
                awaitFeed(d);
                GroupPostTest.waitInFeed(d, close);
                GroupPostTest.absent(d, edited);
                GroupPostTest.absent(d, open);
            });

            AppShortcutTest.check(failures, "the link to a deleted post says so to someone who had received it", () -> {
                WebDriver.sleep(8000); // a client keeps a file's pointer for 7 s
                FeedPagesTest.through(d, url, bob, FeedPagesTest.fragment(address(posts.open)));
                awaitText(d, GONE);
                GroupPostTest.expect(String.valueOf(d.script("return document.querySelectorAll('.post-page [data-entry-link], .post-page .post-content').length")), "0", "cards on the page");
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
        return FeedPagesTest.words(name, s);
    }

    static String address(String path) {
        return "{\"app\":\"Post\",\"args\":{\"post\":\"" + path + "\"}}";
    }

    static void click(WebDriver d, String label) {
        d.script("[...document.querySelectorAll('.post-page button')].find(b => b.textContent.trim() === arguments[0]).click(); return 1;", label);
    }

    static void awaitText(WebDriver d, String text) {
        try {
            d.waitForScript(text, "(document.querySelector('.post-page') || {textContent: ''}).textContent.includes(" + NewsFeedViewTest.js(text) + ")", 60_000);
        } catch (RuntimeException e) {
            System.out.println("  the page shows: " + d.script("const p = document.querySelector('.post-page'); return p ? p.innerText.slice(0, 600) : 'no page'"));
            throw e;
        }
    }

    /** The page, with these words as the post's own. */
    static void awaitWords(WebDriver d, String words) {
        FeedPagesTest.awaitPage(d, "post-page");
        awaitText(d, words);
    }

    /** The words of the post and of each comment, in order, and no others. */
    static void awaitThread(WebDriver d, List<String> thread) {
        awaitWords(d, thread.get(0));
        String shown = "[...document.querySelectorAll('.post-page .post-content')].map(p => p.textContent.trim()).join(' | ')";
        try {
            d.waitForScript("the thread", shown + " === " + NewsFeedViewTest.js(String.join(" | ", thread)), 60_000);
        } catch (RuntimeException e) {
            throw new AssertionError("The page should show " + thread + " but shows " + d.script("return " + shown));
        }
    }

    static void awaitFeed(WebDriver d) {
        d.waitForScript("the feed", FeedPagesTest.FEED_SHOWN + " && !document.querySelector('.post-page')", 30_000);
        WebDriver.sleep(500);
    }

    /** The paths of the two posts, with no leading slash. */
    static Seeded seed(String url, Crypto crypto, String alice, String bob, String carol, String s) throws Exception {
        NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
        for (String name : List.of(alice, bob, carol))
            UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
        UserContext a0 = NewsFeedViewTest.signInApi(url, alice, crypto), b0 = NewsFeedViewTest.signInApi(url, bob, crypto),
                c0 = NewsFeedViewTest.signInApi(url, carol, crypto);
        SocialViewTest.People.follow(a0, b0, true);
        SocialViewTest.People.follow(a0, c0, true);
        SocialViewTest.People.follow(b0, c0, true);
        // signed in again, as each connection knows only the friends there were when it began
        FeedCommentsTest.Person a = FeedCommentsTest.person(url, alice, crypto), b = FeedCommentsTest.person(url, bob, crypto),
                c = FeedCommentsTest.person(url, carol, crypto);
        String followers = a.u().getSocialState().join().getFollowersGroupUid();
        String group = a.u().createGroup("close", Set.of(bob)).join();
        FeedCommentsTest.Posted close = withPicture(a, words("close", s), BASE, SocialPost.Resharing.Author, group, Color.BLUE);
        LocalDateTime at = BASE.plusHours(1);
        FeedCommentsTest.Posted open = withPicture(a, words("open", s), at, SocialPost.Resharing.Followers, followers, Color.ORANGE);
        FeedCommentsTest.Posted second = null;
        for (int i = 1; i <= 5; i++) {
            FeedCommentsTest.Posted made = FeedCommentsTest.write(i % 2 == 0 ? c : b, words("c" + i, s), at.plusMinutes(i), open.ref(), alice);
            if (i == 2)
                second = made;
        }
        FeedCommentsTest.write(b, words("r1", s), at.plusMinutes(6), second.ref(), carol);
        FeedCommentsTest.write(a, words("r2", s), at.plusMinutes(7), second.ref(), carol);
        // each author's feed adds the comments it is sent to what they answer
        for (String name : List.of(alice, bob, carol))
            NewsFeedViewTest.signInApi(url, name, crypto).getSocialFeed().join().update().join();
        return new Seeded(open.path().toString(), close.path().toString());
    }

    static FeedCommentsTest.Posted withPicture(FeedCommentsTest.Person p, String words, LocalDateTime at,
                                               SocialPost.Resharing resharing, String group, Color colour) throws Exception {
        FileRef pic = FeedCardTest.picture(p.u(), p.feed(), at, colour);
        SocialPost post = new SocialPost(p.u().username, List.of(new Text(words), new Reference(pic)), at, resharing,
                Optional.empty(), List.of(), List.of());
        Pair<Path, FileWrapper> made = p.feed().createNewPost(post).join();
        p.u().shareReadAccessWith(made.left, Set.of(group)).join();
        Multihash hash = post.contentHash(p.crypto().hasher).join();
        return new FeedCommentsTest.Posted(made.left, new FileRef("/" + made.left, made.right.readOnlyPointer(), hash));
    }
}
