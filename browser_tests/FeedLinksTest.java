import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.display.FileRef;
import peergos.shared.display.Text;
import peergos.shared.io.ipfs.Multihash;
import peergos.shared.social.SocialFeed;
import peergos.shared.social.SocialPost;
import peergos.shared.user.UserContext;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Pair;

import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/** Addresses in a post's words are links: a friend's post holding web addresses, a scheme that
 *  is not the web's and markup, and a comment on it holding the same words. Each web address
 *  is a link that opens in a new tab, trailing punctuation left out and a long one shortened in
 *  the middle; everything else stays text, the markup included, and nothing of it runs. A post
 *  in three lines keeps its line breaks.
 *
 *  Usage: java -cp ../server/Peergos.jar FeedLinksTest.java [engine] [peergos url]
 */
public class FeedLinksTest {

    static final String LONG = "https://example.com/" + "a".repeat(100) + "/end";
    static final String TEXT = "See https://example.com/a?b=1, and www.example.org. Also example.com/x and javascript:alert(1)"
            + " and <img src=x onerror=window.__xss=1> and " + LONG;
    // in the words whether or not the addresses in them are links, as the long one is shortened
    static final String MARK = "and www.example.org. Also example.com/x and javascript:alert(1) and <img src=x onerror=window.__xss=1> and";
    static final LocalDateTime POSTED = LocalDateTime.of(2025, 11, 15, 12, 30, 15);
    static final LocalDateTime COMMENTED = LocalDateTime.of(2025, 11, 15, 13, 40, 25);
    static final LocalDateTime LINES_POSTED = LocalDateTime.of(2025, 11, 14, 9, 10, 5);

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-feed-links-"), headless)) {
            String s = Long.toString(System.currentTimeMillis() % 100000);
            String me = "maria" + s, friend = "anna" + s, folder = "Trip" + s;
            String lines = "Three lines " + s + "\nsee example.net/two\nand the third";
            NewsFeedViewTest.seed(url, me, friend, folder);
            seedPosts(url, me, friend, lines);
            d.setWindowRect(1280, 900);

            NewsFeedViewTest.signIn(d, url, me);
            NewsFeedViewTest.openFeed(d);
            d.waitUntil("the post, its comment and the post in three lines", () -> {
                if (Boolean.TRUE.equals(d.script("const ps = [...document.querySelectorAll('#feed .post-content')];"
                        + " return ps.filter(p => p.textContent.includes(arguments[0])).length === 2"
                        + "   && ps.some(p => p.textContent.includes(arguments[1]));", MARK, "Three lines " + s)))
                    return true;
                GroupPostTest.refresh(d);
                return null;
            }, 180_000);

            GroupPostTest.expect(String.valueOf(d.script("const ps = [...document.querySelectorAll('#feed .post-content')]"
                    + "   .filter(p => p.textContent.includes(arguments[0]));"
                    + " return ps[0].closest('.feed-card') === ps[1].closest('.feed-card') ? 'one card' : 'two cards';", MARK)),
                    "one card", "the post and its comment");
            String[] which = {"post", "comment"};
            for (int i = 0; i < 2; i++)
                links(d, i, which[i]);

            String broken = String.valueOf(d.script("const p = [...document.querySelectorAll('#feed .post-content')]"
                    + "   .find(p => p.textContent.includes(arguments[0]));"
                    + " const texts = [...p.childNodes].filter(n => n.nodeType === 3);"
                    + " return [getComputedStyle(p).whiteSpace, p.textContent.split('\\n').length + ' lines',"
                    + "   texts.filter(n => n.textContent.includes('\\n')).length + ' text nodes with a break',"
                    + "   [...p.querySelectorAll('a')].map(a => a.getAttribute('href')).join(' ')].join(', ');", "Three lines " + s));
            GroupPostTest.expect(broken, "pre-wrap, 3 lines, 2 text nodes with a break, https://example.net/two", "the post in three lines");
            System.out.println("  ok   a post in three lines keeps its line breaks, in its own text, around its link (" + broken + ")");
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    /** The checks on the i-th post's words holding TEXT: the post's, then its comment's. */
    static void links(WebDriver d, int i, String which) {
        String find = "const p = [...document.querySelectorAll('#feed .post-content')].filter(p => p.textContent.includes(arguments[0]))[" + i + "];"
                + " const as = [...p.querySelectorAll('a')];";
        @SuppressWarnings("unchecked")
        List<String> hrefs = (List<String>) d.script(find + " return as.map(a => a.getAttribute('href'));", MARK);
        GroupPostTest.expect(String.valueOf(hrefs),
                String.valueOf(List.of("https://example.com/a?b=1", "https://www.example.org", "https://example.com/x", LONG)),
                "the " + which + "'s links");
        System.out.println("  ok   the " + which + "'s words hold four links, to the four web addresses in them");

        GroupPostTest.expect(String.valueOf(d.script(find + " return as.filter(a => a.getAttribute('target') === '_blank'"
                        + "   && a.getAttribute('rel') === 'noopener noreferrer nofollow').length;", MARK)),
                "4", "the " + which + "'s links opening in a new tab, with nothing of the page or the referrer");
        System.out.println("  ok   each opens in a new tab, rel noopener noreferrer nofollow");

        @SuppressWarnings("unchecked")
        List<String> shown = (List<String>) d.script(find + " return as.slice(0, 2).map(a => a.textContent);", MARK);
        GroupPostTest.expect(String.valueOf(shown), String.valueOf(List.of("https://example.com/a?b=1", "www.example.org")),
                "the " + which + "'s first two links' words");
        System.out.println("  ok   a link shows the address as written, without the comma or the full stop after it");

        GroupPostTest.expect(String.valueOf(d.script(find + " const a = as[3];"
                        + " return a.textContent.length + ' characters, ' + (a.textContent.includes('\\u2026') ? 'shortened' : 'whole')"
                        + "   + ', title ' + (a.getAttribute('title') === a.getAttribute('href') ? 'the href' : a.getAttribute('title'));", MARK)),
                "46 characters, shortened, title the href", "the " + which + "'s long link");
        System.out.println("  ok   the long address is shortened in its middle to 46 characters, its title the whole of it");

        GroupPostTest.expect(String.valueOf(d.script(find + " return [p.querySelectorAll('img').length + ' img',"
                        + "   typeof window.__xss,"
                        + "   p.textContent.includes('<img src=x onerror=window.__xss=1>') ? 'markup as text' : 'markup gone',"
                        + "   p.textContent.includes('javascript:alert(1)') ? 'script address as text' : 'script address gone',"
                        + "   [...p.querySelectorAll('a')].some(a => /^javascript:/i.test(a.getAttribute('href'))) ? 'linked' : 'not linked'].join(', ');", MARK)),
                "0 img, undefined, markup as text, script address as text, not linked", "the " + which + "'s markup and script address");
        System.out.println("  ok   the markup and the script address are words in the " + which + ", and nothing of them runs");
    }

    /** The friend's post holding TEXT, a comment of one's own on it holding the same words, and
     *  the friend's post in three lines; the friend's feed then reads the comment, which adds it
     *  to the post. */
    static void seedPosts(String url, String me, String friend, String lines) throws Exception {
        Crypto crypto = Builder.initCrypto();
        UserContext b = NewsFeedViewTest.signInApi(url, friend, crypto);
        SocialFeed theirs = b.getSocialFeed().join().update().join();
        SocialPost original = new SocialPost(friend, List.of(new Text(TEXT)), POSTED,
                SocialPost.Resharing.Friends, Optional.empty(), List.of(), List.of());
        Pair<Path, FileWrapper> posted = theirs.createNewPost(original).join();
        b.shareReadAccessWith(posted.left, Set.of(b.getSocialState().join().getFriendsGroupUid())).join();
        SocialPost broken = new SocialPost(friend, List.of(new Text(lines)), LINES_POSTED,
                SocialPost.Resharing.Friends, Optional.empty(), List.of(), List.of());
        Pair<Path, FileWrapper> brokenPosted = theirs.createNewPost(broken).join();
        b.shareReadAccessWith(brokenPosted.left, Set.of(b.getSocialState().join().getFriendsGroupUid())).join();

        UserContext a = NewsFeedViewTest.signInApi(url, me, crypto);
        SocialFeed mine = a.getSocialFeed().join().update().join();
        Multihash hash = original.contentHash(crypto.hasher).join();
        FileRef parent = new FileRef("/" + posted.left, posted.right.readOnlyPointer(), hash);
        SocialPost reply = new SocialPost(me, List.of(new Text(TEXT)), COMMENTED,
                SocialPost.Resharing.Friends, Optional.of(parent), List.of(), List.of());
        Pair<Path, FileWrapper> replied = mine.createNewPost(reply).join();
        a.shareReadAccessWith(replied.left, Set.of(a.getSocialState().join().getFriendsGroupUid())).join();

        NewsFeedViewTest.signInApi(url, friend, crypto).getSocialFeed().join().update().join();
    }
}
