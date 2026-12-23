// The whole picture behind a post's thumbnail, for a tile the thumbnail is too small for.
//
// The thumbnail (400 px on its long side, kept in the file's properties) arrives with the
// post; the only bigger rendition is the whole file, which is read and decrypted in the page
// as the gallery does. So the whole file is read only for a tile near the screen whose box
// is wider in device pixels than the thumbnail by a fifth, never over 20 MiB, two at a time,
// and kept as object URLs: the 15 most recent by path, the oldest revoked once more are
// kept, except one an image in the page still shows. A tile that leaves the screen's band
// goes back to its thumbnail, so what has been scrolled past can be revoked.
//
// wantsFull(file, boxCssWidth, thumbW) -> boolean
// peek(path) -> the kept URL, or null
// count() -> how many object URLs are kept
// load(file, {path, network, crypto, wanted, started}) -> Promise of an object URL, decoded
//   before it resolves. wanted() is asked when a slot comes free and a job no longer wanted
//   is dropped, rejecting with DROPPED; started() is called as its read begins.

const MAX_BYTES = 20 * 1024 * 1024;
const AT_ONCE = 2;
const KEEP = 15;
const DROPPED = {dropped: true};

const kept = new Map(); // path -> object URL, least recently used first
const reading = new Map(); // path -> Promise
const queue = [];
let active = 0;

function sizeOf(props) {
    let low = props.sizeLow();
    if (low < 0)
        low += Math.pow(2, 32);
    return low + props.sizeHigh() * Math.pow(2, 32);
}

function wantsFull(file, boxCssWidth, thumbW) {
    if (file == null)
        return false;
    let props = file.getFileProperties();
    if (! String(props.mimeType || '').startsWith('image/'))
        return false;
    if (sizeOf(props) > MAX_BYTES)
        return false;
    let ratio = window.devicePixelRatio || 1;
    return boxCssWidth * ratio > (thumbW || 0) * 1.2;
}

function peek(path) {
    let url = kept.get(path);
    if (url == null)
        return null;
    kept.delete(path);
    kept.set(path, url);
    return url;
}

function shown(url) {
    let images = document.images;
    for (let i = 0; i < images.length; i++)
        if (images[i].src === url)
            return true;
    return false;
}

function keep(path, url) {
    kept.delete(path);
    kept.set(path, url);
    if (kept.size <= KEEP)
        return;
    for (let [p, u] of kept) {
        if (kept.size <= KEEP)
            break;
        if (p === path || shown(u))
            continue;
        kept.delete(p);
        URL.revokeObjectURL(u);
    }
}

function read(file, opts) {
    return new Promise((resolve, reject) => {
        let props = file.getFileProperties(), size = sizeOf(props);
        file.getInputStream(opts.network, opts.crypto, props.sizeHigh(), props.sizeLow(), function(read) {})
            .thenCompose(function(reader) {
                let data = convertToByteArray(new Int8Array(size));
                return reader.readIntoArray(data, 0, data.length).thenApply(function(n) {
                    resolve(URL.createObjectURL(new Blob([data], {type: props.mimeType})));
                    return true;
                });
            }).exceptionally(function(e) {
                reject(e);
                return null;
            });
    }).then(url => {
        let img = new Image();
        img.src = url;
        return img.decode().then(() => url, e => {
            URL.revokeObjectURL(url);
            throw e;
        });
    });
}

function pump() {
    while (active < AT_ONCE && queue.length > 0) {
        let job = queue.shift();
        if (job.opts.wanted && ! job.opts.wanted()) {
            job.reject(DROPPED);
            continue;
        }
        active++;
        if (job.opts.started)
            job.opts.started();
        let done = () => {
            active--;
            pump();
        };
        read(job.file, job.opts).then(url => {
            keep(job.opts.path, url);
            job.resolve(url);
            done();
        }, e => {
            job.reject(e);
            done();
        });
    }
}

function load(file, opts) {
    let path = opts.path;
    let hit = peek(path);
    if (hit != null)
        return Promise.resolve(hit);
    if (reading.has(path))
        return reading.get(path);
    let p = new Promise((resolve, reject) => queue.push({file, opts, resolve, reject}));
    reading.set(path, p);
    let clear = () => reading.delete(path);
    p.then(clear, clear);
    pump();
    return p;
}

function count() {
    return kept.size;
}

module.exports = {wantsFull, peek, load, count, DROPPED};
