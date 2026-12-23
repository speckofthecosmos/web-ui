import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.display.Content;
import peergos.shared.display.FileRef;
import peergos.shared.display.Reference;
import peergos.shared.display.Text;
import peergos.shared.social.*;
import peergos.shared.user.*;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Pair;
import peergos.shared.util.Serialize;

import java.awt.Color;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/** A picture in a post can carry a description, its alt text. The composer has a field for it
 *  under each image it lists; the words go in the post as one last Text item, the alt marker
 *  (feed:alt:v1: and a JSON object from each described picture's path to its words); the
 *  feed and the gallery put them on the picture as its alt, as text, never as markup. A marker
 *  that does not read leaves every picture without one and the post as it was.
 *
 *  Usage: java -cp ../server/Peergos.jar AltTextTest.java [engine] [peergos url]
 */
public class AltTextTest {

    static final String PREFIX = "feed:alt:v1:";
    static final String LABEL = "Description (alt text)";
    static final String DESCRIPTION = "A red square <s> \"q\" <b>";
    static final LocalDateTime SEEDED = LocalDateTime.of(2025, 11, 15, 12, 30, 15);

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-alt-text-"), headless)) {
            String s = Long.toString(System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s;
            String described = "Two squares, one described " + s, plain = "Two squares, neither described " + s;
            String edited = "Two squares, the words changed " + s, reply = "A reply with a picture " + s;
            String replyDescription = "A green square, the reply's";
            Crypto crypto = Builder.initCrypto();
            NewsFeedViewTest.seed(url, alice, bob, "Trip" + s);
            List<String> badPosts = seedBadMarkers(url, crypto, alice, s);
            String longAlt = seedLongAlt(url, crypto, alice, s);
            d.setWindowRect(1280, 900);

            // 1. the composer: a field under each image
            NewsFeedViewTest.signIn(d, url, alice);
            NewsFeedViewTest.openFeed(d);
            PostDropPasteTest.openComposer(d);
            d.script(PostDropPasteTest.TOOLS + "send(box(), 'paste', [png('image.png')]); send(box(), 'paste', [png('image.png')]); return 1;");
            d.waitForScript("both pasted images listed", PostDropPasteTest.LISTED + " === 'pasted-1.png|pasted-2.png'", 10_000);
            String rows = String.valueOf(d.script("const rows = [...document.querySelectorAll('.social-post__files li')];"
                    + " const bad = rows.map((li, n) => { const img = li.querySelector('img'), i = li.querySelector('input'), l = i && i.closest('label');"
                    + "   const box = img && img.getBoundingClientRect();"
                    + "   const wrong = [];"
                    + "   if (! img || ! img.src.startsWith('blob:')) wrong.push('no preview');"
                    + "   else if (Math.round(box.width) !== 48 || Math.round(box.height) !== 48) wrong.push('preview ' + box.width + 'x' + box.height);"
                    + "   if (! i) wrong.push('no input');"
                    + "   else {"
                    + "     if (i.getAttribute('aria-label') !== arguments[0]) wrong.push('aria-label ' + i.getAttribute('aria-label'));"
                    // drawn from data-label (Firefox reports the ::before content as attr(...) unresolved)
                    + "     if (! l || l.getAttribute('data-label') !== arguments[0] || ['none', 'normal', ''].includes(getComputedStyle(l, '::before').content))"
                    + "       wrong.push('visible label ' + (l && l.getAttribute('data-label') + ' / ' + getComputedStyle(l, '::before').content));"
                    + "     if (i.placeholder !== 'Optional') wrong.push('placeholder ' + i.placeholder);"
                    + "     if (i.maxLength !== 1000) wrong.push('maxlength ' + i.maxLength);"
                    + "     if (i.value !== '') wrong.push('value ' + i.value); }"
                    + "   return wrong.length ? 'row ' + n + ': ' + wrong.join(', ') : null; }).filter(x => x);"
                    + " return rows.length + ' rows' + (bad.length ? '; ' + bad.join('; ') : '');", LABEL));
            GroupPostTest.expect(rows, "2 rows", "the composer's image rows");
            d.script("const i = document.querySelectorAll('.social-post__files li input')[0]; i.value = arguments[0];"
                    + " i.dispatchEvent(new Event('input', {bubbles: true})); return 1;", DESCRIPTION);
            System.out.println("  ok   each pasted image is listed with a 48px preview, its name and a field labelled " + LABEL + ", placeholder Optional, at most 1000 characters");
            NewsFeedViewTest.composer(d, described, false);
            GroupPostTest.waitInFeed(d, described);

            // 8. (made here, checked below) a post whose pictures are not described
            PostDropPasteTest.openComposer(d);
            d.script(PostDropPasteTest.TOOLS + "send(box(), 'paste', [png('image.png')]); send(box(), 'paste', [png('image.png')]); return 1;");
            d.waitForScript("both pasted images listed", PostDropPasteTest.LISTED + " === 'pasted-1.png|pasted-2.png'", 10_000);
            NewsFeedViewTest.composer(d, plain, false);
            GroupPostTest.waitInFeed(d, plain);

            // 2. what the friend's client reads
            SocialPost post = findPost(url, crypto, bob, described);
            List<? extends Content> body = post.body;
            if (body.size() != 4)
                throw new AssertionError("the described post holds " + body.size() + " items, not 4: " + body);
            GroupPostTest.expect(body.get(0).inlineText(), described, "item 0, the words");
            if (! (body.get(1) instanceof Reference) || ! (body.get(2) instanceof Reference))
                throw new AssertionError("items 1 and 2 are not both references: " + body);
            String firstPath = noSlash(((Reference) body.get(1)).ref.path);
            String marker = PREFIX + "{\"" + firstPath + "\":\"A red square <s> \\\"q\\\" <b>\"}";
            if (! (body.get(3) instanceof Text))
                throw new AssertionError("item 3 is not text: " + body.get(3));
            GroupPostTest.expect(body.get(3).inlineText(), marker, "item 3, the alt marker");
            System.out.println("  ok   the post holds the words, two references and, last, the marker naming the first picture's path and its description");

            // 8. no description, no marker
            SocialPost plainPost = findPost(url, crypto, bob, plain);
            if (plainPost.body.size() != 3)
                throw new AssertionError("the post with no description holds " + plainPost.body.size() + " items, not 3: " + plainPost.body);
            System.out.println("  ok   a post whose pictures are not described has no marker item");

            // 3. the friend's feed
            Page.logout(d);
            NewsFeedViewTest.signIn(d, url, bob);
            NewsFeedViewTest.openFeed(d);
            GroupPostTest.waitInFeed(d, described);
            waitForPictures(d, described, 2);
            Object tiles = d.script(CARD + " const imgs = [...card.querySelectorAll('.feed-media img')];"
                    + " return imgs.length === 2 && imgs[0].alt === arguments[1] && imgs[0].getAttribute('alt') === arguments[1]"
                    + "   && imgs[1].getAttribute('alt') === '' && ! card.querySelector('s, b');", described, DESCRIPTION);
            if (! Boolean.TRUE.equals(tiles))
                throw new AssertionError("the tiles' alts: " + d.script(CARD + " return JSON.stringify([...card.querySelectorAll('.feed-media img')].map(i => i.getAttribute('alt')))"
                        + " + ' markup in the card: ' + card.querySelectorAll('s, b').length;", described));
            System.out.println("  ok   in the friend's feed the first picture's alt is the description, as text, and the second's is empty");

            // 4. the gallery
            d.script(CARD + " card.querySelectorAll('.feed-media img')[0].click(); return 1;", described);
            waitForGallery(d, DESCRIPTION, "the gallery's first picture, described");
            d.script("document.querySelector('#slideshow-next').click(); return 1;");
            waitForGallery(d, "", "the gallery's second picture, not described");
            d.script("document.querySelector('.pg-gallery__mask').click(); return 1;");
            d.waitForScript("the gallery closed", "!document.querySelector('.pg-gallery')", 10_000);
            System.out.println("  ok   the gallery shows the first picture with the description as its alt and, after Next, the second with an empty one");

            // 7. markers that do not read
            for (String words : badPosts)
                GroupPostTest.waitInFeed(d, words);
            for (String words : badPosts)
                waitForPictures(d, words, 1);
            for (String words : badPosts) {
                Object alts = d.script(CARD + " return [...card.querySelectorAll('.feed-media img')].every(i => i.getAttribute('alt') === '');", words);
                if (! Boolean.TRUE.equals(alts))
                    throw new AssertionError(words + ": a picture with an alt from a marker that does not read");
            }
            if (Boolean.TRUE.equals(d.script("return !!document.querySelector('.Vue-Toastification__toast--error');")))
                throw new AssertionError("an error shown: " + d.script("return [...document.querySelectorAll('.Vue-Toastification__toast--error')].map(t => t.textContent.trim()).join(' | ');"));
            System.out.println("  ok   posts whose marker is {bad, [1,2], {\"x\":5}, a number for the picture, or the prefix alone show their words and pictures with empty alts, and no error");
            waitForPictures(d, longAlt, 1);
            Object whole = d.script(CARD + " return card.querySelector('.feed-media img').getAttribute('alt') === 'a'.repeat(999) + String.fromCodePoint(0x1F600);", longAlt);
            GroupPostTest.expect(String.valueOf(whole), "true", "the alt of a description whose thousandth character is an emoji");
            System.out.println("  ok   a description cut at 1000 characters keeps an emoji that falls on the cut whole");

            // 5. editing the words keeps the marker
            Page.logout(d);
            NewsFeedViewTest.signIn(d, url, alice);
            NewsFeedViewTest.openFeed(d);
            GroupPostTest.waitInFeed(d, described);
            NewsFeedViewTest.openPostMenu(d, described);
            NewsFeedViewTest.menuItem(d, "Edit");
            d.waitForScript("the post to edit", "(document.querySelector('#social-post-text') || {}).value === " + NewsFeedViewTest.js(described), 30_000);
            NewsFeedViewTest.composer(d, edited, false);
            GroupPostTest.waitInFeed(d, edited);
            SocialPost editedPost = findPost(url, crypto, bob, edited);
            if (editedPost.body.size() != 4)
                throw new AssertionError("the edited post holds " + editedPost.body.size() + " items, not 4: " + editedPost.body);
            GroupPostTest.expect(editedPost.body.get(3).inlineText(), marker, "item 3 after the edit");
            System.out.println("  ok   editing the post's words leaves the marker as it was");

            // 6. a reply with a described picture
            NewsFeedViewTest.clickNear(d, edited, "Reply");
            d.waitForScript("the composer", "!!document.querySelector('#social-post-text')", 30_000);
            d.script(PostDropPasteTest.TOOLS + "send(box(), 'paste', [png('image.png')]); return 1;");
            d.waitForScript("the pasted image listed", PostDropPasteTest.LISTED + " === 'pasted-1.png'", 10_000);
            d.script("const i = document.querySelector('.social-post__files li input'); i.value = arguments[0];"
                    + " i.dispatchEvent(new Event('input', {bubbles: true})); return 1;", replyDescription);
            NewsFeedViewTest.composer(d, reply, false);
            d.waitUntil("the reply's picture with its alt", () -> {
                Object found = d.script("const p = [...document.querySelectorAll('#feed .post-content')].find(p => p.textContent.includes(arguments[0]));"
                        + " if (! p) return false;"
                        + " const img = [...document.querySelectorAll('#feed .feed-media img')].find(i => p.compareDocumentPosition(i) & Node.DOCUMENT_POSITION_FOLLOWING);"
                        + " return !! img && img.getAttribute('alt') === arguments[1];", reply, replyDescription);
                if (Boolean.TRUE.equals(found))
                    return true;
                GroupPostTest.refresh(d);
                return null;
            }, 120_000);
            System.out.println("  ok   a reply's described picture carries its description as its alt");
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    /** Defines card: the feed card holding the post with the words in arguments[0]. */
    static final String CARD = "const card = [...document.querySelectorAll('#feed .feed-card')]"
            + ".find(c => [...c.querySelectorAll('.post-content')].some(p => p.textContent.includes(arguments[0])));"
            + " if (! card) throw new Error('no card for ' + arguments[0]);";

    static void waitForPictures(WebDriver d, String words, int count) {
        d.waitUntil(count + " pictures for " + words, () -> {
            Object n = d.script("const card = [...document.querySelectorAll('#feed .feed-card')]"
                    + ".find(c => [...c.querySelectorAll('.post-content')].some(p => p.textContent.includes(arguments[0])));"
                    + " return card ? card.querySelectorAll('.feed-media img').length : 0;", words);
            if (n instanceof Number && ((Number) n).intValue() >= count)
                return true;
            GroupPostTest.refresh(d);
            return null;
        }, 120_000);
    }

    static void waitForGallery(WebDriver d, String alt, String what) {
        d.waitUntil(what, () -> {
            Object ok = d.script("const imgs = [...document.querySelectorAll('.pg-gallery img')];"
                    + " return imgs.length === 1 && imgs[0].getAttribute('alt') === arguments[0];", alt);
            return Boolean.TRUE.equals(ok) ? true : null;
        }, 60_000);
    }

    static String noSlash(String path) {
        return path.startsWith("/") ? path.substring(1) : path;
    }

    /** Posts of alice's to her friends, each with one picture and a last Text item that starts as
     *  a marker does and does not read as one. Returns their words. */
    static List<String> seedBadMarkers(String url, Crypto crypto, String alice, String s) throws Exception {
        UserContext a = NewsFeedViewTest.signInApi(url, alice, crypto);
        SocialFeed feed = a.getSocialFeed().join().update().join();
        List<String> words = new ArrayList<>();
        String[] tails = {"{bad", "[1,2]", "{\"x\":5}", "", null};
        for (int i = 0; i < tails.length; i++) {
            String text = "Bad marker " + (i + 1) + " " + s;
            FileRef picture = FeedCardTest.picture(a, feed, SEEDED.plusMinutes(i), Color.MAGENTA);
            // the last: a number where the picture's description would be
            String tail = tails[i] != null ? tails[i] : "{\"" + noSlash(picture.path) + "\":5}";
            SocialPost post = new SocialPost(alice, List.of(new Text(text), new Reference(picture), new Text(PREFIX + tail)),
                    SEEDED.plusMinutes(i), SocialPost.Resharing.Friends, Optional.empty(), List.of(), List.of());
            Pair<Path, FileWrapper> posted = feed.createNewPost(post).join();
            a.shareReadAccessWith(posted.left, Set.of(a.getSocialState().join().getFriendsGroupUid())).join();
            words.add(text);
        }
        return words;
    }

    /** A post of alice's whose picture's description is 999 letters and an emoji, two UTF-16
     *  units that a cut at 1000 units would split. Returns its words. */
    static String seedLongAlt(String url, Crypto crypto, String alice, String s) throws Exception {
        UserContext a = NewsFeedViewTest.signInApi(url, alice, crypto);
        SocialFeed feed = a.getSocialFeed().join().update().join();
        String text = "Long description " + s;
        FileRef picture = FeedCardTest.picture(a, feed, SEEDED.plusMinutes(10), Color.ORANGE);
        String marker = PREFIX + "{\"" + noSlash(picture.path) + "\":\"" + "a".repeat(999) + "\uD83D\uDE00\"}";
        SocialPost post = new SocialPost(alice, List.of(new Text(text), new Reference(picture), new Text(marker)),
                SEEDED.plusMinutes(10), SocialPost.Resharing.Friends, Optional.empty(), List.of(), List.of());
        Pair<Path, FileWrapper> posted = feed.createNewPost(post).join();
        a.shareReadAccessWith(posted.left, Set.of(a.getSocialState().join().getFriendsGroupUid())).join();
        return text;
    }

    /** The post with these words, read without the page by a friend of its author. */
    static SocialPost findPost(String url, Crypto crypto, String user, String text) throws Exception {
        UserContext u = NewsFeedViewTest.signInApi(url, user, crypto);
        long end = System.currentTimeMillis() + 60_000;
        while (true) {
            SocialFeed feed = u.getSocialFeed().join().update().join();
            List<SharedItem> items = feed.getShared(0, feed.getFeedSize(), u.crypto, u.network).join();
            for (Pair<SharedItem, FileWrapper> p : u.getFiles(items).join()) {
                if (! p.right.getFileProperties().isSocialPost())
                    continue;
                SocialPost post = Serialize.parse(p.right, SocialPost::fromCbor, u.network, u.crypto).join();
                if (post.body.get(0).inlineText().equals(text))
                    return post;
            }
            if (System.currentTimeMillis() > end)
                throw new AssertionError(user + "'s feed was never sent " + text);
            Thread.sleep(2000);
        }
    }
}
