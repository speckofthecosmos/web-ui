<template>
                                                <div class="feed-meta">
                                                    <a v-if="row.sharer != context.username && canLoadProfile(row.sharer)" v-on:click.stop="$emit('profile', row.sharer)" class="feed-avatar-link">
                                                        <img v-if="row.sharerThumbnail.length > 0" v-bind:src="row.sharerThumbnail" class="profile-thumbnail" alt="">
                                                        <span v-if="row.sharerThumbnail.length == 0" class="feed-avatar" aria-hidden="true">{{ initialOf(row.sharer) }}</span>
                                                    </a>
                                                    <a v-if="row.sharer == context.username" v-on:click.stop="$emit('profile', row.sharer)" class="feed-avatar-link">
                                                        <img v-if="row.sharerThumbnail.length > 0" v-bind:src="row.sharerThumbnail" class="profile-thumbnail" alt="">
                                                        <span v-if="row.sharerThumbnail.length == 0" class="feed-avatar" aria-hidden="true">{{ initialOf(row.sharer) }}</span>
                                                    </a>
                                                    <span class="feed-meta__text">
                                                    <button v-if="row.sharer != context.username && canLoadProfile(row.sharer)" type="button" class="feed-author" @click.stop="$emit('profile', row.sharer)">
                                                        {{ row.sharer }}
                                                    </button>
                                                    <a
                                                        v-if="row.sharer!= context.username && !canLoadProfile(row.sharer)"
                                                        v-on:click="$emit('friend', $event)"
                                                        class="feed-author feed-link">
                                                        <span>{{ row.sharer }}</span>
                                                    </a>
                                                    <button v-if="row.sharer == context.username && row.socialPost != null" type="button" class="feed-author" @click.stop="$emit('profile', row.sharer)">{{ row.sharer }}</button>
                                                    <span v-if="row.socialPost != null" class="feed-meta__dot" aria-hidden="true">&middot;</span>
                                                    <button v-if="row.socialPost != null" type="button" class="feed-time" @click.stop="$emit('open-post', row)"><time :datetime="created.toISOString()" :title="fullTitle">{{ fullDate ? fullTime(created) : shortTime(created, clock.now) }}</time></button>
                                                    <span v-if="row.socialPost == null" class="feed-info">{{ row.info }}</span>
                                                    <span class="feed-status">{{ row.status}}</span>
                                                    </span>
                                                    <button v-if="!readOnly && row.sharer == context.username" type="button" class="feed-post__more" aria-label="Edit or delete" @click="$emit('menu', $event)">
                                                        <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><circle cx="5" cy="12" r="1.8"/><circle cx="12" cy="12" r="1.8"/><circle cx="19" cy="12" r="1.8"/></svg>
                                                    </button>
                                                </div>
</template>

<script>
const i18n = require("../../i18n/index.js");
const rules = require("./feed-rules.js");
const feedTime = require("./feed-time.js");

/** The line over a post or a comment in the feed: its author's photo or initial, their name
 *  (which offers to send a friend request when their profile can't be read), what they did and
 *  when, and on one's own the button for its menu. The name opens the author's page (profile)
 *  and the time the post's own (open-post). */
module.exports = {
    name: 'PostHeader',
    mixins: [i18n],
    props: {
        row: {type: Object, required: true},
        // the full date in place of the short one, on the post's own page
        fullDate: {type: Boolean, default: false},
        // without the button for the menu
        readOnly: {type: Boolean, default: false},
    },
    emits: ['profile', 'friend', 'menu', 'open-post'],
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
/* who, what and when: the avatar, then the words, which wrap on a phone under themselves
   rather than under the avatar, then the post's menu at the end of the line */
.feed-meta {
	display: flex;
	align-items: center;
	gap: 8px;
	font-size: var(--text-small);
	color: var(--pg-muted);
}

.feed-meta--wrap {
	flex-wrap: wrap;
	gap: 6px 8px;
}

.feed-meta__text {
	display: flex;
	flex-wrap: wrap;
	align-items: baseline;
	gap: 2px 6px;
	flex: 1 1 auto;
	min-width: 0;
}

.feed-avatar-link {
	display: inline-flex;
	align-items: center;
	gap: 8px;
	color: var(--color);
	cursor: pointer;
	text-decoration: none;
}

.feed-avatar {
	display: inline-flex;
	align-items: center;
	justify-content: center;
	flex: none;
	width: 32px;
	height: 32px;
	border-radius: 50%;
	font-size: 14px;
	font-weight: var(--bold);
	color: var(--pg-on-ok);
	background-color: var(--pg-tint-ok);
}

.feed-author {
	font-weight: var(--bold);
	color: var(--color);
}

.feed-meta .profile-thumbnail {
	width: 32px;
	height: 32px;
	border-radius: 50%;
	object-fit: cover;
}

/* the menu of one's own post: a control a finger and a keyboard can use, where the old one
   was a 16px icon a click alone reached */
.feed-post__more {
	display: flex;
	align-items: center;
	justify-content: center;
	flex: none;
	width: 36px;
	height: 36px;
	margin: -6px -6px -6px 0;
	padding: 0;
	border: 0;
	border-radius: 50%;
	background-color: transparent;
	color: var(--pg-muted);
	cursor: pointer;
}

.feed-post__more:focus-visible {
	outline: 2px solid var(--pg-focus);
	outline-offset: 2px;
}

.feed-post__more svg {
	width: 18px;
	height: 18px;
}

/* hover only where something can hover: on a touch screen it sticks after the tap */
@media (hover: hover) {
	.feed-post__more:hover {
		background-color: var(--pg-surface-2);
		color: var(--color);
	}
}

/* the name and the time are buttons that read as the words they were */
.feed-meta button.feed-author,
.feed-meta .feed-time {
    margin: 0;
    padding: 0;
    border: 0;
    background: none;
    color: inherit;
    font: inherit;
    text-align: left;
    cursor: pointer;
}

.feed-meta button.feed-author {
    font-weight: var(--bold);
    color: var(--color);
}

.feed-meta button.feed-author:focus-visible,
.feed-meta .feed-time:focus-visible {
    outline: 2px solid var(--pg-focus);
    outline-offset: 2px;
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
