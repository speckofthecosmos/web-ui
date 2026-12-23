<template>
    <div class="feed-media feed-media--grid" :class="'feed-media--' + Math.min(media.length, 5)">
        <div v-for="(item, index) in shown" :key="pathOf(item) + '#' + index" class="feed-media__item" :class="{'feed-media__item--icon': !item.hasThumbnail}"
             :data-full="stateOf(item)" :style="tileStyle(index)">
            <a v-if="!item.hasThumbnail">
                <AppIcon v-on:click="$emit('view-media', index)" class="card__icon" :icon="fileIcon(item.fileType)"> </AppIcon>
            </a>
            <img v-if="item.hasThumbnail" v-on:click="$emit('view-media', index)"
                 v-bind:src="srcOf(item)"
                 :alt="item.alt || ''"/>
            <MediaMark v-if="item.hasThumbnail" :type="item.fileType" class="feed-mark"/>
            <span v-if="index === 3 && media.length > 4" class="feed-media__more" @click="$emit('view-media', 3)">{{ moreText }}</span>
        </div>
    </div>
</template>

<script>
const AppIcon = require("../AppIcon.vue");
const MediaMark = require("../drive/MediaMark.vue");
const i18n = require("../../i18n/index.js");
const fileIcon = require("../../mixins/fileicon/index.js");
const {thumbSize} = require("./thumb-size.js");
const fullImage = require("./full-image.js");

/** The pictures and files of a post or a comment, as one box in the post's column: one picture
 *  whole at its own shape, two side by side, three as one tall and two stacked, four two by two,
 *  and more as the first four with the count of the rest on the last. A tap on one opens the
 *  row from it. Each item is a media row of the feed's timeline: file, link, thumbnail,
 *  hasThumbnail, fileType and, once it is read, alt.
 *
 *  Each tile shows its thumbnail from the first frame, and a tile the thumbnail is too small
 *  for swaps in the whole picture once it comes within 600 px of the screen; data-full says
 *  which it shows (thumb, loading, full, or skipped when the whole one would not load). */
module.exports = {
    name: 'PostMedia',
    components: {
        AppIcon,
        MediaMark,
    },
    mixins: [i18n, fileIcon],
    props: {
        media: {type: Array, required: true},
    },
    emits: ['view-media'],
    data() {
        return {
            states: {}, // by path: loading, full or skipped; thumb when absent
            urls: {}, // by path: the whole picture's object URL
        };
    },
    computed: {
        ...Vuex.mapState([
            'context',
        ]),
        shown() {
            return this.media.slice(0, 4);
        },
        sizes() {
            return this.shown.map(item => item.hasThumbnail ? thumbSize(item.thumbnail) : null);
        },
        moreText() {
            return this.translate("NEWSFEED.MEDIA.MORE").replace("$COUNT", this.media.length - 4);
        },
    },
    watch: {
        media() {
            this.adopt();
        },
    },
    created() {
        this.near = {}; // by path: whether the tile is within the observer's margin
        this.queued = {};
        this.observed = new WeakSet();
        this.adopt();
    },
    mounted() {
        this.observer = new IntersectionObserver(this.nearScreen, {rootMargin: '600px 0px'});
        this.observeTiles();
    },
    updated() {
        this.observeTiles();
    },
    beforeUnmount() {
        this.gone = true;
        if (this.observer)
            this.observer.disconnect();
    },
    methods: {
        wantsFull(file, boxCssWidth, thumbW) {
            return fullImage.wantsFull(file, boxCssWidth, thumbW);
        },
        // for tests: how many whole pictures the feed keeps as object URLs
        fullCount() {
            return fullImage.count();
        },
        pathOf(item) {
            return item.link || item.path || (item.file ? item.file.getFileProperties().name : '');
        },
        stateOf(item) {
            return this.states[this.pathOf(item)] || 'thumb';
        },
        srcOf(item) {
            return this.urls[this.pathOf(item)] || item.thumbnail;
        },
        tileStyle(index) {
            let size = this.sizes[index];
            if (this.media.length !== 1 || size == null)
                return null;
            // a panorama, or a header cut short or made up, still gets a box a quarter as tall as wide
            let ratio = size.w / size.h;
            if (! (ratio > 0) || ! isFinite(ratio))
                return null;
            return {aspectRatio: String(Math.min(4, Math.max(0.25, ratio)))};
        },
        // a picture already read whole, for this tile or an earlier one of the same file
        adopt() {
            this.shown.forEach(item => {
                let path = this.pathOf(item);
                if (this.urls[path] != null)
                    return;
                let url = fullImage.peek(path);
                if (url != null) {
                    this.urls[path] = url;
                    this.states[path] = 'full';
                }
            });
        },
        observeTiles() {
            if (! this.observer)
                return;
            for (let tile of this.$el.children)
                if (! this.observed.has(tile)) {
                    this.observed.add(tile);
                    this.observer.observe(tile);
                }
        },
        nearScreen(entries) {
            let tiles = Array.prototype.slice.call(this.$el.children);
            entries.forEach(entry => {
                let index = tiles.indexOf(entry.target), item = this.shown[index];
                if (item == null || ! item.hasThumbnail)
                    return;
                let path = this.pathOf(item);
                this.near[path] = entry.isIntersecting;
                // off the band: back to the thumbnail, so the whole picture can leave the cache
                if (! entry.isIntersecting) {
                    if (this.states[path] === 'full') {
                        delete this.urls[path];
                        delete this.states[path];
                    }
                    return;
                }
                if (this.states[path] != null || this.queued[path])
                    return;
                let url = fullImage.peek(path);
                if (url != null) {
                    this.urls[path] = url;
                    this.states[path] = 'full';
                    return;
                }
                let size = this.sizes[index];
                if (! this.wantsFull(item.file, entry.boundingClientRect.width, size == null ? 0 : size.w))
                    return;
                this.fetchFull(item, path);
            });
        },
        fetchFull(item, path) {
            this.queued[path] = true;
            fullImage.load(item.file, {
                path: path,
                network: this.context.network,
                crypto: this.context.crypto,
                wanted: () => ! this.gone && this.near[path] === true,
                started: () => {
                    this.states[path] = 'loading';
                },
            }).then(url => {
                if (this.near[path] === true) {
                    this.urls[path] = url;
                    this.states[path] = 'full';
                } else {
                    delete this.states[path];
                }
            }, e => {
                if (e === fullImage.DROPPED) {
                    delete this.states[path];
                } else {
                    console.log("The whole picture of " + path + " did not load: " + e);
                    this.states[path] = 'skipped';
                }
            }).then(() => {
                delete this.queued[path];
            });
        },
    },
}
</script>

<style>
.feed-media {
	display: flex;
	flex-wrap: wrap;
	gap: 8px;
}

.feed-media__item {
	position: relative;
}

.feed-media__item img {
	display: block;
	max-width: 160px;
	max-height: 160px;
	border-radius: var(--radius-field);
	cursor: pointer;
}

/* the pictures fill the post's column as one box: rounded at its corners, 6px between tiles */
.feed-media.feed-media--grid {
	display: grid;
	grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
	grid-template-rows: minmax(0, 1fr);
	gap: 6px;
	aspect-ratio: 16 / 9;
	min-height: 0;
	border-radius: var(--radius-field);
	overflow: hidden;
}

.feed-media.feed-media--3,
.feed-media.feed-media--4,
.feed-media.feed-media--5 {
	grid-template-rows: minmax(0, 1fr) minmax(0, 1fr);
}

.feed-media--3 .feed-media__item:first-child {
	grid-row: 1 / span 2;
}

.feed-media--grid .feed-media__item {
	position: relative;
	min-width: 0;
	min-height: 0;
	overflow: hidden;
	background-color: var(--pg-surface-2);
}

/* the tile's img is laid over it, so the box is the grid's, never the picture's own size */
.feed-media--grid .feed-media__item img {
	position: absolute;
	top: 0;
	left: 0;
	width: 100%;
	height: 100%;
	max-width: none;
	max-height: none;
	object-fit: cover;
	object-position: 50% 50%;
	border-radius: 0;
}

/* one picture whole at its own shape (set on the tile from its thumbnail; 4:3 when that is
   not known), cut at the bottom past 85% of the screen, which leaves the name line in view,
   or 420px, which keeps a phone held sideways from cutting it to a strip */
.feed-media.feed-media--1 {
	display: block;
	aspect-ratio: auto;
}

.feed-media--1 .feed-media__item {
	aspect-ratio: 4 / 3;
	max-height: max(85vh, 420px);
}

.feed-media--1 .feed-media__item img {
	object-position: 50% 0%;
}

/* a file without a thumbnail: its icon, centred in a tile; alone, the icon as it was */
.feed-media--grid .feed-media__item--icon {
	display: flex;
	align-items: center;
	justify-content: center;
}

.feed-media.feed-media--1 .feed-media__item--icon {
	display: block;
	aspect-ratio: auto;
	background-color: transparent;
}

.feed-media__more {
	position: absolute;
	top: 0;
	left: 0;
	width: 100%;
	height: 100%;
	display: flex;
	align-items: center;
	justify-content: center;
	font-size: var(--title);
	font-weight: var(--bold);
	color: var(--white);
	background-color: var(--pg-scrim);
	cursor: pointer;
}
</style>
