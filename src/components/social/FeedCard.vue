<template>
                            <div class="feed-card" :data-entry-link="entry[0].link" tabindex="-1">
                            <div v-if="displaySharingItem(entry)" class="feed-share">
                                <div class="feed-meta feed-meta--wrap">
                                    <a v-if="entry[0].sharer != context.username && canLoadProfile(entry[0].sharer)" v-on:click="$emit('profile', entry[0].sharer)" class="feed-avatar-link">
                                        <img v-if="entry[0].sharerThumbnail.length > 0" v-bind:src="entry[0].sharerThumbnail" class="profile-thumbnail" alt="">
                                        <span v-if="entry[0].sharerThumbnail.length == 0" class="feed-avatar" aria-hidden="true">{{ initialOf(entry[0].sharer) }}</span>
                                        <span class="feed-author">{{ entry[0].sharer }}</span>
                                    </a>
                                    <a v-if="entry[0].sharer == context.username" v-on:click="$emit('profile', entry[0].sharer)" class="feed-avatar-link">
                                        <img v-if="entry[0].sharerThumbnail.length > 0" v-bind:src="entry[0].sharerThumbnail" class="profile-thumbnail" alt="">
                                        <span v-if="entry[0].sharerThumbnail.length == 0" class="feed-avatar" aria-hidden="true">{{ initialOf(entry[0].sharer) }}</span>
                                    </a>
                                    <span v-if="entry[0].sharer != context.username && !canLoadProfile(entry[0].sharer)" class="feed-author">{{ entry[0].sharer }}</span>
                                    <span class="feed-info">{{ entry[0].info }}</span>
                                    <a v-if="entry[0].displayFilename" v-on:click="$emit('view-folder', entry[0])" class="feed-link">
                                        <span class="feed-link__name" :title="entry[0].link">{{ entry[0].name }}</span>
                                    </a>
                                </div>
                                <div v-if="!entry[0].isPost && !entry[0].isMedia" class="feed-preview">
                                    <FeedTile v-if="entry[0].tile != null" :key="entry[0].link" :entry="entry[0]" :tileApp="entry[0].tile" :budget="tileBudget" @open="$emit('open-tile', $event)">
                                        <a class="feed-preview__icon">
                                            <AppIcon @click.stop="$emit('open-tile', entry[0])" class="card__icon" :icon="fileIcon(entry[0].fileType)"></AppIcon>
                                        </a>
                                    </FeedTile>
                                    <a v-if="entry[0].tile == null && !entry[0].hasThumbnail && !entry[0].isChat" class="feed-preview__icon">
                                        <AppIcon @click.stop="$emit('view', $event, entry[0])" class="card__icon" :icon="fileIcon(entry[0].fileType)"></AppIcon>
                                    </a>
                                    <span v-if="entry[0].tile == null && entry[0].hasThumbnail && !entry[0].isChat" class="feed-preview__frame">
                                        <img v-on:click="$emit('view', $event, entry[0])" v-bind:src="entry[0].thumbnail" class="feed-preview__thumb" alt=""/>
                                        <MediaMark :type="entry[0].fileType" class="feed-mark"/>
                                    </span>
                                    <button v-if="entry[0].isChat && entry[0].isNewChat" type="button" class="pg-btn pg-btn--primary" @click="$emit('join-chat', entry[0])">{{ translate("NEWSFEED.JOIN") }}</button>
                                    <button v-if="entry[0].isChat && !entry[0].isNewChat" type="button" class="pg-btn" @click="$emit('open-chat', entry[0])">{{ translate("DRIVE.VIEW") }}</button>
                                </div>
                                <div v-if="!entry[0].isDirectory && entry[0].sharer != context.username && !entry[0].isMedia && !readOnly && canComment(entry[0])" class="feed-actions">
                                    <button type="button" class="pg-btn pg-btn--quiet feed-action" data-root-reply @click="$emit('reply', $event, entry[0])">
                                        <svg class="inline-svg" viewBox="0 0 1792 1792" xmlns="http://www.w3.org/2000/svg" aria-hidden="true"><path d="M896 384q-204 0-381.5 69.5t-282 187.5-104.5 255q0 112 71.5 213.5t201.5 175.5l87 50-27 96q-24 91-70 172 152-63 275-171l43-38 57 6q69 8 130 8 204 0 381.5-69.5t282-187.5 104.5-255-104.5-255-282-187.5-381.5-69.5zm896 512q0 174-120 321.5t-326 233-450 85.5q-70 0-145-8-198 175-460 242-49 14-114 22h-5q-15 0-27-10.5t-16-27.5v-1q-3-4-.5-12t2-10 4.5-9.5l6-9 7-8.5 8-9q7-8 31-34.5t34.5-38 31-39.5 32.5-51 27-59 26-76q-157-89-247.5-220t-90.5-281q0-174 120-321.5t326-233 450-85.5 450 85.5 326 233 120 321.5z"/></svg>
                                        Comment
                                    </button>
                                    <span v-if="commentCount > 0" class="feed-count">{{ plural("NEWSFEED.COMMENTS", commentCount) }}</span>
                                </div>
                            </div>
                            <div v-if="hasThread(entry)" class="feed-thread">
                                    <div v-for="unit in folded.shown" :key="unit.key" :data-unit="unit.key" class="feed-post" :class="{'feed-post--hidden': unit.hidden, 'feed-post--reply': unit.row.indent > 1}" v-bind:style="{ marginLeft: threadIndent(unit.row) }">
                                        <div v-if="unit.hidden" class="post-content pg-note">{{ translate("NEWSFEED.HIDDEN.BLOCKED") }}</div>
                                        <PostHeader v-if="!unit.hidden" :row="unit.row" :fullDate="fullDate && unit.index == 0" :readOnly="readOnly" @profile="$emit('profile', $event)" @friend="$emit('friend', $event, unit.row)" @open-post="$emit('open-post', $event)" @menu="$emit('post-menu', $event, unit.row)"></PostHeader>
                                        <PostText v-if="!unit.hidden && unit.row.name.length > 0" :text="unit.row.name"></PostText>
                                        <ShareInset v-if="insetOf(unit) != null" :ref="setInset" :share="insetOf(unit)" :sharer="unit.row.sharer"></ShareInset>
                                        <PostMedia v-if="unit.media" :media="unit.media.mediaList" @view-media="$emit('view-media', unit.media.mediaList, $event)"></PostMedia>
                                        <div v-if="unit.index == 0 && !unit.hidden && linkbackLines.length > 0" class="share-linkback">
                                            <span v-for="line in linkbackLines" :key="line.key" tabindex="-1">{{ line.words }} <button v-if="line.more" type="button" class="share-linkback__more" @click="showNames($event, line.key)">{{ line.more }}</button></span>
                                        </div>
                                        <div v-if="(unit.reply || (unit.index == 0 && shareRow != null)) && !readOnly" class="feed-actions">
                                            <button v-if="unit.reply" type="button" class="pg-btn pg-btn--quiet feed-action" :data-root-reply="unit.index == 0 && !displaySharingItem(entry) ? '' : null" @click="$emit('reply', $event, unit.row)">
                                                <svg class="inline-svg" viewBox="0 0 1792 1792" xmlns="http://www.w3.org/2000/svg" aria-hidden="true"><path d="M1792 1120q0 166-127 451-3 7-10.5 24t-13.5 30-13 22q-12 17-28 17-15 0-23.5-10t-8.5-25q0-9 2.5-26.5t2.5-23.5q5-68 5-123 0-101-17.5-181t-48.5-138.5-80-101-105.5-69.5-133-42.5-154-21.5-175.5-6h-224v256q0 26-19 45t-45 19-45-19l-512-512q-19-19-19-45t19-45l512-512q19-19 45-19t45 19 19 45v256h224q713 0 875 403 53 134 53 333z"/></svg>
                                                Reply
                                            </button>
                                            <button v-if="unit.index == 0 && shareRow != null" type="button" class="pg-btn pg-btn--quiet feed-action" aria-haspopup="menu" @click="$emit('share', $event, shareRow)">
                                                <svg class="inline-svg" viewBox="0 0 24 24" xmlns="http://www.w3.org/2000/svg" aria-hidden="true"><path d="M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4z"/></svg>
                                                {{ translate("SHARE.BUTTON") }}
                                            </button>
                                            <span v-if="unit.index == 0 && commentCount > 0" class="feed-count">{{ plural("NEWSFEED.COMMENTS", commentCount) }}</span>
                                        </div>
                                        <div v-if="folded.repliesHidden[unit.key]" class="feed-actions">
                                            <button type="button" class="pg-btn pg-btn--quiet feed-action" @click="openReplies(unit)">{{ plural("NEWSFEED.REPLIES", folded.repliesHidden[unit.key]) }}</button>
                                        </div>
                                    </div>
                                    <div v-if="folded.moreCount > 0" class="feed-actions feed-more">
                                        <button type="button" class="pg-btn pg-btn--quiet feed-action" @click="showMoreComments()">{{ plural("NEWSFEED.COMMENTS.MORE", folded.moreCount) }}</button>
                                    </div>
                            </div>
                            </div>
</template>

<script>
const AppIcon = require("../AppIcon.vue");
const FeedTile = require("./FeedTile.vue");
const MediaMark = require("../drive/MediaMark.vue");
const PostHeader = require("./PostHeader.vue");
const PostText = require("./PostText.vue");
const PostMedia = require("./PostMedia.vue");
const ShareInset = require("./ShareInset.vue");
const { shareOf } = require("../../mixins/share/marker.js");
const { relationTo } = require("../../mixins/share/open-original.js");
const i18n = require("../../i18n/index.js");
const fileIcon = require("../../mixins/fileicon/index.js");
const rules = require("./feed-rules.js");
const fold = require("./feed-fold.js");

// how many of those who shared a post are named before the rest are a count
const NAMES_SHOWN = 3;

/** One entry of the feed, as the feed's blocks build it: a share, with what can be done with
 *  it, and the thread of posts, comments and their pictures under it. What a click asks for is
 *  sent to the feed, which does it. */
module.exports = {
    name: 'FeedCard',
    components: {
        AppIcon,
        FeedTile,
        MediaMark,
        PostHeader,
        PostText,
        PostMedia,
        ShareInset,
    },
    mixins: [i18n, fileIcon],
    props: {
        entry: {type: Array, required: true},
        // needed for a shared file, which only the feed's own list draws
        tileBudget: {type: Object, default: null},
        // every comment and reply unfolded, on the post's own page
        expanded: {type: Boolean, default: false},
        // the full date in the post's line, on its own page; its comments keep the short one
        fullDate: {type: Boolean, default: false},
        // no Reply, Share, menu or count of comments, and no share drawn inside: for the
        // original inside a share
        readOnly: {type: Boolean, default: false},
        // who shared the post, of those this reader can see: {reposted: [names], pointed: [names]}
        linkback: {type: Object, default: null},
    },
    emits: ['profile', 'friend', 'open-post', 'post-menu', 'reply', 'share', 'view-media', 'view', 'view-folder', 'open-tile', 'join-chat', 'open-chat'],
    data: function() {
        return {
            inset: null, // the ShareInset of a post that is a share, once drawn
            allNames: {}, // the linkback lines, by key, whose every name the member asked for
        };
    },
    computed: {
        ...Vuex.mapState([
            'context',
            'socialData',
        ]),
        // the thread as a post or comment at a time, each with its pictures and its Reply
        threadUnits: function() {
            return fold.units(this.entry, {
                displayPost: this.displayPost,
                displayMedia: this.displayMedia,
                displayCommentButton: this.displayCommentButton,
                isHidden: this.isHidden,
            });
        },
        // what of it shows, by what the member has opened and what they have just written
        folded: function() {
            if (this.expanded)
                return {shown: this.threadUnits, moreCount: 0, repliesHidden: {}};
            let state = {thread: fold.openThreads.has(this.entry[0].link), comments: fold.openComments};
            return fold.fold(this.threadUnits, state, fold.pinned(this.threadUnits, this.context.username));
        },
        commentCount: function() {
            return fold.commentCount(this.threadUnits);
        },
        // the row of the post the Share button is for, or null for no button: the card's own post,
        // or, for a share, the original its inset has opened, as far as this member sees it. A
        // post by someone unfollowed is never offered: whether they allow pointing can't be read.
        shareRow: function() {
            let unit = this.threadUnits.find(u => u.index == 0);
            if (this.readOnly || unit == null || unit.hidden || unit.row.socialPost == null || unit.row.socialPost.parent.ref != null)
                return null;
            let share = shareOf(unit.row.socialPost);
            if (relationTo(this.socialData, share == null ? unit.row.owner : share.owner) == 'unfollowed')
                return null;
            if (share == null)
                return unit.row;
            return this.inset != null && this.inset.state == 'shown' ? this.inset.block[0] : null;
        },
        // {key, words, more}: more is the count of the names left out, or null
        linkbackLines: function() {
            let back = this.linkback || {};
            return [["SHARE.LINK.REPOSTED", back.reposted], ["SHARE.LINK.POINTED", back.pointed]]
                .filter(([key, names]) => names != null && names.length > 0)
                .map(([key, names]) => {
                    let shown = this.allNames[key] ? names : names.slice(0, NAMES_SHOWN), left = names.length - shown.length;
                    return {
                        key: key,
                        words: this.translate(key).replace("$NAMES", shown.join(", ")),
                        more: left == 0 ? null : left == 1 ? this.translate("SHARE.LINK.OTHER") : this.translate("SHARE.LINK.OTHERS").replace("$COUNT", left),
                    };
                });
        },
    },
    methods: {
        // a count in words: the key's .ONE for one, the key with $COUNT otherwise
        plural: function(key, n) {
            return n == 1 ? this.translate(key + ".ONE") : this.translate(key).replace("$COUNT", n);
        },
        // the post a post shares, for one that is a share: never for a comment
        insetOf: function(unit) {
            return this.readOnly || unit.hidden || unit.row.indent != 1 ? null : shareOf(unit.row.socialPost);
        },
        // a method, as an inline ref would be set anew at every redraw
        setInset: function(inset) {
            this.inset = inset;
        },
        // the count goes, so the focus moves to the line it was in
        showNames: function(event, key) {
            event.currentTarget.parentElement.focus({preventScroll: true});
            this.allNames[key] = true;
        },
        showMoreComments: function() {
            let before = new Set(this.folded.shown.map(u => u.key));
            fold.openThreads.add(this.entry[0].link);
            this.$nextTick(() => {
                let first = this.folded.shown.find(u => !before.has(u.key));
                let el = first == null ? null : [...this.$el.querySelectorAll(".feed-thread > .feed-post")].find(e => e.dataset.unit === first.key);
                if (el != null) {
                    el.setAttribute("tabindex", "-1");
                    el.focus();
                }
            });
        },
        openReplies: function(unit) {
            fold.openComments.add(unit.key);
        },
        displaySharingItem: function(entry) {
            return rules.displaySharingItem(entry);
        },
        displayPost: function(entry, rowIndex, row) {
            return rules.displayPost(entry, rowIndex, row);
        },
        displayMedia: function(entry, rowIndex, row) {
            return rules.displayMedia(this.socialData, entry, rowIndex, row);
        },
        displayCommentButton: function(entry, row) {
            return rules.displayCommentButton(this.socialData, this.context.username, entry, row);
        },
        hasThread: function(entry) {
            return rules.hasThread(this.socialData, entry);
        },
        isHidden: function(item) {
            return rules.isHidden(this.socialData, item);
        },
        canComment: function(item) {
            return rules.canComment(this.socialData, this.context.username, item);
        },
        canLoadProfile: function(sharer) {
            return rules.canLoadProfile(this.socialData, sharer);
        },
        initialOf: function(name) {
            return rules.initialOf(name);
        },
        threadIndent: function(item) {
            return rules.threadIndent(item);
        },
    },
}

// the inset draws the original as a card, and cannot require this file, as this one requires it
ShareInset.components = Object.assign({}, ShareInset.components, {FeedCard: module.exports});
</script>

<style>
.feed-card {
	display: flex;
	flex-direction: column;
	gap: 12px;
	padding: 16px 18px;
	color: var(--color);
	background-color: var(--bg);
	border: 1px solid var(--border-color);
	border-radius: var(--radius-container);
	box-shadow: var(--pg-shadow);
}

.feed-thread {
	display: flex;
	flex-direction: column;
	gap: 12px;
}

/* inline with the words, but the height of something to tap; the margin gives the extra back */
.feed-link {
	display: inline-flex;
	align-items: center;
	min-height: 32px;
	margin: -6px 0;
	color: var(--pg-link);
	cursor: pointer;
	overflow-wrap: anywhere;
}

/* a long file name takes two lines, with the whole of it on hover, as the shared view keeps
   its names to one; a tap opens the file, so it has nothing to expand */
.feed-link__name {
	display: -webkit-box;
	-webkit-box-orient: vertical;
	-webkit-line-clamp: 2;
	overflow: hidden;
	overflow-wrap: anywhere;
}

/* hover only where something can hover: on a touch screen it sticks after the tap */
@media (hover: hover) {
	.feed-link:hover {
		text-decoration: underline;
	}

	.feed-action:not(:disabled):hover {
		color: var(--color);
	}
}

.feed-post {
	display: flex;
	flex-direction: column;
	gap: 8px;
}

/* a reply hangs off a thread line, as well as its indent */
.feed-post--reply {
	padding-left: 12px;
	border-left: 2px solid var(--border-color);
}

.feed-preview {
	display: flex;
	align-items: center;
	gap: 12px;
}

/* the picture's own box, so a mark can sit in its corner rather than in the row's */
.feed-preview__frame {
	position: relative;
	display: flex;
}

.feed-preview__thumb {
	max-width: 100%;
	max-height: 240px;
	border-radius: var(--radius-field);
	cursor: pointer;
}

/* where the drive's grid puts it, at the same size */
.feed-mark {
	position: absolute;
	top: 8px;
	right: 8px;
	width: 26px;
	height: 26px;
}

.feed-card .card__icon {
	width: 64px;
	height: 64px;
	color: var(--pg-muted);
	cursor: pointer;
}

.feed-actions {
	display: flex;
	gap: 6px;
}

.feed-action {
	gap: 6px;
	margin-left: -12px;
	color: var(--pg-muted);
}

.feed-action + .feed-action {
	margin-left: 0;
}

@media (max-width: 600px) {
	.feed-card {
		padding: 14px;
	}
}

.inline-svg {
	height: 16px;
	width: 16px;
	fill: currentColor;
}

.share-linkback {
	display: flex;
	flex-direction: column;
	font-size: var(--text-small);
	color: var(--pg-muted);
	overflow-wrap: anywhere;
}

.share-linkback > span:focus {
	outline: none;
}

/* words in the line, with room round them for a finger that the line does not take up */
.share-linkback__more {
	margin: -8px -6px;
	padding: 8px 6px;
	font: inherit;
	color: var(--pg-link);
	background: none;
	border: 0;
	cursor: pointer;
}

/* how many comments the thread has, beside the post's Reply: words, not a control */
.feed-actions .feed-count {
	align-self: center;
	font-size: var(--text-small);
	color: var(--pg-muted);
}

/* a card the keys moved to: scrolled to 16px under the top, and ringed for a keyboard only */
.feed-card {
	scroll-margin-top: 16px;
}

.feed-card:focus {
	outline: none;
}

.feed-card:focus-visible {
	outline: 2px solid var(--pg-focus);
	outline-offset: 2px;
}

/* a finger's 44px, on a phone and on any touch screen; the margins give the extra back, so the
   lines are as tall as they were */
@media (max-width: 600px), (pointer: coarse) {
	.feed-actions .feed-action {
		min-width: 44px;
		min-height: 44px;
		margin-top: -2px;
		margin-bottom: -2px;
	}
}

/* the rest of the comments, under the last one shown, where a comment's own Reply sits: the
   16px indent, 2px thread line and 12px padding of a comment */
.feed-thread > .feed-actions.feed-more {
	margin-left: 30px;
}
</style>
