import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.display.FileRef;
import peergos.shared.display.Reference;
import peergos.shared.display.Text;
import peergos.shared.io.ipfs.Multihash;
import peergos.shared.social.SocialFeed;
import peergos.shared.social.SocialPost;
import peergos.shared.user.UserContext;
import peergos.shared.user.fs.AsyncReader;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Pair;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

/** The feed's post card as components: the card, a post's header, its words and its pictures are
 *  each a component of their own, and what they draw together is held to a recorded outline.
 *  Two friends, a folder and a file one shared with the other, a post of
 *  the sharer's with two pictures, and a comment on it by the other with a picture of its own.
 *
 *  The outline of the feed (every element's tag, sorted classes and own words, in document order,
 *  digits as # and the run's name suffix as ~) is recorded once with -Drecord=1, for instance
 *  docker run -e JDK_JAVA_OPTIONS=-Drecord=1 ..., and every later run draws exactly that.
 *
 *  Usage: java -cp ../server/Peergos.jar FeedCardTest.java [engine] [peergos url]
 */
public class FeedCardTest {

    static final Path FIXTURE = Paths.get("fixtures", "feed-card-outline.txt");
    // old and fixed, so the times the feed shows have the same digits on every run
    static final LocalDateTime POSTED = LocalDateTime.of(2025, 11, 15, 12, 30, 15);
    static final LocalDateTime COMMENTED = LocalDateTime.of(2025, 11, 15, 13, 40, 25);

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        boolean record = List.of("1", "true").contains(System.getProperty("record", ""));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-feed-card-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String me = "maria" + s, friend = "anna" + s, folder = "Trip" + s;
            String post = "Two pictures from " + friend, comment = "And one of mine " + s;
            NewsFeedViewTest.seed(url, me, friend, folder);
            seedPosts(url, me, friend, post, comment);
            d.setWindowRect(1280, 900);

            NewsFeedViewTest.signIn(d, url, me);
            NewsFeedViewTest.openFeed(d);
            d.waitUntil("the shares, the post, the comment and their three pictures", () -> {
                String text = NewsFeedViewTest.feedText(d);
                if (text.contains(post) && text.contains(comment) && text.contains(folder + ".bin")
                        && Boolean.TRUE.equals(d.script("const imgs = [...document.querySelectorAll('#feed .feed-media img')];"
                        + " return imgs.length === 3 && imgs.every(i => i.complete && i.naturalWidth > 0);")))
                    return true;
                GroupPostTest.refresh(d);
                return null;
            }, 180_000);
            // a refresh can still be redrawing the list: the outline once it has held for a while
            String outline = d.waitUntil("the feed to hold still", () -> {
                String first = outline(d, s);
                WebDriver.sleep(3000);
                boolean idle = Boolean.TRUE.equals(d.script("return !window.__feed.buildingFeed && !window.__feed.showSpinner;"));
                return idle && first.equals(outline(d, s)) ? first : null;
            }, 60_000);

            if (record) {
                Files.createDirectories(FIXTURE.getParent());
                Files.writeString(FIXTURE, outline, StandardCharsets.UTF_8);
                System.out.println("  ok   outline recorded");
            }

            String recorded = Files.readString(FIXTURE, StandardCharsets.UTF_8);
            if (! recorded.equals(outline)) {
                List<String> was = recorded.lines().toList(), now = outline.lines().toList();
                int i = 0;
                while (i < was.size() && i < now.size() && was.get(i).equals(now.get(i)))
                    i++;
                System.out.println("  the feed's outline differs from line " + (i + 1) + ":");
                System.out.println("    recorded: " + (i < was.size() ? was.get(i) : "(end)"));
                System.out.println("    drawn:    " + (i < now.size() ? now.get(i) : "(end)"));
                System.out.println("  the whole outline drawn:\n" + outline);
                throw new AssertionError("The feed's outline is not the one recorded in " + FIXTURE);
            }
            System.out.println("  ok   the feed draws the outline recorded, element for element");

            String roots = String.valueOf(d.script("const V = " + Page.VUE + ";"
                    + " const check = (sel, name) => { const els = [...document.querySelectorAll(sel)];"
                    + "   const bad = els.filter(el => { const c = V.of(el); return ! c || c.$options.name !== name; }).length;"
                    + "   return name + ' ' + (els.length - bad) + '/' + els.length; };"
                    + " return [check('#feed .feed-card', 'FeedCard'), check('#feed .feed-post .feed-meta', 'PostHeader'),"
                    + "   check('#feed .post-content:not(.pg-note)', 'PostText'), check('#feed .feed-media', 'PostMedia')].join(', ');"));
            for (String part : roots.split(", ")) {
                String[] counts = part.split(" ")[1].split("/");
                if (counts[1].equals("0") || ! counts[0].equals(counts[1]))
                    throw new AssertionError("Each part of the card is the root of its component; of each, how many are: " + roots);
            }
            System.out.println("  ok   every card, post header, post's words and row of pictures is the root of its component (" + roots + ")");

            String links = String.valueOf(d.script("const cards = [...document.querySelectorAll('#feed .feed-card')];"
                    + " const links = cards.map(c => c.getAttribute('data-entry-link'));"
                    + " return 'cards ' + cards.length + ', missing ' + links.filter(l => ! l).length + ', unique ' + new Set(links.filter(l => l)).size;"));
            long cards = count(d, "#feed .feed-card");
            GroupPostTest.expect(links, "cards " + cards + ", missing 0, unique " + cards, "the cards' entry links");
            System.out.println("  ok   every card carries the link of its entry, and no two the same");
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    static long count(WebDriver d, String selector) {
        return ((Number) d.script("return document.querySelectorAll(arguments[0]).length;", selector)).longValue();
    }

    /** Every element of the feed, one a line, indented by its depth: its tag, its classes sorted,
     *  and its own words trimmed. Digits are # and the run's suffix ~, so two runs compare. */
    static String outline(WebDriver d, String suffix) {
        // a list of lines, as the driver hands a string back with its escapes still in it
        @SuppressWarnings("unchecked")
        List<String> lines = (List<String>) d.script("const out = [];"
                + " const walk = (el, depth) => {"
                + "   const own = [...el.childNodes].filter(n => n.nodeType === 3).map(n => n.textContent).join('').trim();"
                + "   out.push('  '.repeat(depth) + el.tagName.toLowerCase() + [...el.classList].sort().map(c => '.' + c).join('')"
                + "     + (own ? ' | ' + own : ''));"
                + "   for (const kid of el.children) walk(kid, depth + 1); };"
                + " const feed = document.querySelector('#feed'); if (feed) walk(feed, 0);"
                + " return out;");
        return String.join("\n", lines).replaceAll("(?<=[A-Za-z])" + suffix, "~").replaceAll("[0-9]", "#") + "\n";
    }

    /** The friend's post with two pictures, and a comment of one's own on it with a third; the
     *  friend's feed then reads the comment, which adds it to the post. */
    static void seedPosts(String url, String me, String friend, String post, String comment) throws Exception {
        Crypto crypto = Builder.initCrypto();
        UserContext b = NewsFeedViewTest.signInApi(url, friend, crypto);
        SocialFeed theirs = b.getSocialFeed().join().update().join();
        FileRef one = picture(b, theirs, POSTED, Color.ORANGE), two = picture(b, theirs, POSTED, Color.BLUE);
        SocialPost original = new SocialPost(friend, List.of(new Text(post), new Reference(one), new Reference(two)), POSTED,
                SocialPost.Resharing.Friends, Optional.empty(), List.of(), List.of());
        Pair<Path, FileWrapper> posted = theirs.createNewPost(original).join();
        b.shareReadAccessWith(posted.left, Set.of(b.getSocialState().join().getFriendsGroupUid())).join();

        UserContext a = NewsFeedViewTest.signInApi(url, me, crypto);
        SocialFeed mine = a.getSocialFeed().join().update().join();
        Multihash hash = original.contentHash(crypto.hasher).join();
        FileRef parent = new FileRef("/" + posted.left, posted.right.readOnlyPointer(), hash);
        FileRef three = picture(a, mine, COMMENTED, Color.GREEN);
        SocialPost reply = new SocialPost(me, List.of(new Text(comment), new Reference(three)), COMMENTED,
                SocialPost.Resharing.Friends, Optional.of(parent), List.of(), List.of());
        Pair<Path, FileWrapper> replied = mine.createNewPost(reply).join();
        a.shareReadAccessWith(replied.left, Set.of(a.getSocialState().join().getFriendsGroupUid())).join();

        NewsFeedViewTest.signInApi(url, friend, crypto).getSocialFeed().join().update().join();
    }

    /** A small PNG of one colour put with a post's media, given that picture as its thumbnail
     *  set here, so that the feed drawing a picture does not hang on the upload making one. */
    static FileRef picture(UserContext u, SocialFeed feed, LocalDateTime when, Color colour) throws Exception {
        BufferedImage img = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(colour);
        g.fillRect(0, 0, 64, 48);
        g.dispose();
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        ImageIO.write(img, "png", bout);
        byte[] png = bout.toByteArray();
        // a thumbnail is stored as a jpeg or a webp
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", jpeg);
        FileRef ref = feed.uploadMediaForPost(new AsyncReader.ArrayBacked(png), png.length, when, x -> {}).join().right;
        u.getByPath(ref.path).join().get()
                .updateThumbnail("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg.toByteArray()), u.network).join();
        return ref;
    }
}
