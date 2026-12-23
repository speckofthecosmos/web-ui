<template>
    <div class="share-inset" :class="'share-inset--' + state" :inert="preview" @click="openIt">
        <div v-if="repostedBy" class="share-inset__by">{{ repostedBy }}</div>
        <div v-if="state == 'loading'" class="share-inset__wait" aria-hidden="true"></div>
        <!-- not one of the feed's own cards, which its keys go to and its scrolling keeps by their link -->
        <FeedCard v-if="state == 'shown'" :entry="block" :readOnly="true" :data-entry-link="null" :tabindex="null"
            @profile="feedHost.openProfile($event)" @open-post="feedHost.openPost(share.path)" @view-media="viewMedia"></FeedCard>
        <div v-if="state == 'locked'" class="share-inset__box">
            <div class="feed-meta">
                <img v-if="photo" :src="photo" class="profile-thumbnail" alt="">
                <span v-if="!photo" class="feed-avatar" aria-hidden="true">{{ initialOf(share.owner) }}</span>
                <span class="feed-author">{{ share.owner }}</span>
            </div>
            <p class="pg-note">{{ named("SHARE.LOCKED") }}</p>
        </div>
        <div v-if="state == 'unfollowed'" class="share-inset__box share-inset__box--line">
            <span class="pg-note">{{ named("SHARE.UNFOLLOWED") }}</span>
            <button v-if="!notFound" type="button" class="pg-btn pg-btn--quiet" :disabled="searching" @click="showUnfollowed()">{{ translate("SHARE.UNFOLLOWED.SHOW") }}</button>
        </div>
        <p v-if="line" class="share-inset__box pg-note">{{ translate(line) }}</p>
    </div>
</template>

<script>
const { openOriginal, relationTo } = require("../../mixins/share/open-original.js");
const i18n = require("../../i18n/index.js");
const rules = require("./feed-rules.js");

const LINES = {blocked: "NEWSFEED.HIDDEN.BLOCKED", gone: "SHARE.GONE", unread: "SHARE.UNREAD"};

/** The original inside a share's card, read with the reader's own access once the card comes near
 *  the screen: the post, or a card or a line saying why it is not there. The class
 *  share-inset--<state> says which: loading, shown, locked, unfollowed, gone, blocked or unread.
 *  share is {kind, owner, path}; sharer the name of who shared it; preview is for the composer,
 *  where nothing in it can be clicked. <FeedCard> can be used in the template: a card holds an
 *  inset and an inset a card, and two files that require each other cannot be bundled, so
 *  FeedCard.vue adds itself to the components here. Requiring FeedCard.vue in this file breaks
 *  the build. */
module.exports = {
    name: 'ShareInset',
    inject: ['feedHost'],
    mixins: [i18n],
    props: {
        share: {type: Object, required: true},
        sharer: {type: String, default: ''},
        preview: {type: Boolean, default: false},
    },
    data() {
        return {
            state: 'loading',
            block: null, // the original as a card's rows
            photo: null, // of the author of a locked post
            searching: false, // for an unfollowed author's post
            notFound: false,
        };
    },
    computed: {
        ...Vuex.mapState([
            'context',
            'socialData',
            'offline',
        ]),
        repostedBy() {
            if (this.share.kind !== "repost" || ! this.sharer)
                return "";
            return this.sharer === this.context.username ? this.translate("SHARE.REPOSTED.YOU")
                : this.translate("SHARE.REPOSTED").replace("$NAME", this.sharer);
        },
        line() {
            return LINES[this.state];
        },
        relation() {
            return relationTo(this.socialData, this.share.owner);
        },
        // the card gives a new share at every redraw, so what it names is watched, not the object
        shareKey() {
            return [this.share.kind, this.share.owner, this.share.path].join(" ");
        },
    },
    watch: {
        shareKey() {
            this.readAgain();
        },
        // followed, unfollowed or blocked since; the first answer is waited for by the read itself,
        // unless it came too late for that
        relation(now, before) {
            if (before != null || this.state === 'unread')
                this.readAgain();
        },
    },
    created() {
        this.reading = 0; // which read is the current one; 0 before the first
    },
    mounted() {
        // about a screen ahead, as the feed's tiles
        this.observer = new IntersectionObserver(entries => {
            if (! entries[entries.length - 1].isIntersecting)
                return;
            this.observer.disconnect();
            if (this.reading == 0)
                this.resolve();
        }, {rootMargin: '100% 0px'});
        this.observer.observe(this.$el);
    },
    beforeUnmount() {
        this.observer.disconnect();
        this.reading++;
    },
    methods: {
        initialOf(name) {
            return rules.initialOf(name);
        },
        named(key) {
            return this.translate(key).replace("$NAME", this.share.owner);
        },
        readAgain() {
            if (this.reading > 0)
                this.resolve();
        },
        async resolve() {
            let reading = ++this.reading, share = this.share;
            this.state = 'loading';
            this.block = null;
            this.photo = null;
            this.searching = false;
            this.notFound = false;
            let {state, file} = await openOriginal({
                context: this.context,
                socialData: this.socialData,
                offline: this.offline,
                feedItems: () => this.feedHost.feedItems(),
            }, share);
            if (reading !== this.reading)
                return;
            if (state === 'shown')
                return this.draw(file, reading);
            this.state = state;
            if (state === 'locked')
                this.readPhoto(share.owner, reading);
        },
        async draw(file, reading) {
            let block = await this.feedHost.loadThread(file, this.share.path, false);
            if (reading !== this.reading)
                return;
            this.block = block;
            this.state = block == null ? 'unread' : 'shown';
        },
        // the button is there only for an unfollowed author, who is never one the reader blocked
        async showUnfollowed() {
            let reading = this.reading;
            this.searching = true;
            let file = await this.feedHost.openUnfollowedPost(this.share.owner, this.share.path);
            if (reading !== this.reading)
                return;
            this.searching = false;
            if (file == null)
                this.notFound = true;
            else
                await this.draw(file, reading);
        },
        readPhoto(name, reading) {
            if (this.relation !== 'following')
                return;
            peergos.shared.user.ProfilePaths.getProfilePhoto(name, this.context).thenApply(found => {
                let data = found.isPresent() ? found.get() : [];
                if (reading === this.reading && data.length > 0)
                    this.photo = "data:image/png;base64," + window.btoa(Array.from(data, b => String.fromCharCode(b & 0xff)).join(""));
                return null;
            }).exceptionally(t => {
                console.log("Couldn't read the photo of " + name);
                return null;
            });
        },
        viewMedia(mediaList, index) {
            this.feedHost.viewMedia(mediaList, index);
        },
        // a click on the post opens its page, but not one on what has a use of its own
        openIt(event) {
            if (this.preview || this.state !== 'shown' || event.target.closest("a, button, .feed-media") != null)
                return;
            this.feedHost.openPost(this.share.path);
        },
    },
}
</script>

<style>
.share-inset {
	display: flex;
	flex-direction: column;
	gap: 8px;
	min-width: 0;
}

.share-inset__by {
	font-size: var(--text-small);
	color: var(--pg-muted);
}

.share-inset .feed-card,
.share-inset__box {
	padding: 12px 14px;
	border: 1px solid var(--border-color);
	border-radius: var(--radius-field);
	box-shadow: none;
}

.share-inset--shown .feed-card {
	cursor: pointer;
}

/* as tall as a line of words in its box, which most of the others are */
.share-inset__wait {
	min-height: 46px;
	border: 1px solid var(--border-color);
	border-radius: var(--radius-field);
}

.share-inset__box {
	display: flex;
	flex-direction: column;
	gap: 8px;
}

.share-inset__box--line {
	flex-direction: row;
	flex-wrap: wrap;
	align-items: center;
	padding-top: 4px;
	padding-bottom: 4px;
}
</style>
