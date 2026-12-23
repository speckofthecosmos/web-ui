// What makes a post a share of another. A share is an ordinary post whose body is its words, then
// one Text item: this prefix, then a JSON object naming the original by its author and its path. It
// holds no key, so each reader's app opens the original with the reader's own access. Other apps
// show only item 0 of a body, and pass it by.

const PREFIX = "feed:share:v1:";
const KINDS = ["repost", "quote", "pointer"];

function makeMarker(kind, owner, path) {
    return PREFIX + JSON.stringify({kind: kind, owner: owner, path: path.startsWith("/") ? path : "/" + path});
}

// {kind, owner, path}, or null for anything that is not a marker of a post by its owner
function parseMarker(text) {
    if (typeof text !== "string" || ! text.startsWith(PREFIX))
        return null;
    let parsed;
    try {
        parsed = JSON.parse(text.substring(PREFIX.length));
    } catch (notJson) {
        return null;
    }
    if (parsed == null)
        return null;
    let {kind, owner, path} = parsed;
    if (! KINDS.includes(kind) || typeof owner !== "string" || owner.length == 0 || owner.includes("/") || typeof path !== "string")
        return null;
    let itsPosts = new RegExp("^/" + owner.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") + "/\\.posts/[0-9]{4}/[0-9]{1,2}/[^/]+\\.cbor$");
    return itsPosts.test(path) ? {kind: kind, owner: owner, path: path} : null;
}

/** What a post shares, as {kind, owner, path}, or null when it is not a share. A comment never is.
 *  A new object at each call. Never throws. */
function shareOf(socialPost) {
    try {
        if (socialPost == null || socialPost.parent.ref != null)
            return null;
        return socialPost.body.toArray([]).slice(1).map(item => parseMarker(item.inlineText())).find(share => share != null) || null;
    } catch (e) {
        console.log("unreadable share marker: " + e);
        return null;
    }
}

/** Whether a post was made for all of its author's followers, so that it may be reposted. */
function isForFollowers(socialPost) {
    return socialPost != null && socialPost.shareTo == peergos.shared.social.SocialPost.Resharing.Followers;
}

module.exports = {PREFIX, makeMarker, parseMarker, shareOf, isForFollowers};
