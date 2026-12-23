// One post as the feed would show it, read by itself: its words, pictures and, when asked for,
// every comment under it. It keeps nothing between calls and touches nothing of the feed's own
// reading, as a refresh of the feed may be running at the same time.

const { blocks } = require("./feed-blocks.js");
const feedTime = require("./feed-time.js");

// a read that dies never answers; one that works takes a second or two
const READ_TIMEOUT_MILLIS = 20000;

function toPathKey(path) {
    return path.startsWith("/") ? path.substring(1) : path;
}

function ownerOf(path) {
    return path.substring(0, path.indexOf("/"));
}

/** A client's future as a promise, which fails once the read has taken too long. */
function read(future) {
    return new Promise((resolve, reject) => {
        let timer = setTimeout(() => reject("timed out"), READ_TIMEOUT_MILLIS);
        future.thenApply(result => {
            clearTimeout(timer);
            resolve(result);
            return null;
        }).exceptionally(t => {
            clearTimeout(timer);
            reject(t);
            return null;
        });
    });
}

function readPost(context, file) {
    let props = file.getFileProperties();
    let low = props.sizeLow();
    let size = (low < 0 ? low + Math.pow(2, 32) : low) + props.sizeHigh() * Math.pow(2, 32);
    let data = convertToByteArray(new Int8Array(size));
    return read(file.getInputStream(context.network, context.crypto, props.sizeHigh(), props.sizeLow(), () => {}))
        .then(reader => read(reader.readIntoArray(data, 0, data.length)))
        .then(() => peergos.shared.util.Serialize.parse(data, c => peergos.shared.social.SocialPost.fromCbor(c)));
}

// the file a reference names, or null when it is gone, not this reader's to see, or unread
function readRef(context, ref) {
    return read(context.getFile(ref)).then(found => found.ref, e => null);
}

function pictures(deps, post, path) {
    if (deps.isBlocked(post.author) || deps.isBlocked(ownerOf(path)))
        return Promise.resolve([]);
    return Promise.all(post.references().toArray([]).map(ref => readRef(deps.context, ref)
            .then(file => file == null ? null : {path: toPathKey(ref.path), file: file})))
        .then(found => found.filter(m => m != null));
}

function comments(deps, post, path, seen) {
    let isNew = key => ! seen.has(key) && seen.add(key);
    let refs = post.comments.toArray([]).filter(ref => isNew(toPathKey(ref.path)));
    let known = deps.knownComments(path).filter(c => isNew(c.path));
    let sent = refs.map(ref => readRef(deps.context, ref)
        .then(file => file == null ? null : readPost(deps.context, file)
            .then(comment => node(deps, comment, file, toPathKey(ref.path), seen)))
        .catch(e => null));
    return Promise.all(sent.concat(known.map(c => node(deps, c.socialPost, c.file, c.path, seen))))
        .then(found => found.filter(n => n != null)
            .sort((a, b) => feedTime.createdAt(a.item.socialPost) - feedTime.createdAt(b.item.socialPost)));
}

// seen: the paths already placed, or null to read no comments
function node(deps, post, file, path, seen) {
    return Promise.all([pictures(deps, post, path), seen == null ? [] : comments(deps, post, path, seen)])
        .then(([mediaList, children]) => ({
            item: {path: path, entry: null, socialPost: post, file: file, isChat: false},
            mediaList: mediaList,
            children: children,
        }));
}

function flatten(tree, indent, out) {
    out.push({indent: indent, item: tree.item, mediaList: tree.mediaList});
    tree.children.forEach(child => flatten(child, indent + 1, out));
    return out;
}

/** The post in file, at path, as the array FeedCard takes as its entry; null when it cannot be
 *  read as a post. deps: {context, isBlocked(name), knownComments(path) -> [{path, socialPost,
 *  file}] the comments on that post the feed already holds, rows(entries) -> the feed's rows for
 *  [{indent, item, mediaList}]}. A comment or picture that cannot be read is left out. */
function loadThread(deps, file, path, withComments) {
    let key = toPathKey(path);
    if (file == null || ! key.includes("/.posts/"))
        return Promise.resolve(null);
    return Promise.resolve()
        .then(() => readPost(deps.context, file))
        .then(post => node(deps, post, file, key, withComments ? new Set([key]) : null))
        .then(tree => blocks(deps.rows(flatten(tree, 1, [])))[0] || null)
        .catch(e => {
            console.log("Couldn't read the post " + key + ": " + (e != null && e.getMessage ? e.getMessage() : e));
            return null;
        });
}

module.exports = {loadThread};
