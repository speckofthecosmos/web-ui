<template>
    <div class="feed-media">
        <div v-for="(item, index) in media" class="feed-media__item">
            <a v-if="!item.hasThumbnail">
                <AppIcon v-on:click="$emit('view-media', index)" class="card__icon" :icon="fileIcon(item.fileType)"> </AppIcon>
            </a>
            <img v-if="item.hasThumbnail" v-on:click="$emit('view-media', index)" v-bind:src="item.thumbnail" :alt="item.alt || ''"/>
            <MediaMark v-if="item.hasThumbnail" :type="item.fileType" class="feed-mark"/>
        </div>
    </div>
</template>

<script>
const AppIcon = require("../AppIcon.vue");
const MediaMark = require("../drive/MediaMark.vue");
const fileIcon = require("../../mixins/fileicon/index.js");

/** The pictures and files of a post or a comment, in a row. A tap on one opens the row from it.
 *  Each item is a media row of the feed's timeline: file, link, thumbnail, hasThumbnail,
 *  fileType and, once it is read, alt. */
module.exports = {
    name: 'PostMedia',
    components: {
        AppIcon,
        MediaMark,
    },
    mixins: [fileIcon],
    props: {
        media: {type: Array, required: true},
    },
    emits: ['view-media'],
}
</script>
