import java.nio.file.*;

/** The composer, finished: under the text box a count of the characters, "N / 1000", from the
 *  900th on, in the error colour at 1000, where the box stops taking more; and on a phone the
 *  composer is a sheet the whole size of the screen, the text box taking the room the rest leaves,
 *  where on a desktop it stays the 480px dialog in the middle.
 *
 *  Usage: java -cp ../server/Peergos.jar ComposerFinishTest.java [engine] [peergos url]
 */
public class ComposerFinishTest {

    static final String BOX = "document.querySelector('#social-post-text')";
    static final String COUNT = "document.querySelector('.social-post__count')";
    /** The colour a variable resolves to here, as getComputedStyle writes colours. */
    static final String COLOUR = "const colour = (v) => { const p = document.createElement('span'); p.style.color = 'var(' + v + ')';"
            + " document.querySelector('.social-post__dialog').appendChild(p); const c = getComputedStyle(p).color; p.remove(); return c; };";
    static final String RECT = "const r = document.querySelector('.social-post__dialog').getBoundingClientRect(),"
            + " t = " + BOX + ".getBoundingClientRect(), w = innerWidth, h = innerHeight;";
    static final String SAY_RECT = "return 'dialog ' + [r.left, r.top, r.width, r.height].map(Math.round).join(',')"
            + " + ' box height ' + Math.round(t.height) + ' viewport ' + w + 'x' + h;";

    public static void main(String[] args) throws Exception {
        run(args);
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Server own = given == null ? Server.start(Paths.get("..", "server").toAbsolutePath().normalize()) : null;
        String url = own != null ? own.url() : given;
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-composer-finish-"), headless)) {
            String s = Long.toString(System.currentTimeMillis() % 100000);
            String alice = "alice" + s, bob = "bob" + s;
            NewsFeedViewTest.seed(url, alice, bob, "Trip" + s);
            d.setWindowRect(1280, 900);
            NewsFeedViewTest.signIn(d, url, alice);
            NewsFeedViewTest.openFeed(d);
            PostDropPasteTest.openComposer(d);

            // 1. the count
            setText(d, "a".repeat(899));
            WebDriver.sleep(300);
            GroupPostTest.expect(String.valueOf(d.script("return " + BOX + ".value.length + ' ' + !!" + COUNT + ";")), "899 false", "899 characters and a count");
            System.out.println("  ok   899 characters: no count");
            d.sendKeys(d.find("#social-post-text"), "b");
            waitForCount(d, "900 / 1000");
            String look = String.valueOf(d.script(COLOUR + " const c = " + COUNT + ", st = getComputedStyle(c), box = " + BOX + ".getBoundingClientRect(), r = c.getBoundingClientRect();"
                    + " const wrong = [];"
                    + " if (c.getAttribute('aria-live') !== 'polite') wrong.push('aria-live ' + c.getAttribute('aria-live'));"
                    + " if (st.color !== colour('--pg-muted')) wrong.push('colour ' + st.color);"
                    + " if (st.fontSize !== getComputedStyle(document.documentElement).getPropertyValue('--text-small').trim()) wrong.push('size ' + st.fontSize);"
                    + " if (r.top < box.bottom - 0.5) wrong.push('not under the box');"
                    + " if (Math.abs(r.right - box.right) > 1 || r.width >= box.width / 2) wrong.push('not at the right: ' + r.left + '-' + r.right + ' box ' + box.left + '-' + box.right);"
                    + " return wrong.join(', ') || 'ok';"));
            GroupPostTest.expect(look, "ok", "the count at 900");
            System.out.println("  ok   900 characters, typed: '900 / 1000' under the box, at its right, small, muted, polite live region");
            setText(d, "a".repeat(999));
            d.sendKeys(d.find("#social-post-text"), "c");
            waitForCount(d, "1000 / 1000");
            GroupPostTest.expect(String.valueOf(d.script(COLOUR + " return getComputedStyle(" + COUNT + ").color === colour('--pg-on-error');")), "true", "the count's colour at 1000");
            d.sendKeys(d.find("#social-post-text"), "d");
            WebDriver.sleep(300);
            GroupPostTest.expect(String.valueOf(d.script("return " + BOX + ".value.length + ' ' + " + COUNT + ".textContent.trim();")), "1000 1000 / 1000", "after one more key at 1000");
            System.out.println("  ok   1000 characters: '1000 / 1000' in the error colour, and one more key leaves 1000");

            // 2. a phone: the whole screen (headless Firefox may not go narrower than 500px; still under 600)
            d.setWindowRect(390, 844);
            try {
                d.waitForScript("the composer filling the phone's screen", "(() => { " + RECT
                        + " return Math.abs(r.left) <= 1 && Math.abs(r.top) <= 1 && Math.abs(r.width - w) <= 1 && Math.abs(r.height - h) <= 1"
                        + "   && t.height > h / 2; })()", 10_000);
            } catch (RuntimeException notASheet) {
                System.out.println("  " + d.script(RECT + SAY_RECT));
                throw notASheet;
            }
            String sheet = String.valueOf(d.script("const st = getComputedStyle(document.querySelector('.social-post__dialog'));"
                    + " return st.borderTopLeftRadius + ' ' + st.borderTopWidth + ' ' + getComputedStyle(document.querySelector('.social-post')).paddingTop;"));
            GroupPostTest.expect(sheet, "0px 0px 0px", "the sheet's radius, border and the mask's padding");
            System.out.println("  ok   a phone-sized window (asked 390x844): the composer is the viewport's size, square-cornered and borderless, its text box over half the height (" + d.script(RECT + SAY_RECT) + ")");

            // 3. a desktop: the dialog as it was
            d.setWindowRect(1280, 900);
            try {
                d.waitForScript("the composer 480px wide in the middle", "(() => { " + RECT
                        + " return Math.abs(r.width - 480) <= 1 && Math.abs(r.left + r.width / 2 - w / 2) <= 1 && Math.abs(r.top + r.height / 2 - h / 2) <= 1; })()", 10_000);
            } catch (RuntimeException notCentred) {
                System.out.println("  " + d.script(RECT + SAY_RECT));
                throw notCentred;
            }
            System.out.println("  ok   a 1280x900 window: the composer is 480px wide and centred (" + d.script(RECT + SAY_RECT) + ")");
            PostDropPasteTest.cancel(d);
            System.out.println("PASS");
        } finally {
            if (own != null)
                own.close();
        }
    }

    static void setText(WebDriver d, String text) {
        d.script("const t = " + BOX + "; t.value = arguments[0]; t.dispatchEvent(new Event('input', {bubbles: true})); return 1;", text);
    }

    static void waitForCount(WebDriver d, String expected) {
        try {
            d.waitForScript("the count reading " + expected, "(" + COUNT + " || {textContent: ''}).textContent.trim() === " + NewsFeedViewTest.js(expected), 10_000);
        } catch (RuntimeException wrong) {
            System.out.println("  the box holds " + d.script("return " + BOX + ".value.length;") + " characters, the count reads '"
                    + d.script("return " + COUNT + " ? " + COUNT + ".textContent.trim() : '(none)';") + "'");
            throw wrong;
        }
    }
}
