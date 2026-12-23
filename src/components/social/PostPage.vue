<template>
    <section class="post-page">
        <div class="post-page__bar">
            <button type="button" class="pg-btn pg-btn--quiet" @click="back()">
                <svg class="post-page__arrow" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M19 12H5M12 19l-7-7 7-7"/></svg>
                {{ translate("POSTPAGE.BACK") }}
            </button>
            <button v-if="state == 'shown'" type="button" class="pg-btn pg-btn--quiet" @click="copyLink()">{{ translate("POSTPAGE.COPY") }}</button>
        </div>

        <div v-if="state == 'reading'" class="feed-skeletons">
            <span class="feed-skeletons__status" role="status">{{ translate("NEWSFEED.LOADING") }}</span>
            <div class="feed-card feed-skeleton" aria-hidden="true">
                <div class="feed-skeleton__head">
                    <span class="feed-skeleton__circle"></span>
                    <span class="feed-skeleton__bar feed-skeleton__bar--name"></span>
                </div>
                <span class="feed-skeleton__bar"></span>
            </div>
        </div>

        <FeedCard v-else-if="state == 'shown'" :entry="entry" :linkback="feedHost.linkbackOf(path, shares)" expanded fullDate
            @profile="feedHost.openProfile" @open-post="feedHost.openPost($event.link)" @view-media="feedHost.viewMedia"
            @friend="(event, row) => $emit('friend', event, row)"
            @post-menu="(event, row) => $emit('post-menu', event, row)"
            @reply="(event, row) => $emit('reply', event, row)"
            @share="(event, row) => $emit('share', event, row)"></FeedCard>

        <!-- the author and the words, and nothing else of the post: its path holds its date -->
        <div v-else-if="state == 'locked'" class="feed-card">
            <div class="feed-meta">
                <img v-if="photo.length > 0" :src="photo" class="profile-thumbnail" alt="">
                <span v-else class="feed-avatar" aria-hidden="true">{{ initial }}</span>
                <span class="feed-author">{{ owner }}</span>
            </div>
            <p class="pg-note">{{ named("SHARE.LOCKED") }}</p>
        </div>

        <div v-else class="feed-card">
            <p class="pg-note">{{ line }}</p>
            <div v-if="state == 'unfollowed' && !searchFailed" class="feed-actions">
                <button type="button" class="pg-btn" @click="showUnfollowed()">{{ translate("SHARE.UNFOLLOWED.SHOW") }}</button>
            </div>
        </div>
    </section>
</template>

<script>
const FeedCard = require("./FeedCard.vue");
const rules = require("./feed-rules.js");
const i18n = require("../../i18n/index.js");
const routerMixins = require("../../mixins/router/index.js");
const { openOriginal } = require("../../mixins/share/open-original.js");

// a read that dies never answers; from a link, the first ones share the wait with the sign-in's
const WAIT_MILLIS = 30000;

/** What the promise gives, or a rejection once it has taken too long. */
function inTime(promise) {
    let timer;
    let late = new Promise((resolve, reject) => { timer = setTimeout(() => reject("timed out"), WAIT_MILLIS); });
    return Promise.race([promise, late]).finally(() => clearTimeout(timer));
}

/** A post's own page, over the feed: the whole post with every comment open, or why it can't be
 *  shown. path is the post's, with no leading slash. change is the last thing the member did to
 *  a post through the feed's composer or menu, a new object each time: {action: 'add', 'reply',
 *  'edit' or 'delete', path}, or {action: 'refresh', path: null} once the feed has been read
 *  again, or null. feedHost is what the feed offers its cards and pages (NewsFeed's provide). */
module.exports = {
    name: 'PostPage',
    components: {
        FeedCard,
    },
    mixins: [i18n, routerMixins],
    inject: ['feedHost'],
    props: {
        path: {type: String, required: true},
        change: {type: Object, default: null},
    },
    emits: ['friend', 'post-menu', 'reply', 'share'],
    data() {
        return {
            // 'reading', then what openOriginal answers: 'shown', 'locked', 'unfollowed', 'gone',
            // 'blocked' or 'unread'
            state: 'reading',
            entry: null,
            photo: "",
            // the member asked for this post of someone they unfollowed
            showAnyway: false,
            searchFailed: false,
            // the shares of this post that the feed has not loaded, once they have been read
            shares: [],
        }
    },
    created() {
        // counts the readings, as only the newest may draw
        this.reading = 0;
        this.read();
    },
    beforeUnmount() {
        this.reading++;
    },
    computed: {
        ...Vuex.mapState([
            'context',
            'socialData',
        ]),
        ...Vuex.mapGetters([
            'getPath',
        ]),
        owner() {
            return this.path.substring(0, this.path.indexOf("/"));
        },
        initial() {
            return rules.initialOf(this.owner);
        },
        line() {
            switch (this.state) {
                case 'gone': return this.translate("SHARE.GONE");
                case 'unfollowed': return this.named("SHARE.UNFOLLOWED");
                case 'blocked': return this.translate("NEWSFEED.HIDDEN.BLOCKED");
                default: return this.translate("SHARE.UNREAD");
            }
        },
    },
    watch: {
        change(change) {
            if (change == null)
                return;
            if (change.action === 'delete' && change.path === this.path)
                this.toFeed();
            // a refresh can bring what the page could not show; a post on it stays as it is
            else if (change.action === 'refresh' ? this.state !== 'shown' : change.action !== 'add')
                this.read();
        },
    },
    methods: {
        named(key) {
            return (this.translate(key) || "").replace("$NAME", () => this.owner);
        },
        /** Whether the social state has been read. A link opens the page before it has, and until
         *  then nobody is known as blocked or followed. Every account has its groups. */
        peopleRead() {
            let isRead = () => Object.keys(this.socialData.groupsNameToUid).length > 0;
            if (isRead())
                return Promise.resolve(true);
            let stop;
            return inTime(new Promise(resolve => {
                stop = this.$watch(isRead, read => { if (read) resolve(true); });
            })).catch(() => false).finally(() => stop());
        },
        /** Promise of {state, file}. Without the list of people, or the member's own list of what
         *  they were sent, nobody can say that a post is locked or gone. */
        async open() {
            let known = await this.peopleRead();
            let feedItems = () => inTime(this.feedHost.feedItems()).catch(e => {
                known = false;
                return [];
            });
            let share = {kind: 'pointer', owner: this.owner, path: "/" + this.path};
            let deps = {context: this.context, socialData: this.socialData, offline: this.$store.state.offline, feedItems: feedItems};
            let found = await openOriginal(deps, share);
            if (found.state === 'unfollowed' && this.showAnyway) {
                let file = await this.feedHost.openUnfollowedPost(this.owner, share.path);
                this.searchFailed = file == null;
                return file == null ? found : {state: 'shown', file: file};
            }
            return ! known && (found.state === 'locked' || found.state === 'gone') ? {state: 'unread', file: null} : found;
        },
        /** Reads the post, then its comments, and draws each as it comes. A post already on the
         *  page stays as it is until the whole of it has been read again. */
        async read() {
            let reading = ++this.reading;
            let current = () => reading === this.reading;
            let again = this.state === 'shown';
            let found;
            try {
                found = await inTime(this.open());
            } catch (e) {
                console.log("Couldn't open the post " + this.path + ": " + (e != null && e.getMessage ? e.getMessage() : e));
                found = {state: 'unread', file: null};
            }
            if (! current() || (again && found.state === 'unread'))
                return;
            if (found.state !== 'shown') {
                this.state = found.state;
                if (found.state === 'locked')
                    this.readPhoto();
                return;
            }
            if (! again) {
                let post = await this.feedHost.loadThread(found.file, this.path, false);
                if (! current())
                    return;
                this.entry = post;
                this.state = post == null ? 'unread' : 'shown';
                if (post == null)
                    return;
                this.readShares();
            }
            let thread = await this.feedHost.loadThread(found.file, this.path, true);
            if (current() && thread != null)
                this.entry = thread;
        },
        // once: every share the member was sent, for the line that says who shared the post
        readShares() {
            if (this.sharesAsked)
                return;
            this.sharesAsked = true;
            this.feedHost.readShares(this.path).then(shares => { this.shares = shares; })
                .catch(e => console.log("Couldn't read who shared " + this.path + ": " + (e != null && e.getMessage ? e.getMessage() : e)));
        },
        readPhoto() {
            peergos.shared.user.ProfilePaths.getProfilePhoto(this.owner, this.context).thenApply(found => {
                let data = found.ref;
                if (data != null && data.length > 0)
                    this.photo = "data:image/png;base64," + window.btoa(Array.from(data, b => String.fromCharCode(b & 0xff)).join(""));
                return null;
            }).exceptionally(t => {
                console.log("Couldn't read the photo of " + this.owner);
                return null;
            });
        },
        showUnfollowed() {
            this.showAnyway = true;
            this.state = 'reading';
            this.read();
        },
        /** Back to where the page was opened from. The app encrypts the addresses it makes, so a
         *  plain one is a link someone followed, with nothing of the app before it. */
        back() {
            let props = null;
            try {
                props = fragmentToProps(window.location.hash.substring(1));
            } catch (e) {
                // not an address of the app's own making either
            }
            if (props != null && props.ciphertext != null && window.history.length > 1)
                window.history.back();
            else
                this.toFeed();
        },
        // in place of this page, so Back from the feed does not open it again
        toFeed() {
            this.updateHistory("NewsFeed", this.getPath, {filename: ""}, false, true);
        },
        // the post's path and nothing else: no key, and not encrypted, so whoever opens it does
        // so with the access they have
        copyLink() {
            let link = window.location.origin + "/#" + propsToFragment({app: "Post", args: {post: this.path}});
            let failed = () => this.$toast.error(this.translate("ADMIN.INVITES.COPY.ERROR"));
            if (navigator.clipboard == null)
                return failed();
            navigator.clipboard.writeText(link).then(() => this.$toast.success(this.translate("POSTPAGE.COPIED")), failed);
        },
    },
}
</script>

<style>
.post-page {
	display: flex;
	flex-direction: column;
	gap: 10px;
}

.post-page__bar {
	display: flex;
	align-items: center;
	justify-content: space-between;
}

.post-page__arrow {
	width: 18px;
	height: 18px;
	margin-right: 6px;
}
</style>
