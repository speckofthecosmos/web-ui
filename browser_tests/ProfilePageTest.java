import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.display.Text;
import peergos.shared.social.SocialPost;
import peergos.shared.user.ProfilePaths;
import peergos.shared.user.UserContext;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Pair;
import peergos.shared.util.PathUtil;

import java.net.URI;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/** A member's own page: what of their profile they share with the reader, their posts among those
 *  the reader's feed holds, and Unfollow and Block as in the Social view; Edit profile on one's own.
 *  A reply or a deletion made on the page shows there. An unfollowed person's page keeps the posts
 *  from before that, a blocked one's shows none, and one not followed offers a follow request.
 *
 *  alice, bob, carol and dave are friends. alice has a bio they can all read and a phone number
 *  nobody can, 22 posts to her followers, one to a group holding only bob, and a comment on bob's one
 *  post. carol has one post. dave has shared and posted nothing, and erin
 *  knows nobody.
 *
 *  Usage: java -cp ../server/Peergos.jar ProfilePageTest.java [engine] [peergos url]
 */
public class ProfilePageTest {

    // old and fixed, so everything seeded sorts below what is posted while the test runs
    static final LocalDateTime BASE = LocalDateTime.of(2025, 11, 15, 9, 0, 0);
    static final String PHONE = "555 0100";
    static final String CARDS = "[...document.querySelectorAll('.profile-page .feed-card')]";
    static final String TOASTS = "[...document.querySelectorAll('.Vue-Toastification__toast')].map(t => t.textContent.trim()).join(' | ')";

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
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-profile-page-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s, carol = "carol" + s, dave = "dave" + s, erin = "erin" + s;
            String bio = "I paint boats. " + s, close = "[close] " + s, comment = "[comment] " + s, carols = "[carols] " + s;
            Crypto crypto = Builder.initCrypto();
            seed(url, crypto, alice, bob, carol, dave, s, bio, close, comment, carols);
            UserContext.signUp(erin, NewsFeedViewTest.PASSWORD, "", Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false,
                    Optional.empty(), Optional.empty()).join().clear(), crypto).join();
            d.setWindowRect(1280, 900);

            NewsFeedViewTest.signIn(d, url, bob);
            NewsFeedViewTest.openFeed(d);
            awaitItems(d, alice, 24);
            awaitItems(d, carol, 1);

            AppShortcutTest.check(failures, "1. the shared bio and not the phone, 20 posts and then all 23, and no comment", () -> {
                open(d, alice);
                String text = text(d);
                has(text, alice, true);
                has(text, bio, true);
                has(text, PHONE, false);
                has(text, close, true);
                GroupPostTest.expect(cards(d), "20", "posts at first");
                more(d);
                GroupPostTest.expect(cards(d), "23", "posts after Show more");
                GroupPostTest.expect(String.valueOf(moreShown(d)), "false", "Show more once all are there");
                has(text(d), comment, false);
                // newest first
                GroupPostTest.expect(String.valueOf(d.script("return " + CARDS + ".map(c => c.querySelector('.post-content').textContent.trim())"
                        + ".slice(0, 3).join(' | ')")), close + " | " + words(22, s) + " | " + words(21, s), "the first three");
            });

            AppShortcutTest.check(failures, "5. someone who shared and posted nothing: the name, the initial and the line, with no toast", () -> {
                noToasts(d);
                open(d, dave);
                String text = text(d);
                has(text, dave, true);
                has(text, "No posts you can see yet.", true);
                GroupPostTest.expect(String.valueOf(d.script("return document.querySelector('.profile-page__initial').textContent.trim()")), "D", "the initial");
                GroupPostTest.expect(cards(d), "0", "posts");
                GroupPostTest.expect(String.valueOf(d.script("return " + TOASTS)), "", "toasts");
            });

            AppShortcutTest.check(failures, "4. one's own page: Edit profile and nothing else, and what is edited shows", () -> {
                open(d, bob);
                GroupPostTest.expect(String.valueOf(actions(d)), "[Edit profile]", "bob's own buttons");
                String status = "at sea " + s;
                press(d, "Edit profile");
                d.waitForScript("the profile form", "(() => { window.__profile = " + Page.VUE + ".all().find(c => typeof c.updateThumbnail === 'function') || null;"
                        + " return window.__profile != null && ! window.__profile.showSpinner && !! document.querySelector('#profile-biography'); })()", 60_000);
                PointerSettingTest.fill(d, "profile-status", status);
                PointerSettingTest.save(d);
                d.script("const x = document.querySelector('.app-modal .pg-dialog__close'); if (x) x.click(); return 1;");
                d.waitForScript("the form closed", "!document.querySelector('.app-modal')", 30_000);
                d.waitUntil("the new status on the page", () -> text(d).contains(status) ? true : null, 30_000);
            });

            AppShortcutTest.check(failures, "a reply and a deletion made from the page show on it", () -> {
                open(d, bob);
                String mine = "[bobs] " + s, reply = "[reply] " + s;
                has(text(d), mine, true);
                NewsFeedViewTest.clickNear(d, mine, "Reply");
                NewsFeedViewTest.composer(d, reply, false);
                d.waitUntil("the reply on the page", () -> text(d).contains(reply) ? true : null, 60_000);
                loaded(d);
                NewsFeedViewTest.openPostMenu(d, mine);
                NewsFeedViewTest.menuItem(d, "Delete");
                d.waitForScript("the deletion to confirm", "!!document.querySelector('.pg-dialog')", 30_000);
                d.script("[...document.querySelectorAll('.pg-dialog button')].find(b => b.textContent.trim() === 'Yes').click(); return 1;");
                d.waitUntil("the post gone from the page", () -> text(d).contains(mine) ? null : true, 60_000);
                loaded(d);
                has(text(d), mine, false);
                has(text(d), "No posts you can see yet.", true);
            });

            AppShortcutTest.check(failures, "a feed list that never comes, or fails: the line, the profile, and no toast", () -> {
                FeedPagesTest.toFeed(d);
                NewsFeedViewTest.openFeed(d);
                noToasts(d);
                d.script("const h = window.__feed.$.provides.feedHost; window.__items0 = h.feedItems; h.feedItems = () => new Promise(() => {}); return 1;");
                try {
                    for (String as : List.of("never", "fails")) {
                        if (as.equals("fails")) {
                            open(d, dave);
                            d.script("window.__feed.$.provides.feedHost.feedItems = () => Promise.reject('no list'); return 1;");
                        }
                        open(d, alice);
                        has(text(d), "No posts you can see yet.", true);
                        has(text(d), bio, true);
                        GroupPostTest.expect(cards(d), "0", "posts when the list " + as);
                        GroupPostTest.expect(String.valueOf(d.script("return " + TOASTS)), "", "toasts when the list " + as);
                    }
                } finally {
                    d.script("window.__feed.$.provides.feedHost.feedItems = window.__items0; return 1;");
                }
            });

            AppShortcutTest.check(failures, "3. Unfollow, Follow again and Block change the Social view's lists as they do there", () -> {
                open(d, carol);
                awaitActions(d, "[Unfollow, Block]");
                has(text(d), carols, true);
                press(d, "Unfollow");
                settled(d, "unfollowing carol");
                d.waitUntil("carol's page to say so", () -> text(d).contains("You unfollowed " + carol + ".") ? true : null, 30_000);
                BlockRefriendTest.openSocial(d);
                BlockRefriendTest.awaitListed(d, "Unfollowed", carol);

                open(d, carol);
                awaitActions(d, "[Follow again, Block]");
                press(d, "Follow again");
                settled(d, "following carol again");
                awaitActions(d, "[Unfollow, Block]");
                has(text(d), carols, true);
                press(d, "Block");
                GroupPostTest.expect(confirmText(d), "Block " + carol + "? | They lose access to what you've shared with them, and they're removed from your groups."
                        + " Unblocking won't put them back.", "what Block asks");
                answerConfirm(d, "Yes");
                settled(d, "blocking carol");
                awaitActions(d, "[Unblock]");
                has(text(d), carols, false);
                GroupPostTest.expect(cards(d), "0", "posts of a blocked person");
                open(d, dave);
                open(d, carol);
                has(text(d), carols, false);
                GroupPostTest.expect(cards(d), "0", "posts of a blocked person, opened again");
                BlockRefriendTest.openSocial(d);
                BlockRefriendTest.awaitListed(d, "Blocked", carol);
            });

            AppShortcutTest.check(failures, "6. someone not followed: a follow request can be sent, once", () -> {
                open(d, erin);
                awaitActions(d, "[Send follow request, Block]");
                press(d, "Send follow request");
                settled(d, "sending erin a request");
                awaitActions(d, "[Block]");
                has(text(d), "Follow request already sent", true);
                GroupPostTest.expect(String.valueOf(NewsFeedViewTest.signInApi(url, erin, crypto).processFollowRequests().join().stream()
                        .map(r -> r.getEntry().ownerName).toList()), "[" + bob + "]", "whose requests erin has");
            });

            Page.logout(d);
            NewsFeedViewTest.signIn(d, url, carol);
            NewsFeedViewTest.openFeed(d);
            awaitItems(d, alice, 22);

            AppShortcutTest.check(failures, "2. as carol, 22 posts and nothing of the one she was not sent", () -> {
                open(d, alice);
                GroupPostTest.expect(cards(d), "20", "posts at first");
                more(d);
                GroupPostTest.expect(cards(d), "22", "posts after Show more");
                has(String.valueOf(d.script("return document.documentElement.outerHTML")), close, false);
            });

            AppShortcutTest.check(failures, "7. an unfollowed person's page: the line, Follow again, the profile and the posts from before that only", () -> {
                open(d, alice);
                awaitActions(d, "[Unfollow, Block]");
                press(d, "Unfollow");
                settled(d, "unfollowing alice");
                String after = "[after that] " + s;
                post(NewsFeedViewTest.signInApi(url, alice, crypto), after, LocalDateTime.now(), null);
                WebDriver.sleep(8_000);
                // in the page it was done on, then after signing in again
                for (int i = 0; i < 2; i++) {
                    if (i == 1) {
                        Page.logout(d);
                        NewsFeedViewTest.signIn(d, url, carol);
                    }
                    FeedPagesTest.toFeed(d);
                    NewsFeedViewTest.openFeed(d);
                    GroupPostTest.refresh(d);
                    FeedCommentsTest.settle(d);
                    open(d, alice);
                    awaitActions(d, "[Follow again, Block]");
                    String text = text(d);
                    has(text, "You unfollowed " + alice + ".", true);
                    has(text, bio, true);
                    has(text, PHONE, false);
                    GroupPostTest.expect(cards(d), "20", "posts from before that at first");
                    more(d);
                    GroupPostTest.expect(cards(d), "22", "posts from before that after Show more");
                    has(String.valueOf(d.script("return document.documentElement.outerHTML")), after, false);
                }
            });
        } finally {
            if (own != null)
                own.close();
        }
        if (! failures.isEmpty())
            throw new AssertionError("FAIL: " + failures.size() + " check(s) failed: " + failures);
        System.out.println("PASS");
    }

    static String words(int i, String s) {
        return "[post" + i + "] " + s;
    }

    /** The member's page, from the feed or from another page, once it has read what it shows. */
    static void open(WebDriver d, String name) {
        FeedPagesTest.follow(d, "{\"app\":\"Profile\",\"args\":{\"name\":\"" + name + "\"}}");
        d.waitForScript(name + "'s page", "!!document.querySelector('.profile-page[data-name=" + name + "]')", 30_000);
        loaded(d);
    }

    static void loaded(WebDriver d) {
        d.waitForScript("the page to have read everything", "document.querySelector('.profile-page').getAttribute('aria-busy') === 'false'", 90_000);
        WebDriver.sleep(300);
    }

    static String text(WebDriver d) {
        return String.valueOf(d.script("const p = document.querySelector('.profile-page'); return p ? p.textContent.replace(/\\s+/g, ' ') : ''"));
    }

    static void has(String text, String words, boolean expected) {
        if (text.contains(words) != expected)
            throw new AssertionError("The page should " + (expected ? "" : "not ") + "hold \"" + words + "\""
                    + (text.length() < 3000 ? "; it reads: " + text : ""));
    }

    static String cards(WebDriver d) {
        return String.valueOf(d.script("return " + CARDS + ".length"));
    }

    static boolean moreShown(WebDriver d) {
        return Boolean.TRUE.equals(d.script("return [...document.querySelectorAll('.profile-page button')].some(b => b.textContent.trim() === 'Show more')"));
    }

    static void more(WebDriver d) {
        String before = cards(d);
        d.waitForScript("Show more", "[...document.querySelectorAll('.profile-page button')].some(b => b.textContent.trim() === 'Show more' && ! b.disabled)", 30_000);
        press(d, "Show more");
        d.waitUntil("more posts than " + before, () -> cards(d).equals(before) ? null : true, 90_000);
        loaded(d);
    }

    /** What the page offers to do with the member; a place only kept is not offered. */
    static List<?> actions(WebDriver d) {
        return (List<?>) d.script("return [...document.querySelectorAll('.profile-page__actions button')].filter(b => getComputedStyle(b).visibility !== 'hidden')"
                + ".map(b => b.getAttribute('aria-label') || b.textContent.trim())");
    }

    static void awaitActions(WebDriver d, String expected) {
        try {
            d.waitUntil("the buttons " + expected, () -> String.valueOf(actions(d)).equals(expected)
                    && Boolean.TRUE.equals(d.script("return [...document.querySelectorAll('.profile-page__actions button')].every(b => ! b.disabled || getComputedStyle(b).visibility === 'hidden')"))
                    ? true : null, 60_000);
        } catch (IllegalStateException e) {
            throw new AssertionError("The page should offer " + expected + ", but offers " + actions(d) + "; it reads: " + text(d));
        }
        loaded(d);
    }

    static void press(WebDriver d, String label) {
        Object pressed = d.script("const b = [...document.querySelectorAll('.profile-page button')].find(b => ! b.disabled"
                + " && (b.getAttribute('aria-label') || b.textContent.trim()) === arguments[0]); if (b) b.click(); return !! b;", label);
        if (! Boolean.TRUE.equals(pressed))
            throw new AssertionError("No enabled " + label + " on the page");
    }

    /** The page stops waiting, and says nothing went wrong. */
    static void settled(WebDriver d, String what) {
        d.waitForScript(what + " to finish", "!document.querySelector('.profile-page .pg-spinner')", 120_000);
        Object error = d.script("const t = document.querySelector('.Vue-Toastification__toast--error'); return t ? t.textContent : null");
        if (error != null)
            throw new AssertionError(what + " failed: " + error);
    }

    static void noToasts(WebDriver d) {
        d.script("document.querySelectorAll('.Vue-Toastification__close-button').forEach(b => b.click()); return 1;");
        d.waitForScript("no toasts left", "!document.querySelector('.Vue-Toastification__toast')", 10_000);
    }

    static String confirmText(WebDriver d) {
        d.waitForScript("the confirm dialog", "!!document.querySelector('#confirm-header-id')", 30_000);
        return String.valueOf(d.script("const b = document.querySelector('#confirm-body-id');"
                + " return document.querySelector('#confirm-header-id').textContent.trim() + ' | ' + (b ? b.textContent.trim() : '')"));
    }

    /** Clicks Yes or No in the confirm dialog, and waits for it to close. */
    static void answerConfirm(WebDriver d, String answer) {
        confirmText(d);
        d.script("[...document.querySelectorAll('.pg-dialog button')].find(b => b.textContent.trim() === arguments[0]).click(); return 1;", answer);
        d.waitForScript("the confirm dialog closed", "!document.querySelector('#confirm-header-id')", 30_000);
    }

    /** Waits until the reader's own list holds that many posts and comments of the member's. */
    static void awaitItems(WebDriver d, String owner, int count) {
        d.waitUntil(count + " posts and comments of " + owner + "'s in the reader's list", () -> {
            d.script("window.__count = null; window.__feed.$.provides.feedHost.feedItems().then(l => {"
                    + " window.__count = l.filter(i => i.owner === arguments[0] && i.path.includes('/.posts/')).length; }, e => { window.__count = -1; }); return 1;", owner);
            Object found = d.waitUntil("the reader's list", () -> d.script("return window.__count"), 30_000);
            if (((Number) found).intValue() == count)
                return true;
            GroupPostTest.refresh(d);
            return null;
        }, 180_000);
        FeedCommentsTest.settle(d);
    }

    /** A post to all followers, or to one group. */
    static Pair<Path, FileWrapper> post(UserContext u, String words, LocalDateTime when, String group) {
        SocialPost post = new SocialPost(u.username, List.of(new Text(words)), when,
                group == null ? SocialPost.Resharing.Followers : SocialPost.Resharing.Friends, Optional.empty(), List.of(), List.of());
        Pair<Path, FileWrapper> made = u.getSocialFeed().join().update().join().createNewPost(post).join();
        u.shareReadAccessWith(made.left, Set.of(group == null ? u.getSocialState().join().getFollowersGroupUid() : group)).join();
        return made;
    }

    static void seed(String url, Crypto crypto, String alice, String bob, String carol, String dave, String s,
                     String bio, String close, String comment, String carols) throws Exception {
        NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
        List<String> all = List.of(alice, bob, carol, dave);
        for (String name : all)
            UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
        for (int i = 0; i < all.size(); i++)
            for (int j = i + 1; j < all.size(); j++)
                SocialViewTest.People.follow(NewsFeedViewTest.signInApi(url, all.get(i), crypto), NewsFeedViewTest.signInApi(url, all.get(j), crypto), true);
        // signed in again, as each connection knows only the followers there were when it began
        FeedCommentsTest.Person a = FeedCommentsTest.person(url, alice, crypto), b = FeedCommentsTest.person(url, bob, crypto);
        ProfilePaths.setBio(a.u(), bio).join();
        a.u().shareReadAccessWith(PathUtil.get(alice, ".profile", "bio"), Set.of(a.u().getSocialState().join().getFollowersGroupUid())).join();
        ProfilePaths.setPhone(a.u(), PHONE).join();
        for (int i = 1; i <= 22; i++)
            post(a.u(), words(i, s), BASE.plusHours(i), null);
        post(a.u(), close, BASE.plusHours(23), a.u().createGroup("close", Set.of(bob)).join());
        FeedCommentsTest.Posted bobs = FeedCommentsTest.write(b, "[bobs] " + s, BASE.plusHours(24), null);
        FeedCommentsTest.write(FeedCommentsTest.person(url, alice, crypto), comment, BASE.plusHours(25), bobs.ref(), bob);
        post(NewsFeedViewTest.signInApi(url, carol, crypto), carols, BASE.plusHours(26), null);
    }
}
