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
                                                        <span>{{ row.sharer }}&nbsp;</span>
                                                    </a>
                                                    <span class="feed-info">{{ row.info }}</span>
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
    computed: {
        ...Vuex.mapState([
            'context',
            'socialData',
        ]),
    },
    methods: {
        canLoadProfile: function(sharer) {
            return rules.canLoadProfile(this.socialData, sharer);
        },
        initialOf: function(name) {
            return rules.initialOf(name);
        },
    },
}
</script>
