// The descriptions (alt text) of a post's pictures. A post's body holds only Text and Ref items,
// so they ride in one Text item of their own, last in the body: this prefix, then a JSON object
// from each described picture's path (without its leading slash) to its words. The feed shows
// only item 0 of a body and finds pictures through its Refs, so other readers pass it by.

const PREFIX = "feed:alt:v1:";
const MAX_LENGTH = 1000;

// the first MAX_LENGTH characters, cut between characters so an emoji is never split in two
function cut(words) {
    return words.length <= MAX_LENGTH ? words : Array.from(words).slice(0, MAX_LENGTH).join("");
}

function toPathKey(path) {
    return path.startsWith("/") ? path.substring(1) : path;
}

// map: path -> description, in the order of the post's Refs. Blank descriptions are left out;
// null when none is left, as a post with no description carries no marker.
function makeAltMarker(map) {
    let out = {};
    let any = false;
    Object.keys(map || {}).forEach(path => {
        let words = map[path];
        if (typeof words !== "string") {
            return;
        }
        words = cut(words.trim());
        if (words.length > 0) {
            out[toPathKey(path)] = words;
            any = true;
        }
    });
    return any ? PREFIX + JSON.stringify(out) : null;
}

// path (without its leading slash) -> description, from the first item after the words that
// is a marker holding an object; {} for a post with none, or one that does not read. Never throws.
function altsOf(socialPost) {
    try {
        let items = socialPost.body.toArray([]);
        for (let i = 1; i < items.length; i++) {
            let text = items[i].inlineText();
            if (typeof text !== "string" || ! text.startsWith(PREFIX)) {
                continue;
            }
            let parsed;
            try {
                parsed = JSON.parse(text.substring(PREFIX.length));
            } catch (notJson) {
                continue;
            }
            if (parsed == null || typeof parsed !== "object" || Array.isArray(parsed)) {
                continue;
            }
            let alts = {};
            Object.keys(parsed).forEach(path => {
                if (typeof parsed[path] === "string") {
                    alts[path] = cut(parsed[path].trim());
                }
            });
            return alts;
        }
    } catch (e) {
        console.log("unreadable alt text marker: " + e);
    }
    return {};
}

// the description of the picture at that path, "" when it has none
function altFor(alts, path) {
    let key = toPathKey(path || "");
    return Object.prototype.hasOwnProperty.call(alts, key) && typeof alts[key] === "string" ? alts[key] : "";
}

module.exports = {
    PREFIX,
    makeAltMarker,
    altsOf,
    altFor,
};
