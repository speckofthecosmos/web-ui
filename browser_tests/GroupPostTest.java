import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.display.Text;
import peergos.shared.social.*;
import peergos.shared.user.*;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Pair;
import peergos.shared.util.Serialize;

import java.net.URI;
import java.nio.file.*;
import java.util.*;

/** A post to one of its author's custom groups: offered in the composer after Friends and Followers, read by the group's members and by nobody else, and named in the editor. A
 *  member's comment goes back to the author alone, whose feed adds it to the post, so the
 *  other members read it and the commenter's own friends do not. A member taken out of the
 *  group does not get what is posted to it afterwards.
 *
 *  Usage: java -cp ../server/Peergos.jar GroupPostTest.java [engine] [peergos url]
 */
public class GroupPostTest {

    static final String PASSWORD = "testpassword";
    static final String GROUP = "close";

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-group-post-"), headless)) {
            String s = Long.toString(System.currentTimeMillis() % 100000);
            // alice posts; bob and carol are in her group; dan is her friend outside it; erin is bob's friend only
            String alice = "alice" + s, bob = "bob" + s, carol = "carol" + s, dan = "dan" + s, erin = "erin" + s;
            String toFriends = "For all my friends " + s, bobsOwn = "Bob to his friends " + s;
            String toGroup = "Just for the group " + s, comment = "Bob replies " + s, later = "After carol left " + s;
            Crypto crypto = Builder.initCrypto();
            String uid = seed(url, crypto, alice, bob, carol, dan, erin, toFriends, bobsOwn);
            System.out.println(alice + " has the group " + GROUP + " with " + bob + " and " + carol);
            d.setWindowRect(1280, 900);

            NewsFeedViewTest.signIn(d, url, alice);
            NewsFeedViewTest.openFeed(d);
            d.script("[...document.querySelectorAll('button')].find(b => b.textContent.trim() === 'New Post').click(); return 1;");
            d.waitForScript("the composer", "!!document.querySelector('#social-post-text')", 30_000);
            // the feed is the first page now, and reads the groups as it opens: a composer opened at
            // once can show them a moment after it does
            try {
                d.waitForScript("the group among the composer's choices", OPTIONS + ".includes(" + NewsFeedViewTest.js(GROUP) + ")", 30_000);
            } catch (RuntimeException neverCame) {}
            expect(String.valueOf(d.script("return " + OPTIONS)), "Friends | Followers (Includes Friends) | " + GROUP, "the composer's choices");
            post(d, toGroup);
            System.out.println("  ok   the composer offers the custom group after Friends and Followers, and a post to it appears in its author's feed");

            NewsFeedViewTest.openPostMenu(d, toGroup);
            NewsFeedViewTest.menuItem(d, "Edit");
            d.waitForScript("the post to edit", "document.querySelector('#social-post-text') && document.querySelector('#social-post-text').value === " + js(toGroup), 30_000);
            d.waitForScript("the group named in the editor", CHOSEN + " === " + js(GROUP), 30_000);
            d.script("[...document.querySelectorAll('button')].find(b => b.textContent.trim() === 'Cancel').click(); return 1;");
            d.waitForScript("the editor closed", "!document.querySelector('#social-post-text')", 30_000);
            System.out.println("  ok   the editor names the group a post went to");

            Page.logout(d);
            NewsFeedViewTest.signIn(d, url, bob);
            NewsFeedViewTest.openFeed(d);
            waitInFeed(d, toGroup);
            NewsFeedViewTest.clickNear(d, toGroup, "Reply");
            d.waitForScript("the composer", "!!document.querySelector('#social-post-text')", 30_000);
            expect(String.valueOf(d.script("return " + OPTIONS)), alice, "who a comment on a group post can go to");
            NewsFeedViewTest.composer(d, comment, false);
            d.waitForScript("the comment", "document.querySelector('#feed').textContent.includes(" + js(comment) + ")", 60_000);
            System.out.println("  ok   a member sees the group post, and can send a comment on it to its author only");

            // the author's feed adds a comment it is sent to the post, for the rest of the group to read
            Page.logout(d);
            NewsFeedViewTest.signIn(d, url, alice);
            NewsFeedViewTest.openFeed(d);
            waitInFeed(d, comment);
            System.out.println("  ok   the comment reaches the author under the post");

            Page.logout(d);
            NewsFeedViewTest.signIn(d, url, carol);
            NewsFeedViewTest.openFeed(d);
            waitInFeed(d, toGroup);
            waitInFeed(d, comment);
            System.out.println("  ok   another member reads the post and the comment on it");

            // taken out before the author's next sign-in, which then knows the group as it is now
            Page.logout(d);
            NewsFeedViewTest.signInApi(url, alice, crypto).removeGroupMember(uid, carol, false).join();
            NewsFeedViewTest.signIn(d, url, alice);
            NewsFeedViewTest.openFeed(d);
            post(d, later);
            System.out.println("  ok   " + carol + " taken out of the group, and another post made to it");

            Page.logout(d);
            NewsFeedViewTest.signIn(d, url, carol);
            NewsFeedViewTest.openFeed(d);
            waitInFeed(d, toGroup);
            absent(d, later);
            System.out.println("  ok   once out of the group, a member keeps what they were sent and does not get what is posted to it after");

            Page.logout(d);
            NewsFeedViewTest.signIn(d, url, dan);
            NewsFeedViewTest.openFeed(d);
            waitInFeed(d, toFriends);
            absent(d, toGroup);
            System.out.println("  ok   a friend outside the group sees the post to friends and not the one to the group");

            Page.logout(d);
            NewsFeedViewTest.signIn(d, url, erin);
            NewsFeedViewTest.openFeed(d);
            waitInFeed(d, bobsOwn);
            absent(d, toGroup);
            absent(d, comment);
            System.out.println("  ok   a friend of the commenter outside the group sees neither the post nor the comment");

            // and what each was sent, read without the page
            expectPosts(url, crypto, bob, List.of(toGroup, later), List.of());
            expectPosts(url, crypto, carol, List.of(toGroup), List.of(later));
            expectPosts(url, crypto, dan, List.of(toFriends), List.of(toGroup, later, comment));
            expectPosts(url, crypto, erin, List.of(bobsOwn), List.of(toGroup, later, comment));
            System.out.println("  ok   the feeds hold the same: members get the posts made while they are in the group, nobody else gets any of it");
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    /** The labels of the composer's choices of who sees a post, in order. */
    static final String OPTIONS = "[...document.querySelectorAll('.social-post__share label')].map(l => l.textContent.trim()).join(' | ')";
    /** The label of the choice that is picked. */
    static final String CHOSEN = "(() => { const i = [...document.querySelectorAll('.social-post__share input')].find(i => i.checked);"
            + " return i ? i.closest('label').textContent.trim() : null; })()";

    static String js(String s) {
        return NewsFeedViewTest.js(s);
    }

    static void expect(String actual, String expected, String what) {
        if (! expected.equals(actual))
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
    }

    /** A new post to the group. */
    static void post(WebDriver d, String text) {
        d.script("const b = [...document.querySelectorAll('button')].find(b => b.textContent.trim() === 'New Post');"
                + " if (! document.querySelector('#social-post-text')) b.click(); return 1;");
        d.waitForScript("the composer", "!!document.querySelector('#social-post-text')", 30_000);
        d.waitForScript("the group offered", "[...document.querySelectorAll('.social-post__share label')].some(l => l.textContent.trim() === " + js(GROUP) + ")", 30_000);
        d.script("[...document.querySelectorAll('.social-post__share label')].find(l => l.textContent.trim() === arguments[0]).querySelector('input').click(); return 1;", GROUP);
        d.waitForScript("the group picked", CHOSEN + " === " + js(GROUP), 10_000);
        NewsFeedViewTest.composer(d, text, false);
        d.waitForScript("the post", "document.querySelector('#feed').textContent.includes(" + js(text) + ")", 60_000);
    }

    static void waitInFeed(WebDriver d, String text) {
        try {
            d.waitUntil(text, () -> {
                if (NewsFeedViewTest.feedText(d).contains(text))
                    return true;
                refresh(d);
                return null;
            }, 120_000);
        } catch (RuntimeException e) {
            String shown = NewsFeedViewTest.feedText(d);
            System.out.println("  the feed shows: " + (shown.length() > 600 ? shown.substring(0, 600) : shown));
            throw e;
        }
    }

    /** Called once what the feed should show is in it: refreshed twice more, it still doesn't show this. */
    static void absent(WebDriver d, String text) {
        for (int i = 0; i < 2; i++)
            refresh(d);
        if (NewsFeedViewTest.feedText(d).contains(text))
            throw new AssertionError("The feed shows what it should not: " + text);
    }

    static void refresh(WebDriver d) {
        d.script("const b = document.querySelector('[aria-label=Refresh]'); if (b && !b.disabled) b.click(); return 1;");
        WebDriver.sleep(3000);
        d.waitForScript("the feed", "!window.__feed.buildingFeed && !!document.querySelector('#feed')", 120_000);
    }

    /** The words of every post and comment the user's feed was sent, from a sign-in of its own. */
    static void expectPosts(String url, Crypto crypto, String user, List<String> present, List<String> missing) throws Exception {
        UserContext u = NewsFeedViewTest.signInApi(url, user, crypto);
        SocialFeed feed = u.getSocialFeed().join().update().join();
        List<SharedItem> items = feed.getShared(0, feed.getFeedSize(), u.crypto, u.network).join();
        List<String> texts = new ArrayList<>();
        for (Pair<SharedItem, FileWrapper> p : u.getFiles(items).join())
            if (p.right.getFileProperties().isSocialPost())
                texts.add(Serialize.parse(p.right, SocialPost::fromCbor, u.network, u.crypto).join().body.get(0).inlineText());
        for (String text : present)
            if (! texts.contains(text))
                throw new AssertionError(user + "'s feed was not sent " + text + ", only " + texts);
        for (String text : missing)
            if (texts.contains(text))
                throw new AssertionError(user + "'s feed was sent " + text);
    }

    /** Five people, a post to friends from alice and one from bob, and alice's group of bob and
     *  carol. Returns the group's uid. */
    static String seed(String url, Crypto crypto, String alice, String bob, String carol, String dan, String erin,
                       String toFriends, String bobsOwn) throws Exception {
        NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
        for (String name : List.of(alice, bob, carol, dan, erin))
            UserContext.signUp(name, PASSWORD, "", network.clear(), crypto).join();
        UserContext a = NewsFeedViewTest.signInApi(url, alice, crypto),
                b = NewsFeedViewTest.signInApi(url, bob, crypto),
                c = NewsFeedViewTest.signInApi(url, carol, crypto),
                dd = NewsFeedViewTest.signInApi(url, dan, crypto),
                e = NewsFeedViewTest.signInApi(url, erin, crypto);
        SocialViewTest.People.follow(a, b, true);
        SocialViewTest.People.follow(a, c, true);
        SocialViewTest.People.follow(a, dd, true);
        SocialViewTest.People.follow(b, e, true);

        // signed in again, as each connection knows only the friends there were when it began
        UserContext freshA = NewsFeedViewTest.signInApi(url, alice, crypto);
        String uid = freshA.createGroup(GROUP, Set.of(bob, carol)).join();
        postToFriends(freshA, alice, toFriends);
        postToFriends(NewsFeedViewTest.signInApi(url, bob, crypto), bob, bobsOwn);
        return uid;
    }

    static void postToFriends(UserContext u, String author, String text) {
        SocialFeed feed = u.getSocialFeed().join().update().join();
        Pair<Path, FileWrapper> posted = feed.createNewPost(SocialPost.createInitialPost(author, List.of(new Text(text)), SocialPost.Resharing.Friends)).join();
        u.shareReadAccessWith(posted.left, Set.of(u.getSocialState().join().getFriendsGroupUid())).join();
    }
}
