// The pages shown over the feed, by their address: {app: "Post", args: {post}} is a post's own
// page and {app: "Profile", args: {name}} a member's. An address is anyone's input, so only one
// that can name a post or a member becomes a page; any other opens the plain feed.

const POST = /^\/?([a-z0-9_-]+\/\.posts\/[0-9]{4}\/[0-9]{1,2}\/[^\/]+\.cbor)$/;
const NAME = /^[a-z0-9_-]+$/;

/** Whether the app of an address is one of the pages. */
function isFeedPage(app) {
    return app === "Post" || app === "Profile";
}

/** What the store keeps as feedPage: {kind: 'post', path} with no leading slash on the path,
 *  as the feed's rows have it, {kind: 'profile', name}, or null for the feed itself. */
function feedPageOf(app, args) {
    if (args == null)
        return null;
    if (app === "Post" && typeof args.post === "string") {
        let found = POST.exec(args.post);
        return found == null ? null : {kind: 'post', path: found[1]};
    }
    if (app === "Profile" && typeof args.name === "string" && NAME.test(args.name))
        return {kind: 'profile', name: args.name};
    return null;
}

module.exports = {isFeedPage, feedPageOf};
