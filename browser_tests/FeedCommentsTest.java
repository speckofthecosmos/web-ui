import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.display.FileRef;
import peergos.shared.display.Text;
import peergos.shared.io.ipfs.Multihash;
import peergos.shared.social.SocialFeed;
import peergos.shared.social.SocialPost;
import peergos.shared.user.UserContext;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Pair;

import java.net.URI;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/** Comments folded under a post: a card shows the post and its first three comments, a button
 *  for the rest and one for each comment's replies, and the number of comments beside the
 *  post's Reply. What is opened stays open over a refresh, and one's own new comment shows at
 *  once without opening the rest.
 *
 *  Three friends. Five posts of the viewer's: one with five comments, the second of which has
 *  two replies and one of those a reply of its own; one with five comments; one with three; one
 *  with one; one with none. The comments come from the other two, written with the Java client
 *  and shared with the author of what they answer, whose feed then adds them to it. A sixth post
 *  has three comments and a fourth by a fourth friend the viewer then blocks, with a reply to it.
 *
 *  Usage: java -cp ../server/Peergos.jar FeedCommentsTest.java [engine] [peergos url]
 */
public class FeedCommentsTest {

    // old and fixed, so every comment here is older than the page that shows it
    static final LocalDateTime BASE = LocalDateTime.of(2025, 11, 15, 9, 0, 0);

    /** The card holding the post with the words in arguments[0]. */
    static final String CARD = "const card = [...document.querySelectorAll('#feed .feed-card')]"
            + ".find(c => [...c.querySelectorAll('.post-content')].some(p => p.textContent.includes(arguments[0])));";

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-feed-comments-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String me = "ada" + s, ben = "ben" + s, cy = "cy" + s, dot = "dot" + s;
            List<String> all = seed(url, me, ben, cy, dot, s);
            d.setWindowRect(1280, 900);

            NewsFeedViewTest.signIn(d, url, me);
            NewsFeedViewTest.openFeed(d);
            // every post and comment read by the feed, whether it shows them or not
            try {
                d.waitUntil("every post and comment in the feed's data", () -> {
                    if (Boolean.TRUE.equals(d.script("const names = (window.__feed.data || []).map(e => e.name);"
                            + " return arguments[0].every(t => names.includes(t));", all)))
                        return true;
                    GroupPostTest.refresh(d);
                    return null;
                }, 180_000);
            } catch (RuntimeException missing) {
                System.out.println("  the feed's data lacks: " + d.script("const names = (window.__feed.data || []).map(e => e.name);"
                        + " return arguments[0].filter(t => ! names.includes(t));", all));
                throw missing;
            }
            settle(d);

            String rootA = text("A", "root", s);
            shown(d, rootA, s, "A", List.of("c1", "c2", "c3"));
            hidden(d, rootA, s, "A", List.of("c4", "c5", "r1", "r2", "rr1"));
            System.out.println("  ok   a card shows the post and its first three comments, and none of the rest or of their replies");

            GroupPostTest.expect(String.valueOf(buttons(d, rootA)), "[3 replies, Show 2 more comments]", "the card's fold buttons, in order");
            GroupPostTest.expect(String.valueOf(d.script(CARD
                    + " const pc = t => [...card.querySelectorAll('.post-content')].find(p => p.textContent.includes(t));"
                    + " const b = [...card.querySelectorAll('button')].find(b => b.textContent.trim() === '3 replies');"
                    + " const c2 = pc(arguments[1]), c3 = pc(arguments[2]);"
                    + " return !!(c2.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING)"
                    + "   && !!(b.compareDocumentPosition(c3) & Node.DOCUMENT_POSITION_FOLLOWING);",
                    rootA, text("A", "c2", s), text("A", "c3", s))), "true", "the replies button between c2 and c3");
            GroupPostTest.expect(beside(d, rootA), "Reply | Reply Share 8 comments", "the post's Reply and what is beside it");
            System.out.println("  ok   a button for the two more comments, one under c2 for its three replies, and 8 comments beside a Reply that reads Reply");

            click(d, rootA, "Show 2 more comments");
            d.waitUntil("c4 and c5 shown", () -> cardText(d, rootA).contains(text("A", "c4", s))
                    && cardText(d, rootA).contains(text("A", "c5", s)) ? true : null, 10_000);
            GroupPostTest.expect(String.valueOf(buttons(d, rootA)), "[3 replies]", "the fold buttons once the comments are open");
            click(d, rootA, "3 replies");
            d.waitUntil("c2's replies shown", () -> List.of("r1", "r2", "rr1").stream()
                    .allMatch(n -> cardText(d, rootA).contains(text("A", n, s))) ? true : null, 10_000);
            GroupPostTest.expect(String.valueOf(buttons(d, rootA)), "[]", "the fold buttons once everything is open");
            System.out.println("  ok   the comments button opens the other comments and goes, the replies button opens all three replies");

            GroupPostTest.refresh(d);
            settle(d);
            shown(d, rootA, s, "A", List.of("c1", "c2", "c3", "c4", "c5", "r1", "r2", "rr1"));
            GroupPostTest.expect(String.valueOf(buttons(d, rootA)), "[]", "the fold buttons after a refresh");
            System.out.println("  ok   after a refresh, what was opened is still open");

            String rootB = text("B", "root", s), mine = "mine " + s;
            hidden(d, rootB, s, "B", List.of("c4", "c5"));
            NewsFeedViewTest.clickNear(d, rootB, "Reply");
            NewsFeedViewTest.composer(d, mine, false);
            d.waitUntil("one's own comment under the post", () -> cardText(d, rootB).contains(mine) ? true : null, 60_000);
            settle(d);
            shown(d, rootB, s, "B", List.of("c1", "c2", "c3"));
            hidden(d, rootB, s, "B", List.of("c4", "c5"));
            GroupPostTest.expect(String.valueOf(buttons(d, rootB)), "[Show 2 more comments]", "the fold button with one's own comment shown");
            System.out.println("  ok   one's own new comment shows at once, and the post's c4 and c5 stay folded");

            String rootC = text("C", "root", s), rootD = text("D", "root", s), rootE = text("E", "root", s);
            shown(d, rootC, s, "C", List.of("c1", "c2", "c3"));
            GroupPostTest.expect(String.valueOf(buttons(d, rootC)), "[]", "the fold buttons of a post with three comments");
            GroupPostTest.expect(beside(d, rootC), "Reply | Reply Share 3 comments", "beside Reply, three comments");
            GroupPostTest.expect(beside(d, rootD), "Reply | Reply Share 1 comment", "beside Reply, one comment");
            GroupPostTest.expect(beside(d, rootE), "Reply | Reply Share", "beside Reply, no comments");
            System.out.println("  ok   three comments show no fold, one reads 1 comment, none shows no count");

            // a blocked person's fourth comment, and a friend's reply to it: the reply is a comment more
            String rootF = text("F", "root", s);
            shown(d, rootF, s, "F", List.of("c1", "c2", "c3"));
            hidden(d, rootF, s, "F", List.of("r"));
            GroupPostTest.expect(String.valueOf(buttons(d, rootF)), "[Show 1 more comment]", "the fold buttons over a blocked comment's reply");
            GroupPostTest.expect(beside(d, rootF), "Reply | Reply Share 4 comments", "beside Reply, the blocked comment left out");
            click(d, rootF, "Show 1 more comment");
            d.waitUntil("the reply to the blocked comment shown", () -> cardText(d, rootF).contains(text("F", "r", s)) ? true : null, 10_000);
            GroupPostTest.expect(String.valueOf(cardText(d, rootF).contains(NewsFeedBlockTest.HIDDEN)), "true", "the blocked comment's placeholder shown over its reply");
            GroupPostTest.expect(String.valueOf(buttons(d, rootF)), "[]", "the fold buttons once the comments are open");
            System.out.println("  ok   a friend's reply to a blocked person's fourth comment is one more comment, shown under the placeholder once opened");
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    static String text(String thread, String name, String s) {
        return "[" + thread + " " + name + "] " + s;
    }

    /** Waits for a refresh still drawing to end. */
    static void settle(WebDriver d) {
        d.waitForScript("the feed idle", "!window.__feed.buildingFeed && !window.__feed.showSpinner", 120_000);
    }

    static String cardText(WebDriver d, String root) {
        return String.valueOf(d.script(CARD + " return card ? card.textContent : '';", root));
    }

    static void shown(WebDriver d, String root, String s, String thread, List<String> names) {
        String shown = cardText(d, root);
        for (String n : names)
            if (! shown.contains(text(thread, n, s)))
                throw new AssertionError("The card of " + root + " does not show " + n + "; it shows: " + shown);
    }

    static void hidden(WebDriver d, String root, String s, String thread, List<String> names) {
        String shown = cardText(d, root);
        for (String n : names)
            if (shown.contains(text(thread, n, s)))
                throw new AssertionError("The card of " + root + " shows " + n + ", which should be folded; it shows: " + shown);
    }

    /** The card's buttons other than Reply, Share, the names, the times and the posts' menus, by their words. */
    @SuppressWarnings("unchecked")
    static List<String> buttons(WebDriver d, String root) {
        return (List<String>) d.script(CARD + " return [...card.querySelectorAll('.feed-thread button:not(.feed-author):not(.feed-time)')]"
                + ".map(b => b.textContent.trim()).filter(t => t && t !== 'Reply' && t !== 'Share');", root);
    }

    static void click(WebDriver d, String root, String label) {
        d.script(CARD + " [...card.querySelectorAll('button')].find(b => b.textContent.trim() === arguments[1]).click(); return 1;", root, label);
    }

    /** The words of the post's Reply button, then of what holds it: the button and what is beside it. */
    static String beside(WebDriver d, String root) {
        return String.valueOf(d.script("let n = [...document.querySelectorAll('.post-content')].find(p => p.textContent.includes(arguments[0]));"
                + " const hit = el => [...el.querySelectorAll('button')].find(b => b.textContent.trim() === 'Reply');"
                + " while (n && ! hit(n)) n = n.parentElement;"
                + " if (! n) return 'no Reply';"
                + " const r = hit(n);"
                + " return r.textContent.trim() + ' | ' + [...r.parentElement.children].map(e => e.textContent.trim()).join(' ');", root));
    }

    record Person(UserContext u, SocialFeed feed, Crypto crypto) {}

    record Posted(Path path, FileRef ref) {}

    /** The three, friends with each other, the five posts and their comments. Returns the words
     *  of every post and comment. */
    static List<String> seed(String url, String me, String ben, String cy, String dot, String s) throws Exception {
        Crypto crypto = Builder.initCrypto();
        NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
        for (String name : List.of(me, ben, cy, dot))
            UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
        UserContext a0 = NewsFeedViewTest.signInApi(url, me, crypto),
                b0 = NewsFeedViewTest.signInApi(url, ben, crypto),
                c0 = NewsFeedViewTest.signInApi(url, cy, crypto),
                d0 = NewsFeedViewTest.signInApi(url, dot, crypto);
        SocialViewTest.People.follow(a0, b0, true);
        SocialViewTest.People.follow(a0, c0, true);
        SocialViewTest.People.follow(b0, c0, true);
        SocialViewTest.People.follow(a0, d0, true);
        SocialViewTest.People.follow(b0, d0, true);
        // signed in again, as each connection knows only the friends there were when it began
        Person a = person(url, me, crypto), b = person(url, ben, crypto), c = person(url, cy, crypto), dd = person(url, dot, crypto);

        List<String> all = new ArrayList<>();
        String[] threads = {"A", "B", "C", "D", "E"};
        int[] counts = {5, 5, 3, 1, 0};
        for (int t = 0; t < threads.length; t++) {
            LocalDateTime at = BASE.plusHours(t);
            String root = text(threads[t], "root", s);
            Posted post = write(a, root, at, null);
            all.add(root);
            Map<String, Posted> comments = new HashMap<>();
            for (int i = 1; i <= counts[t]; i++) {
                String name = "c" + i;
                Person by = i % 3 == 0 || i == 5 ? c : b;
                comments.put(name, write(by, text(threads[t], name, s), at.plusMinutes(i), post.ref, me));
                all.add(text(threads[t], name, s));
            }
            if (t == 0) {
                // c2 is ben's: cy replies twice, and ben answers the first
                // also shared with ada: the feed keeps the replies it reads under only one of the
                // comments it reads from another's (NewsFeed.loadAllCommentPosts), so a reply two
                // down is read for sure only under a comment ada was sent
                Posted r1 = write(c, text("A", "r1", s), at.plusMinutes(6), comments.get("c2").ref, ben, me);
                write(c, text("A", "r2", s), at.plusMinutes(7), comments.get("c2").ref, ben, me);
                write(b, text("A", "rr1", s), at.plusMinutes(8), r1.ref, cy);
                all.addAll(List.of(text("A", "r1", s), text("A", "r2", s), text("A", "rr1", s)));
            }
        }
        // a sixth post: three comments, a fourth by dot, and ben's reply to it, sent to ada too as above
        LocalDateTime atF = BASE.plusHours(threads.length);
        Posted rootF = write(a, text("F", "root", s), atF, null);
        all.add(text("F", "root", s));
        for (int i = 1; i <= 3; i++) {
            write(i == 2 ? c : b, text("F", "c" + i, s), atF.plusMinutes(i), rootF.ref, me);
            all.add(text("F", "c" + i, s));
        }
        Posted dots = write(dd, text("F", "c4", s), atF.plusMinutes(4), rootF.ref, me);
        write(b, text("F", "r", s), atF.plusMinutes(5), dots.ref, dot, me);
        all.add(text("F", "r", s));
        // each author's feed adds the comments it is sent to what they answer
        for (String name : List.of(me, ben, cy, dot))
            NewsFeedViewTest.signInApi(url, name, crypto).getSocialFeed().join().update().join();
        // then ada blocks dot, from a session of its own as in NewsFeedBlockTest: dot's comment reads
        // as hidden, with no words. After the merge, as ada's feed is not sent dot's comment after it
        NewsFeedViewTest.signInApi(url, me, crypto).block(dot).join();
        return all;
    }

    static Person person(String url, String name, Crypto crypto) throws Exception {
        UserContext u = NewsFeedViewTest.signInApi(url, name, crypto);
        return new Person(u, u.getSocialFeed().join().update().join(), crypto);
    }

    /** A post, which goes to the author's friends, or a comment on parent, shared with those named. */
    static Posted write(Person p, String words, LocalDateTime when, FileRef parent, String... shareWith) {
        SocialPost post = new SocialPost(p.u.username, List.of(new Text(words)), when, SocialPost.Resharing.Friends,
                Optional.ofNullable(parent), List.of(), List.of());
        Pair<Path, FileWrapper> made = p.feed.createNewPost(post).join();
        if (shareWith.length > 0)
            p.u.shareReadAccessWith(made.left, Set.of(shareWith)).join();
        else
            p.u.shareReadAccessWith(made.left, Set.of(p.u.getSocialState().join().getFriendsGroupUid())).join();
        Multihash hash = post.contentHash(p.crypto.hasher).join();
        return new Posted(made.left, new FileRef("/" + made.left, made.right.readOnlyPointer(), hash));
    }
}
