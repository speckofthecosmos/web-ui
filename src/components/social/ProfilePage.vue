<template>
    <section class="profile-page" :data-name="name" :aria-busy="loadingProfile || loadingPosts ? 'true' : 'false'">
        <Spinner v-if="showSpinner"></Spinner>
        <Confirm
            v-if="showConfirm"
            v-on:hide-confirm="showConfirm = false"
            :confirm_message="confirm_message"
            :confirm_body="confirm_body"
            :consumer_cancel_func="confirm_consumer_cancel_func"
            :consumer_func="confirm_consumer_func">
        </Confirm>
        <div class="pg-card profile-page__card">
            <div class="profile-page__who">
                <img v-if="profile.photo.length > 0" class="profile-page__photo" alt="" :src="profile.photo">
                <span v-else class="profile-page__initial" aria-hidden="true">{{ initial }}</span>
                <div class="profile-page__names">
                    <h2 class="profile-page__username">{{ name }}</h2>
                    <p v-if="fullName.length > 0" class="profile-page__name">{{ fullName }}</p>
                    <p v-if="profile.status.length > 0" class="profile-page__status">{{ profile.status }}</p>
                    <span v-if="relation == 'blocked'" class="pg-pill pg-tone--pending profile-page__tag">{{ translate("SOCIAL.BLOCKED") }}</span>
                </div>
            </div>
            <p v-if="profile.bio.length > 0" class="profile-page__bio">{{ profile.bio }}</p>
            <dl v-if="profile.phone.length > 0 || profile.email.length > 0" class="pg-facts">
                <div v-if="profile.phone.length > 0" class="pg-facts__item">
                    <dt>{{ translate("PROFILE.PHONE") }}</dt>
                    <dd>{{ profile.phone }}</dd>
                </div>
                <div v-if="profile.email.length > 0" class="pg-facts__item">
                    <dt>{{ translate("PROFILE.EMAIL") }}</dt>
                    <dd>{{ profile.email }}</dd>
                </div>
            </dl>
            <p v-if="relation == 'unfollowed'" class="profile-page__note">{{ translate("PROFILEPAGE.UNFOLLOWED").replace("$NAME", name) }}</p>
            <p v-if="relation == 'other' && isAsked" class="profile-page__note">{{ translate("SOCIAL.ALREADY.SENT") }}</p>
            <div v-if="relation == 'self'" class="profile-page__actions">
                <button type="button" class="pg-btn" @click="editProfile()">{{ translate("PROFILEPAGE.EDIT") }}</button>
            </div>
            <div v-if="relation == 'blocked'" class="profile-page__actions">
                <button type="button" class="pg-btn" @click="unblock(name)">{{ translate("SOCIAL.UNBLOCK") }}</button>
            </div>
            <div v-if="relation == 'following' || relation == 'unfollowed' || relation == 'other' && isMember" class="profile-page__actions">
                <button v-if="relation == 'following'" type="button" class="pg-btn" @click="unfollow(name)">{{ translate("SOCIAL.UNFOLLOW") }}</button>
                <button v-if="relation == 'unfollowed'" type="button" class="pg-btn" @click="followAgain(name)">{{ translate("SOCIAL.FOLLOW.AGAIN") }}</button>
                <button v-if="relation == 'other' && ! isAsked" type="button" class="pg-btn" @click="follow(name)">{{ translate("SOCIAL.SEND.TITLE") }}</button>
                <button type="button" class="pg-btn pg-btn--danger" @click="confirmBlock(name)">{{ translate("SOCIAL.BLOCK") }}</button>
            </div>
        </div>

        <div v-if="relation != 'blocked'" class="profile-page__posts">
            <div class="pg-sectionhead">
                <h2>{{ translate("PROFILEPAGE.POSTS") }}</h2>
            </div>
            <FeedCard v-for="entry in posts" :key="entry[0].link" :entry="entry" :linkback="feedHost.linkbackOf(entry[0].link)"
                @profile="feedHost.openProfile" @open-post="feedHost.openPost($event.link)" @view-media="feedHost.viewMedia"
                @friend="(event, row) => $emit('friend', event, row)" @post-menu="(event, row) => $emit('post-menu', event, row)" @reply="(event, row) => $emit('reply', event, row)"
                @share="(event, row) => $emit('share', event, row)"></FeedCard>
            <p v-if="posts.length == 0" class="pg-note" role="status">{{ translate(loadingPosts ? "NEWSFEED.LOADING" : "PROFILEPAGE.NONE") }}</p>
            <div v-if="hasMore" class="profile-page__more">
                <button type="button" class="pg-btn" :disabled="loadingPosts" @click="showMore()">{{ translate("NEWSFEED.MORE") }}</button>
            </div>
        </div>
    </section>
</template>

<script>
const Confirm = require("../confirm/Confirm.vue");
const Spinner = require("../spinner/Spinner.vue");
const FeedCard = require("./FeedCard.vue");
const rules = require("./feed-rules.js");
const i18n = require("../../i18n/index.js");
const peopleActions = require("../../mixins/people-actions/index.js");

const PAGE_SIZE = 20;
// the read of one file; the feed's list, which waits for the feed's first read; and the social
// state, which says who is blocked
const FILE_TIMEOUT_MS = 20000;
const LIST_TIMEOUT_MS = 30000;
const SOCIAL_TIMEOUT_MS = 30000;
// each field's file in the owner's .profile folder
const FIELDS = {firstname: 'firstName', lastname: 'lastName', status: 'status', bio: 'bio', phone: 'phone', email: 'email', photo: 'photo'};

function noProfile() {
    return {firstName: "", lastName: "", status: "", bio: "", phone: "", email: "", photo: ""};
}

function limited(promise, millis) {
    let timer = null;
    return Promise.race([promise, new Promise((resolve, reject) => { timer = setTimeout(() => reject("timed out"), millis); })])
        .finally(() => clearTimeout(timer));
}

/** A client's future as a promise, which fails once the read has taken too long. */
function read(future) {
    return limited(new Promise((resolve, reject) => {
        future.thenApply(result => { resolve(result); return null; }).exceptionally(t => { reject(t); return null; });
    }), FILE_TIMEOUT_MS);
}

async function readBytes(context, file) {
    let props = file.getFileProperties();
    let size = props.sizeLow();
    let reader = await read(file.getInputStream(context.network, context.crypto, props.sizeHigh(), props.sizeLow(), x => {}));
    let data = convertToByteArray(new Int8Array(size));
    let done = 0;
    while (done < size)
        done += await read(reader.readIntoArray(data, done, size - done));
    return data;
}

function pictureOf(data) {
    if (data.length == 0)
        return "";
    let str = "";
    for (let i = 0; i < data.length; i++)
        str = str + String.fromCharCode(data[i] & 0xff);
    return "data:image/png;base64," + window.btoa(str);
}

function pathKey(path) {
    return path.replace(/^\//, "");
}

function describe(t) {
    return t != null && t.getMessage ? t.getMessage() : t;
}

/** A member's profile, over the feed: what of it they share with this reader, what the reader can
 *  do about them (as in the Social view), and those of their posts the reader's own feed list
 *  holds. change is the last thing the member did to a post through the feed's composer or menu, a
 *  new object each time, and feedHost what the feed offers its cards and pages, as on PostPage.
 *
 *  An unfollowed member's shares are out of reach by path, but the reader's list keeps what opens each
 *  from before that: their profile and their posts are both read from there. */
module.exports = {
    name: 'ProfilePage',
    components: {
        Confirm,
        Spinner,
        FeedCard,
    },
    mixins: [i18n, peopleActions],
    inject: ['feedHost'],
    props: {
        name: {type: String, required: true},
        change: {type: Object, default: null},
    },
    emits: ['friend', 'post-menu', 'reply', 'share'],
    data() {
        return {
            profile: noProfile(),
            loadingProfile: true,
            // each post as FeedCard takes it, newest first, and whether there are more
            posts: [],
            hasMore: false,
            loadingPosts: true,
            // the profile form was opened from here
            editing: false,
        };
    },
    computed: {
        ...Vuex.mapState([
            'context',
            'socialData',
            'showModal',
        ]),
        // What this member is to the reader. null until the social state has been read (it always
        // holds the two built-in groups): before that nobody can be known not to be blocked, and
        // the cards would lack their authors' photos.
        relation() {
            if (this.socialData.groupUids.length == 0)
                return null;
            return this.name == this.context.username ? 'self'
                : this.socialData.blocked.includes(this.name) ? 'blocked'
                : this.socialData.unfollowed.includes(this.name) ? 'unfollowed'
                : this.socialData.friends.includes(this.name) || this.socialData.following.includes(this.name) ? 'following' : 'other';
        },
        // a follow request sent and not yet answered
        isAsked() {
            return this.socialData.pendingOutgoing.includes(this.name);
        },
        // an address can name anyone
        isMember() {
            return this.name != "peergos" && this.context.network.usernames.toArray([]).includes(this.name);
        },
        initial() {
            return rules.initialOf(this.name);
        },
        fullName() {
            return (this.profile.firstName + " " + this.profile.lastName).trim();
        },
    },
    watch: {
        // as the page opens, and after an unfollow, a block, or either taken back
        relation: {
            handler() {
                this.load();
            },
            immediate: true
        },
        change(change) {
            if (change == null || this.relation == null || this.relation == 'blocked')
                return;
            if (change.action == 'delete')
                this.posts = this.posts.filter(entry => pathKey(entry[0].link) != pathKey(change.path));
            // the end of a refresh waits for a load under way, which may be Show more's
            if (change.action == 'refresh' && this.loadingPosts)
                this.refreshDue = true;
            else
                this.loadPosts();
        },
        showModal(open) {
            if (open || ! this.editing)
                return;
            this.editing = false;
            this.loadProfile();
        },
    },
    beforeUnmount() {
        clearTimeout(this.socialTimer);
        this.profileRun = this.postsRun = null;
    },
    methods: {
        load() {
            clearTimeout(this.socialTimer);
            if (this.relation == null) {
                this.socialTimer = setTimeout(() => {
                    this.loadingProfile = this.loadingPosts = false;
                }, SOCIAL_TIMEOUT_MS);
                return;
            }
            if (this.relation == 'blocked') {
                // nothing of theirs is read or drawn, and a read under way counts no more
                this.profileRun = this.postsRun = null;
                this.profile = noProfile();
                this.posts = [];
                this.hasMore = this.loadingProfile = this.loadingPosts = false;
                return;
            }
            this.loadProfile();
            this.loadPosts();
        },
        // What this reader can open of the profile. A failed read leaves what is there, unsaid.
        loadProfile() {
            let run = this.profileRun = {};
            this.loadingProfile = true;
            (this.relation == 'unfollowed' ? this.sharedProfile() : this.openProfile()).then(profile => {
                if (this.profileRun === run)
                    this.profile = profile;
            }).catch(t => console.log("profile page: the profile was not read (" + describe(t) + ")")).then(() => {
                if (this.profileRun === run)
                    this.loadingProfile = false;
            });
        },
        async openProfile() {
            let found = await read(peergos.shared.user.ProfilePaths.getProfile(this.name, this.context));
            let text = field => field.isPresent() ? field.get() : "";
            return {
                firstName: text(found.firstName),
                lastName: text(found.lastName),
                status: text(found.status),
                bio: text(found.bio),
                phone: text(found.phone),
                email: text(found.email),
                photo: found.profilePhoto.isPresent() ? pictureOf(found.profilePhoto.get()) : "",
            };
        },
        // an unfollowed member's, from the reader's own list; a field that can't be read stays as it is shown
        async sharedProfile() {
            let items = await this.itemsUnder("/.profile/");
            let profile = noProfile();
            await Promise.all(Object.keys(FIELDS).map(async field => {
                let item = items.find(i => pathKey(i.path) == this.name + "/.profile/" + field);
                try {
                    let file = item == null ? null : await this.open(item);
                    if (file == null)
                        return;
                    let data = await readBytes(this.context, file);
                    profile[FIELDS[field]] = field == 'photo' ? pictureOf(data) : new TextDecoder().decode(new Uint8Array(data));
                } catch (t) {
                    profile[FIELDS[field]] = this.profile[FIELDS[field]];
                }
            }));
            return profile;
        },
        // the member's own files under a folder of theirs, of those in the reader's list, newest first
        async itemsUnder(folder) {
            let items = await limited(this.feedHost.feedItems(), LIST_TIMEOUT_MS);
            return items.filter(i => i.owner == this.name && pathKey(i.path).startsWith(this.name + folder));
        },
        // The file an item opens, or null when it is gone or no longer the reader's to see. By the
        // item and not by its path, which finds nothing of someone unfollowed.
        async open(item) {
            let found = (await read(this.context.getFiles(peergos.client.JsUtil.asList([item])))).toArray([]);
            // an item that no longer opens can be answered with a folder over it
            return found.length == 0 || found[0].right.isDirectory() ? null : found[0].right;
        },
        /** Reads the posts from the reader's list again, and shows as many as are shown now. */
        loadPosts() {
            this.refreshDue = false;
            return this.fill(async () => {
                let items = await this.itemsUnder("/.posts/"), seen = new Set();
                items = items.filter(i => ! i.path.includes("/media/") && ! seen.has(i.path) && seen.add(i.path));
                return {items: items, next: 0, found: []};
            }, Math.max(PAGE_SIZE, this.posts.length));
        },
        showMore() {
            let list = this.list;
            return this.fill(async () => list, this.posts.length + PAGE_SIZE);
        },
        // Shows the first `shown` posts of a list, reading on in it as far as that takes, and one
        // further to know whether there are more. What is on screen stays until then, and stays if
        // the list can't be read.
        async fill(start, shown) {
            let run = this.postsRun = {};
            this.loadingPosts = true;
            try {
                let list = await start();
                while (this.postsRun === run && list.found.length <= shown && list.next < list.items.length) {
                    let from = list.next;
                    list.next = Math.min(list.items.length, from + shown + 1 - list.found.length);
                    let entries = await Promise.all(list.items.slice(from, list.next).map(item => this.readPost(item)));
                    list.found = list.found.concat(entries.filter(entry => entry != null));
                }
                // unless another read has begun since, or the page is left
                if (this.postsRun === run) {
                    // not reactive: what has been read, and what is still to be
                    this.list = list;
                    this.posts = list.found.slice(0, shown);
                    this.hasMore = list.found.length > shown;
                }
            } catch (t) {
                console.log("profile page: the posts were not read (" + describe(t) + ")");
            }
            if (this.postsRun === run) {
                this.loadingPosts = false;
                if (this.refreshDue)
                    this.loadPosts();
            }
        },
        // the post an item opens with its thread, or null for a comment and for one that can't be read
        async readPost(item) {
            try {
                let file = await this.open(item);
                let entry = file == null ? null : await this.feedHost.loadThread(file, item.path, true);
                let post = entry == null ? null : entry[0].socialPost;
                return post == null || post.parent.ref != null ? null : entry;
            } catch (t) {
                return null;
            }
        },
        editProfile() {
            this.editing = true;
            this.$store.commit("CURRENT_MODAL", "ModalProfile");
        },
    },
}
</script>

<style>
.profile-page,
.profile-page__posts {
	display: flex;
	flex-direction: column;
	gap: 14px;
}

.profile-page {
	gap: 24px;
}

.profile-page__card {
	display: flex;
	flex-direction: column;
	gap: 16px;
	padding: 18px;
}

.profile-page__who {
	display: flex;
	align-items: center;
	gap: 16px;
	min-width: 0;
}

.profile-page__photo,
.profile-page__initial {
	flex: none;
	width: 88px;
	height: 88px;
	border-radius: 50%;
}

.profile-page__photo {
	object-fit: cover;
}

.profile-page__initial {
	display: flex;
	align-items: center;
	justify-content: center;
	font-size: 36px;
	font-weight: var(--bold);
	color: var(--pg-on-ok);
	background-color: var(--pg-tint-ok);
}

.profile-page__names {
	display: flex;
	flex-direction: column;
	align-items: flex-start;
	gap: 4px;
	min-width: 0;
}

.profile-page__names > * {
	margin: 0;
	max-width: 100%;
	overflow-wrap: anywhere;
}

.profile-page .profile-page__username {
	font-size: 20px;
	font-weight: var(--bold);
}

.profile-page__status {
	color: var(--pg-muted);
}

.profile-page__tag {
	padding: 3px 10px;
	font-size: var(--text-mini);
}

.profile-page__bio,
.profile-page__note {
	margin: 0;
	line-height: 1.5;
	overflow-wrap: anywhere;
}

/* the line breaks its owner typed */
.profile-page__bio {
	white-space: pre-wrap;
}

.profile-page__note {
	color: var(--pg-muted);
}

.profile-page__actions {
	display: flex;
	flex-wrap: wrap;
	gap: 8px;
}

.profile-page__actions .pg-btn {
	margin: 0;
}

.profile-page__more {
	display: flex;
	justify-content: center;
}

@media (max-width: 600px) {
	.profile-page__card {
		padding: 14px;
	}

	.profile-page__photo,
	.profile-page__initial {
		width: 64px;
		height: 64px;
	}

	.profile-page__initial {
		font-size: 26px;
	}
}
</style>
