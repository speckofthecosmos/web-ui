// The pixel size of a thumbnail, read from the image's header in its data URL, so a tile can
// take the picture's shape before anything is drawn: a thumbnail is made at the original's
// proportions. Reads webp (VP8, VP8L, VP8X), jpeg (its SOF marker), png (IHDR) and gif.
// The same header layouts the image-size and probe-image-size packages read; both work on Node
// buffers, and this app has no bundler to bring them in, so the few lines are here.
//
// thumbSize(dataUrl) -> {w, h}, or null when the header is not one of those or is cut short.

function bytesOf(dataUrl) {
    if (typeof dataUrl !== 'string')
        return null;
    let comma = dataUrl.indexOf(',');
    if (comma < 0 || dataUrl.lastIndexOf(';base64', comma) < 0)
        return null;
    try {
        return atob(dataUrl.substring(comma + 1));
    } catch (e) {
        return null;
    }
}

function thumbSize(dataUrl) {
    let s = bytesOf(dataUrl);
    if (s == null)
        return null;
    let b = i => i < s.length ? s.charCodeAt(i) : -1;
    let be16 = i => (b(i) << 8) | b(i + 1);
    let le16 = i => b(i) | (b(i + 1) << 8);
    let le24 = i => b(i) | (b(i + 1) << 8) | (b(i + 2) << 16);
    let be32 = i => ((b(i) << 24) | (b(i + 1) << 16) | (b(i + 2) << 8) | b(i + 3)) >>> 0;
    let text = (i, n) => s.substring(i, i + n);
    let size = (w, h) => w > 0 && h > 0 ? {w: w, h: h} : null;
    if (s.length < 10)
        return null;

    // png: the signature, then IHDR's width and height
    if (b(0) === 0x89 && text(1, 3) === 'PNG' && text(12, 4) === 'IHDR')
        return size(be32(16), be32(20));

    // gif: the logical screen's width and height
    if (text(0, 4) === 'GIF8')
        return size(le16(6), le16(8));

    // webp: a RIFF holding one of three first chunks
    if (text(0, 4) === 'RIFF' && text(8, 4) === 'WEBP') {
        let chunk = text(12, 4);
        if (chunk === 'VP8 ' && b(23) === 0x9d && b(24) === 0x01 && b(25) === 0x2a)
            return size(le16(26) & 0x3fff, le16(28) & 0x3fff);
        if (chunk === 'VP8L' && b(20) === 0x2f) {
            let b1 = b(21), b2 = b(22), b3 = b(23), b4 = b(24);
            return size(1 + (b1 | ((b2 & 0x3f) << 8)), 1 + ((b2 >> 6) | (b3 << 2) | ((b4 & 0x0f) << 10)));
        }
        if (chunk === 'VP8X')
            return size(1 + le24(24), 1 + le24(27));
        return null;
    }

    // jpeg: walk the markers to the first start of frame
    if (b(0) === 0xff && b(1) === 0xd8) {
        let i = 2;
        while (i + 9 < s.length) {
            if (b(i) !== 0xff)
                return null;
            let marker = b(i + 1);
            if (marker === 0xff) { // fill byte
                i++;
                continue;
            }
            if (marker === 0xd8 || marker === 0x01 || (marker >= 0xd0 && marker <= 0xd7)) {
                i += 2;
                continue;
            }
            let sof = marker >= 0xc0 && marker <= 0xcf && marker !== 0xc4 && marker !== 0xc8 && marker !== 0xcc;
            if (sof)
                return size(be16(i + 7), be16(i + 5));
            if (marker === 0xd9 || marker === 0xda) // the end, or the image data, with no frame before it
                return null;
            i += 2 + be16(i + 2);
        }
        return null;
    }
    return null;
}

module.exports = {thumbSize};
