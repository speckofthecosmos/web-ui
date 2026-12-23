import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.display.FileRef;
import peergos.shared.social.SocialPost;
import peergos.shared.user.*;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Serialize;

import java.awt.Color;
import java.net.URI;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/** A group made after a post can be added to it from the editor, which keeps what the post
 *  already goes to ticked and locked. The group's members then get the post and the comments
 *  already on it, and the post is not marked as edited when only its audience grew.
 *
 *  alice posts to her friends, her friend bob comments; frank follows alice but is not her
 *  friend, so he does not get the post, until alice makes a group of him and adds it.
 *
 *  A second post, with a picture and two comments, goes to a group of bob alone. Its words
 *  are changed and frank's group added in one save: frank then reads the new words, one earlier
 *  version, and all else the post held.
 *
 *  Usage: java -cp ../server/Peergos.jar AddGroupLaterTest.java [engine] [peergos url]
 */
public class AddGroupLaterTest {

    static final String GROUP = "later", FIRST = "first";

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-add-group-"), headless)) {
            String s = Long.toString(System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s, frank = "frank" + s;
            String toFriends = "Before the group " + s, comment = "Bob was here " + s;
            Crypto crypto = Builder.initCrypto();
            seed(url, crypto, alice, bob, frank, toFriends);
            d.setWindowRect(1280, 900);

            NewsFeedViewTest.signIn(d, url, bob);
            NewsFeedViewTest.openFeed(d);
            GroupPostTest.waitInFeed(d, toFriends);
            NewsFeedViewTest.clickNear(d, toFriends, "Reply");
            d.waitForScript("the composer", "!!document.querySelector('#social-post-text')", 30_000);
            NewsFeedViewTest.composer(d, comment, false);
            d.waitForScript("the comment", "document.querySelector('#feed').textContent.includes(" + js(comment) + ")", 60_000);
            Page.logout(d);

            NewsFeedViewTest.signIn(d, url, frank);
            NewsFeedViewTest.openFeed(d);
            GroupPostTest.absent(d, toFriends);
            System.out.println("  ok   a follower who is not a friend does not get the post to friends");
            Page.logout(d);

            // the group is made after the post and its comment
            NewsFeedViewTest.signInApi(url, alice, crypto).createGroup(GROUP, Set.of(frank)).join();
            NewsFeedViewTest.signIn(d, url, alice);
            NewsFeedViewTest.openFeed(d);
            GroupPostTest.waitInFeed(d, comment);
            NewsFeedViewTest.openPostMenu(d, toFriends);
            NewsFeedViewTest.menuItem(d, "Edit");
            d.waitForScript("the post to edit", "document.querySelector('#social-post-text') && document.querySelector('#social-post-text').value === " + js(toFriends), 30_000);
            d.waitForScript("the group offered", "[...document.querySelectorAll('.social-post__share label')].some(l => l.textContent.trim() === " + js(GROUP) + ")", 30_000);
            GroupPostTest.expect(String.valueOf(d.script("return " + AUDIENCES)),
                    "Friends:ticked,locked | Followers (Includes Friends):open | " + GROUP + ":open", "the editor's audiences");
            d.script("[...document.querySelectorAll('.social-post__share label')].find(l => l.textContent.trim() === arguments[0]).querySelector('input').click(); return 1;", GROUP);
            GroupPostTest.expect(String.valueOf(d.script("return " + AUDIENCES)),
                    "Friends:ticked,locked | Followers (Includes Friends):open | " + GROUP + ":ticked", "the editor's audiences after ticking the group");
            d.script("document.querySelector('#prompt-button-id').click(); return 1;");
            d.waitForScript("the editor closed", "!document.querySelector('#social-post-text')", 60_000);
            System.out.println("  ok   the editor keeps Friends ticked and locked, offers the later group, and saves it");

            NewsFeedViewTest.openPostMenu(d, toFriends);
            NewsFeedViewTest.menuItem(d, "Edit");
            d.waitForScript("the post to edit", "!!document.querySelector('#social-post-text')", 30_000);
            d.waitForScript("the group offered", "[...document.querySelectorAll('.social-post__share label')].some(l => l.textContent.trim() === " + js(GROUP) + ")", 30_000);
            GroupPostTest.expect(String.valueOf(d.script("return " + AUDIENCES)),
                    "Friends:ticked,locked | Followers (Includes Friends):open | " + GROUP + ":ticked,locked", "the editor's audiences once saved");
            d.script("[...document.querySelectorAll('button')].find(b => b.textContent.trim() === 'Cancel').click(); return 1;");
            d.waitForScript("the editor closed", "!document.querySelector('#social-post-text')", 30_000);
            if (NewsFeedViewTest.feedText(d).contains("[edited]"))
                throw new AssertionError("Adding an audience marked the post as edited");
            System.out.println("  ok   opened again, the added group is locked too, and the post is not marked as edited");
            Page.logout(d);

            NewsFeedViewTest.signIn(d, url, frank);
            NewsFeedViewTest.openFeed(d);
            GroupPostTest.waitInFeed(d, toFriends);
            GroupPostTest.waitInFeed(d, comment);
            System.out.println("  ok   the later group's member gets the post and the comment already on it");

            GroupPostTest.expectPosts(url, crypto, frank, List.of(toFriends), List.of());
            System.out.println("  ok   the member's feed was sent the post");
            Page.logout(d);

            wordsAndGroup(d, url, crypto, alice, bob, frank, "Picture words " + s, "Changed words " + s);
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    /** One save changes the words of alice's post and adds the group; frank, in the group, reads what the post then holds. */
    static void wordsAndGroup(WebDriver d, String url, Crypto crypto, String alice, String bob, String frank,
                              String words, String changed) throws Exception {
        String path = seedPicture(url, crypto, alice, bob, words);
        if (NewsFeedViewTest.signInApi(url, frank, crypto).getByPath(path).join().isPresent())
            throw new AssertionError("The member could read the post before the group was added");
        SocialPost before = read(NewsFeedViewTest.signInApi(url, alice, crypto), path);
        GroupPostTest.expect(describe(before), "2 body items, 2 comments, 0 earlier versions, " + words, "the post before the edit");

        NewsFeedViewTest.signIn(d, url, alice);
        NewsFeedViewTest.openFeed(d);
        GroupPostTest.waitInFeed(d, words);
        NewsFeedViewTest.openPostMenu(d, words);
        NewsFeedViewTest.menuItem(d, "Edit");
        d.waitForScript("the post to edit", "document.querySelector('#social-post-text') && document.querySelector('#social-post-text').value === " + js(words), 30_000);
        d.waitForScript("the group offered", "[...document.querySelectorAll('.social-post__share label')].some(l => l.textContent.trim() === " + js(GROUP) + ")", 30_000);
        d.script("[...document.querySelectorAll('.social-post__share label')].find(l => l.textContent.trim() === arguments[0]).querySelector('input').click(); return 1;", GROUP);
        GroupPostTest.expect(String.valueOf(d.script("return " + AUDIENCES)),
                "Friends:open | Followers (Includes Friends):open | " + FIRST + ":ticked,locked | " + GROUP + ":ticked", "the editor's audiences after ticking the group");
        d.script("document.querySelectorAll('.Vue-Toastification__close-button').forEach(b => b.click()); return 1;");
        d.waitForScript("no toasts left", "!document.querySelector('.Vue-Toastification__toast')", 10_000);
        // changes the words, saves, waits for the composer to close and keeps every toast from the click on
        NewsFeedViewTest.composer(d, changed, false);
        d.waitForScript("the new words in the feed", "document.querySelector('#feed').textContent.includes(" + js(changed) + ")", 30_000);
        GroupPostTest.expect(String.valueOf(d.script("return window.__toastsSeen.join(' | ')")), "", "what the page said while saving");
        // the only edited post in alice's feed
        GroupPostTest.expect(String.valueOf(NewsFeedViewTest.feedText(d).split("\\[edited\\]", -1).length - 1), "1", "times the feed says [edited]");
        System.out.println("  ok   new words and an added group are saved together, with no error, and the post says [edited] once");

        WebDriver.sleep(8000); // a client keeps a file's pointer for 7 s
        SocialPost after = read(NewsFeedViewTest.signInApi(url, frank, crypto), path);
        System.out.println("  the group's member reads: " + describe(after));
        GroupPostTest.expect(describe(after), "2 body items, 2 comments, 1 earlier version, " + changed, "what the group's member reads");
        GroupPostTest.expect(after.previousVersions.get(0).body.get(0).inlineText(), words, "the earlier version's words");
        GroupPostTest.expect(paths(after.comments), paths(before.comments), "the post's comments");
        GroupPostTest.expect(paths(after.references()), paths(before.references()), "the post's picture");
        System.out.println("  ok   the group's member opens the post: the new words, one earlier version, and the same picture and comments");
    }

    static SocialPost read(UserContext reader, String path) {
        Optional<FileWrapper> file = reader.getByPath(path).join();
        if (file.isEmpty())
            throw new AssertionError(reader.username + " cannot open " + path);
        return Serialize.parse(file.get(), SocialPost::fromCbor, reader.network, reader.crypto).join();
    }

    static String describe(SocialPost post) {
        int versions = post.previousVersions.size();
        return post.body.size() + " body items, " + post.comments.size() + " comments, " + versions + " earlier version" + (versions == 1 ? "" : "s")
                + ", " + post.body.get(0).inlineText();
    }

    static String paths(List<FileRef> refs) {
        return String.join(" ", refs.stream().map(r -> r.path).toList());
    }

    /** Each audience in the editor as label:state, state being ticked and/or locked, or open. */
    static final String AUDIENCES = "[...document.querySelectorAll('.social-post__share label')].map(l => { const i = l.querySelector('input');"
            + " const st = [i.checked ? 'ticked' : null, i.disabled ? 'locked' : null].filter(x => x).join(','); return l.textContent.trim() + ':' + (st || 'open'); }).join(' | ')";

    static String js(String s) {
        return NewsFeedViewTest.js(s);
    }

    /** alice and bob are friends; frank follows alice, who does not follow him back; alice posts to her friends. */
    static void seed(String url, Crypto crypto, String alice, String bob, String frank, String toFriends) throws Exception {
        NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
        for (String name : List.of(alice, bob, frank))
            UserContext.signUp(name, GroupPostTest.PASSWORD, "", network.clear(), crypto).join();
        UserContext a = NewsFeedViewTest.signInApi(url, alice, crypto),
                b = NewsFeedViewTest.signInApi(url, bob, crypto),
                f = NewsFeedViewTest.signInApi(url, frank, crypto);
        SocialViewTest.People.follow(a, b, true);
        SocialViewTest.People.follow(f, a, false);
        GroupPostTest.postToFriends(NewsFeedViewTest.signInApi(url, alice, crypto), alice, toFriends);
    }

    /** alice's post with a picture, to a new group of bob alone, and two comments of bob's. Returns its path. */
    static String seedPicture(String url, Crypto crypto, String alice, String bob, String words) throws Exception {
        NewsFeedViewTest.signInApi(url, alice, crypto).createGroup(FIRST, Set.of(bob)).join();
        FeedCommentsTest.Person author = FeedCommentsTest.person(url, alice, crypto), friend = FeedCommentsTest.person(url, bob, crypto);
        LocalDateTime at = LocalDateTime.of(2025, 11, 15, 9, 0, 0);
        FeedCommentsTest.Posted post = PostPageTest.withPicture(author, words, at, SocialPost.Resharing.Author,
                author.u().getSocialState().join().getGroupUid(FIRST).get(), Color.ORANGE);
        for (int i = 1; i <= 2; i++)
            FeedCommentsTest.write(friend, "Picture comment " + i, at.plusMinutes(i), post.ref(), alice);
        // alice's feed adds bob's comments to her post
        NewsFeedViewTest.signInApi(url, alice, crypto).getSocialFeed().join().update().join();
        return post.path().toString();
    }
}
