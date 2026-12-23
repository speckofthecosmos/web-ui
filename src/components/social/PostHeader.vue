<template>
                                                <div class="feed-meta">
                                                    <a v-if="row.sharer != context.username && canLoadProfile(row.sharer)" v-on:click="$emit('profile', row.sharer)" class="feed-avatar-link">
                                                        <img v-if="row.sharerThumbnail.length > 0" v-bind:src="row.sharerThumbnail" class="profile-thumbnail" alt="">
                                                        <span v-if="row.sharerThumbnail.length == 0" class="feed-avatar" aria-hidden="true">{{ initialOf(row.sharer) }}</span>
                                                    </a>
                                                    <a v-if="row.sharer == context.username" v-on:click="$emit('profile', row.sharer)" class="feed-avatar-link">
                                                        <img v-if="row.sharerThumbnail.length > 0" v-bind:src="row.sharerThumbnail" class="profile-thumbnail" alt="">
                                                        <span v-if="row.sharerThumbnail.length == 0" class="feed-avatar" aria-hidden="true">{{ initialOf(row.sharer) }}</span>
                                                    </a>
                                                    <span class="feed-meta__text">
                                                    <span v-if="row.sharer != context.username && canLoadProfile(row.sharer)" class="feed-author">
                                                        {{ row.sharer }}
                                                    </span>
                                                    <a
                                                        v-if="row.sharer!= context.username && !canLoadProfile(row.sharer)"
                                                        v-on:click="$emit('friend', $event)"
                                                        class="feed-author feed-link">
                                                        <span>{{ row.sharer }}</span>
                                                    </a>
                                                    <span v-if="row.sharer == context.username && row.socialPost != null" class="feed-author">{{ row.sharer }}</span>
                                                    <span v-if="row.socialPost != null" class="feed-meta__dot" aria-hidden="true">&middot;</span>
                                                    <time v-if="row.socialPost != null" class="feed-time" :datetime="created.toISOString()" :title="fullTitle" @click="showFull = ! showFull">{{ showFull ? fullTime(created) : shortTime(created, clock.now) }}</time>
                                                    <span v-if="row.socialPost == null" class="feed-info">{{ row.info }}</span>
                                                    <span class="feed-status">{{ row.status}}</span>
                                                    </span>
                                                    <button v-if="row.sharer == context.username" type="button" class="feed-post__more" aria-label="Edit or delete" @click="$emit('menu', $event)">
                                                        <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><circle cx="5" cy="12" r="1.8"/><circle cx="12" cy="12" r="1.8"/><circle cx="19" cy="12" r="1.8"/></svg>
                                                    </button>
                                                </div>
</template>

<script>
const i18n = require("../../i18n/index.js");
const rules = require("./feed-rules.js");
const feedTime = require("./feed-time.js");

/** The line over a post or a comment in the feed: its author's photo or initial, their name
 *  (which offers to send a friend request when they are not one), what they did and when, and
 *  on one's own the button for its menu. */
module.exports = {
    name: 'PostHeader',
    mixins: [i18n],
    props: {
        row: {type: Object, required: true},
    },
    emits: ['profile', 'friend', 'menu'],
    data() {
        return {showFull: false};
    },
    created() {
        feedTime.freshen();
    },
    mounted() {
        feedTime.start();
    },
    beforeUnmount() {
        feedTime.stop();
    },
    computed: {
        clock() {
            return feedTime.clock;
        },
        created() {
            return feedTime.createdAt(this.row.socialPost);
        },
        // Dec 19, 2026, 2:05 PM, and on an edited post · edited Dec 20, 2026, 9:00 AM
        fullTitle() {
            let edited = feedTime.editedAt(this.row.socialPost);
            return feedTime.fullTime(this.created)
                + (edited == null ? '' : ' · ' + this.translate("NEWSFEED.EDITED") + ' ' + feedTime.fullTime(edited));
        },
        ...Vuex.mapState([
            'context',
            'socialData',
        ]),
    },
    methods: {
        shortTime: function(date, now) {
            return feedTime.shortTime(date, now, this.translate("NEWSFEED.NOW"));
        },
        fullTime: function(date) {
            return feedTime.fullTime(date);
        },
        canLoadProfile: function(sharer) {
            return rules.canLoadProfile(this.socialData, sharer);
        },
        initialOf: function(name) {
            return rules.initialOf(name);
        },
    },
}
</script>

<style>
.feed-time {
    cursor: pointer;
}

/* a finger's 44px, on a phone and on any touch screen; the margins give the extra back, so the
   line is as tall as it was and the menu's dots sit where they did */
@media (max-width: 600px), (pointer: coarse) {
    .feed-meta .feed-post__more {
        width: 44px;
        height: 44px;
        margin: -10px -10px -10px -4px;
    }

    .feed-meta .feed-time {
        padding: 14px 0;
        margin: -14px 0;
    }
}
</style>
