// The post a share names, opened with the reader's own access. Peergos gives the same empty answer
// for a post that is deleted, private or out of reach, so what else the app knows tells them apart.
const localServer = require("../localserver/index.js");

const GIVE_UP_MS = 20_000;

// the groups come with the first reading of the people, and everyone has some, so none means unread
function peopleKnown(socialData) {
    return Object.keys(socialData.groupsNameToUid).length > 0;
}

/** How the reader stands to someone: blocked, unfollowed, following (a friend is followed too) or
 *  none; null until the people have been read, when everyone would look like none. */
function relationTo(socialData, name) {
    if (! peopleKnown(socialData))
        return null;
    return socialData.blocked.includes(name) ? "blocked"
        : socialData.unfollowed.includes(name) ? "unfollowed"
        : socialData.friends.includes(name) || socialData.following.includes(name) ? "following" : "none";
}

// the file of the post itself, or null: a path can also be answered with a folder above it
function readPost(context, path) {
    return new Promise((resolve, reject) => {
        context.getByPath(path).thenApply(found => { resolve(found.ref); return null; })
            .exceptionally(t => { reject(t); return null; });
    }).then(file => file != null && file.getName() === path.substring(path.lastIndexOf("/") + 1) && ! file.isDirectory() ? file : null,
        // someone who has left, or who is not followed, can answer with an error
        e => null);
}

// Fails when the server is out of reach, which reading a path does not say. The store's offline is
// not enough: the browser knows of its own connection, not of a server that is down.
function askServer() {
    return localServer.methods.localPost("/api/v0/id?origin=true", null, "arraybuffer");
}

async function find({context, socialData, offline, feedItems}, {kind, owner, path}, whenKnown) {
    let mine = owner === context.username;
    if (! mine) {
        await whenKnown;
        let relation = relationTo(socialData, owner);
        if (relation === "blocked" || relation === "unfollowed")
            return {state: relation, file: null};
    }
    let file = await readPost(context, path);
    if (file != null)
        return {state: "shown", file: file};
    if (offline)
        return {state: "unread", file: null};
    await askServer();
    // a connection that dropped for the first read and is back now
    file = await readPost(context, path);
    if (file != null)
        return {state: "shown", file: file};
    if (mine)
        return {state: "gone", file: null};
    if (relationTo(socialData, owner) !== "following")
        return {state: "locked", file: null};
    // a repost or a quote is of a post for its author's followers, which this reader is one of; any
    // other was there for them only if their own feed was sent it
    let wasSent = kind !== "pointer"
        || (await feedItems()).some(item => item.path.replace(/^\//, "") === path.replace(/^\//, ""));
    return {state: wasSent ? "gone" : "locked", file: null};
}

/** The original of a share, as a Promise of {state, file}. state is shown (the only one with a file),
 *  locked, unfollowed, gone, blocked, or unread when a read failed or it all took over 20 s. Never
 *  rejects, and reads nothing of someone blocked or unfollowed.
 *  share: {kind, owner, path}
 *  socialData: the store's own, as the people may still be on their way
 *  feedItems: () => Promise of the reader's own feed list, an array of SharedItem */
function openOriginal(deps, share) {
    let timer = null, unwatch = () => {};
    let whenKnown = new Promise(resolve => {
        if (peopleKnown(deps.socialData))
            resolve();
        else
            unwatch = Vue.watch(() => peopleKnown(deps.socialData), resolve);
    });
    let tooLong = new Promise((resolve, reject) => { timer = setTimeout(() => reject("timed out"), GIVE_UP_MS); });
    return Promise.race([find(deps, share, whenKnown), tooLong])
        .catch(e => {
            console.log("Couldn't read a shared post: " + (e != null && e.getMessage ? e.getMessage() : e));
            return {state: "unread", file: null};
        })
        .finally(() => {
            clearTimeout(timer);
            unwatch();
        });
}

module.exports = {openOriginal, relationTo};
