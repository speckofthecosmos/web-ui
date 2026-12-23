import peergos.server.Builder;
import peergos.shared.Crypto;
import peergos.shared.display.Reference;
import peergos.shared.social.*;
import peergos.shared.user.*;
import peergos.shared.user.fs.FileWrapper;
import peergos.shared.util.Pair;
import peergos.shared.util.Serialize;

import java.nio.file.*;
import java.util.*;

/** The New Post box takes images dropped onto its dialog and pasted into its text. They are
 *  attached as the Upload Media button attaches them, after what is already attached, under
 *  names that differ; a file dropped over the dialog lights the text box, and is never opened
 *  by the browser. Only images, sound and video count, and only for a new post or a reply.
 *
 *  Usage: java -cp ../server/Peergos.jar PostDropPasteTest.java [engine] [peergos url]
 */
public class PostDropPasteTest {

    /** Page functions: a real File of a small drawn PNG, a DataTransfer holding some files and
     *  text, and an event of that kind sent to an element, answering whether the page kept the
     *  browser from acting on it. */
    static final String TOOLS =
            "const png = (name) => { const c = document.createElement('canvas'); c.width = c.height = 64;"
            + " const x = c.getContext('2d'); x.fillStyle = '#c33'; x.fillRect(0, 0, 64, 64); x.fillStyle = '#fff'; x.fillRect(8, 8, 24, 24);"
            + " const b = atob(c.toDataURL('image/png').split(',')[1]); const u = new Uint8Array(b.length);"
            + " for (let i = 0; i < b.length; i++) u[i] = b.charCodeAt(i); return new File([u], name, {type: 'image/png'}); };"
            + "const send = (el, type, files, text) => { const dt = new DataTransfer(); files.forEach(f => dt.items.add(f));"
            + " if (text) dt.setData('text/plain', text);"
            + " let e; if (type === 'paste') { e = new ClipboardEvent('paste', {bubbles: true, cancelable: true});"
            + "   Object.defineProperty(e, 'clipboardData', {value: dt}); }" // Firefox drops the clipboard an event is built with
            + " else e = new DragEvent(type, {bubbles: true, cancelable: true, dataTransfer: dt});"
            + " el.dispatchEvent(e); return e.defaultPrevented; };"
            + "const box = () => document.querySelector('#social-post-text'), dialog = () => document.querySelector('.social-post__dialog');";
    static final String LISTED = "[...document.querySelectorAll('.social-post__files li')].map(li => li.textContent.trim()).join('|')";
    static final String LIT = "box().classList.contains('social-post__text--drop') && getComputedStyle(box()).outlineStyle === 'dashed'";

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-post-drop-"), headless)) {
            String s = Long.toString(System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s, withImage = "A picture dropped " + s, withTwo = "Two pasted " + s;
            Crypto crypto = Builder.initCrypto();
            NewsFeedViewTest.seed(url, alice, bob, "Trip" + s);
            d.setWindowRect(1280, 900);

            NewsFeedViewTest.signIn(d, url, alice);
            NewsFeedViewTest.openFeed(d);
            openComposer(d);
            d.script("window.__here = location.href; window.__marker = 'same page'; return 1;");

            // a file dragged over the dialog
            d.script(TOOLS + "send(box(), 'dragenter', [png('over.png')]); return send(box(), 'dragover', [png('over.png')]);");
            d.waitForScript("the text box lit", w(LIT), 10_000);
            d.script(TOOLS + "send(box(), 'dragleave', [png('over.png')]); return 1;");
            d.waitForScript("the text box back to normal", w("!box().classList.contains('social-post__text--drop')"), 10_000);
            d.script(TOOLS + "send(dialog(), 'dragover', [png('over.png')]); return 1;");
            d.waitForScript("the text box lit by a drag over the dialog", w(LIT), 10_000);
            d.script(TOOLS + "send(dialog(), 'drop', [png('over.png')]); return 1;");
            d.waitForScript("the text box back to normal after a drop", w("!box().classList.contains('social-post__text--drop')"), 10_000);
            d.script(TOOLS + "send(dialog(), 'dragover', [png('over.png')]); return 1;");
            d.waitForScript("lit again", w(LIT), 10_000);
            d.script(TOOLS + "send(dialog(), 'dragend', []); return 1;");
            d.waitForScript("the text box back to normal after the drag was cancelled", w("!box().classList.contains('social-post__text--drop')"), 10_000);
            System.out.println("  ok   dragging a file over the dialog lights the text box, and leaving, dropping or cancelling puts it out");
            cancel(d);

            // a file the box does not take
            openComposer(d);
            Object kept = d.script(TOOLS + "return send(dialog(), 'drop', [new File(['not a picture'], 'notes.txt', {type: 'text/plain'})]);");
            expect(String.valueOf(kept), "true", "a drop of a text file is kept from opening in the browser");
            expect(String.valueOf(d.script("return " + LISTED)), "", "what a dropped .txt file attached");
            System.out.println("  ok   a dropped .txt file is not attached");

            // text on the clipboard pastes as before
            Object textPrevented = d.script(TOOLS + "return send(box(), 'paste', [], 'just words');");
            expect(String.valueOf(textPrevented), "false", "a paste of text alone left to the text box");
            expect(String.valueOf(d.script("return " + LISTED)), "", "what a paste of text attached");
            System.out.println("  ok   pasted plain text is left for the text box and attaches nothing");

            // an image on the clipboard
            Object imagePrevented = d.script(TOOLS + "return send(box(), 'paste', [png('image.png')]);");
            expect(String.valueOf(imagePrevented), "true", "a paste of an image taken over");
            d.waitForScript("the pasted image listed", LISTED + " === 'pasted-1.png'", 10_000);
            expect(String.valueOf(d.script("return document.querySelector('#social-post-text').value")), "", "the text after pasting an image");
            System.out.println("  ok   a pasted image is listed as attached and nothing is inserted into the text");

            // a second image under the same name
            d.script(TOOLS + "send(box(), 'paste', [png('image.png')]); return 1;");
            d.waitForScript("both pasted images listed", LISTED + " === 'pasted-1.png|pasted-2.png'", 10_000);
            System.out.println("  ok   two pasted images both named image.png are both listed, under names that differ");
            cancel(d);

            // one drop, then one paste of an image with text beside it
            openComposer(d);
            d.script(TOOLS + "send(dialog(), 'drop', [png('first.png')]); return 1;");
            d.waitForScript("the dropped image listed", LISTED + " === 'first.png'", 10_000);
            Object mixed = d.script(TOOLS + "return send(box(), 'paste', [png('image.png')], 'copied with the picture');");
            expect(String.valueOf(mixed), "true", "a paste of an image with text taken over");
            d.waitForScript("both listed", LISTED + " === 'first.png|pasted-1.png'", 10_000);
            expect(String.valueOf(d.script("return document.querySelector('#social-post-text').value")), "", "the text after pasting an image with text");
            System.out.println("  ok   one drop then one paste gives two attachments, and the text with a pasted image is not pasted");
            cancel(d);

            // a dropped image, posted
            openComposer(d);
            Object dropKept = d.script(TOOLS + "return send(dialog(), 'drop', [png('dropped.png')]);");
            expect(String.valueOf(dropKept), "true", "a dropped image kept from opening in the browser");
            d.waitForScript("the dropped image listed", LISTED + " === 'dropped.png'", 10_000);
            expect(String.valueOf(d.script("return location.href === window.__here && window.__marker === 'same page'")), "true", "the page left in place");
            // posted with the composer's default, Friends, which the other member gets (below)
            expect(String.valueOf(d.script("const o = document.querySelector('#friends-option'); return !!o && o.checked && o.value")),
                    "Friends", "the audience picked when the composer opens");
            NewsFeedViewTest.composer(d, withImage, false);
            d.waitForScript("the post's image", "(() => { let n = [...document.querySelectorAll('.post-content')].find(p => p.textContent.includes(" + NewsFeedViewTest.js(withImage) + "));"
                    + " while (n && !n.querySelector('.feed-media__item img')) n = n.parentElement; return !!n; })()", 120_000);
            System.out.println("  ok   a dropped image is attached, the page did not navigate, and the post shows the image");

            Page.logout(d);
            expectMedia(url, crypto, bob, withImage, 1);
            System.out.println("  ok   the post, sent with the default audience Friends, reached " + bob + " holding one media reference");

            // two pasted images with the same name, posted
            NewsFeedViewTest.signIn(d, url, alice);
            NewsFeedViewTest.openFeed(d);
            openComposer(d);
            d.script(TOOLS + "send(box(), 'paste', [png('image.png')]); send(box(), 'paste', [png('image.png')]); return 1;");
            d.waitForScript("both pasted images listed", LISTED + " === 'pasted-1.png|pasted-2.png'", 10_000);
            NewsFeedViewTest.composer(d, withTwo, false);
            GroupPostTest.waitInFeed(d, withTwo);
            Page.logout(d);
            expectMedia(url, crypto, bob, withTwo, 2);
            System.out.println("  ok   both of two pasted images named image.png arrive in the post");

            // editing: nothing to attach to
            NewsFeedViewTest.signIn(d, url, alice);
            NewsFeedViewTest.openFeed(d);
            GroupPostTest.waitInFeed(d, withImage);
            NewsFeedViewTest.openPostMenu(d, withImage);
            NewsFeedViewTest.menuItem(d, "Edit");
            d.waitForScript("the post to edit", "(document.querySelector('#social-post-text') || {}).value === " + NewsFeedViewTest.js(withImage), 30_000);
            Object editKept = d.script(TOOLS + "return send(dialog(), 'drop', [png('late.png')]);");
            expect(String.valueOf(editKept), "true", "a drop onto the editor kept from opening in the browser");
            expect(String.valueOf(d.script("return " + LISTED + " + '|' + document.querySelectorAll('.social-post__media').length")), "|0", "what a drop onto the editor attached");
            System.out.println("  ok   a drop onto the editor of an existing post attaches nothing");
            cancel(d);
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    /** An expression for waitForScript that may use the page functions above. */
    static String w(String expression) {
        return "(() => {" + TOOLS + " return " + expression + "; })()";
    }

    static void openComposer(WebDriver d) {
        d.script("[...document.querySelectorAll('button')].find(b => b.textContent.trim() === 'New Post').click(); return 1;");
        d.waitForScript("the composer", "!!document.querySelector('#social-post-text')", 30_000);
        // the space left is read as the page opens, and a file offered before then has none to go in
        d.waitForScript("the account's quota read", "(() => { const v = " + Page.VUE + ".of(document.querySelector('.newsfeed-view'));"
                + " return String(v.$store.state.quotaBytes) !== '0'; })()", 60_000);
    }

    static void cancel(WebDriver d) {
        d.script("[...document.querySelectorAll('.social-post button')].find(b => b.textContent.trim() === 'Cancel').click(); return 1;");
        d.waitForScript("the composer closed", "!document.querySelector('#social-post-text')", 30_000);
    }

    static void expect(String actual, String expected, String what) {
        if (! expected.equals(actual))
            throw new AssertionError(what + ": expected '" + expected + "' but was '" + actual + "'");
    }

    /** The post, read without the page by a friend of its author, has the text and that many media references. */
    static void expectMedia(String url, Crypto crypto, String user, String text, int count) throws Exception {
        UserContext u = NewsFeedViewTest.signInApi(url, user, crypto);
        long end = System.currentTimeMillis() + 60_000;
        while (true) {
            SocialFeed feed = u.getSocialFeed().join().update().join();
            List<SharedItem> items = feed.getShared(0, feed.getFeedSize(), u.crypto, u.network).join();
            for (Pair<SharedItem, FileWrapper> p : u.getFiles(items).join()) {
                if (! p.right.getFileProperties().isSocialPost())
                    continue;
                SocialPost post = Serialize.parse(p.right, SocialPost::fromCbor, u.network, u.crypto).join();
                if (post.body.get(0).inlineText().equals(text)) {
                    long media = post.body.stream().filter(c -> c instanceof Reference).count();
                    if (media != count)
                        throw new AssertionError("the post holds " + media + " media references, not " + count);
                    return;
                }
            }
            if (System.currentTimeMillis() > end)
                throw new AssertionError(user + "'s feed was never sent " + text);
            Thread.sleep(2000);
        }
    }
}
