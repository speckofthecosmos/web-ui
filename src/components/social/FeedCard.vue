<template>
                            <div class="feed-card" :data-entry-link="entry[0].link">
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
                                <div v-if="!entry[0].isDirectory && entry[0].sharer != context.username && !entry[0].isMedia && canComment(entry[0])" class="feed-actions">
                                    <button type="button" class="pg-btn pg-btn--quiet feed-action" @click="$emit('reply', $event, entry[0])">
                                        <svg class="inline-svg" viewBox="0 0 1792 1792" xmlns="http://www.w3.org/2000/svg" aria-hidden="true"><path d="M896 384q-204 0-381.5 69.5t-282 187.5-104.5 255q0 112 71.5 213.5t201.5 175.5l87 50-27 96q-24 91-70 172 152-63 275-171l43-38 57 6q69 8 130 8 204 0 381.5-69.5t282-187.5 104.5-255-104.5-255-282-187.5-381.5-69.5zm896 512q0 174-120 321.5t-326 233-450 85.5q-70 0-145-8-198 175-460 242-49 14-114 22h-5q-15 0-27-10.5t-16-27.5v-1q-3-4-.5-12t2-10 4.5-9.5l6-9 7-8.5 8-9q7-8 31-34.5t34.5-38 31-39.5 32.5-51 27-59 26-76q-157-89-247.5-220t-90.5-281q0-174 120-321.5t326-233 450-85.5 450 85.5 326 233 120 321.5z"/></svg>
                                        Comment
                                    </button>
                                </div>
                            </div>
                            <div v-if="hasThread(entry)" class="feed-thread">
                                    <div v-for="(row, rowIndex) in entry">
                                        <div v-if="displayMedia(entry, rowIndex, row)">
                                            <PostMedia :media="row.mediaList" v-bind:style="{ marginLeft: threadIndent(row) }" @view-media="$emit('view-media', row.mediaList, $event)"></PostMedia>
                                            <div v-if="displayCommentButtonForPrevious(entry, rowIndex)" class="feed-actions" v-bind:style="{ marginLeft: threadIndent(entry[rowIndex-1]) }">
                                                <button type="button" class="pg-btn pg-btn--quiet feed-action" @click="$emit('reply', $event, entry[rowIndex-1])">
                                                    <svg class="inline-svg" viewBox="0 0 1792 1792" xmlns="http://www.w3.org/2000/svg" aria-hidden="true"><path d="M1792 1120q0 166-127 451-3 7-10.5 24t-13.5 30-13 22q-12 17-28 17-15 0-23.5-10t-8.5-25q0-9 2.5-26.5t2.5-23.5q5-68 5-123 0-101-17.5-181t-48.5-138.5-80-101-105.5-69.5-133-42.5-154-21.5-175.5-6h-224v256q0 26-19 45t-45 19-45-19l-512-512q-19-19-19-45t19-45l512-512q19-19 45-19t45 19 19 45v256h224q713 0 875 403 53 134 53 333z"/></svg>
                                                    Reply
                                                </button>
                                            </div>
                                        </div>
                                        <div v-if="displayPost(entry, rowIndex, row) && isHidden(row)" class="feed-post feed-post--hidden" :class="{'feed-post--reply': row.indent > 1}" v-bind:style="{ marginLeft: threadIndent(row) }">
                                            <div class="post-content pg-note">{{ translate("NEWSFEED.HIDDEN.BLOCKED") }}</div>
                                        </div>
                                        <div v-if="displayPost(entry, rowIndex, row) && !isHidden(row)" class="feed-post" :class="{'feed-post--reply': row.indent > 1}" v-bind:style="{ marginLeft: threadIndent(row) }">
                                                <PostHeader :row="row" @profile="$emit('profile', $event)" @friend="$emit('friend', $event, row)" @menu="$emit('post-menu', $event, row)"></PostHeader>
                                                <PostText v-if="row.name.length > 0" :text="row.name"></PostText>
                                            <div v-if="!(rowIndex + 1 < entry.length && entry[rowIndex+1].isMedia) && displayCommentButton(entry, row)" class="feed-actions">
                                                <button type="button" class="pg-btn pg-btn--quiet feed-action" @click="$emit('reply', $event, row)">
                                                    <svg class="inline-svg" viewBox="0 0 1792 1792" xmlns="http://www.w3.org/2000/svg" aria-hidden="true"><path d="M1792 1120q0 166-127 451-3 7-10.5 24t-13.5 30-13 22q-12 17-28 17-15 0-23.5-10t-8.5-25q0-9 2.5-26.5t2.5-23.5q5-68 5-123 0-101-17.5-181t-48.5-138.5-80-101-105.5-69.5-133-42.5-154-21.5-175.5-6h-224v256q0 26-19 45t-45 19-45-19l-512-512q-19-19-19-45t19-45l512-512q19-19 45-19t45 19 19 45v256h224q713 0 875 403 53 134 53 333z"/></svg>
                                                    Reply
                                                </button>
                                            </div>
                                        </div>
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
const i18n = require("../../i18n/index.js");
const fileIcon = require("../../mixins/fileicon/index.js");
const rules = require("./feed-rules.js");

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
    },
    mixins: [i18n, fileIcon],
    props: {
        entry: {type: Array, required: true},
        tileBudget: {type: Object, required: true},
    },
    emits: ['profile', 'friend', 'post-menu', 'reply', 'view-media', 'view', 'view-folder', 'open-tile', 'join-chat', 'open-chat'],
    computed: {
        ...Vuex.mapState([
            'context',
            'socialData',
        ]),
    },
    methods: {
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
        displayCommentButtonForPrevious: function(entry, rowIndex) {
            return rules.displayCommentButtonForPrevious(this.socialData, this.context.username, entry, rowIndex);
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
</script>
