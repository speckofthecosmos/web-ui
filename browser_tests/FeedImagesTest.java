import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.display.Content;
import peergos.shared.display.FileRef;
import peergos.shared.display.Reference;
import peergos.shared.display.Text;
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

/** The pictures of a post as a grid: one picture whole at its own shape, two side by side, three
 *  as one tall and two stacked, four as two by two, and more as four with a count on the last.
 *  Each tile starts as the thumbnail that came with the post, and a tile the thumbnail is too
 *  small for swaps in the whole picture once it comes near the screen, two at a time at most.
 *
 *  A friend's posts of pictures of known sizes, each given a thumbnail of its shape 400 px on
 *  the long side as a browser upload makes, a video with a thumbnail, a panorama whose thumbnail is
 *  4000 x 10, and twenty posts of one
 *  picture each below them to scroll to.
 *
 *  Usage: java -cp ../server/Peergos.jar FeedImagesTest.java [engine] [peergos url]
 */
public class FeedImagesTest {

    static final LocalDateTime FIRST = LocalDateTime.of(2025, 11, 15, 12, 0, 0);

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-feed-images-"), headless)) {
            String s = String.format("%05d", System.currentTimeMillis() % 100000);
            String me = "maria" + s, friend = "anna" + s, folder = "Trip" + s;
            NewsFeedViewTest.seed(url, me, friend, folder);
            List<String> labels = seedPosts(url, friend, s);
            String one = "one " + s, tall = "tall " + s, two = "two " + s, three = "three " + s,
                    four = "four " + s, six = "six " + s, vid = "vid " + s, wide = "wide " + s;
            d.setWindowRect(1280, 900);

            NewsFeedViewTest.signIn(d, url, me);
            watchTiles(d);
            NewsFeedViewTest.openFeed(d);
            d.waitUntil("every post and its tiles", () -> {
                if (Boolean.TRUE.equals(d.script("const labels = arguments[0];"
                        + " const card = l => [...document.querySelectorAll('#feed .feed-card')]"
                        + "   .find(c => [...c.querySelectorAll('.post-content')].some(p => p.textContent.trim() === l));"
                        + " return labels.every(l => { const c = card(l); return c && c.querySelector('.feed-media__item'); });", labels)))
                    return true;
                GroupPostTest.refresh(d);
                return null;
            }, 180_000);

            // 10 - lazy: what has loaded so far was near the screen when it started
            double innerHeight = num(d.script("return innerHeight;"));
            lazySoFar(d, "right after the feed opens");
            long far = ((Number) d.script("return [...document.querySelectorAll('#feed .feed-card')]"
                    + " .filter(c => [...c.querySelectorAll('.post-content')].some(p => p.textContent.trim().startsWith('filler ')))"
                    + " .flatMap(c => [...c.querySelectorAll('.feed-media__item')])"
                    + " .filter(t => t.getBoundingClientRect().top - innerHeight > 600 && ['loading', 'full'].includes(t.getAttribute('data-full'))).length;")).longValue();
            if (far != 0)
                throw new AssertionError(far + " filler tiles more than 600 px below the screen are loading or loaded right after the feed opens");
            System.out.println("  ok   right after the feed opens no tile far below the screen has started on its whole picture");

            // 1 - one picture, whole, at its own shape, the box the same from the first frame
            d.waitUntil("the single picture's whole file", () -> "full".equals(d.script(
                    tiles(one) + " return ts.length === 1 ? ts[0].getAttribute('data-full') : null;")) ? true : null, 60_000);
            @SuppressWarnings("unchecked")
            Map<String, Object> m1 = (Map<String, Object>) d.script(tiles(one)
                    + " const t = ts[0], r = t.getBoundingClientRect(), c = card.getBoundingClientRect(), f = window.__tiles.first.get(t);"
                    + " const col = card.querySelector('.post-content').getBoundingClientRect();"
                    + " return {n: ts.length, w: r.width, h: r.height, col: col.width,"
                    + "   dl: (r.left - c.left) - f.left, dt: (r.top - c.top) - f.top, dw: r.width - f.width, dh: r.height - f.height,"
                    + "   natural: t.querySelector('img').naturalWidth};");
            GroupPostTest.expect(String.valueOf(num(m1.get("n"))), "1.0", "the single picture's tiles");
            near(num(m1.get("w")), num(m1.get("col")), 1, "the single picture's width against the post's column");
            near(num(m1.get("h")) / num(m1.get("w")), 800.0 / 1200, 0.01 * 800 / 1200, "the single picture's height over width");
            for (String k : List.of("dl", "dt", "dw", "dh"))
                near(num(m1.get(k)), 0, 1, "the single picture's box from its first frame to the whole picture (" + k + ")");
            GroupPostTest.expect(String.valueOf(num(m1.get("natural"))), "1200.0", "the single picture's natural width once whole");
            System.out.println("  ok   one picture fills the column at its own shape, its box the same from the first frame to the whole picture of 1200 px");

            // 2 - a tall one is cut at the bottom, at most 85% of the screen
            @SuppressWarnings("unchecked")
            Map<String, Object> m2 = (Map<String, Object>) d.script(tiles(tall)
                    + " const t = ts[0], img = t.querySelector('img'), st = getComputedStyle(img);"
                    + " return {h: t.getBoundingClientRect().height, fit: st.objectFit, pos: st.objectPosition};");
            near(num(m2.get("h")), Math.max(0.85 * innerHeight, 420), 1, "the tall picture's height");
            GroupPostTest.expect(String.valueOf(m2.get("fit")), "cover", "the tall picture's object-fit");
            GroupPostTest.expect(String.valueOf(m2.get("pos")), "50% 0%", "the tall picture's object-position");
            System.out.println("  ok   a tall picture is cut at the bottom at 85% of the screen");

            // 3 - two side by side in a 16:9 box
            @SuppressWarnings("unchecked")
            Map<String, Object> m3 = (Map<String, Object>) d.script(tiles(two) + rects());
            List<List<Number>> r3 = rectList(m3);
            GroupPostTest.expect(String.valueOf(r3.size()), "2", "the tiles of two");
            near(top(r3, 0), top(r3, 1), 1, "the tops of two");
            near(height(r3, 0), height(r3, 1), 1, "the heights of two");
            near(width(r3, 0), width(r3, 1), 1, "the widths of two");
            ratio(m3, "two");
            System.out.println("  ok   two pictures side by side, the same size, in a 16:9 box");

            // 4 - three: one tall on the left, two stacked on the right
            @SuppressWarnings("unchecked")
            Map<String, Object> m4 = (Map<String, Object>) d.script(tiles(three) + rects());
            List<List<Number>> r4 = rectList(m4);
            @SuppressWarnings("unchecked")
            List<Number> box4 = (List<Number>) m4.get("box");
            GroupPostTest.expect(String.valueOf(r4.size()), "3", "the tiles of three");
            near(height(r4, 0), box4.get(3).doubleValue(), 1, "the first of three against the box's height");
            near(left(r4, 1), left(r4, 2), 1, "the left edges of the second and third of three");
            if (top(r4, 2) < top(r4, 1) + height(r4, 1) - 1 || left(r4, 1) < left(r4, 0) + width(r4, 0))
                throw new AssertionError("The second and third of three should stack right of the first: " + r4);
            System.out.println("  ok   three pictures: one the box's height on the left, two stacked on the right");

            // 5 - four as two by two
            @SuppressWarnings("unchecked")
            Map<String, Object> m5 = (Map<String, Object>) d.script(tiles(four) + rects());
            twoByTwo(rectList(m5), "four");
            ratio(m5, "four");
            System.out.println("  ok   four pictures two by two in a 16:9 box");

            // 7 - four's tiles are under 400 x 1.2 wide, so the thumbnail does
            WebDriver.sleep(3000);
            Object states7 = d.script(tiles(four) + " return ts.map(t => t.getAttribute('data-full') + ' ' + Math.round(t.getBoundingClientRect().width)).join(', ');");
            for (String part : String.valueOf(states7).split(", "))
                if (! part.startsWith("thumb "))
                    throw new AssertionError("Each tile of four should stay on its thumbnail: " + states7);
            System.out.println("  ok   a tile the thumbnail covers keeps it (" + states7 + ")");

            // 8 - the video keeps its thumbnail and wears its mark
            Object v = d.script(tiles(vid) + " return ts.length + ' ' + ts[0].getAttribute('data-full') + ' ' + !! ts[0].querySelector('.media-mark');");
            GroupPostTest.expect(String.valueOf(v), "1 thumb true", "the video's tile: count, state, mark");
            System.out.println("  ok   a video keeps its thumbnail and wears its mark");

            // 9 - the rule
            Object rule = d.script("const pm = " + Page.VUE + ".of(document.querySelector('#feed .feed-media'));"
                    + " const fake = (mime, size) => ({getFileProperties: () => ({mimeType: mime, sizeHigh: () => 0, sizeLow: () => size})});"
                    + " return pm.wantsFull(fake('image/png', 21 * 1024 * 1024), 722, 400) + ' ' + pm.wantsFull(fake('image/png', 1024 * 1024), 722, 400);");
            GroupPostTest.expect(String.valueOf(rule), "false true", "wantsFull for 21 MiB and for 1 MiB in a 722 px box");
            System.out.println("  ok   a picture over 20 MiB is never fetched whole; one of 1 MiB in a 722 px box is");

            // 11 - the hook PostDropPasteTest finds a post's picture by
            if (! Boolean.TRUE.equals(d.script("return !! document.querySelector('#feed .feed-media__item img');")))
                throw new AssertionError("No .feed-media__item img in the feed");
            System.out.println("  ok   a post's picture is still a .feed-media__item img");

            // 6 - six: four tiles, +2 on the fourth, which opens the gallery at the fourth of six
            Object more = d.script(tiles(six) + " const m = ts[3] && ts[3].querySelector('.feed-media__more');"
                    + " return ts.length + ' ' + (m ? m.textContent.trim() : null);");
            GroupPostTest.expect(String.valueOf(more), "4 +2", "six's tiles and the count on the fourth");
            @SuppressWarnings("unchecked")
            Map<String, Object> m6 = (Map<String, Object>) d.script(tiles(six) + rects());
            twoByTwo(rectList(m6), "six");
            d.script(tiles(six) + " ts[3].querySelector('.feed-media__more').click(); return 1;");
            d.waitForScript("the gallery", "!!document.querySelector('.pg-gallery')", 30_000);
            Object at = d.script("const g = " + Page.VUE + ".owner(document.querySelector('.pg-gallery'));"
                    + " return g.fileIndex + ' of ' + g.showableFiles.length;");
            GroupPostTest.expect(String.valueOf(at), "3 of 6", "the gallery opened from +2");
            d.script(Page.VUE + ".owner(document.querySelector('.pg-gallery')).close(); return 1;");
            d.waitForScript("the gallery closed", "!document.querySelector('.pg-gallery')", 10_000);
            System.out.println("  ok   six pictures show four, the fourth saying +2, which opens the gallery at the fourth of six");

            // 10 - scrolled to the end, each filler loads whole while on the screen, two at a time at most;
            // a step down waits for the fillers on the screen to be whole
            String fillers = "[...document.querySelectorAll('#feed .feed-card')]"
                    + " .filter(c => [...c.querySelectorAll('.post-content')].some(p => p.textContent.trim().startsWith('filler ')))"
                    + " .flatMap(c => [...c.querySelectorAll('.feed-media__item')])";
            d.waitUntil("the end of the feed", () -> {
                lazySoFar(d, "while scrolling");
                return Boolean.TRUE.equals(d.script("const fs = " + fillers + ";"
                        + " const onScreen = fs.filter(t => { const r = t.getBoundingClientRect(); return r.bottom > 0 && r.top < innerHeight; });"
                        + " if (onScreen.some(t => t.getAttribute('data-full') !== 'full')) return false;"
                        + " if (Math.ceil(scrollY + innerHeight) >= document.documentElement.scrollHeight - 1) return true;"
                        + " window.scrollBy(0, 500); return false;")) ? true : null;
            }, 180_000);
            Object reached = d.script("const fs = " + fillers + "; return fs.length + ' ' + window.__tiles.fulls.size;");
            GroupPostTest.expect(String.valueOf(reached), "20 20", "the filler tiles, and how many of them were whole while near the screen");
            lazySoFar(d, "at the end");
            System.out.println("  ok   scrolled to the end every filler picture loads whole near the screen, and never more than two at once ("
                    + d.script("return window.__tiles.maxLoading;") + " at most)");

            // 12 - what has been scrolled past goes back to its thumbnail and out of the cache
            Object kept = d.script("return " + Page.VUE + ".of(document.querySelector('#feed .feed-media')).fullCount();");
            if (num(kept) > 15)
                throw new AssertionError("After scrolling past 22 whole pictures the feed keeps " + kept + " of them, more than 15");
            Object back = d.script(tiles(one) + " const img = ts[0].querySelector('img');"
                    + " return ts[0].getAttribute('data-full') + ' ' + img.src.startsWith('data:');");
            GroupPostTest.expect(String.valueOf(back), "thumb true", "the single picture, scrolled far past: its state and whether it shows its thumbnail");
            d.script(tiles(one) + " ts[0].scrollIntoView({block: 'center'}); return 1;");
            d.waitUntil("the single picture whole again", () -> "full 1200".equals(d.script(tiles(one)
                    + " const img = ts[0].querySelector('img'); return ts[0].getAttribute('data-full') + ' ' + (img.complete ? img.naturalWidth : 0);")) ? true : null, 60_000);
            System.out.println("  ok   a picture scrolled far past is back on its thumbnail and whole again on return; "
                    + kept + " whole pictures kept after scrolling past 22");

            // 13 - a thumbnail claiming 4000 x 10 still gets a box a quarter as tall as wide
            @SuppressWarnings("unchecked")
            List<Number> w13 = (List<Number>) d.script(tiles(wide)
                    + " const r = ts[0].getBoundingClientRect(); return [r.width, r.height];");
            if (w13.get(1).doubleValue() < w13.get(0).doubleValue() / 4 - 1)
                throw new AssertionError("A 4000 x 10 thumbnail's tile should be at least a quarter as tall as wide: " + w13);
            System.out.println("  ok   a panorama's tile is at least a quarter as tall as it is wide (" + w13 + ")");
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    /** JS that finds the card whose post reads the label and sets ts to its tiles. */
    static String tiles(String label) {
        return "const card = [...document.querySelectorAll('#feed .feed-card')]"
                + " .find(c => [...c.querySelectorAll('.post-content')].some(p => p.textContent.trim() === " + NewsFeedViewTest.js(label) + "));"
                + " const ts = card ? [...card.querySelectorAll('.feed-media__item')] : [];";
    }

    /** JS returning the tiles' and the box's rects, each [left, top, width, height]. */
    static String rects() {
        return " const q = e => { const r = e.getBoundingClientRect(); return [r.left, r.top, r.width, r.height]; };"
                + " return {tiles: ts.map(q), box: q(card.querySelector('.feed-media'))};";
    }

    @SuppressWarnings("unchecked")
    static List<List<Number>> rectList(Map<String, Object> m) {
        return (List<List<Number>>) m.get("tiles");
    }

    static double left(List<List<Number>> r, int i) { return r.get(i).get(0).doubleValue(); }
    static double top(List<List<Number>> r, int i) { return r.get(i).get(1).doubleValue(); }
    static double width(List<List<Number>> r, int i) { return r.get(i).get(2).doubleValue(); }
    static double height(List<List<Number>> r, int i) { return r.get(i).get(3).doubleValue(); }

    static void ratio(Map<String, Object> m, String what) {
        @SuppressWarnings("unchecked")
        List<Number> box = (List<Number>) m.get("box");
        near(box.get(2).doubleValue() / box.get(3).doubleValue(), 16.0 / 9, 0.01 * 16 / 9, "the box of " + what + " as width over height");
    }

    static void twoByTwo(List<List<Number>> r, String what) {
        GroupPostTest.expect(String.valueOf(r.size()), "4", "the tiles of " + what);
        near(top(r, 0), top(r, 1), 1, what + ": tops of the first row");
        near(top(r, 2), top(r, 3), 1, what + ": tops of the second row");
        near(left(r, 0), left(r, 2), 1, what + ": lefts of the first column");
        near(left(r, 1), left(r, 3), 1, what + ": lefts of the second column");
        if (top(r, 2) < top(r, 0) + height(r, 0) - 1 || left(r, 1) < left(r, 0) + width(r, 0) - 1)
            throw new AssertionError(what + " should be two by two: " + r);
        for (int i = 1; i < 4; i++) {
            near(width(r, i), width(r, 0), 1, what + ": tile widths");
            near(height(r, i), height(r, 0), 1, what + ": tile heights");
        }
    }

    /** Every tile that started on its whole picture so far did so within 600 px of the screen,
     *  and no more than two were loading at once. */
    static void lazySoFar(WebDriver d, String when) {
        @SuppressWarnings("unchecked")
        Map<String, Object> t = (Map<String, Object>) d.script("const T = window.__tiles;"
                + " return {max: T.maxLoading, far: T.loads.filter(l => l.below > 650).map(l => l.label + ' ' + Math.round(l.below))};");
        if (num(t.get("max")) > 2)
            throw new AssertionError("More than two tiles were loading at once " + when + ": " + t.get("max"));
        if (! ((List<?>) t.get("far")).isEmpty())
            throw new AssertionError("Tiles started loading more than 600 px below the screen " + when + ": " + t.get("far"));
    }

    /** Keeps, for every tile, its box relative to its card when it first appears, the most tiles
     *  loading at once, and where each tile was when it started loading. */
    static void watchTiles(WebDriver d) {
        d.script("if (window.__tiles) return 1;"
                + " const T = window.__tiles = {first: new WeakMap(), maxLoading: 0, loads: [], fulls: new Set()};"
                + " const label = el => { const c = el.closest('.feed-card'), p = c && c.querySelector('.post-content'); return p ? p.textContent.trim() : ''; };"
                + " const scan = () => {"
                + "   document.querySelectorAll('.feed-media__item').forEach(el => { if (T.first.has(el)) return;"
                + "     const c = el.closest('.feed-card'); if (! c) return;"
                + "     const r = el.getBoundingClientRect(), b = c.getBoundingClientRect();"
                + "     T.first.set(el, {left: r.left - b.left, top: r.top - b.top, width: r.width, height: r.height}); });"
                + "   T.maxLoading = Math.max(T.maxLoading, document.querySelectorAll('.feed-media__item[data-full=loading]').length); };"
                + " new MutationObserver(ms => {"
                + "   for (const m of ms) if (m.type === 'attributes' && m.target.getAttribute('data-full') === 'loading' && m.oldValue !== 'loading')"
                + "     T.loads.push({label: label(m.target), below: m.target.getBoundingClientRect().top - innerHeight});"
                + "   for (const m of ms) if (m.type === 'attributes' && m.target.getAttribute('data-full') === 'full' && label(m.target).startsWith('filler '))"
                + "     T.fulls.add(label(m.target));"
                + "   scan(); }).observe(document.body, {childList: true, subtree: true, attributes: true, attributeFilter: ['data-full'], attributeOldValue: true});"
                + " return 1;");
    }

    static double num(Object o) {
        return ((Number) o).doubleValue();
    }

    static void near(double actual, double expected, double within, String what) {
        if (Math.abs(actual - expected) > within)
            throw new AssertionError(what + ": expected " + expected + " within " + within + " but was " + actual);
    }

    /** The friend's posts, oldest first: twenty fillers, the video, then six, four, three, two, tall, wide
     *  and one, so one is at the top. Returns every post's words. */
    static List<String> seedPosts(String url, String friend, String s) throws Exception {
        Crypto crypto = Builder.initCrypto();
        UserContext b = NewsFeedViewTest.signInApi(url, friend, crypto);
        SocialFeed feed = b.getSocialFeed().join().update().join();
        List<String> labels = new ArrayList<>();
        int[] minute = {0};
        java.util.function.BiConsumer<String, List<FileRef>> post = (label, refs) -> {
            LocalDateTime when = FIRST.plusMinutes(minute[0]++);
            List<Content> body = new ArrayList<>();
            body.add(new Text(label));
            for (FileRef r : refs)
                body.add(new Reference(r));
            SocialPost p = new SocialPost(friend, body, when, SocialPost.Resharing.Friends, Optional.empty(), List.of(), List.of());
            Pair<Path, FileWrapper> posted = feed.createNewPost(p).join();
            b.shareReadAccessWith(posted.left, Set.of(b.getSocialState().join().getFriendsGroupUid())).join();
            labels.add(label);
        };
        for (int i = 0; i < 20; i++)
            post.accept("filler " + i + " " + s, List.of(picture(b, feed, 1200, 800, i)));
        post.accept("vid " + s, List.of(video(b, feed)));
        post.accept("six " + s, pictures(b, feed, 6));
        post.accept("four " + s, pictures(b, feed, 4));
        post.accept("three " + s, pictures(b, feed, 3));
        post.accept("two " + s, pictures(b, feed, 2));
        post.accept("tall " + s, List.of(picture(b, feed, 600, 3000, 1)));
        post.accept("wide " + s, List.of(picture(b, feed, 4000, 10, 4000, 10, 4)));
        post.accept("one " + s, List.of(picture(b, feed, 1200, 800, 2)));
        return labels;
    }

    static List<FileRef> pictures(UserContext u, SocialFeed feed, int n) {
        List<FileRef> out = new ArrayList<>();
        for (int i = 0; i < n; i++)
            out.add(picture(u, feed, 1200, 800, i));
        return out;
    }

    /** A striped PNG of the given size put with a post's media, given a jpeg thumbnail of its
     *  shape 400 px on the long side, as a browser upload stores. */
    static FileRef picture(UserContext u, SocialFeed feed, int w, int h, int seed) {
        return picture(u, feed, w, h, w >= h ? 400 : Math.round(400f * w / h), w >= h ? Math.round(400f * h / w) : 400, seed);
    }

    /** The same with a thumbnail of the given size. */
    static FileRef picture(UserContext u, SocialFeed feed, int w, int h, int tw, int th, int seed) {
        try {
            byte[] png = encode(draw(w, h, seed), "png");
            byte[] thumb = encode(draw(tw, th, seed), "jpg");
            FileRef ref = feed.uploadMediaForPost(new AsyncReader.ArrayBacked(png), png.length, FIRST, x -> {}).join().right;
            u.getByPath(ref.path).join().get()
                    .updateThumbnail("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(thumb), u.network).join();
            return ref;
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** The start of an mp4, which is all that makes a file a video here, with a thumbnail. */
    static FileRef video(UserContext u, SocialFeed feed) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(new byte[] {0, 0, 0, 24});
            out.write("ftypisom\0\0\2\0isomiso2".getBytes(StandardCharsets.US_ASCII));
            out.write(new byte[1000]);
            byte[] mp4 = out.toByteArray();
            FileRef ref = feed.uploadMediaForPost(new AsyncReader.ArrayBacked(mp4), mp4.length, FIRST, x -> {}).join().right;
            u.getByPath(ref.path).join().get()
                    .updateThumbnail("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(encode(draw(400, 225, 3), "jpg")), u.network).join();
            return ref;
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    static BufferedImage draw(int w, int h, int seed) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        for (int i = 0; i < 4; i++) {
            g.setColor(new Color((60 * i + 40 * seed) % 256, 200 - 40 * i, 120));
            g.fillRect(i * w / 4, 0, w / 4 + 1, h);
        }
        g.dispose();
        return img;
    }

    static byte[] encode(BufferedImage img, String format) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }
}
