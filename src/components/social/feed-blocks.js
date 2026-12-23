// The feed's rows as its cards: each block a card's rows, a share or a post first, then its
// thread, with a row holding the pictures of each post or comment after it. The thread's last
// row of pictures is there even when it holds none.

function blocks(rows) {
    if (rows == null || rows.length == 0) {
        return [];
    }
    let blocks = [];
    let thread = [];
    let associatedMedia = {isMedia: true, mediaList: []};
    rows.forEach(timelineEntry => {
        let isSharedItem = !timelineEntry.isMedia && timelineEntry.entry == null && timelineEntry.socialPost == null;
        if (isSharedItem || timelineEntry.isLastEntry) {
            if (thread.length > 0) {
                thread.push(associatedMedia);
                blocks.push(thread);
                thread = [];
            }
            thread.push(timelineEntry);
            associatedMedia = {isMedia: true, mediaList: []};
        } else {
            if (!timelineEntry.isMedia) {
                if (timelineEntry.indent == 1 && thread.length > 0) {
                    thread.push(associatedMedia);
                    blocks.push(thread);
                    thread = [];
                    associatedMedia = {isMedia: true, mediaList: []};
                    thread.push(timelineEntry);
                } else {
                    if (associatedMedia.mediaList.length > 0) {
                        thread.push(associatedMedia);
                        associatedMedia = {isMedia: true, mediaList: []};
                    }
                    thread.push(timelineEntry);
                }
            } else {
                associatedMedia.indent = timelineEntry.indent;
                associatedMedia.mediaList.push(timelineEntry);
            }
        }
    });
    if (thread.length > 0) {
        thread.push(associatedMedia);
        blocks.push(thread);
    }
    return blocks;
}

module.exports = {blocks};
