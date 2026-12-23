// Who shared a post, for the line under it. Nothing keeps this: it is worked out from the markers in
// the shares this reader was sent, so each reader's line can differ.
const { shareOf } = require("./marker.js");
const { createdAt } = require("../../components/social/feed-time.js");

// the reader's list waits for the feed's first read; a slice of posts takes a second or two
const LIST_TIMEOUT_MS = 30000;
const READ_TIMEOUT_MS = 20000;
const SLICE = 40;

/** Map of an original's path, as its marker has it, to {reposted: [names], pointed: [names]}. A repost
 *  or a quote counts as reposted. Each name is there once, in the order of shares, and the reader (me)
 *  is "you". shares: [{sharer, share}], newest first, share as shareOf gives it. */
function linkbacks(shares, me) {
    let byPath = new Map();
    shares.forEach(({sharer, share}) => {
        if (! byPath.has(share.path))
            byPath.set(share.path, {reposted: [], pointed: []});
        let names = byPath.get(share.path)[share.kind === "pointer" ? "pointed" : "reposted"];
        let name = sharer === me ? "you" : sharer;
        if (! names.includes(name))
            names.push(name);
    });
    return byPath;
}

/** The share a post is, as {sharer, share, at}, or null. at: when it was made. */
function shareIn(sharer, socialPost) {
    let share = shareOf(socialPost);
    return share == null ? null : {sharer: sharer, share: share, at: Number(createdAt(socialPost))};
}

/** A client's future, or a promise, as a promise that fails once it has taken too long. */
function limited(future, millis) {
    return new Promise((resolve, reject) => {
        let timer = setTimeout(() => reject("timed out"), millis);
        let settle = (how, result) => { clearTimeout(timer); how(result); return null; };
        if (future instanceof Promise)
            future.then(r => settle(resolve, r), e => settle(reject, e));
        else
            future.thenApply(r => settle(resolve, r)).exceptionally(t => settle(reject, t));
    });
}

async function readPost(context, file) {
    let props = file.getFileProperties();
    let data = convertToByteArray(new Int8Array(props.sizeLow()));
    let reader = await limited(file.getInputStream(context.network, context.crypto, props.sizeHigh(), props.sizeLow(), () => {}), READ_TIMEOUT_MS);
    await limited(reader.readIntoArray(data, 0, data.length), READ_TIMEOUT_MS);
    return peergos.shared.util.Serialize.parse(data, c => peergos.shared.social.SocialPost.fromCbor(c));
}

// {owner, month} of a post's path, or null for any other: posts are kept by the month they were made
function placeOf(path) {
    let parts = /^\/?([^/]+)\/\.posts\/([0-9]{4})\/([0-9]{1,2})\/[^/]+\.cbor$/.exec(path);
    return parts == null ? null : {owner: parts[1], month: Number(parts[2]) * 12 + Number(parts[3])};
}

/** Promise of every share of the post at path in the reader's own feed list, as shareIn gives them,
 *  but for those in the posts isLoaded(path) says the feed holds already. A post that can't be read is
 *  left out. deps: {context, feedItems() -> Promise of the list, isLoaded(path)} */
async function readShares({context, feedItems, isLoaded}, path) {
    let since = placeOf(path).month, seen = new Set();
    let items = (await limited(feedItems(), LIST_TIMEOUT_MS)).filter(item => {
        let place = placeOf(item.path);
        return place != null && place.month >= since && ! isLoaded(item.path) && ! seen.has(item.path) && seen.add(item.path);
    });
    let found = [];
    for (let i = 0; i < items.length; i += SLICE) {
        try {
            let pairs = (await limited(context.getFiles(peergos.client.JsUtil.asList(items.slice(i, i + SLICE))), READ_TIMEOUT_MS)).toArray([]);
            // an item that no longer opens can be answered with a folder over it
            found.push(...await Promise.all(pairs.filter(pair => ! pair.right.isDirectory())
                .map(pair => readPost(context, pair.right).then(post => shareIn(placeOf(pair.left.path).owner, post)).catch(e => null))));
        } catch (e) {
            console.log("Some posts were not read for who shared one: " + (e != null && e.getMessage ? e.getMessage() : e));
        }
    }
    return found.filter(s => s != null && s.share.path.replace(/^\//, "") === path.replace(/^\//, ""));
}

module.exports = {linkbacks, shareIn, readShares};
