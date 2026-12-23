// What the feed shows of an entry and who may do what with it, read from the social state
// (socialData, as the store holds it) and the signed-in name (me) passed in, so the feed and
// the card it draws decide alike. An entry is one block of the feed: its first row the post or
// the share, then the rows of its thread.

function isBlockedUser(socialData, username) {
    return username != null && socialData.blocked.indexOf(username) > -1;
}

// decided when shown rather than when the item is built, as the blocked list can arrive after the feed
function isHidden(socialData, item) {
    return item.hiddenBlocked || isBlockedUser(socialData, item.author) || isBlockedUser(socialData, item.owner);
}

function canComment(socialData, me, item) {
    if (item.isDirectory || isHidden(socialData, item)) {
        return false;
    }
    let isFriend = socialData.friends.indexOf(item.sharer) > -1;
    let isFollower = socialData.followers.indexOf(item.sharer) > -1;
    return item.sharer == me || isFriend || isFollower;
}

function canLoadProfile(socialData, sharer) {
    let isFriend = socialData.friends.indexOf(sharer) > -1;
    let isFollowing = socialData.following.indexOf(sharer) > -1;
    return isFriend || isFollowing;
}

// the first letter of a name, for the round mark where there is no profile photo
function initialOf(name) {
    return name ? name.charAt(0).toUpperCase() : "";
}

// how far a reply sits in from the post that starts its thread, which sits at the edge
function threadIndent(item) {
    return (Math.max(0, item.indent - 1) * 16) + "px";
}

function displaySharingItem(entry) {
    return !entry[0].isPost && !entry[0].isMedia;
}

function displayPost(entry, rowIndex, row) {
    if (displaySharingItem(entry)) {
        return rowIndex >= 1 && row.isPost;
    } else {
        return row.isPost;
    }
}

function displayMedia(socialData, entry, rowIndex, row) {
    if (isHidden(socialData, row)) {
        return false;
    }
    if (displaySharingItem(entry)) {
        return rowIndex >= 2 && row.isMedia;
    } else {
        return row.isMedia;
    }
}

function displayCommentButton(socialData, me, entry, row) {
    if (displaySharingItem(entry)) {
        return row.sharer != me && canComment(socialData, me, row);
    } else {
        return canComment(socialData, me, row);
    }
}

function displayCommentButtonForPrevious(socialData, me, entry, rowIndex) {
    if (displaySharingItem(entry)) {
        return entry[rowIndex-1].sharer != me && canComment(socialData, me, entry[rowIndex-1]);
    } else {
        return canComment(socialData, me, entry[rowIndex-1]);
    }
}

// whether an entry has posts or media to show under it: a share on its own has neither
function hasThread(socialData, entry) {
    return entry.some((row, rowIndex) => displayPost(entry, rowIndex, row) || displayMedia(socialData, entry, rowIndex, row));
}

module.exports = {
    isBlockedUser,
    isHidden,
    canComment,
    canLoadProfile,
    initialOf,
    threadIndent,
    displaySharingItem,
    displayPost,
    displayMedia,
    displayCommentButton,
    displayCommentButtonForPrevious,
    hasThread,
};
