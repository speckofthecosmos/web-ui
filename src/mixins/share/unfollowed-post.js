// One post by someone the reader unfollowed, for "Show this post". Unfollowing only leaves the author out of the
// reader's own tree, so getByPath finds nothing of theirs, but what they shared can still be read:
//   1. a post from before that is in the feed's own list, with what opens it
//   2. one made since is found the way Peergos itself finds a friend's shares, from the files below
// Nothing is written, so the author stays unfollowed and is not told.
//
// The second way reads Peergos's own files, whose format these set. If an upgrade changes one of them
// the search finds nothing and gives null:
//   UserContext.getFriendsEntryPoints   /<reader>/.from-friends.cborstream, a run of EntryPoint
//   EntryPoint.toCbor                   {c: capability, n: owner's name}
//   CapabilityStore                     sharing.r in /<author>/shared/<reader> and in each group's folder
//                                       beside it, a run of capabilities with no names, oldest first
// short of the 30 s promised, as a page in the background runs its timers late
const GIVE_UP_MS = 25_000;
// 1,000 shares at 150 ms a request take about 9 s at 50, and took 22 s at 10
const AT_ONCE = 50;
// more than any one entry or capability takes, which is under 500
const ENTRY_BYTES = 4096;

// by reader's context, then by path: the posts found, and the searches under way
const kept = new WeakMap();

function toPromise(future) {
    return new Promise((resolve, reject) => {
        future.thenApply(res => { resolve(res); return null; }).exceptionally(t => { reject(t); return null; });
    });
}

async function readAll(context, file) {
    let props = file.getFileProperties();
    let size = (props.sizeLow() >>> 0) + props.sizeHigh() * Math.pow(2, 32);
    let reader = await toPromise(file.getInputStream(context.network, context.crypto, props.sizeHigh(), props.sizeLow(), x => {}));
    let data = convertToByteArray(new Int8Array(size));
    let read = 0;
    while (read < size)
        // a boxed java Integer: added as it is, it joins the count as a string
        read += (await toPromise(reader.readIntoArray(data, read, size - read))).value_0;
    return new Int8Array(data);
}

function toCbor(bytes) {
    return peergos.client.JsUtil.fromByteArray(convertToByteArray(bytes));
}

// the bytes of each of the objects written one after another, which nothing else separates
function splitRun(bytes) {
    let parts = [];
    for (let at = 0; at < bytes.length;) {
        let length = toCbor(bytes.slice(at, at + ENTRY_BYTES)).serialize().length;
        parts.push(bytes.slice(at, at + length));
        at += length;
    }
    return parts;
}

// A capability by itself can't be read from here, but an EntryPoint can: this puts one in the place of
// the capability in the author's own entry, after its first 3 bytes (a map of two, and the key c).
function capabilityReader(entryBytes) {
    let start = 3, end = start + toCbor(entryBytes.slice(start)).serialize().length;
    return capability => peergos.shared.user.EntryPoint.fromCbor(toCbor(Int8Array.from(
        [...entryBytes.slice(0, start), ...capability, ...entryBytes.slice(end)]))).pointer;
}

async function isThePost(context, file, owner, name) {
    if (file.getName() !== name || file.isDirectory())
        return false;
    let data = convertToByteArray(await readAll(context, file));
    let post = peergos.shared.util.Serialize.parse(data, c => peergos.shared.social.SocialPost.fromCbor(c));
    return post.author === owner;
}

async function inFeedList(context, feedItems, owner, path, name) {
    let items = await feedItems();
    let item = items.find(i => i.path.replace(/^\//, "") === path);
    if (item == null)
        return null;
    let files = (await toPromise(context.getFiles(peergos.client.JsUtil.asList([item])))).toArray([]);
    return files.length > 0 && await isThePost(context, files[0].right, owner, name) ? files[0].right : null;
}

async function inShares(context, owner, name, search) {
    let entriesFile = await toPromise(context.getByPath("/" + context.username + "/.from-friends.cborstream"));
    if (! entriesFile.isPresent())
        return null;
    let entries = splitRun(await readAll(context, entriesFile.get()))
        .filter(e => peergos.shared.user.EntryPoint.fromCbor(toCbor(e)).ownerName === owner);
    if (entries.length == 0)
        return null;
    // the last is the current one
    let toCapability = capabilityReader(entries[entries.length - 1]);
    let entry = peergos.shared.user.EntryPoint.fromCbor(toCbor(entries[entries.length - 1]));
    let open = capability => toPromise(context.network.getFile(capability, owner));

    // The post among those a folder of shares opens, or null. Folders met on the way go in `folders`.
    let look = async function(shares, folders) {
        let list = await toPromise(shares.getChild("sharing.r", context.crypto.hasher, context.network));
        if (! list.isPresent())
            return null;
        let capabilities = splitRun(await readAll(context, list.get())).reverse();
        for (let i = 0; i < capabilities.length && ! search.over; i += AT_ONCE) {
            let found = await Promise.all(capabilities.slice(i, i + AT_ONCE).map(async c => {
                // one that can't be read, such as a deleted post's, is not the one looked for
                try {
                    let file = await open(toCapability(c));
                    if (! file.isPresent())
                        return null;
                    if (file.get().isDirectory())
                        folders.push(file.get());
                    return await isThePost(context, file.get(), owner, name) ? file.get() : null;
                } catch (e) {
                    search.unread++;
                    return null;
                }
            }));
            let post = found.find(f => f != null);
            if (post != null)
                return post;
        }
        return null;
    };

    let shares = await open(entry.pointer);
    if (! shares.isPresent())
        return null;
    // a folder among the reader's own shares is a group they are in, Followers with them, or just a folder
    let folders = [];
    let post = await look(shares.get(), folders);
    for (let i = 0; i < folders.length && post == null && ! search.over; i++)
        post = await look(folders[i], []).catch(failed);
    return post;
}

function failed(t) {
    console.log("unfollowed author's post: a read failed (" + (t != null && t.getMessage ? t.getMessage() : t) + ")");
    return null;
}

/** The file of the post at path, by owner, whom the reader unfollowed, or null when the reader has no way to
 *  it or none was found in time, within 30 s. Never rejects.
 *  feedItems: () => Promise of the reader's own feed list, an array of SharedItem, newest first */
function openUnfollowedPost({context, feedItems}, owner, path) {
    path = path.replace(/^\//, "");
    let name = path.substring(path.lastIndexOf("/") + 1);
    if (! kept.has(context))
        kept.set(context, new Map());
    let mine = kept.get(context), key = owner + " " + path;
    if (mine.has(key))
        return mine.get(key);
    let search = {over: false, unread: 0}, timer = null;
    let find = async function() {
        return await inFeedList(context, feedItems, owner, path, name).catch(failed)
            || (search.over ? null : await inShares(context, owner, name, search).catch(failed));
    };
    let result = Promise.race([find(), new Promise(resolve => { timer = setTimeout(() => resolve(null), GIVE_UP_MS); })])
        .then(file => {
            clearTimeout(timer);
            search.over = true;
            if (search.unread > 0)
                console.log("unfollowed author's post: " + search.unread + " of the author's shares could not be opened");
            // a failed read and a post not shared look alike, so only a post found is kept
            if (file == null)
                mine.delete(key);
            return file;
        });
    mine.set(key, result);
    return result;
}

module.exports = { openUnfollowedPost };
