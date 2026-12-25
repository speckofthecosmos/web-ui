import java.nio.file.*;
import java.util.*;

/** Refreshing the page of someone who ticked Stay logged in does not show the sign-in form.
 *
 *  The app signs them back in by itself. A form drawn meanwhile takes the focus in its username
 *  field, a password manager opens its card on it, and the form's going leaves that card over the
 *  page. The same goes for a field still focused when signing in by hand takes the form away.
 *
 *  So: from the page's first moment until the drive shows, no username or password field is in the
 *  document - on an ordinary refresh, and with the first of the server's replies held back for a
 *  while. With no saved session the form does appear, with the username field focused. And a
 *  field left focused is let go of before signing in by hand takes the form away.
 *
 *  What was in the document is read from a recorder that the proxy puts ahead of the page's own
 *  scripts, which runs again on each load: its mutation observer sees a field that is drawn and
 *  gone again before any poll could.
 *
 *  Usage: java -cp ../server/Peergos.jar StayLoggedInRefreshTest.java [engine] [peergos url]
 */
public class StayLoggedInRefreshTest {

    static final String FIELDS = "input[name=username], input[type=password]";

    static final String FRESH = "{\"fields\": 0, \"blurredWhileInDocument\": 0, \"at\": []}";

    /** Kept in sessionStorage, which a reload keeps, and which carries on through the page's own reloads: the
     *  test starts it afresh before it navigates. */
    static final String RECORDER = "(function () {"
            + " var fields = '" + FIELDS + "';"
            + " var rec; try { rec = JSON.parse(sessionStorage.getItem('__rec')); } catch (e) {}"
            + " if (! rec) rec = JSON.parse('" + FRESH + "');"
            + " var save = function () { try { sessionStorage.setItem('__rec', JSON.stringify(rec)); } catch (e) {} };"
            + " save();"
            // a delay the test asks for, as a moment before which the page's own requests are not sent:
            // the service worker answers many of them from what it kept, so the proxy can't hold them back
            + " var hold = function () { return +(sessionStorage.getItem('__hold') || 0) - Date.now(); };"
            + " var realFetch = window.fetch;"
            + " window.fetch = function () { var a = arguments, self = this, wait = hold();"
            + "   return wait > 0 ? new Promise(function (ok) { setTimeout(ok, wait); }).then(function () { return realFetch.apply(self, a); }) : realFetch.apply(self, a); };"
            + " var realSend = XMLHttpRequest.prototype.send;"
            + " XMLHttpRequest.prototype.send = function () { var a = arguments, self = this, wait = hold();"
            + "   if (wait > 0) setTimeout(function () { realSend.apply(self, a); }, wait); else realSend.apply(self, a); };"
            + " new MutationObserver(function (records) {"
            + "   records.forEach(function (r) { r.addedNodes.forEach(function (n) {"
            + "     if (n.nodeType === 1 && (n.matches(fields) || n.querySelector(fields))) { rec.fields++; rec.at.push(Date.now()); save(); } }); }); })"
            + "   .observe(document, {childList: true, subtree: true});"
            + " window.addEventListener('blur', function (e) {"
            + "   var t = e.target; if (t && t.nodeType === 1 && t.matches && t.matches(fields) && t.isConnected) { rec.blurredWhileInDocument++; save(); } }, true);"
            + "})();";

    static final String RESET = "sessionStorage.setItem('__rec', '" + FRESH.replace("\\\"", "\"") + "'); return 1;";

    static final String READ = "return JSON.parse(sessionStorage.getItem('__rec'))";

    public static void main(String[] args) throws Exception {
        try {
            run(args);
        } catch (AssertionError e) {
            System.out.println(e.getMessage());
            System.exit(1);
        }
    }

    public static void run(String[] args) throws Exception {
        String engine = args.length > 0 ? args[0] : "firefox";
        String given = args.length > 1 ? args[1] : null;
        boolean headless = ! "0".equals(System.getenv("HEADLESS"));
        Path serverDir = Paths.get("..", "server").toAbsolutePath().normalize();
        Server own = given == null ? Server.start(serverDir) : null;
        String upstream = own != null ? own.url() : given;
        Fixtures.Account me = Fixtures.account(upstream);
        Proxy proxy = new Proxy(0, java.net.URI.create(upstream));
        proxy.injectIntoPages(RECORDER);
        proxy.start();
        String url = "http://localhost:" + proxy.port();
        try (WebDriver d = Browsers.launch(Browsers.engine(engine), Temp.directory("peergos-stay-refresh-"), headless)) {
            d.setWindowRect(1280, 900);

            // signing in by hand, with Stay logged in ticked: no field is left focused as the form goes
            d.navigate(url + "/");
            d.waitForScript("the sign in form", "document.querySelector('input[name=username]')", 60_000);
            d.waitForScript("the username field focused", "document.activeElement && document.activeElement.name === 'username'", 10_000);
            d.script(RESET);
            d.script("document.querySelector('input[name=stayLoggedIn]').click(); return 1;");
            Page.login(d, me.name(), me.password());
            d.waitForScript("the drive", "!!document.querySelector('.drive-view')", 120_000);
            Object blurred = d.script(READ + ".blurredWhileInDocument");
            Object active = d.script("return document.activeElement ? document.activeElement.tagName : null");
            // each scenario is run whatever the last one found, and what failed is said together
            List<String> failures = new ArrayList<>();
            if (! (blurred instanceof Number) || ((Number) blurred).intValue() < 1)
                failures.add("The focused field should be let go of while it is still in the page, before signing in takes the form away: blurred " + blurred + " times");
            else if ("INPUT".equals(active))
                failures.add("A field of the removed form is still the active element: " + active);
            else
                System.out.println("  ok   signing in by hand lets go of the focused field before the form goes");

            // a refresh
            if (refresh(d, proxy, me.name(), "a refresh", 0, failures))
                System.out.println("  ok   a refresh signs back in with no sign-in field in the page at any moment");

            // a refresh with the server's first replies held back
            if (refresh(d, proxy, me.name(), "a refresh with the server's replies held back", 6_000, failures))
                System.out.println("  ok   a refresh with the network load held back 6 s: still no sign-in field");

            // signed in without Stay logged in, a refresh asks for the sign in, at the username
            Page.logout(d);
            d.waitForScript("the username field focused", "document.activeElement && document.activeElement.name === 'username'", 10_000);
            d.waitForScript("the sign in button", "[...document.querySelectorAll('button')].some(b => b.textContent.trim() === 'Sign in')", 60_000);
            Page.login(d, me.name(), me.password());
            d.waitForScript("the drive", "!!document.querySelector('.drive-view')", 120_000);
            d.navigate(url + "/");
            d.waitForScript("the sign in form", "document.querySelector('input[name=username]')", 60_000);
            d.waitForScript("the username field focused", "document.activeElement && document.activeElement.name === 'username'", 10_000);
            System.out.println("  ok   with no saved session the form appears, the username field focused");
            if (! failures.isEmpty())
                throw new AssertionError("FAILED: " + String.join(" | ", failures));
            System.out.println("PASS");
        } finally {
            proxy.stop();
            if (own != null)
                own.close();
        }
    }

    /** Reloads the signed in page and waits for the drive; no sign-in field may have been in the page. */
    static boolean refresh(WebDriver d, Proxy proxy, String me, String what, long holdMillis, List<String> failures) {
        d.script(RESET);
        d.script("sessionStorage.setItem('__hold', String(Date.now() + arguments[0])); return 1;", holdMillis);
        d.navigate(d.script("return location.href") + "");
        d.waitUntil(what + ": the drive", () -> {
            Object seen = d.scriptQuiet("return !!document.querySelector('.drive-view')");
            return Boolean.TRUE.equals(seen) ? true : null;
        }, 180_000);
        Object fields = d.script(READ + ".fields");
        if (! (fields instanceof Number) || ((Number) fields).intValue() != 0) {
            failures.add(what + ": a sign-in field was drawn " + fields + " time(s) before the drive showed");
            return false;
        }
        Object who = d.script("const r = " + Page.VUE + ".root(); return r && r.$store.state.context ? '' + r.$store.state.context.username : null");
        if (! me.equals(who)) {
            failures.add(what + ": the page should end signed in as " + me + " on the drive, not " + who);
            return false;
        }
        return true;
    }
}
