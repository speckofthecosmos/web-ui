import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.NetworkAccess;
import peergos.shared.user.ProfilePaths;
import peergos.shared.user.UserContext;
import peergos.shared.user.fs.AsyncReader;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.PathUtil;
import peergos.shared.util.Serialize;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

/** Two things a member sets in Profile: whether others may point to their private posts, which
 *  every follower can read, and a bio of up to 500 characters, read by those it is shared with.
 *
 *  Alice in one browser changes them; bob, a friend, reads the switch in a second browser through
 *  the feed's own readPointerSetting, and the bio through the Java client. Alice's first bio is
 *  written before any of this, through the Java client and shared with nobody.
 *
 *  Usage: java -cp ../server/Peergos.jar PointerSettingTest.java [engine] [peergos url]
 */
public class PointerSettingTest {

    static final String FILE = "feed-share.json";
    static final String SWITCH = "[...document.querySelectorAll('label')].filter(l => l.textContent.trim() === 'Let others point to my private posts')"
            + ".map(l => l.querySelector('input[type=checkbox]'))[0]";

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver a = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-pointer-a-"), headless);
             WebDriver b = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-pointer-b-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s;
            Crypto crypto = Builder.initCrypto();
            NetworkAccess network = Builder.buildJavaNetworkAccess(URI.create(url).toURL(), false, Optional.empty(), Optional.empty()).join();
            for (String name : List.of(alice, bob))
                UserContext.signUp(name, NewsFeedViewTest.PASSWORD, "", network.clear(), crypto).join();
            SocialViewTest.People.follow(NewsFeedViewTest.signInApi(url, alice, crypto), NewsFeedViewTest.signInApi(url, bob, crypto), true);
            FeedCommentsTest.Person poster = FeedCommentsTest.person(url, alice, crypto);
            String first = "alice's first post " + s;
            FeedCommentsTest.write(poster, first, LocalDateTime.of(2025, 11, 15, 9, 0, 0), null);
            String oldBio = "an old bio " + s;
            ProfilePaths.setBio(poster.u(), oldBio).join();

            // 1. a new member's switch is on, with no file behind it
            a.setWindowRect(1280, 900);
            NewsFeedViewTest.signIn(a, url, alice);
            openProfile(a);
            a.waitForScript("the bio in the form", "document.querySelector('#profile-biography').value === " + NewsFeedViewTest.js(oldBio), 60_000);
            if (! Boolean.TRUE.equals(a.script("return !! (" + SWITCH + ")")))
                throw new AssertionError("Profile has no switch reading: Let others point to my private posts");
            a.waitForScript("the switch read", "! " + SWITCH + ".disabled", 30_000);
            expect(a.script("return " + SWITCH + ".checked"), true, "a new member's switch");
            expect(settingFile(url, alice, crypto), null, "a new member's setting file");
            System.out.println("  ok   a new member's switch is on and no file exists");

            // 6. a bio written before this stays private when another field is saved
            fill(a, "profile-status", "painting " + s);
            save(a);
            expect(ProfilePaths.getStatus(alice, NewsFeedViewTest.signInApi(url, alice, crypto)).join(), Optional.of("painting " + s), "alice's saved status");
            expect(bio(url, alice, bob, crypto), Optional.empty(), "what bob reads of the old bio after alice saved only her status");
            expect(settingFile(url, alice, crypto), null, "the setting file after saving only the status");
            System.out.println("  ok   saving only the status shares neither the old bio nor writes the setting");

            // 2. off, on, off again
            NewsFeedViewTest.signIn(b, url, bob);
            NewsFeedViewTest.openFeed(b);
            b.waitUntil("alice's first post", () -> {
                if (NewsFeedViewTest.feedText(b).contains(first))
                    return true;
                GroupPostTest.refresh(b);
                return null;
            }, 120_000);
            FeedCommentsTest.settle(b);
            String cards = cards(b);
            expect(read(b, alice), "true", "bob's reading with no file");
            for (boolean on : List.of(false, true, false)) {
                a.script(SWITCH + ".click(); return 1;");
                save(a);
                expect(settingFile(url, alice, crypto), "{\"allowPointers\":" + on + "}", "the setting file");
                WebDriver.sleep(8_000);
                expect(read(b, alice), String.valueOf(on), "bob's reading after alice turned it " + (on ? "on" : "off"));
            }
            System.out.println("  ok   off, on and off again are each written exactly and read by bob");

            // 5. the bio, once shared, and a phone number that is not
            UserContext sharer = NewsFeedViewTest.signInApi(url, alice, crypto);
            sharer.shareReadAccessWith(PathUtil.get(alice, ".profile", "bio"), Set.of(sharer.getSocialState().join().getFollowersGroupUid())).join();
            String newBio = "I paint boats. " + s;
            fill(a, "profile-biography", newBio);
            fill(a, "profile-primary-phone", "555 0100");
            save(a);
            expect(bio(url, alice, bob, crypto), Optional.of(newBio), "alice's bio, read by bob");
            expect(ProfilePaths.getPhone(alice, NewsFeedViewTest.signInApi(url, alice, crypto)).join(), Optional.of("555 0100"), "alice's saved phone");
            UserContext reader = NewsFeedViewTest.signInApi(url, bob, crypto);
            expect(ProfilePaths.getPhone(alice, reader).join(), Optional.empty(), "alice's phone, read by bob");
            expect(ProfilePaths.getStatus(alice, reader).join(), Optional.empty(), "alice's status, read by bob");
            System.out.println("  ok   a shared bio is bob's to read as it is now, and the phone and status are not");

            // 7. 500 characters
            expect(a.script("return document.querySelector('#profile-biography').getAttribute('maxlength')"), "500", "the bio's maxlength");
            StringBuilder words = new StringBuilder();
            for (int i = 0; words.length() < 500; i++)
                words.append("word").append(i).append(' ');
            String longBio = words.substring(0, 499) + "!";
            fill(a, "profile-biography", longBio);
            save(a);
            expect(bio(url, alice, bob, crypto), Optional.of(longBio), "alice's 500 character bio, read by bob");
            System.out.println("  ok   the bio takes 500 characters and bob reads them all");

            // 4. none of it is a card, held or shown: the only news is the post made after it all
            // from a fresh sign-in: the first one's view of the account is from before the browser's writes
            FeedCommentsTest.write(FeedCommentsTest.person(url, alice, crypto), "alice's second post " + s, LocalDateTime.now(ZoneOffset.UTC), null);
            int found = b.waitUntil("a check that finds the second post", () -> {
                int n = NewPostsPillTest.check(b);
                return n > 0 ? n : null;
            }, 120_000);
            expect(found, 1, "the new posts after the saves and one post");
            expect(cards(b), cards, "the cards on bob's feed");
            GroupPostTest.refresh(b);
            FeedCommentsTest.settle(b);
            expect(b.script("return [...document.querySelectorAll('#feed .feed-card')].length + ''"),
                    (cards.split("\n").length + 1) + "", "the count of cards after a refresh");
            System.out.println("  ok   no save puts a card in bob's feed");

            // 3. a file that is not a setting reads as allowed (it said false until now)
            UserContext writer = NewsFeedViewTest.signInApi(url, alice, crypto);
            byte[] bad = "not json".getBytes(StandardCharsets.UTF_8);
            writer.getByPath(PathUtil.get(alice, ".profile")).join().get()
                    .uploadOrReplaceFile(FILE, new AsyncReader.ArrayBacked(bad), 0, bad.length, writer.network, crypto, x -> {}).join();
            WebDriver.sleep(8_000);
            expect(settingFile(url, alice, crypto), "not json", "the damaged file");
            expect(read(b, alice), "true", "bob's reading of a file holding not json");
            System.out.println("  ok   a file holding not json reads as allowed");
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    static void expect(Object actual, Object expected, String what) {
        if (! Objects.equals(actual, expected))
            throw new AssertionError(what + " should be " + expected + " but is " + actual);
    }

    /** Opens Profile from the user menu and leaves the form as window.__profile. */
    static void openProfile(WebDriver d) {
        d.waitForScript("the Profile item", "(() => { const v = " + Page.VUE + "; window.__menu = v.find('showProfile'); return window.__menu != null; })()", 60_000);
        d.script("window.__menu.showProfile(); return 1;");
        d.waitForScript("the profile form", "(() => { window.__profile = " + Page.VUE + ".all().find(c => typeof c.updateThumbnail === 'function') || null;"
                + " return window.__profile != null && ! window.__profile.showSpinner && !! document.querySelector('#profile-biography'); })()", 60_000);
    }

    static void fill(WebDriver d, String id, String value) {
        d.script("const e = document.getElementById(arguments[0]);"
                + " Object.getOwnPropertyDescriptor(Object.getPrototypeOf(e), 'value').set.call(e, arguments[1]);"
                + " e.dispatchEvent(new Event('input', {bubbles: true})); return 1;", id, value);
    }

    /** Presses Save Profile and waits for every change to be written, with no error shown. */
    static void save(WebDriver d) {
        d.script("[...document.querySelectorAll('button')].find(b => b.textContent.trim() === 'Save Profile').click(); return 1;");
        // the press puts the spinner up at once when there is anything to save
        if (! Boolean.TRUE.equals(d.script("return window.__profile.showSpinner")))
            System.out.println("  the save had ended before it was looked at, or had nothing to write");
        d.waitForScript("the save", "! window.__profile.showSpinner", 90_000);
        Object errors = d.script("return [...document.querySelectorAll('.Vue-Toastification__toast--error')].map(t => t.textContent.trim()).join(' | ')");
        expect(errors, "", "the errors shown after a save");
    }

    /** What the feed's readPointerSetting resolves to in d's browser, as text: waitUntil takes a
     *  false for not there yet. */
    static String read(WebDriver d, String owner) {
        d.script("window.__allow = null; window.__feed.readPointerSetting(arguments[0]).then(v => { window.__allow = String(v); }, e => { window.__allow = 'failed: ' + e; }); return 1;", owner);
        return d.waitUntil("the setting read", () -> (String) d.script("return window.__allow"), 20_000);
    }

    static String cards(WebDriver d) {
        return String.valueOf(d.script("return [...document.querySelectorAll('#feed .feed-card')].map(c => c.getAttribute('data-entry-link')).join('\\n')"));
    }

    /** The setting file's text as its owner reads it, or null when there is none. */
    static String settingFile(String url, String owner, Crypto crypto) throws Exception {
        UserContext u = NewsFeedViewTest.signInApi(url, owner, crypto);
        Optional<FileWrapper> file = u.getByPath(PathUtil.get(owner, ".profile", FILE)).join();
        return file.map(f -> new String(Serialize.readFully(f, u.crypto, u.network).join(), StandardCharsets.UTF_8)).orElse(null);
    }

    /** The bio as a fresh sign-in of reader's sees it. */
    static Optional<String> bio(String url, String owner, String reader, Crypto crypto) throws Exception {
        return ProfilePaths.getBio(owner, NewsFeedViewTest.signInApi(url, reader, crypto)).join();
    }
}
