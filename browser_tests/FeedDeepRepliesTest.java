import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.user.UserContext;

import java.net.URI;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/** Every reply in a thread under a friend's post shows in the viewer's feed, however deep, though
 *  the viewer was sent none of them.
 *
 *  A comment is sent only to the author of what it answers, so the viewer reads the comments
 *  under a friend's post, and the replies under those, through the post itself. The feed reads
 *  each comment, then the replies under it; it used to keep the replies of only the comment it
 *  finished reading last, and lose the rest (NewsFeed.loadAllCommentPosts).
 *
 *  Five friends. Pat posts; ben, cy and dot each comment on it, each comment has a reply, and two
 *  of those replies have a reply of their own. Each is sent only to the author of what it answers.
 *  The viewer, ada, signs in three times; each time, with every fold opened, the card shows all
 *  nine.
 *
 *  Usage: java -cp ../server/Peergos.jar FeedDeepRepliesTest.java [engine] [peergos url]
 */
public class FeedDeepRepliesTest {

    static final int LOADS = 3;

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-feed-deep-replies-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String me = "ada" + s, pat = "pat" + s, ben = "ben" + s, cy = "cy" + s, dot = "dot" + s;
            List<String> all = seed(url, me, pat, ben, cy, dot, s);
            List<String> top = all.subList(0, 4);
            String root = all.get(0);
            d.setWindowRect(1280, 900);

            for (int load = 1; load <= LOADS; load++) {
                // a page load of its own, signed in afresh
                NewsFeedViewTest.signIn(d, url, me);
                NewsFeedViewTest.openFeed(d);
                // the post and its three comments, which ada reads straight from the post; a refresh
                // while they have not come, as sharing with a friend can take a moment
                d.waitUntil("the post and its three comments in the feed's data", () -> {
                    if (Boolean.TRUE.equals(d.script("const names = (window.__feed.data || []).map(e => e.name);"
                            + " return arguments[0].every(t => names.includes(t));", top)))
                        return true;
                    GroupPostTest.refresh(d);
                    return null;
                }, 180_000);
                FeedCommentsTest.settle(d);
                d.waitUntil("the post's card", () -> Boolean.TRUE.equals(d.script(FeedCommentsTest.CARD + " return !!card;", root)), 30_000);

                // open every fold: each comment's replies button, one at a time
                for (int i = 0; i < 10 && ! FeedCommentsTest.buttons(d, root).isEmpty(); i++) {
                    List<String> before = FeedCommentsTest.buttons(d, root);
                    FeedCommentsTest.click(d, root, before.get(0));
                    d.waitUntil("the fold " + before.get(0) + " opened", () -> FeedCommentsTest.buttons(d, root).size() < before.size(), 10_000);
                }
                try {
                    d.waitUntil("every comment and reply shown", () -> all.stream()
                            .allMatch(t -> FeedCommentsTest.cardText(d, root).contains(t)) ? true : null, 15_000);
                } catch (RuntimeException missing) {
                    String shown = FeedCommentsTest.cardText(d, root);
                    throw new AssertionError("Page load " + load + ": the card of the post, every fold open, lacks "
                            + all.stream().filter(t -> ! shown.contains(t)).toList()
                            + "; the feed's data lacks " + d.script("const names = (window.__feed.data || []).map(e => e.name);"
                            + " return arguments[0].filter(t => ! names.includes(t));", all)
                            + "; the fold buttons left: " + FeedCommentsTest.buttons(d, root));
                }
                GroupPostTest.expect(String.valueOf(FeedCommentsTest.buttons(d, root)), "[]", "page load " + load + ", the fold buttons once everything is open");
                System.out.println("  ok   page load " + load + ": the post, its three comments, their three replies and the two replies to those all show");
            }
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    /** The five, friends with each other, pat's post and the thread under it. Returns the words of
     *  the post, then its three comments, then the replies. */
    static List<String> seed(String url, String me, String pat, String ben, String cy, String dot, String s) throws Exception {
        Crypto crypto = Builder.initCrypto();
        NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
        List<String> names = List.of(me, pat, ben, cy, dot);
        for (String name : names)
            UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
        List<UserContext> users = new ArrayList<>();
        for (String name : names)
            users.add(NewsFeedViewTest.signInApi(url, name, crypto));
        for (int i = 0; i < users.size(); i++)
            for (int j = i + 1; j < users.size(); j++)
                SocialViewTest.People.follow(users.get(i), users.get(j), true);
        // signed in again, as each connection knows only the friends there were when it began
        FeedCommentsTest.Person p = FeedCommentsTest.person(url, pat, crypto), b = FeedCommentsTest.person(url, ben, crypto),
                c = FeedCommentsTest.person(url, cy, crypto), dd = FeedCommentsTest.person(url, dot, crypto);

        LocalDateTime at = FeedCommentsTest.BASE;
        String root = text("root", s);
        FeedCommentsTest.Posted post = FeedCommentsTest.write(p, root, at, null);
        // each comment and reply sent only to the author of what it answers, as the app sends it
        FeedCommentsTest.Posted c1 = FeedCommentsTest.write(b, text("c1", s), at.plusMinutes(1), post.ref(), pat);
        FeedCommentsTest.Posted c2 = FeedCommentsTest.write(c, text("c2", s), at.plusMinutes(2), post.ref(), pat);
        FeedCommentsTest.Posted c3 = FeedCommentsTest.write(dd, text("c3", s), at.plusMinutes(3), post.ref(), pat);
        FeedCommentsTest.Posted r1 = FeedCommentsTest.write(c, text("r1", s), at.plusMinutes(4), c1.ref(), ben);
        FeedCommentsTest.Posted r2 = FeedCommentsTest.write(dd, text("r2", s), at.plusMinutes(5), c2.ref(), cy);
        FeedCommentsTest.write(b, text("r3", s), at.plusMinutes(6), c3.ref(), dot);
        FeedCommentsTest.write(dd, text("rr1", s), at.plusMinutes(7), r1.ref(), cy);
        FeedCommentsTest.write(b, text("rr2", s), at.plusMinutes(8), r2.ref(), dot);
        // each author's feed adds the comments it is sent to what they answer
        for (String name : List.of(pat, ben, cy, dot))
            NewsFeedViewTest.signInApi(url, name, crypto).getSocialFeed().join().update().join();
        List<String> all = new ArrayList<>();
        for (String n : List.of("root", "c1", "c2", "c3", "r1", "r2", "r3", "rr1", "rr2"))
            all.add(text(n, s));
        return all;
    }

    static String text(String name, String s) {
        return FeedCommentsTest.text("P", name, s);
    }
}
