// Whether others may point to a member's private posts: a small file in the member's profile
// folder, shared with their Followers group so that a follower's app can read it. It is a wish,
// which this app keeps and another may not: a pointer opens nothing by itself.
const errors = require("../errors/index.js");

const SETTINGS_FILE = "feed-share.json";
const PROFILE_DIR = ".profile";
const READ_TIMEOUT_MS = 10000;

function promised(future) {
    return new Promise((resolve, reject) => {
        future.thenApply(res => { resolve(res); return res; }).exceptionally(t => { reject(t); return null; });
    });
}

async function readText(context, file) {
    let props = file.getFileProperties();
    let size = props.sizeLow();
    let reader = await promised(file.getInputStream(context.network, context.crypto, props.sizeHigh(), props.sizeLow(), x => {}));
    let data = convertToByteArray(new Int8Array(size));
    let read = 0;
    while (read < size)
        read += await promised(reader.readIntoArray(data, read, size - read));
    return new TextDecoder().decode(new Uint8Array(data));
}

async function readFile(context, owner) {
    let file = await promised(context.getByPath(owner + "/" + PROFILE_DIR + "/" + SETTINGS_FILE));
    if (! file.isPresent())
        return true;
    let setting = JSON.parse(await readText(context, file.get()));
    return setting == null || setting.allowPointers !== false;
}

/** Whether owner lets others point to their private posts. True when the file is missing,
 *  unreadable or malformed, or has not been read in 10 s. */
function readPointerSetting(context, owner) {
    let timer;
    let timeout = new Promise(resolve => { timer = setTimeout(() => resolve(true), READ_TIMEOUT_MS); });
    return Promise.race([readFile(context, owner).catch(e => true), timeout])
        .finally(() => clearTimeout(timer));
}

/** Writes one's own setting, then shares it with one's Followers group. Each step is taken
 *  again on its own when another write to the account gets in first. */
async function writePointerSetting(context, allow, followersUid) {
    let retry = attempt => promised(errors.methods.retryOnConflict(attempt));
    let bytes = convertToByteArray(new TextEncoder().encode(JSON.stringify({allowPointers: allow})));
    let mirrorBatId = await promised(context.ensureMirrorId());
    await retry(() => context.getByPath(context.username)
        .thenCompose(home => home.get().getOrMkdirs(peergos.client.PathUtils.directoryToPath([PROFILE_DIR]),
            context.network, true, mirrorBatId, context.crypto))
        .thenCompose(dir => dir.uploadOrReplaceFile(SETTINGS_FILE, new peergos.shared.user.fs.AsyncReader.build(bytes),
            0, bytes.length, context.network, context.crypto, x => {})));
    await retry(() => context.shareReadAccessWith(
        peergos.client.PathUtils.directoryToPath([context.username, PROFILE_DIR, SETTINGS_FILE]),
        peergos.client.JsUtil.asSet([followersUid])));
    return true;
}

module.exports = { SETTINGS_FILE, readPointerSetting, writePointerSetting };
