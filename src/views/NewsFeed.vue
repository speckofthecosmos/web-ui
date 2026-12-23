<template>
<article class="app-view pg-view newsfeed-view">
	<AppHeader>
		<template #primary>
			<h1>{{ translate("NEWSFEED.TITLE") }}</h1>
		</template>

	</AppHeader>

	<!-- the account bar carries the view's name and the account, nothing else: what the
	     view itself offers goes in a bar of its own under it, as the drive's does -->
	<div class="newsfeed-bar">
            <button type="button" :disabled="showSpinner" class="pg-btn pg-btn--quiet" @click="refresh()" aria-label="Refresh">
                <i v-if="showSpinner" aria-hidden="true">
                    <svg class="refresh-icon imageRotate" viewBox="0 0 1792 1792" xmlns="http://www.w3.org/2000/svg"><path d="M1639 1056q0 5-1 7-64 268-268 434.5t-478 166.5q-146 0-282.5-55t-243.5-157l-129 129q-19 19-45 19t-45-19-19-45v-448q0-26 19-45t45-19h448q26 0 45 19t19 45-19 45l-137 137q71 66 161 102t187 36q134 0 250-65t186-179q11-17 53-117 8-23 30-23h192q13 0 22.5 9.5t9.5 22.5zm25-800v448q0 26-19 45t-45 19h-448q-26 0-45-19t-19-45 19-45l138-138q-148-137-349-137-134 0-250 65t-186 179q-11 17-53 117-8 23-30 23h-199q-13 0-22.5-9.5t-9.5-22.5v-7q65-268 270-434.5t480-166.5q146 0 284 55.5t245 156.5l130-129q19-19 45-19t45 19 19 45z" fill="currentColor"/></svg>
                </i>
                <i v-if="!showSpinner" aria-hidden="true" >
                    <svg class="refresh-icon" viewBox="0 0 1792 1792" xmlns="http://www.w3.org/2000/svg"><path d="M1639 1056q0 5-1 7-64 268-268 434.5t-478 166.5q-146 0-282.5-55t-243.5-157l-129 129q-19 19-45 19t-45-19-19-45v-448q0-26 19-45t45-19h448q26 0 45 19t19 45-19 45l-137 137q71 66 161 102t187 36q134 0 250-65t186-179q11-17 53-117 8-23 30-23h192q13 0 22.5 9.5t9.5 22.5zm25-800v448q0 26-19 45t-45 19h-448q-26 0-45-19t-19-45 19-45l138-138q-148-137-349-137-134 0-250 65t-186 179q-11 17-53 117-8 23-30 23h-199q-13 0-22.5-9.5t-9.5-22.5v-7q65-268 270-434.5t480-166.5q146 0 284 55.5t245 156.5l130-129q19-19 45-19t45 19 19 45z" fill="currentColor"/></svg>
                </i>
            </button>
		<button type="button" class="pg-btn pg-btn--primary" @click="addNewPost()">
			{{ translate("NEWSFEED.NEW") }}
		</button>
	</div>

        <!-- the circle a pull from the top of the list brings down, then spins while it refreshes -->
        <transition name="feed-pull">
            <div v-if="pulling || pullSpinning" class="feed-pull" aria-hidden="true"
                :style="{'--feed-pull-y': (pullSpinning ? pullThreshold : Math.min(pullDistance, pullThreshold)) - 24 + 'px', '--feed-pull-turn': pullDistance * 4 + 'deg'}">
                <svg class="refresh-icon" :class="{imageRotate: pullSpinning}" viewBox="0 0 1792 1792" xmlns="http://www.w3.org/2000/svg"><path d="M1639 1056q0 5-1 7-64 268-268 434.5t-478 166.5q-146 0-282.5-55t-243.5-157l-129 129q-19 19-45 19t-45-19-19-45v-448q0-26 19-45t45-19h448q26 0 45 19t19 45-19 45l-137 137q71 66 161 102t187 36q134 0 250-65t186-179q11-17 53-117 8-23 30-23h192q13 0 22.5 9.5t9.5 22.5zm25-800v448q0 26-19 45t-45 19h-448q-26 0-45-19t-19-45 19-45l138-138q-148-137-349-137-134 0-250 65t-186 179q-11 17-53 117-8 23-30 23h-199q-13 0-22.5-9.5t-9.5-22.5v-7q65-268 270-434.5t480-166.5q146 0 284 55.5t245 156.5l130-129q19-19 45-19t45 19 19 45z" fill="currentColor"/></svg>
            </div>
        </transition>

        <!-- a first load that failed: as it was before the placeholders -->
        <section v-if="firstPageShown && buildingFeed" class="pg-empty">
            <span class="pg-empty__mark" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7 9h10M7 13h10M7 17h6"/></svg>
            </span>
            <h2>{{ translate("NEWSFEED.BUILDING") }}</h2>
            <p>{{ translate("NEWSFEED.MINUTE") }}</p>
        </section>
    <main v-if="!firstPageShown || !buildingFeed" class="newsfeed__container">
            <!-- until the first page is shown: three cards' shapes where the cards will be -->
            <section v-if="showPlaceholders" class="feed-skeletons">
                <p v-if="buildingFeed" class="pg-note">{{ translate("NEWSFEED.BUILDING") }}</p>
                <span class="feed-skeletons__status" role="status">{{ translate("NEWSFEED.LOADING") }}</span>
                <div v-for="n in 3" :key="n" class="feed-card feed-skeleton" aria-hidden="true">
                    <div class="feed-skeleton__head">
                        <span class="feed-skeleton__circle"></span>
                        <span class="feed-skeleton__bar feed-skeleton__bar--name"></span>
                    </div>
                    <span class="feed-skeleton__bar"></span>
                    <span v-if="n == 1" class="feed-skeleton__media"></span>
                </div>
            </section>
            <Spinner v-if="showSpinner && !showPlaceholders"></Spinner>
            <div v-if="!buildingFeed" @click="closeMenus($event)" class="newsfeed__column">
                <AppInstall
                    v-if="showAppInstallation"
                    v-on:hide-app-installation="closeAppInstallation"
                    :appInstallSuccessFunc="appInstallSuccess"
                    :appPropsFile="appInstallPropsFile"
                    :installFolder="appInstallFolder"
                    :templateInstanceAppName="templateInstanceAppName"
                    :templateInstanceTitle="templateInstanceTitle"
                    :templateAppIconBase64="templateAppIconBase64"
                    :templateInstanceChatId="templateInstanceChatId">
                </AppInstall>
                <SocialPost
                    v-if="showSocialPostForm"
                    :closeSocialPostForm="closeSocialPostForm"
                    :socialFeed="socialFeed"
                    :showMessage="showMessage"
                    :socialPostAction="socialPostAction"
                    :currentSocialPostEntry="currentSocialPostEntry">
                </SocialPost>
                <KeyboardHelp v-if="showKeyboardHelp" @close="showKeyboardHelp = false"></KeyboardHelp>
                <Gallery
                    v-if="showEmbeddedGallery"
                    v-on:hide-gallery="showEmbeddedGallery = false"
                    :files="filesToViewInGallery"
                    :alts="altsToViewInGallery"
                    :initialFileName="galleryStartName"
                    :hideGalleryTitle="true"
                    :context="context">
                </Gallery>
                <ViewProfile
                    v-if="showProfileViewForm"
                    v-on:hide-profile-view="showProfileViewForm = false"
                    :profile="profile">
                </ViewProfile>
                <Confirm
                    v-if="showConfirm"
                    v-on:hide-confirm="showConfirm = false"
                    :confirm_message='confirm_message'
                    :confirm_body="confirm_body"
                    :consumer_cancel_func="confirm_consumer_cancel_func"
                    :consumer_func="confirm_consumer_func">
                </Confirm>
                <AppSandbox
                    v-if="showAppSandbox"
                    v-on:hide-app-sandbox="closeAppSandbox"
                    :sandboxAppName="sandboxAppName"
                    :sandboxAppChatId="sandboxAppChatId"
                    :currentFile="currentFile"
                    :currentPath="currentPath"
                    :htmlAnchor="htmlAnchor"
                >
                </AppSandbox>
                <FolderPicker
                    v-if="showFolderPicker"
                    :baseFolder="folderPickerBaseFolder" :selectedFolder_func="selectedFoldersFromPicker"
                    :multipleFolderSelection="false"
                    :initiallySelectedPaths="[]"
                    :pickerTitle="folderPickerTitle">
                </FolderPicker>
                <ul id="appMenu" v-if="showAppMenu" class="pg-menu" tabindex="0" @focusout="$event.currentTarget.contains($event.relatedTarget) || closeMenus(null)" @keydown.esc="closeMenus(null)" v-bind:style="{top:menutop, left:menuleft}" style="display:block;min-width:100px;">
                    <li id='open-in-app' v-for="app in availableApps" tabindex="0" v-on:keyup.enter="appOpen($event, app.name, app.path, app.file)" v-on:click="appOpen($event, app.name, app.path, app.file)">{{app.contextMenuText}}</li>
                </ul>
                <div id="scroll-area">
                    <section v-if="firstPageShown && data.length==0" class="pg-empty">
                        <span class="pg-empty__mark" aria-hidden="true">
                            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7 9h10M7 13h10M7 17h6"/></svg>
                        </span>
                        <h2>{{ translate("NEWSFEED.BUILT") }}</h2>
                        <p>{{ translate("NEWSFEED.DESC") }}</p>
                    </section>
                    <ul id="editMenu" v-if="showEditMenu" class="pg-menu" tabindex="0" @focusout="$event.currentTarget.contains($event.relatedTarget) || closeMenus(null)" @keydown.esc="closeMenus(null)" v-bind:style="{top:menutop, left:menuleft}" style="display:block;min-width:100px;">
                        <li tabindex="0" @keyup.enter="editPost($event, currentRow)" @click="editPost($event, currentRow)">{{ translate("DRIVE.EDIT") }}</li>
                        <li tabindex="0" @keyup.enter="deletePost(currentRow)" @click="deletePost(currentRow)">{{ translate("DRIVE.DELETE") }}</li>
                    </ul>
                    <ul id="friendMenu" v-if="showFriendMenu" class="pg-menu" tabindex="0" @focusout="$event.currentTarget.contains($event.relatedTarget) || closeMenus(null)" @keydown.esc="closeMenus(null)" v-bind:style="{top:menutop, left:menuleft}" style="display:block;min-width:100px;">
                        <li tabindex="0" @keyup.enter="sendFriendRequest(currentRow)" @click="sendFriendRequest(currentRow)">{{ translate("NEWSFEED.FRIEND") }}</li>
                    </ul>

                    <!-- posts the quiet check held back; the holder has no height, so the list
                         does not move as the pill comes and goes -->
                    <div class="feed-new-posts__holder">
                        <transition name="feed-new-posts">
                            <button v-if="newCount > 0" type="button" class="pg-btn pg-btn--primary feed-new-posts" @click="showNewPosts()">{{ newPostsText }}</button>
                        </transition>
                    </div>
                    <div id="feed" class="feed">
                        <div v-for="entry in blocks" :key="entry[0].link || 'end'" class="feed__entry">
                            <p v-if="entry[0].isLastEntry" class="pg-note feed__end">{{ translate("NEWSFEED.END") }}</p>
                            <FeedCard v-if="!entry[0].isLastEntry" :entry="entry" :tileBudget="tileBudget"
                                @profile="displayProfile" @friend="displayFriendMenu" @post-menu="displayEditMenu" @reply="addComment" @view-media="viewMediaList"
                                @view="view" @view-folder="viewFolder" @open-tile="openTile" @join-chat="joinConversation" @open-chat="openConversation"></FeedCard>
                        </div>
                    </div>
                    <div v-if="hasLoadedInitialResults && !noMoreResults" class="feed__more">
                        <button :disabled="requestingMoreResults" type="button" class="pg-btn" v-on:click="requestMoreResults()">{{ translate("NEWSFEED.MORE") }}</button>
                    </div>
                </div>
            </div>
        </main>
	</article>
</template>

<script>

const AppButton = require("../components/AppButton.vue");
const AppHeader = require("../components/AppHeader.vue");
const AppInstall = require("../components/sandbox/AppInstall.vue");
const Confirm = require("../components/confirm/Confirm.vue");
const SocialPost = require("../components/social/SocialPost.vue");
const FeedCard = require("../components/social/FeedCard.vue");
const KeyboardHelp = require("../components/social/KeyboardHelp.vue");
const pullRefresh = require("../components/social/pull-refresh.js");
const rules = require("../components/social/feed-rules.js");
const feedMerge = require("../components/social/feed-merge.js");
const { altsOf, altFor } = require("../components/social/alt-marker.js");
const TileBudget = require("../components/social/tile-budget.js");
const FolderPicker = require('../components/picker/FolderPicker.vue');
const Gallery = require("../components/drive/DriveGallery.vue");
const ViewProfile = require("../components/profile/ViewProfile.vue");
const AppSandbox = require("../components/sandbox/AppSandbox.vue");
const Spinner = require("../components/spinner/Spinner.vue");
const i18n = require("../i18n/index.js");
const fileIcon = require("../mixins/fileicon/index.js");

const routerMixins = require("../mixins/router/index.js");
const mixins = require("../mixins/mixins.js");
const errors = require("../mixins/errors/index.js");

module.exports = {
    components: {
		SocialPost,
		FeedCard,
		KeyboardHelp,
		FolderPicker,
		Gallery,
		ViewProfile,
		AppButton,
		AppSandbox,
		AppHeader,
		AppInstall,
		Confirm,
		Spinner,
    },
    data: function() {
        return {
            buildingFeed: true,
            // the first load has ended, whichever way: the placeholders go, and the spinner is
            // for whatever comes after
            firstPageShown: false,
            showSpinner: false,
            showKeyboardHelp: false,
            // a pull from the top of the list: how far, in px after resistance, and its refresh
            pulling: false,
            pullDistance: 0,
            pullSpinning: false,
            pullThreshold: pullRefresh.THRESHOLD,
            data: [],
            // the newest whole list built, of which data is what shows: less the threads held
            // back under the pill (by their root's link), newCount of them
            timeline: [],
            held: new Set(),
            newCount: 0,
            pageEndIndex : 0,
            pageSize: 40,
            requestingMoreResults: false,
            // when the timer's quiet refresh still in flight began, or null
            quietRefreshSince: null,
            noMoreResults: false,
            showProfileViewForm:false,
            profile: {
                firstName: "",
                lastName: "",
                biography: "",
                primaryPhone: "",
                primaryEmail: "",
                profileImage: "",
                status: "",
                webRoot: ""
            },
            showSocialPostForm: false,
            socialPostAction: '',
            currentSocialPostEntry: null,
            showEmbeddedGallery: false,
            filesToViewInGallery: [],
            altsToViewInGallery: [],
            galleryStartName: null,
            showEditMenu: false,
            showFriendMenu: false,
            showAppMenu: false,
            menutop:"",
            menuleft:"",
            currentRow: {},
            showConfirm: false,
            confirm_message: "",
            confirm_body: "",
            confirm_consumer_cancel_func: () => {},
            confirm_consumer_func: () => {},
            hasLoadedInitialResults: false,
            socialFeed: null,
            seenPosts: new Map(),
            knownChats: [],
            messenger: null,
            sharedItemsProcessedMap: new Map(),
            entryTree: null,
            showAppSandbox: false,
            sandboxAppName: '',
            sandboxAppChatId: '',
            showAppInstallation: false,
            appInstallPropsFile: null,
            appInstallFolder: '',
            appInstalledEntry: null,
            availableApps: [],
            sharerThumbnailCache: new Map(),
            currentFile: null,
            currentPath: null,
            currentProps: null,
            htmlAnchor: "",
            templateInstanceAppName: "",
            templateInstanceTitle: "",
            templateAppIconBase64: "",
            templateInstanceChatId: "",
            showFolderPicker: false,
            folderPickerBaseFolder: "",
            multipleFolderSelection: false,
            initiallySelectedPaths: [],
            folderPickerTitle: "Select App install folder",
            // Frozen so Vue leaves it unproxied: tiles hand it plain objects to compare.
            tileBudget: Object.freeze(TileBudget(6)),
        }
    },
    props: [],
	mixins:[routerMixins, mixins, i18n, fileIcon, errors],
  	created: function() {
        let that = this;
        // friends, followers and groups: the post dialog matches a post's audience against them, and a
        // page restored straight into the feed has not read them yet
        this.$store.dispatch("updateSocial");
        this.entryTree = new this.Tree(this);
        this.retryOnConflict(() => this.context.getSocialFeed()).thenApply(function(socialFeed) {
                that.socialFeed = socialFeed;
                that.messenger = new peergos.shared.messaging.Messenger(that.context);
                that.showSpinner = true;
                that.pageEndIndex = that.socialFeed.getLastSeenIndex();
                let startIndex = Math.max(0, that.pageEndIndex - that.pageSize);
                that.retrieveResults(startIndex, that.pageEndIndex, []).thenApply(function(additionalItems) {
                    that.buildingFeed = false;
                        that.pageEndIndex = startIndex;
                        let items = that.filterSharedItems(additionalItems.reverse());
                        let numberOfEntries = items.length;
                        if (numberOfEntries == 0 && startIndex > 0) {
                            that.requestMoreResults();
                        } else {
                            that.buildTimeline(items).thenApply(function(timelineEntries) {
                                that.timeline = timelineEntries;
                                that.show(timelineEntries);
                                that.showSpinner = false;
                                that.hasLoadedInitialResults = true;
                                that.firstPageShown = true;
                                Vue.nextTick(function() {
                                    that.refresh();
                                });
                            });
                        }
                }).exceptionally(function(throwable) {
                    that.showMessage(throwable.getMessage());
                    that.showSpinner = false;
                    that.firstPageShown = true;
                });
            }).exceptionally(function(throwable) {
                that.showMessage(throwable.getMessage());
                that.showSpinner = false;
                that.firstPageShown = true;
            });
    },
	mounted(){
        // while the feed is on screen, every three minutes: show what has arrived since
        this.quietRefreshTimer = setInterval(() => {
            if (document.visibilityState !== "visible")
                return;
            // not over older posts being loaded, or over the last tick's refresh, which would both
            // rebuild the page at once; one that never ended stops counting after ten minutes
            let quietOne = this.quietRefreshSince != null && Date.now() - this.quietRefreshSince < 10 * 60 * 1000;
            if (this.socialFeed != null && this.hasLoadedInitialResults && !this.showSpinner && !this.requestingMoreResults && !quietOne)
                this.refresh(true);
        }, 3 * 60 * 1000);
        this.keyListener = e => this.onKey(e);
        document.addEventListener("keydown", this.keyListener);
        this.detachPull = pullRefresh.attach(this.$el, () => this.canPull(), d => {
            this.pulling = d > 0;
            this.pullDistance = d;
        }, pulled => this.endPull(pulled));
	},
    beforeUnmount() {
        clearInterval(this.quietRefreshTimer);
        document.removeEventListener("keydown", this.keyListener);
        this.detachPull();
    },
    methods: {
        // what an entry shows and who may do what with it: the rules the card draws by (feed-rules.js)
        displayCommentButton: function(entry, row) {
            return rules.displayCommentButton(this.socialData, this.context.username, entry, row);
        },
        displayPost: function(entry, rowIndex, row) {
            return rules.displayPost(entry, rowIndex, row);
        },
        displayCommentButtonForPrevious: function(entry, rowIndex) {
            return rules.displayCommentButtonForPrevious(this.socialData, this.context.username, entry, rowIndex);
        },
        displayMedia: function(entry, rowIndex, row) {
            return rules.displayMedia(this.socialData, entry, rowIndex, row);
        },
        hasThread: function(entry) {
            return rules.hasThread(this.socialData, entry);
        },
        displaySharingItem: function(entry) {
            return rules.displaySharingItem(entry);
        },
        updateSocialFeedInstance: function(updated) {
            // TODO put this in vuex store
            this.socialFeed = updated;
        },
        displayProfile: function(username){
            this.showSpinner = true;
            let that = this;
            let context = this.context;
            peergos.shared.user.ProfilePaths.getProfile(username, context).thenApply(profile => {
                var base64Image = "";
                if (profile.profilePhoto.isPresent()) {
                    var str = "";
                    let data = profile.profilePhoto.get();
                    for (let i = 0; i < data.length; i++) {
                        str = str + String.fromCharCode(data[i] & 0xff);
                    }
                    if (data.byteLength > 0) {
                        base64Image = "data:image/png;base64," + window.btoa(str);
                    }
                }
                that.profile = {
                    firstName: profile.firstName.isPresent() ? profile.firstName.get() : "",
                    lastName: profile.lastName.isPresent() ? profile.lastName.get() : "",
                    biography: profile.bio.isPresent() ? profile.bio.get() : "",
                    primaryPhone: profile.phone.isPresent() ? profile.phone.get() : "",
                    primaryEmail: profile.email.isPresent() ? profile.email.get() : "",
                    profileImage: base64Image,
                    status: profile.status.isPresent() ? profile.status.get() : "",
                    webRoot: profile.webRoot.isPresent() ? profile.webRoot.get() : ""
                };
                that.showSpinner = false;
                that.showProfileViewForm = true;
            }).exceptionally(function(throwable) {
                console.log('unable to get profile for user:' + username);
            });
        },
        addNewPost: function() {
            this.showSocialPostForm = false;
            let that = this;
            Vue.nextTick(function() {
                that.currentSocialPostEntry = null;
                that.socialPostAction = 'add';
                that.showSocialPostForm = true;
            });
        },
        // a dialog, a viewer, the gallery or the phone's navigation panel over the feed, or one
        // of the feed's own menus open (they are in the page only while open)
        overlayOpen: function() {
            return document.body.classList.contains("pg-dialog-open")
                || document.querySelector(".pg-dialog, .pg-viewer, .pg-gallery") != null
                || this.$el.querySelector(".pg-menu") != null;
        },
        // the keys, never while the member is typing, holds Ctrl, Meta or Alt, or has something
        // open over the feed
        onKey: function(e) {
            if (e.defaultPrevented || e.ctrlKey || e.metaKey || e.altKey || e.isComposing)
                return;
            let target = e.target;
            if (target instanceof Element && (target.closest("input, textarea, select") != null || target.isContentEditable))
                return;
            if (this.buildingFeed || this.overlayOpen())
                return;
            if (e.key === "n")
                this.addNewPost();
            else if (e.key === "j")
                this.focusCard(1);
            else if (e.key === "k")
                this.focusCard(-1);
            else if (e.key === "r")
                this.replyToFocusedCard();
            else if (e.key === "?")
                this.showKeyboardHelp = true;
            else
                return;
            e.preventDefault();
        },
        focusedCard: function() {
            let el = document.activeElement;
            return el instanceof Element ? el.closest("#feed .feed-card[data-entry-link]") : null;
        },
        // the next or previous card from the focused one; with none focused, the first in view
        focusCard: function(step) {
            let cards = [...this.$el.querySelectorAll("#feed .feed-card[data-entry-link]")];
            if (cards.length == 0)
                return;
            let at = cards.indexOf(this.focusedCard());
            let card = at < 0 ? (cards.find(c => c.getBoundingClientRect().bottom > 0) || cards[0])
                : cards[Math.max(0, Math.min(cards.length - 1, at + step))];
            let still = window.matchMedia != null && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
            card.focus({preventScroll: true});
            card.scrollIntoView({block: "start", behavior: still ? "auto" : "smooth"});
        },
        // what the Reply (or Comment) button of the card's post or share does
        replyToFocusedCard: function() {
            let card = this.focusedCard();
            let button = card == null ? null : card.querySelector("[data-root-reply]");
            if (button != null)
                button.click();
        },
        canPull: function() {
            return this.firstPageShown && ! this.buildingFeed && this.socialFeed != null && ! this.pullSpinning && ! this.overlayOpen();
        },
        // far enough: spin while a quiet refresh runs, then put what it found straight in, as
        // the list is at its top; short of it, the circle goes back up and nothing happens
        endPull: function(pulled) {
            this.pulling = false;
            this.pullDistance = 0;
            if (! pulled)
                return;
            this.pullSpinning = true;
            // a refresh takes a few seconds; one whose reads died never settles, and the circle
            // must not turn for good (nor pull stay off) because of it
            let gaveUp = new Promise(resolve => setTimeout(() => resolve("gave up"), this.pullGiveUpMs || 30000));
            Promise.race([Promise.resolve(this.refresh(true, true)), gaveUp]).then(result => {
                this.pullSpinning = false;
                if (result === "gave up")
                    this.showMessage(this.translate("NEWSFEED.PULL.FAILED"));
                else
                    this.showNewPosts();
            }, e => {
                this.pullSpinning = false;
                console.log("newsfeed: pull to refresh failed (" + e + ")");
            });
        },
        closeSocialPostForm: function(action, newPath, newSocialPost, newFile, originalPath) {
            if (newPath != null && !newPath.startsWith("/")) {
                newPath = "/" + newPath;
            }
            this.showSocialPostForm = false;
            this.currentSocialPostEntry = null;
            let that = this;
            if (action == 'edit') {
                var index = this.data.findIndex(v => v.link === originalPath);
                if (index != -1) { //could have been deleted
		            // assume only 1 text item in body for now
                    this.data[index].name = newSocialPost.body.toArray([])[0].inlineText();
                    this.data[index].socialPost = newSocialPost;
                    this.data[index].status = newSocialPost.previousVersions.toArray([]).length > 0 ? "[" + this.translate("NEWSFEED.EDITED") + "]" : "";
                }
            } else {
                if (newSocialPost != null) {
                    this.refresh();
                }
            }
        },
        /** Where a menu opens: by the pointer, or under the control for a key press, which has
         *  none. In the window's own coordinates, as the menus are fixed there, and kept inside
         *  it, so on a phone a menu cannot open off the side of the screen. */
        menuPosition: function(event, dx, dy) {
            let x = event.clientX, y = event.clientY;
            if (! x && ! y && event.currentTarget && event.currentTarget.getBoundingClientRect) {
                let from = event.currentTarget.getBoundingClientRect();
                x = from.right;
                y = from.bottom;
            }
            const menuWidth = 200;
            return {left: Math.max(8, Math.min(x + dx, window.innerWidth - menuWidth - 8)), top: y + dy};
        },
	// a menu closes as the drive's does: once focus leaves it, which a tap or a click anywhere
	// else does, whether in the feed or around it, or on escape
	focusMenu: function(id) {
	    this.$nextTick(() => {
	        let menu = document.getElementById(id);
	        if (menu)
	            menu.focus();
	    });
	},
	closeMenus: function(e) {
	    this.showEditMenu = false;
        this.showFriendMenu = false;
        this.showAppMenu = false;
        if (e != null) {
	        e.stopPropagation();
	    }
	},
	displayEditMenu: function(event, row) {
            this.currentRow = row;
	    var pos = this.menuPosition(event, -100, 10);
	    Vue.nextTick(function() {
		this.menutop = pos.top + 'px';
		this.menuleft = pos.left + 'px';
	    }.bind(this));
            this.showEditMenu = true;
            this.focusMenu('editMenu');
	    event.stopPropagation();
        },
        editPost: function(event, entry) {
            this.showSocialPostForm = false;
            this.socialPostAction = 'edit';
            let parentPostAuthor = "";
            if (entry.socialPost.parent.ref != null) {
                parentPostAuthor = this.extractOwnerFromPath(entry.socialPost.parent.ref.path);
            }
            this.currentSocialPostEntry = {path: entry.link, socialPost: entry.socialPost, sharer: parentPostAuthor};
            let that = this;
            Vue.nextTick(function() {
                that.showSocialPostForm = true;
            });
            event.stopPropagation();
            this.showEditMenu = false;
        },
        sendFriendRequest: function(entry) {
            let ctx = this.context;
            ctx.getSocialState().thenCompose(function(social) {
                var pendingOutgoingUsernames = [];
		social.pendingOutgoing.toArray([]).map(u => pendingOutgoingUsernames.push(u));
                if (pendingOutgoingUsernames.indexOf(entry.owner) < 0)
                    ctx.sendInitialFollowRequest(entry.owner);
            });
	    this.showFriendMenu = false;
        },
        displayFriendMenu: function(event, row) {
            this.currentRow = row;
	    var pos = this.menuPosition(event, -100, 10);
	    Vue.nextTick(function() {
		this.menutop = pos.top + 'px';
		this.menuleft = pos.left + 'px';
	    }.bind(this));
            this.showFriendMenu = true;
            this.focusMenu('friendMenu');
	    event.stopPropagation();
        },
        removeItemFromDisplay: function(entry) {
            let index = this.data.findIndex(v => v.link === entry.link);
            if (index > -1) {
                this.data.splice(index, 1);
                if (entry.socialPost != null) {
                    let references = entry.socialPost.references().toArray([]);
                    if (references.length > 0) {
                        for(var j = 0 ; j < references.length; j++) {
                            let refPath = references[j].path;
                            let refIndex = this.data.findIndex(v => v.link === refPath);
                            if (refIndex > -1) {
                                this.data.splice(refIndex, 1);
                            }
                        }
                    }
                }
                var i = index;
                for(;i < this.data.length;) {
                    if (this.data[i].indent != null && this.data[i].indent > entry.indent){
                        this.data.splice(index, 1);
                    } else {
                        break;
                    }
                }
            }
        },
        confirmDeletePost: function(message, deletePostFunction, cancelFunction) {
            this.confirm_message= message;
            this.confirm_body='';
            this.confirm_consumer_cancel_func = cancelFunction;
            this.confirm_consumer_func = deletePostFunction;
            this.showConfirm = true;
        },
        deletePost: function(entry) {
            let that = this;
            this.showSocialPostForm = false;
            Vue.nextTick(function() {
                var msg = that.translate("NEWSFEED.DELETE.CONFIRM");
                if (entry.indent == 1) {
                    msg = msg + that.translate("NEWSFEED.POST") + "?";
                } else {
                    msg = msg + that.translate("NEWSFEED.COMMENT") + "?";
                }
                that.confirmDeletePost(msg,
                    () => { that.showConfirm = false;
                        that.deleteSocialPost(entry);
                    },
                    () => { that.showConfirm = false;}
                );
            });
        },
        reduceDeletingAllMediaReferences: function(entry, references, index, future) {
            let that = this;
            if (index == references.length) {
                future.complete(true);
            } else {
                let ref = references[index];
                this.context.getByPath(ref.path).thenApply(function(optFile){
                    let mediaFile = optFile.ref;
                    if (mediaFile != null) {
                        var parentPath = entry.link.substring(0, entry.link.lastIndexOf('/'));
                        parentPath = parentPath.substring(0, parentPath.lastIndexOf('/'));
                        that.deleteFile(parentPath + "/media/" + mediaFile.props.name, mediaFile).thenApply(function(res){
                            that.reduceDeletingAllMediaReferences(entry, references, index + 1, future);
                        }).exceptionally(function(throwable) {
                            that.showMessage(that.translate("NEWSFEED.ERROR.MEDIA.DELETE"));
                            that.reduceDeletingAllMediaReferences(entry, references, index + 1, future);
                        });
                    } else {
                        that.reduceDeletingAllMediaReferences(entry, references, index + 1, future);
                    }
                });
            }
        },
        deleteMediaReferences: function(entry, references) {
            let future = peergos.shared.util.Futures.incomplete();
            this.reduceDeletingAllMediaReferences(entry, references, 0, future);
            return future;
        },
        deleteSocialPost: function(entry) {
            let that = this;
            that.showSpinner = true;
            let socialPost = entry.socialPost;
	    let refs = socialPost.references().toArray([])
            if (refs.length > 0) {
                this.deleteMediaReferences(entry, refs).thenApply(function(result){
                    that.deleteFile(entry.link, entry.file).thenApply(function(res2){
                        if (res2) {
                            that.showSpinner = false;
                            that.removeItemFromDisplay(entry);
                        }
                    });
                });
            } else {
                this.deleteFile(entry.link, entry.file).thenApply(function(res){
                    if (res) {
                        that.showSpinner = false;
                        that.removeItemFromDisplay(entry);
                    }
                });
            }
	    this.showEditMenu = false;
        },
        deleteFile: function(filePathStr, file) {
            let that = this;
            let future = peergos.shared.util.Futures.incomplete();
            let filePath = this.convertToPath(filePathStr);
            let parentPath = filePathStr.substring(0, filePathStr.lastIndexOf('/'));
            this.context.getByPath(parentPath).thenApply(function(optParent){
                that.context.getByPath(filePathStr).thenApply(function(updatedFileOpt){
                    if (updatedFileOpt.ref != null) {
                        updatedFileOpt.ref.remove(optParent.get(), filePath, that.context).thenApply(function(b){
                            future.complete(true);
                        }).exceptionally(function(throwable) {
                            that.showMessage(that.translate("NEWSFEED.ERROR.POST.DELETE"));
                            that.showSpinner = false;
                            future.complete(false);
                        });
                    } else {
                        future.complete(true);
                    }
                });
            }).exceptionally(function(throwable) {
                that.showMessage(that.translate("NEWSFEED.ERROR.POST.DELETE"));
                that.showSpinner = false;
                future.complete(false);
            });
            return future;
        },
        getGroupUid: function(groupName) {
            return this.groups.groupsNameToUid[groupName];
        },
        addComment: function(event, entry) {
            this.showSocialPostForm = false;
            this.socialPostAction = 'reply';
            var cap = entry.cap;
            if (cap == null) {
                cap = entry.file.readOnlyPointer();
            }
            this.currentSocialPostEntry = {path: entry.link, socialPost: entry.socialPost, file: entry.file, cap: cap, sharer: entry.sharer};
            let that = this;
            Vue.nextTick(function() {
                that.showSocialPostForm = true;
            });
            event.stopPropagation();
        },
        getFileSize: function(props) {
                var low = props.sizeLow();
                if (low < 0) low = low + Math.pow(2, 32);
                return low + (props.sizeHigh() * Math.pow(2, 32));
        },
        loadPost: function(file, future) {
            let that = this;
            const props = file.getFileProperties();
            file.getInputStream(this.context.network, this.context.crypto, props.sizeHigh(), props.sizeLow(), function(read){})
                .thenApply(function(reader) {
                    var size = that.getFileSize(props);
                    var data = convertToByteArray(new Int8Array(size));
                    reader.readIntoArray(data, 0, data.length).thenApply(function(read){
                        let socialPost = peergos.shared.util.Serialize.parse(data, c => peergos.shared.social.SocialPost.fromCbor(c));
                        future.complete({socialPost: socialPost, file: file});
                    });
            }).exceptionally(function(throwable) {
                that.showMessage(that.translate("NEWSFEED.ERROR.POST.LOAD"));
                future.complete(null);
            });
        },
        loadFile: function(path, file) {
            let future = peergos.shared.util.Futures.incomplete();
            let isPost = path.includes("/.posts/");
            if (isPost) {
                this.loadPost(file, future);
            } else {
                future.complete(null);
            }
            return future;
        },
        loadFiles: function(incomingPairs) {
            let future = peergos.shared.util.Futures.incomplete();
            let that = this;
            let accumulator = [];
            let pairs = incomingPairs.filter(pair => !that.alreadySeen(pair.left.path));
            if (pairs.length == 0) {
                future.complete(accumulator);
            } else {
                pairs.forEach(currentPair => {
                    that.loadFile(currentPair.left.path, currentPair.right).thenApply(result => {
                        that.addToSeen(currentPair.left.path);
                        let socialPost = result ? result.socialPost : null;
                        let fullPath = that.toPathKey(currentPair.left.path);
                        let isChat = fullPath.includes("/.messaging/") ? true : false;
                        accumulator = accumulator.concat({isChat: isChat, entry: currentPair.left, path: fullPath, socialPost: socialPost, file: currentPair.right});
                        if (accumulator.length == pairs.length) {
                            future.complete(accumulator);
                        }
                    });
                });
            }
            return future;
        },
        comparePaths: function(path1, path2) {
            let left = this.toPathKey(path1);
            let right = this.toPathKey(path2);
            return left == right;
        },
        convertToPath: function(dir) {
            let pathKey = this.toPathKey(dir);
            return peergos.client.PathUtils.directoryToPath(pathKey.split('/'));
        },
        toPathKey: function(path) {
            return path.startsWith("/") ? path.substring(1) : path;
        },
        addToSeen: function(path) {
            let fullPath = this.toPathKey(path);
            this.seenPosts.set(fullPath, "");
        },
        alreadySeen: function(path) {
            let fullPath = this.toPathKey(path);
            return this.seenPosts.get(fullPath) != null;
        },
        extractOwnerFromPath: function(path) {
            let fullPath = this.toPathKey(path);
            return fullPath.substring(0, fullPath.indexOf("/"));
        },
        loadAllMediaPosts: function(refs, future) {
            let that = this;
            let mediaMap = new Map();
            if (refs.length == 0) {
                future.complete(mediaMap);
            } else {
                var loadedCount = 0;
                refs.forEach(ref => {
                    that.context.getFile(ref).thenApply(optFile => {
                        loadedCount++;
                        let mediaFile = optFile.ref;
                        if (mediaFile != null) {
                            let fullPath = that.toPathKey(ref.path);
                            mediaMap.set(fullPath, {cap: ref.cap, path: fullPath, socialPost: null, file: mediaFile});
                        }
                        if (loadedCount == refs.length) {
                            future.complete(mediaMap);
                        }
                    });
                });
            }
        },
        loadMediaPosts: function(sharedPosts) {
            let future = peergos.shared.util.Futures.incomplete();
            let refs = [];
            let that = this;
            for(var i = 0; i < sharedPosts.length; i++) {
                let post = sharedPosts[i].socialPost;
                if (post != null) {
                    if (post.parent.ref != null) {
                        let isPost = post.parent.ref.path.includes("/.posts/");
                        if (!isPost) {
                            let path = post.parent.ref.path;
                            let index = sharedPosts.findIndex(v => that.comparePaths(v.path, path));
                            if (index == -1) {
                                //eg we shared a file that another has commented on
                                if (refs.findIndex(v => that.comparePaths(v.path, path)) == -1) {
                                    refs.push(post.parent.ref);
                                }
                            }
                        }
                    }
                    let references = post.references().toArray([]);
                    if (references.length > 0) {
                        references.forEach(mediaRef => {
                            if (refs.findIndex(v => that.comparePaths(v.path, mediaRef.path)) == -1) {
                                refs.push(mediaRef);
                            }
                        });
                    }
                }
            }
            this.loadAllMediaPosts(refs, future);
            return future;
        },
        loadAllCommentPosts: function(refs, future) {
            let that = this;
            let accumulator = [];
            if (refs.length == 0) {
                future.complete(accumulator);
            } else {
                var loadCount = 0;
                refs.forEach(ref => {
                    that.loadFileFromRef(ref).thenApply(result => {
                        if (result == null) {
                            loadCount++;
                            if (loadCount == refs.length) {
                                future.complete(accumulator);
                            }
                        } else {
                            let fullPath = that.toPathKey(ref.path);
                            that.addToSeen(fullPath);
                            let socialPost = result.socialPost;
                            accumulator = accumulator.concat({cap: ref.cap, path: fullPath, socialPost: socialPost, file: result.file});
                            let references = socialPost.comments.toArray([]);
                            let future2 = peergos.shared.util.Futures.incomplete();
                            that.loadAllCommentPosts(references.slice(), future2);
                            future2.thenApply(result => {
                                // each branch's replies, not only the last to finish
                                accumulator = accumulator.concat(result);
                                loadCount++;
                                if (loadCount == refs.length) {
                                    future.complete(accumulator);
                                }
                            });
                        }
                    });
                });
            }
        },
        loadFileFromRef: function(ref) {
            let that = this;
            let future = peergos.shared.util.Futures.incomplete();
            that.context.getFile(ref).thenApply(optFile => {
                let file = optFile.ref;
                if (file != null) {
                    that.loadFile(ref.path, file).thenApply(result => {
                        future.complete(result);
                    });
                } else {
                    future.complete(null);
                }
            });
            return future;
        },
        loadCommentPosts: function(sharedPosts) {
            let future = peergos.shared.util.Futures.incomplete();
            let refs = [];
            let that = this;
            for(var i = 0; i < sharedPosts.length; i++) {
                let post = sharedPosts[i].socialPost;
                if (post != null) {
                    let references = post.comments.toArray([]);
                    references.forEach(ref => {
                        let fullRefPath = that.toPathKey(ref.path);
                        if (refs.findIndex(v => that.comparePaths(v.path, fullRefPath)) == -1
                            && sharedPosts.findIndex(v => that.comparePaths(v.path, fullRefPath)) == -1) {
                            refs.push(ref);
                        }
                    });
                }
            }
            this.loadAllCommentPosts(refs, future);
            return future;
        },
        loadAllParentPosts: function(incomingSharedPosts, future) {
            let that = this;
            let accumulator = [];
            let sharedPosts = incomingSharedPosts.filter(s => s.socialPost.parent.ref != null
                && s.socialPost.parent.ref.path.includes("/.posts/")
                && !that.alreadySeen(s.socialPost.parent.ref.path));

            if (sharedPosts.length == 0) {
                future.complete(accumulator);
            } else {
                var loadCount = 0;
                sharedPosts.forEach(sharedPost => {
                    let post = sharedPost.socialPost;
                    that.loadFileFromRef(post.parent.ref).thenApply(result => {
                        if (result == null) {
                            loadCount++;
                            if (loadCount == sharedPosts.length) {
                                future.complete(accumulator);
                            }
                        } else {
                            let fullPath = that.toPathKey(post.parent.ref.path);
                            that.addToSeen(fullPath);
                            let sharedPost = {cap: post.parent.ref.cap, path: fullPath, socialPost: result.socialPost, file: result.file};
                            accumulator = accumulator.concat(sharedPost);

                            let future2 = peergos.shared.util.Futures.incomplete();
                            that.loadAllParentPosts([sharedPost], future2);
                            future2.thenApply(result => {
                                // each branch's parents, not only the last to finish
                                accumulator = accumulator.concat(result);
                                loadCount++;
                                if (loadCount == sharedPosts.length) {
                                    future.complete(accumulator);
                                }
                            });
                        }
                    });
                });
            }
        },
        loadParentPosts: function(sharedPosts) {
            let future = peergos.shared.util.Futures.incomplete();
            let filteredSharedPosts = [];
            for(var i = 0; i < sharedPosts.length; i++) {
                let post = sharedPosts[i].socialPost;
                if (post != null) {
                    filteredSharedPosts.push(sharedPosts[i]);
                }
            }
            this.loadAllParentPosts(filteredSharedPosts, future);
            return future;
        },
        processItems: function(items) {
            var that = this;
            var future = peergos.shared.util.Futures.incomplete();
            if (items.length == 0 ) {
                future.complete(0);
            } else {
                that.buildTimeline(items).thenApply(function(allTimelineEntries) {
                    that.timeline = allTimelineEntries;
                    that.show(allTimelineEntries);
                    future.complete(allTimelineEntries.length);
                });
            }
            return future;
        },
        filterSharedItems: function(items) {
            let filteredSharedItems = [];
            for(var i=0; i < items.length; i++) {
                let currentSharedItem = items[i];
                if (!currentSharedItem.path.startsWith("/" + currentSharedItem.owner + "/.profile/")
                    && !currentSharedItem.path.startsWith("/" + currentSharedItem.owner + "/shared/.")) { //groups
                    filteredSharedItems.push(currentSharedItem);
                }
            }
            return filteredSharedItems;
        },
        requestMoreResults: function() {
            let that = this;
            if (that.noMoreResults || that.requestingMoreResults) {
                return;
            }
            that.showSpinner = true;
            that.requestingMoreResults = true;
            this.requestMoreResultsRecursive(0);
        },
        requestMoreResultsRecursive: function(itemCount) {
            let that = this;
            let startIndex = Math.max(0, this.pageEndIndex - this.pageSize);
            this.retrieveResults(startIndex, this.pageEndIndex).thenApply(function(additionalItems) {
               that.pageEndIndex = startIndex;
               let items = that.filterSharedItems(additionalItems.reverse());
               if (items.length == 0 && that.pageEndIndex == 0) {
                    that.showSpinner = false;
                    that.requestingMoreResults = false;
                    that.noMoreResults = true;
                    that.firstPageShown = true;
                    that.data = that.data.concat({isLastEntry: true});
               } else {
                    that.processItems(items).thenApply(function(addedCount) {
                        let itemsAddedSoFar = addedCount + itemCount;
                        if (itemsAddedSoFar < that.pageSize) {
                            that.requestMoreResultsRecursive(itemsAddedSoFar);
                        } else {
                            that.requestingMoreResults = false;
                            that.showSpinner = false;
                            that.firstPageShown = true;
                        }
                    });
               }
            }).exceptionally(function(throwable) {
                that.showMessage(throwable.getMessage());
                that.showSpinner = false;
                that.requestingMoreResults = false;
                that.firstPageShown = true;
            });
        },
        showMessage: function(title, body) {
            let bodyText = body == null ? '' : body;
            this.$toast.error(title + bodyText, {timeout:false, id: 'error'})
        },
        joinConversation: function (entry) {
            let that = this;
            that.showSpinner = true;
            this.messenger.cloneLocallyAndJoin(entry.file).thenApply(res => {
                that.showSpinner = false;
                entry.isNewChat = false;
                that.openConversation(entry);
            }).exceptionally(function(throwable) {
                that.showSpinner = false;
                if (throwable.getMessage().startsWith('Child already exists with name:')) {
                    that.openConversation(entry);
                } else {
                    console.log("Unable to join Chat. Error:" + throwable.getMessage());
                    that.showMessage(that.translate("NEWSFEED.ERROR.CHAT.JOIN"));
                }
            });
        },
        openConversation: function (entry) {
            let that = this;
            let app = this.sandboxedApps.appsInstalled.slice().filter(app => app.name == entry.appName);
            let appName = this.extractChatAppName(entry.appName);
            if (app.length == 0) {
                var pathStr = '/peergos/recommended-apps/' + appName + '/';
                this.context.getByPath(pathStr + 'peergos-app.json').thenApply(propsFileOpt => {
                    if (propsFileOpt.ref != null) {
                        that.installApp(entry, propsFileOpt.ref, pathStr, appName);
                    } else {
                        that.folderPickerBaseFolder = "/" + that.context.username;
                        that.selectedFoldersFromPicker = function (chosenFolders) {
                            if (chosenFolders.length == 1) {
                                let installPathString = chosenFolders[0] + "/";
                                that.context.getByPath(installPathString + 'peergos-app.json').thenApply(appPropsFileOpt => {
                                    if (appPropsFileOpt.ref != null) {
                                        that.installApp(entry, appPropsFileOpt.ref, installPathString, appName);
                                    } else {
                                        that.showMessage(that.translate("NEWSFEED.APP.ABSENT").replace("$NAME", appName));
                                    }
                                });
                            } else {
                                that.showMessage(that.translate("NEWSFEED.APP.ABSENT").replace("$NAME", appName));
                            }
                            that.showFolderPicker = false;
                        };
                        that.showFolderPicker = true;
                    }
                });
            } else {
                this.launchApp(entry);
            }
        },
        installApp(entry, propsFile, pathStr, appName) {
            let that = this;
            that.appInstallPropsFile = propsFile;
            that.appInstallFolder = pathStr;
            that.appInstalledEntry = entry;
            if (entry.appName != appName) {
                that.templateInstanceAppName = entry.appName;
                that.templateInstanceChatId = that.extractChatUUIDFromPath(entry.path);
                that.getChatAppTitle(that.templateInstanceChatId).thenApply(metadata => {
                    that.templateInstanceTitle = metadata.title;
                    that.templateAppIconBase64 = metadata.iconBase64;
                    that.showAppInstallation = true;
                });
            } else {
                that.templateInstanceAppName = "";
                that.templateInstanceChatId = "";
                that.templateInstanceTitle = "";
                that.templateAppIconBase64 = "";
                that.showAppInstallation = true;
            }
        },
        appInstallSuccess(appName) {
            this.launchApp(this.appInstalledEntry);
        },
        launchApp(entry) {
            if (entry.isChat) {
                this.showAppSandbox = true;
                this.sandboxAppName = entry.appName;
                this.sandboxAppChatId = this.extractChatUUIDFromPath(entry.path);
            } else {
                this.openFileOrDir(entry.appName, entry.path, {filename: entry.file.getName()})
            }
        },
        closeAppInstallation() {
            this.showAppInstallation = false;
        },
        closeAppSandbox() {
            this.showAppSandbox = false;
            this.sandboxAppName = '';
            this.sandboxAppChatId = '';
            this.currentFile = null;
            this.currentPath = null;
            this.currentProps = null;
            if(this.htmlAnchor.length > 0) {
                let file = this.appInstalledEntry.file;
                let filename = file.getName();
                let writable = file.isWritable();
                let userApps = this.availableAppsForFile(file);
                var args = {filename:filename}
                if (userApps.length == 1) {
                    this.openFileOrDir(userApps[0].name, this.appInstalledEntry.path, args, writable);
                } else {
                    let inbuiltApps = this.getInbuiltApps(file)
                    this.openFileOrDir(inbuiltApps[0].name, this.appInstalledEntry.path, args, writable);
                }
                this.appInstalledEntry = null;
            }
            this.htmlAnchor = "";
        },
        openTile: function (entry) {
            let app = entry.tile.kind == 'builtin' ? "Calendar" : entry.tile.name;
            this.openFileOrDir(app, entry.path, {filename: entry.file.getName()});
        },
        viewFolder: function (entry) {
            this.openFileOrDir("Drive", entry.path, {filename:""})
        },
        view: function (event, entry) {
            let type = entry.file.props.getType();
            if(type == "image" || type == "audio" || type == "video") {
                this.openInGallery(entry);
            } else {
                this.viewAction(event, entry.path, entry.file);
            }
        },
        viewAction: function(event, path, file) {
            if (file.isDirectory()) {
                let pathParts = ('/' + path).split("/");
                if (pathParts.length == 6 && pathParts[0] == '' &&
                    pathParts[2] == '.apps' &&
                    pathParts[3] == 'calendar' &&
                    pathParts[4] == 'data') {
                    this.openFileOrDir("Calendar", path, {filename:""});
                } else {
                    this.openFileOrDir("Drive", path, {filename:""});
                }
            } else {
                let userApps = this.availableAppsForFile(file);
                let inbuiltApps = this.getInbuiltApps(file);
                if (userApps.length == 0) {
                    if (inbuiltApps.length == 1) {
                        if (inbuiltApps[0].name == 'hex' || inbuiltApps[0].name == 'editor') {
                            let recommendedApp = this.getRecommendedViewer(file);
                            if (recommendedApp != null) {
                                this.navigateToRecommendedApps(recommendedApp, inbuiltApps[0].name, file, path);
                            }else {
                                this.openFileOrDir(inbuiltApps[0].name, path, {filename:file.isDirectory() ? "" : file.getName()})
                            }
                        } else {
                            this.openFileOrDir(inbuiltApps[0].name, path, {filename:file.isDirectory() ? "" : file.getName()})
                        }
                    } else {
                        this.showAppContextMenu(event, inbuiltApps, userApps, path, file);
                    }
                } else {
                    this.showAppContextMenu(event, inbuiltApps, userApps, path, file);
                }
            }
        },
        navigateToRecommendedApps: function(appName, fallbackAppName, file, filePath) {
            let that = this;
            let path = "/peergos/recommended-apps/";
            this.context.getByPath(path + "index.html").thenApply(function(fileOpt){
                if (fileOpt.ref != null && fileOpt.get().getFileProperties().sizeLow() > 20) {
                    that.$toast(that.translate("DRIVE.INSTALL_DEDICATED_APP"), {timeout:false});
                    that.sandboxAppName = '$$app-gallery$$';
                    that.currentFile = fileOpt.get();
                    that.currentPath = path;
                    that.htmlAnchor = appName;
                    that.appInstalledEntry = {file: file, path: filePath};
                    that.showAppSandbox = true;
                } else {
                    that.openFileOrDir(fallbackAppName, filePath, {filename:file.isDirectory() ? "" : file.getName()})
                }
            });
        },
        showAppContextMenu(event, inbuiltApps, userApps, path, file) {
            let appOptions = [];
            for(var i = 0; i < userApps.length; i++) {
                let app = userApps[i];
                let option = {'name': app.name, 'path': path, 'file': file, 'contextMenuText': app.contextMenuText};
                appOptions.push(option);
            }
            for(var i = 0; i < inbuiltApps.length; i++) {
                let app = inbuiltApps[i];
                let option = {'name': app.name, 'path': path, 'file': file, 'contextMenuText': app.contextMenuText};
                appOptions.push(option);
            }
            this.availableApps = appOptions;
            var pos = this.menuPosition(event, 0, 0);
            Vue.nextTick(function() {
                this.menutop = pos.top + 'px';
                this.menuleft = pos.left + 'px';
            }.bind(this));
            this.showAppMenu = true;
            this.focusMenu('appMenu');
            event.stopPropagation();
        },
        appOpen(event, appName, path, file) {
            this.closeMenus(event);
            this.availableApps = [];
            this.openFileOrDir(appName, path, {filename:file.isDirectory() ? "" : file.getName()})
        },
        // the post's media in its order, opened at the one tapped
        viewMediaList: function (mediaList, mediaIndex) {
            this.filesToViewInGallery = mediaList.map(m => m.file);
            this.altsToViewInGallery = mediaList.map(m => m.alt || "");
            this.galleryStartName = mediaList[mediaIndex].file.getFileProperties().name;
            this.showEmbeddedGallery = true;
        },
        openInGallery: function (entry) {
            this.filesToViewInGallery = [entry.file];
            this.altsToViewInGallery = [];
            this.galleryStartName = null;
            this.showEmbeddedGallery = true;
        },
        isBlockedUser: function(username) {
            return rules.isBlockedUser(this.socialData, username);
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
        isNewChat: function(filePath, isChat) {
            let pathParts = filePath.split('/').filter(n => n.length > 0);
            if (pathParts[1] != ".messaging") {
                return false;
            }
            let uuid = pathParts[2];
            if(this.knownChats.findIndex(v => v.chatUuid == uuid) == -1) {
                return true;
            } else {
                return false;
            }
        },
        isSharedCalendar: function(path) {
            //TODO move this into the universal get icon for file method
            let pathParts = path.split("/");
            return pathParts.length == 5 &&
                pathParts[1] == '.apps' &&
                pathParts[2] == 'calendar' &&
                pathParts[3] == 'data';
        },

        createTimelineEntry: function(filePath, entry, socialPost, file, isChat) {
            var displayFilename = true;
            let info = " shared";
            let isMedia = entry== null && socialPost == null  && filePath.includes("/.posts/") && filePath.includes("/media/") ? true : false;

            let sharer = entry != null ? entry.sharer : this.extractOwnerFromPath(filePath);
            if (sharer == this.context.username) {
                info = this.translate("NEWSFEED.YOU") + info;
            }
            let owner = entry != null ? entry.owner : this.extractOwnerFromPath(filePath);
            if (socialPost == null && filePath.includes("/.posts/")) {
                displayFilename = false;
            }
            if(entry != null && entry.cap.isWritable() ) {
                info = info + " " + this.translate("NEWSFEED.WRITEACCESS");
            }
            let props = file.props;
            var isSharedCalendar = false;
            if (this.isSharedCalendar(filePath)) {
                isSharedCalendar = true;
            }
            var appName = "";
            if (props.isDirectory) {
                if (isSharedCalendar) {
                    info = info + " " + this.translate("NEWSFEED.ACAL"); // - " + props.name;
                    displayFilename = false;
                } else if(isChat) {
                    appName = this.extractChatApp(filePath);
                    let app = this.sandboxedApps.appsInstalled.slice().filter(app => app.name == appName);
                    if (app.length > 0) {
                        info = this.translate("NEWSFEED.INVITED.APP") + " " + app[0].displayName;
                    } else {
                        let actualAppName = this.extractChatAppName(appName);
                        let formattedAppName = actualAppName.substring(0,1).toUpperCase() + actualAppName.substring(1);
                        info = this.translate("NEWSFEED.INVITED.APP") + " " + formattedAppName;
                    }
                    displayFilename = false;
                } else {
                    info = info + " " + this.translate("NEWSFEED.FOLDER");
                }
            } else if (props.getType() == 'calendar') {
                info = info + " " + this.translate("NEWSFEED.ANEVENT");
                displayFilename = false;
            } else {
                info = info + " " + this.translate("NEWSFEED.FILE");
            }
            if (entry !=null && entry.sharer != entry.owner) {
                info = info + " " + this.translate("NEWSFEED.OWNED") + " " + entry.owner;
            }
            if (!isChat) {
                info = info + ": ";
            }
            let path = props.isDirectory ? filePath : filePath.substring(0, filePath.lastIndexOf(props.name) -1);
            let name = props.name.length > 30 ? props.name.substring(0,27) + '...' : props.name;
            let fileType = isSharedCalendar ? 'calendar' : props.getType();
            let isPost = socialPost != null;
            var status = "";
            if (isPost) {
                name = socialPost.body.toArray([])[0].inlineText();
                if (socialPost.previousVersions.toArray([]).length > 0) {
                    status = "["+this.translate("NEWSFEED.EDITED")+"]";
                }
            }
            let isNewChat = this.isNewChat(filePath, isChat);
            // comments and parent posts are loaded directly, so anything from a blocked user is hidden here
            let author = socialPost != null ? socialPost.author : owner;
            let hiddenBlocked = this.isBlockedUser(author) || this.isBlockedUser(owner);
            if (hiddenBlocked) {
                info = "";
                name = "";
                status = "";
            }
            let item = {
                sharer: sharer,
                sharerThumbnail: "",
                owner: owner,
                info: info,
                link: filePath,
                cap: entry == null ? null : entry.cap,
                path: path,
                name: name,
                fullName: props.name,
                hasThumbnail: ! hiddenBlocked && props.thumbnail.ref != null,
                thumbnail: hiddenBlocked || props.thumbnail.ref == null ? null : file.getBase64Thumbnail(),
                isDirectory: props.isDirectory,
                file: file,
                isLastEntry: false,
                displayFilename: displayFilename,
                fileType: fileType,
                isPost: isPost,
                socialPost: socialPost,
                indent: 1,
                status: status,
                isMedia: isMedia,
                isChat: isChat,
                isNewChat: isNewChat,
                appName: appName,
                author: author,
                hiddenBlocked: hiddenBlocked,
                tile: hiddenBlocked || isPost || isMedia || isChat ? null : this.tileFor(file, filePath)
            };
            return item;
        },
        getFileIconClass: function(file) {
            return this.getFileIcon(file);
        },
	    // fail: what to do with a failure, by default to show it and stop the spinner
	    retrieveUnSeen: function(startIndex, requestSize, results, fail) {
	        var future = peergos.shared.util.Futures.incomplete();
	        this.retrieveUnSeenWithFuture(startIndex, requestSize, results, future, fail);
	        return future;
        },
	    retrieveUnSeenWithFuture: function(startIndex, requestSize, results, future, fail) {
	        if (! this.socialFeed.hasUnseen() ) {
	            future.complete(results);
	        } else {
                var ctx = this.context;
                let that = this;
                let failed = typeof fail === "function" ? fail : function(throwable) {
                    that.showMessage(throwable.getMessage());
                    that.showSpinner = false;
                };
                this.socialFeed.getShared(startIndex, startIndex + requestSize, ctx.crypto, ctx.network).thenApply(function(items) {
                    let allEntries = items.toArray();
                    let newIndex = startIndex + allEntries.length;
                    that.socialFeed.setLastSeenIndex(newIndex).thenApply(function(res) {
                        that.retrieveUnSeenWithFuture(newIndex, requestSize, results.concat(allEntries), future, fail);
                    }).exceptionally(failed);
                }).exceptionally(failed);
            }
            return future;
        },
	    retrieveResults: function(startIndex, endIndex, fail) {
	        var future = peergos.shared.util.Futures.incomplete();
	        if(startIndex < 0 || startIndex >= endIndex) {
    	        future.complete([]);
	            return future;
	        }
            var ctx = this.context;
            let that = this;
            let failed = typeof fail === "function" ? fail : function(throwable) {
                that.showMessage(throwable.getMessage());
                that.showSpinner = false;
            };
            this.socialFeed.getShared(startIndex, endIndex, ctx.crypto, ctx.network).thenApply(function(items) {
                future.complete(items.toArray());
            }).exceptionally(failed);
            return future;
	    },
        populateTimeline: function(entries) {
            let allTimelineEntries = [];
            let usernameMap = new Map();
            let that = this;
            for(var j = 0; j < entries.length; j++) {
                let indentedRow = entries[j];
                let item = indentedRow.item;
                let timelineEntry = this.createTimelineEntry(item.path, item.entry, item.socialPost, item.file, item.isChat);
                let sharer = usernameMap.get(timelineEntry.sharer);
                if (sharer == null) {
                    if (timelineEntry.sharer == this.context.username || this.friendnames.indexOf(timelineEntry.sharer) > -1) {
                        usernameMap.set(timelineEntry.sharer, [timelineEntry]);
                    }
                } else {
                    sharer.push(timelineEntry);
                }
                timelineEntry.indent = indentedRow.indent;
                allTimelineEntries.push(timelineEntry);
                let mediaList = indentedRow.mediaList;
                if (mediaList.length > 0) {
                    // the descriptions the post gives its pictures
                    let alts = item.socialPost != null ? altsOf(item.socialPost) : {};
                    for(var k=0; k < mediaList.length; k++) {
                        let mediaTimelineEntry = this.createTimelineEntry(mediaList[k].path, null, null, mediaList[k].file, null);
                        mediaTimelineEntry.indent = indentedRow.indent;
                        mediaTimelineEntry.alt = altFor(alts, mediaList[k].path);
                        allTimelineEntries.push(mediaTimelineEntry);
                    }
                }
            }
            usernameMap.forEach(function(timelineEntries, username) {
                let existingThumbnail = that.sharerThumbnailCache.get(username);
                if (existingThumbnail != null) {
                    timelineEntries.forEach( entry => {
                        entry.sharerThumbnail = existingThumbnail;
                    });
                }
                peergos.shared.user.ProfilePaths.getProfile(username, that.context).thenApply(profile => {
                    var base64Image = "";
                    if (profile.profilePhoto.isPresent()) {
                        var str = "";
                        let data = profile.profilePhoto.get();
                        for (let i = 0; i < data.length; i++) {
                            str = str + String.fromCharCode(data[i] & 0xff);
                        }
                        if (data.byteLength > 0) {
                            timelineEntries.forEach( entry => {
                                entry.sharerThumbnail = "data:image/png;base64," + window.btoa(str);
                                that.sharerThumbnailCache.set(username, entry.sharerThumbnail);
                            });
                        }
                    }
                }).exceptionally(function(throwable) {
                    console.log('unable to get profile for user:' + username);
                });
            });
            return allTimelineEntries;
        },
        Tree: function(thisRef) {
            this.methodCtx = thisRef;
            this.root = new this.methodCtx.TreeNode(null, "", null, null);
            this.nodeLookupMap = new Map();
            this.lookup = function(path) {
                return path == null ? this.root : this.nodeLookupMap.get(path);
            }
            this.addChild = function(parentPath, item, mediaList) {
                let parent = this.lookup(parentPath);
                if (parent == null) {
                    return null;
                }
                let path = this.methodCtx.toPathKey(item.path);
                let node = new this.methodCtx.TreeNode(parent, path, item, mediaList);
                this.nodeLookupMap.set(path, node);
                parent.addChild(node);
                return node;
            }
            this.collect = function() {
                let accumulator = [];
                this.recurseCollect(this.root, 0, accumulator);
                return accumulator.slice(1);
            }
            this.recurseCollect = function(node, depth, accumulator) {
                accumulator.push(new this.methodCtx.IndentedRow(depth, node.item, node.mediaList));
                let that = this;
                let sortedChildren = node.children.sort(function (a, b) {
                    let aVal = a.item.socialPost != null ? that.methodCtx.extractSocialPostCreationTimestamp(a.item.socialPost)
                        : a.item.file.getFileProperties().created;
                    let bVal = b.item.socialPost != null ? that.methodCtx.extractSocialPostCreationTimestamp(b.item.socialPost)
                        : b.item.file.getFileProperties().created;
                    if (depth == 0) {
                        return bVal.compareTo(aVal);
                    } else {
                        return aVal.compareTo(bVal);
                    }
                });
                node.children = sortedChildren;
                node.children.forEach(each => {
                    that.recurseCollect(each, depth + 1, accumulator);
                });
            }
        },
        TreeNode: function(parent, path, item, mediaList) {
            this.path = path;
            this.item = item;
            this.mediaList = mediaList;
            this.children = [];
            this.parent = parent;
            this.addChild = function(node) {
                this.children.push(node);
            }
        },
        IndentedRow: function(indent, item, mediaList) {
            this.indent = indent;
            this.item = item;
            this.mediaList = mediaList;
        },
        isStartOfThread: function(item) {
            if (item.socialPost.parent.ref != null) {
                return false;
            }
            return true;
        },
        organiseEntries: function(sharedItems, mediaMap) {
            let that = this;
            let sharedItemsMap = new Map();
            sharedItems.forEach(item => {
                if (item.socialPost == null) {
                    sharedItemsMap.set(that.toPathKey(item.path), item);
                }
            });
            sharedItems.reverse().forEach(item => {
                if (that.sharedItemsProcessedMap.get(that.toPathKey(item.path)) != null) {
                    //already processed, skip to next
                } else if (item.socialPost == null) {
                    that.entryTree.addChild(null, item, []);
                } else {
                    let wasCommentOnSharedItem = false;
                    if (item.socialPost.parent.ref != null && !item.socialPost.parent.ref.path.includes("/.posts/")) {
                        let path = that.toPathKey(item.socialPost.parent.ref.path);
                        if (that.entryTree.lookup(path) == null) {
                            var sharedItemParent = mediaMap.get(path);
                            if (sharedItemParent == null) {
                                sharedItemParent = sharedItemsMap.get(path);
                                if (sharedItemParent != null) {
                                    that.sharedItemsProcessedMap.set(that.toPathKey(sharedItemParent.path), sharedItemParent);
                                    that.entryTree.addChild(null, sharedItemParent, []);
                                }
                            } else {
                                that.entryTree.addChild(null, sharedItemParent, []);
                                that.sharedItemsProcessedMap.set(that.toPathKey(sharedItemParent.path), sharedItemParent);
                            }
                        }
                        wasCommentOnSharedItem = true;
                    }

                    let references = item.socialPost.references().toArray([]);
                    var mediaList = [];
                    if (references.length > 0){
                        for(var j = 0; j < references.length; j++) {
                            let media = mediaMap.get(that.toPathKey(references[j].path));
                            if (media != null) {
                                mediaList.push(media);
                            }
                        }
                    }
                    if (!wasCommentOnSharedItem && that.isStartOfThread(item)) {
                        that.entryTree.addChild(null, item, mediaList);
                    } else {
                        let parentPath = that.toPathKey(item.socialPost.parent.ref.path);
                        that.entryTree.addChild(parentPath, item, mediaList);
                    }
                }
            });
            return that.entryTree.collect();
        },
        extractSocialPostCreationTimestamp(socialPost) {
            if (socialPost.previousVersions.isEmpty()) {
                return socialPost.postTime;
            } else {
                let previousVersions = socialPost.previousVersions.toArray();
                return previousVersions[0].postTime;
            }
        },
        mergeAndSortPosts: function(sharedItems, parentPosts, commentPosts) {
            let combinedPosts = commentPosts.concat(parentPosts).concat(sharedItems);
            let that = this;
            let sortedList = combinedPosts.sort(function (a, b) {
                let aVal = a.socialPost != null ? that.extractSocialPostCreationTimestamp(a.socialPost)
                    : a.file.getFileProperties().created;
                let bVal = b.socialPost != null ? that.extractSocialPostCreationTimestamp(b.socialPost)
                    : b.file.getFileProperties().created;
                return bVal.compareTo(aVal);
            });
            let dedupedItems = [];
            sortedList.forEach(item => {
                let foundIndex = dedupedItems.findIndex(v => v.path === item.path);
                if (foundIndex == -1) {
                    dedupedItems.push(item);
                }
            });
            return dedupedItems;
        },
        extractChatUUIDFromPath: function(path) {
            let pathParts = path.split('/').filter(n => n.length > 0);
            return pathParts[pathParts.length -2];
        },
        extractChatOwner: function(chatUuid) {
            let withoutPrefix = chatUuid.substring(chatUuid.indexOf("$") +1);
            return withoutPrefix.substring(0,withoutPrefix.indexOf("$"));
        },
        extractChatAppName: function(entryAppName) {
            let isTemplateApp = entryAppName.indexOf("!") > 0;
            return isTemplateApp ? entryAppName.substring(0, entryAppName.indexOf("!")) : entryAppName;
        },
        extractChatApp: function(filePath) {
            let chatUuid = this.extractChatUUIDFromPath(filePath);
            if (chatUuid.startsWith("chat-")) {
                let prefix = chatUuid.substring(chatUuid.indexOf("-") + 1, chatUuid.indexOf("$"));
                return prefix;
            } else {
                return "chat";
            }
        },
        filterOutOwnChats: function(allPairs) {
            let remainingSharedItems = [];
            for(var i = 0; i < allPairs.length; i++) {
                let currentSharedItem = allPairs[i];
                if (currentSharedItem.left.path.includes("/.messaging/")) {
                    let uuid = this.extractChatUUIDFromPath(currentSharedItem.left.path);
                    let chatOwner = this.extractChatOwner(uuid);
                    if(chatOwner != this.context.username) {
                        remainingSharedItems.push(currentSharedItem);
                    }
                } else {
                    remainingSharedItems.push(currentSharedItem);
                }
            }
            return remainingSharedItems;
        },
        getChatAppTitle: function(chatId) {
            let that = this;
            let future = peergos.shared.util.Futures.incomplete();
            this.messenger.getChat(chatId).thenApply(function(controller) {
                let obj = {} ;
                obj.title = controller.getTitle();
                obj.iconBase64 = controller.getGroupProperty("iconBase64");
                future.complete(obj);
            }).exceptionally(function(throwable) {
                console.log('Unable to get title of Chat. Error:' + throwable);
                future.complete(null);
            });
            return future;
        },
        buildTimeline: function(items) {
            let that = this;
            let future = peergos.shared.util.Futures.incomplete();
            this.context.getFiles(peergos.client.JsUtil.asList(items)).thenApply(function(pairs) {
                let allPairs = pairs.toArray();
                that.messenger.listChats().thenApply(function(chats) {
                    that.knownChats = chats.toArray();
                    let remainingPairs = that.filterOutOwnChats(allPairs);
                    that.loadFiles(remainingPairs).thenApply(function(sharedItems) {
                        that.loadParentPosts(sharedItems).thenApply(function(parentPosts) {
                            that.loadCommentPosts(sharedItems.concat(parentPosts)).thenApply(function(commentPosts) {
                                let sortedList = that.mergeAndSortPosts(sharedItems, parentPosts, commentPosts);
                                that.loadMediaPosts(sortedList).thenApply(function(mediaPosts) {
                                    let entries = that.organiseEntries(sortedList, mediaPosts);
                                    let allTimelineEntries = that.populateTimeline(entries);
                                    future.complete(allTimelineEntries);
                                });
                            });
                        });
                    });
                });
            });
            return future;
        },
        // every list the feed shows goes through here, less the threads held under the pill
        show: function(entries) {
            this.data = feedMerge.without(entries, this.held);
        },
        // a quiet check's list: a new thread above the first one on screen is held under the
        // pill, the rest shows in place, and the list stays where the reader has it
        mergeQuietly: function(fresh) {
            let result = feedMerge.merge(feedMerge.rootsOf(this.data), fresh, this.held);
            let last = this.data[this.data.length - 1];
            let anchor = this.firstCardOnScreen();
            this.timeline = fresh;
            this.held = result.held;
            this.newCount = result.newCount;
            this.show(last != null && last.isLastEntry ? fresh.concat(last) : fresh);
            return this.$nextTick().then(() => this.holdStill(anchor));
        },
        // the first card whose top is at or below the top of the window, and where it is
        firstCardOnScreen: function() {
            for (let card of this.$el.querySelectorAll("#feed .feed-card")) {
                let top = card.getBoundingClientRect().top;
                if (top >= 0)
                    return {link: card.getAttribute("data-entry-link"), top: top};
            }
            return null;
        },
        // back where it was, where the browser's own scroll anchoring has not already put it
        holdStill: function(anchor) {
            if (anchor == null)
                return;
            let card = [...this.$el.querySelectorAll("#feed .feed-card")].find(c => c.getAttribute("data-entry-link") === anchor.link);
            if (card == null)
                return;
            let moved = card.getBoundingClientRect().top - anchor.top;
            if (Math.abs(moved) > 0.5)
                window.scrollBy(0, moved);
        },
        // the pill: to the top, the held threads over the list newest first, the first one focused
        showNewPosts: function() {
            window.scrollTo({top: 0, left: 0, behavior: "instant"});
            let shown = new Set(feedMerge.rootsOf(this.data));
            let held = this.held;
            // a held thread already on screen keeps its card where it is
            let skip = new Set(feedMerge.rootsOf(this.timeline).filter(r => ! held.has(r) || shown.has(r)));
            let added = feedMerge.without(this.timeline, skip);
            this.held = new Set();
            this.newCount = 0;
            this.show(added.concat(this.data));
            this.$nextTick(() => {
                window.scrollTo({top: 0, left: 0, behavior: "instant"});
                let card = this.$el.querySelector("#feed .feed-card");
                if (card != null) {
                    card.setAttribute("tabindex", "-1");
                    card.focus({preventScroll: true});
                }
            });
        },
        // quietly, as the timer does it: no spinner, and a failure only logged, the member not
        // having asked (sayFailure, for a pull, which the member did ask for: in a toast as well);
        // new threads are then held under the pill. Resolves to how many are held.
        // A quiet call while one runs gets that one's promise. One the member asked for takes
        // over from a quiet one at once: each run has a generation, and a run a later one has
        // replaced draws nothing when it ends, if it ever does. One the member asked for while
        // another of theirs is reading runs once more after it, as that one may have read too
        // soon for what they just posted: one re-run, however many ask. One that never ended
        // stops counting after ten minutes.
        refresh: function(quietly, sayFailure) {
            let running = this.refreshRun;
            if (running != null && Date.now() - running.since < 10 * 60 * 1000) {
                if (quietly)
                    return running.promise;
                if (! running.quietly) {
                    if (running.rerun == null)
                        running.rerun = running.promise.then(() => this.refresh(false));
                    return running.rerun;
                }
                this.quietRefreshSince = null;
            }
            let that = this;
            // read before the run is counted: a Refresh pressed before the feed is read throws
            // here, and a run that never started must not hold every refresh after it
            let lastSeenIndex = this.socialFeed.getLastSeenIndex();
            this.refreshGen = (this.refreshGen || 0) + 1;
            let run = {quietly: !! quietly, since: Date.now(), gen: this.refreshGen};
            let live = function() {
                return that.refreshGen === run.gen;
            };
            let finish = null;
            run.promise = new Promise(resolve => { finish = resolve; });
            this.refreshRun = run;
            let settle = function() {
                if (that.refreshRun === run)
                    that.refreshRun = null;
                finish(that.newCount);
            };
            let fail = function(throwable) {
                if (! live()) {
                    console.log("newsfeed: a replaced refresh failed (" + (throwable && throwable.getMessage ? throwable.getMessage() : throwable) + ")");
                } else if (quietly) {
                    that.quietRefreshSince = null;
                    console.log("newsfeed: refresh failed (" + (throwable && throwable.getMessage ? throwable.getMessage() : throwable) + ")");
                    if (sayFailure)
                        that.showMessage(throwable && throwable.getMessage ? throwable.getMessage() : String(throwable));
                } else {
                    that.showMessage(throwable && throwable.getMessage ? throwable.getMessage() : String(throwable));
                    that.showSpinner = false;
                }
                settle();
            };
            // the member's refresh shows everything, as it always has
            let showAll = function(entries) {
                if (quietly)
                    return that.mergeQuietly(entries);
                that.held = new Set();
                that.newCount = 0;
                that.timeline = entries;
                that.show(entries);
                return Promise.resolve();
            };
            // a throw in drawing it ends this run as a failure, rather than leaving it running
            let apply = function(entries) {
                Promise.resolve().then(() => live() ? showAll(entries) : null).then(done, fail);
            };
            if (! quietly)
                this.showSpinner = true;
            else
                this.quietRefreshSince = Date.now();
            this.seenPosts = new Map();
            this.entryTree = new this.Tree(this);
            this.sharedItemsProcessedMap = new Map();
            let done = function() {
                if (live()) {
                    if (! quietly)
                        that.showSpinner = false;
                    else
                        that.quietRefreshSince = null;
                }
                settle();
            };
            this.socialFeed.update().thenApply(function(updated) {
                // replaced by a later run: it stops here and draws nothing
                if (! live())
                    return done();
                that.socialFeed = updated;
                that.updateSocialFeedInstance(updated);
                that.retrieveUnSeen(lastSeenIndex, 100, [], fail).thenApply(function(unseenItems) {
                    if (! live())
                        return done();
                    that.retrieveResults(that.pageEndIndex, lastSeenIndex, fail).thenApply(function(additionalItems) {
                        if (! live())
                            return done();
                        let items = that.filterSharedItems(unseenItems.reverse().concat(additionalItems.reverse()));
                        var numberOfEntries = items.length;
                        if (numberOfEntries == 0) {
                            apply([]);
                        } else {
                            that.buildTimeline(items).thenApply(function(timelineEntries) {
                                apply(timelineEntries);
                            });
                        }
                    }).exceptionally(fail);
                }).exceptionally(fail);
            }).exceptionally(function(throwable) {
                // as before for a refresh the member asked for, which leaves this to the spinner
                if (quietly)
                    fail(throwable);
                else
                    settle();
                return null;
            });
            return run.promise;
        },
    },
    watch: {
        // The app's service worker refuses a navigation it cannot place while a tile of
        // that app runs, which an app moving between its own pages would hit.
        openSandboxTileKey(key, previous) {
            if (previous != null)
                this.tileBudget.unblock(previous);
            if (key != null)
                this.tileBudget.block(key);
        },
    },
    computed: {
		...Vuex.mapState([
		    'quotaBytes',
		    'usageBytes',
            'context',
            'socialData',
            'path',
            "sandboxedApps",
		]),
		...Vuex.mapGetters([
			'isSecretLink',
			'getPath'
		]),
        friendnames: function() {
            return this.socialData.friends;
        },
        // the placeholders, until the first load ends or shows a real card, whichever is first:
        // a first slice with nothing to show goes on loading with the cards it finds on screen
        showPlaceholders: function() {
            return ! this.firstPageShown && this.data.length == 0;
        },
        newPostsText: function() {
            return this.newCount == 1 ? this.translate("NEWSFEED.NEWPOSTS.ONE")
                : this.translate("NEWSFEED.NEWPOSTS").replace("$COUNT", this.newCount);
        },
        openSandboxTileKey: function() {
            return this.showAppSandbox ? 'app:' + this.sandboxAppName : null;
        },
    	followingnames: function() {
            return this.socialData.following;
        },
    	followernames: function() {
            return this.socialData.followers;
        },
        groups: function() {
	    return {groupsNameToUid: this.socialData.groupsNameToUid, groupsUidToName: this.socialData.groupsUidToName};
	},
    	blocks: function() {
            if (this.data == null || this.data.length == 0) {
                return [];
            }
            let blocks = [];
            let thread = [];
            let associatedMedia = {isMedia: true, mediaList: []};
            this.data.forEach(timelineEntry => {
                let isSharedItem = !timelineEntry.isMedia && timelineEntry.entry == null && timelineEntry.socialPost == null;
                if (isSharedItem || timelineEntry.isLastEntry) {
                    if (thread.length > 0) {
                        thread.push(associatedMedia);
                        blocks.push(thread);
                        thread = [];
                    }
                    thread.push(timelineEntry);
                    associatedMedia = {isMedia: true, mediaList: []};
                } else {
                    if (!timelineEntry.isMedia) {
                        if (timelineEntry.indent == 1 && thread.length > 0) {
                            thread.push(associatedMedia);
                            blocks.push(thread);
                            thread = [];
                            associatedMedia = {isMedia: true, mediaList: []};
                            thread.push(timelineEntry);
                        } else {
                            if (associatedMedia.mediaList.length > 0) {
                                thread.push(associatedMedia);
                                associatedMedia = {isMedia: true, mediaList: []};
                            }
                            thread.push(timelineEntry);
                        }
                    } else {
                        associatedMedia.indent = timelineEntry.indent;
                        associatedMedia.mediaList.push(timelineEntry);
                    }
                }
            });
            if (thread.length > 0) {
                thread.push(associatedMedia);
                blocks.push(thread);
            }
            return blocks;
        }
    }
}
</script>

<style>
/* The feed on the surfaces the other views use: the page is .pg-view, each entry a card like
   the sync and mount views' cards, the actions .pg-btn and the empty states .pg-empty. Only
   the look changes - what the feed loads, and every action on it, is what it always was. */
.newsfeed-bar {
	display: flex;
	align-items: center;
	justify-content: flex-end;
	gap: 10px;
	flex: none;
	height: 56px;
	padding: 0 32px;
}

@media screen and (max-width: 1024px) {
	.newsfeed-bar {
		padding: 0 16px;
	}
}

/* a feed reads best as one column of a comfortable measure, whatever the window's width */
.newsfeed-view main.newsfeed__container {
	max-width: 760px;
	padding-top: 8px;
}

.newsfeed__column {
	flex-grow: 1;
}

/* the menus float by what opened them, rather than taking a place in the feed */
.newsfeed-view #editMenu,
.newsfeed-view #friendMenu,
.newsfeed-view #appMenu {
	position: fixed;
	z-index: 30;
}

/* it takes focus to know when to close, and rings for a keyboard only, as the drive's does */
.newsfeed-view .pg-menu:focus {
	outline: none;
}

.newsfeed-view .pg-menu:focus-visible {
	outline: 2px solid var(--pg-focus);
	outline-offset: 2px;
}

.feed {
	display: flex;
	flex-direction: column;
	gap: 14px;
}

.feed__end {
	text-align: center;
	padding: 8px 0;
}

.feed__more {
	display: flex;
	justify-content: center;
	margin: 16px 0;
}

/* the pill for the posts a quiet check held back: centred over the list, 12px under the top of
   the window, from a holder of no height, so the list does not move as it comes and goes */
.feed-new-posts__holder {
	position: sticky;
	top: 12px;
	z-index: 20;
	display: flex;
	justify-content: center;
	height: 0;
}

.newsfeed-view .feed-new-posts {
	flex: none;
	height: 44px;
	min-height: 44px;
	padding: 0 16px;
	border-radius: var(--radius-pill);
	box-shadow: var(--pg-shadow);
}

.feed-new-posts-enter-active {
	transition: opacity 150ms ease-out;
}

.feed-new-posts-enter-from {
	opacity: 0;
}

@media (prefers-reduced-motion: reduce) {
	.feed-new-posts-enter-active {
		transition: none;
	}
}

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

	.feed-post__more:hover {
		background-color: var(--pg-surface-2);
		color: var(--color);
	}

	.feed-action:not(:disabled):hover {
		color: var(--color);
	}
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

.post-content {
	margin: 0;
	white-space: pre-wrap;
	font-size: 15px;
	line-height: 1.5;
	overflow-wrap: anywhere;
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

.feed-media {
	display: flex;
	flex-wrap: wrap;
	gap: 8px;
}

.feed-media__item {
	position: relative;
}

/* where the drive's grid puts it, at the same size */
.feed-mark {
	position: absolute;
	top: 8px;
	right: 8px;
	width: 26px;
	height: 26px;
}

.feed-media__item img {
	display: block;
	max-width: 160px;
	max-height: 160px;
	border-radius: var(--radius-field);
	cursor: pointer;
}

.newsfeed-view .card__icon {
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

.newsfeed-view .profile-thumbnail {
	width: 32px;
	height: 32px;
	border-radius: 50%;
	object-fit: cover;
}

@media (max-width: 600px) {
	.feed-card {
		padding: 14px;
	}
}

/* a finger's 44px, on a phone and on any touch screen; the pill is 44 tall already */
@media (max-width: 600px), (pointer: coarse) {
	.newsfeed-view .feed-new-posts {
		min-width: 44px;
	}
}

/* until the first page is shown: three cards' shapes where the cards will be, the first with
   a picture's, the shapes pulsing */
.feed-skeletons {
	display: flex;
	flex-direction: column;
	gap: 14px;
}

.feed-skeletons__status {
	position: absolute;
	width: 1px;
	height: 1px;
	margin: -1px;
	padding: 0;
	overflow: hidden;
	clip-path: inset(50%);
	white-space: nowrap;
	border: 0;
}

.feed-skeleton__head {
	display: flex;
	align-items: center;
	gap: 8px;
}

.feed-skeleton__circle,
.feed-skeleton__bar,
.feed-skeleton__media {
	display: block;
	background-color: var(--pg-surface-2);
	animation: feed-skeleton-pulse 1.4s ease-in-out infinite;
}

.feed-skeleton__circle {
	flex: none;
	width: 32px;
	height: 32px;
	border-radius: 50%;
}

.feed-skeleton__bar {
	width: 80%;
	height: 12px;
	border-radius: var(--radius-pill);
}

.feed-skeleton__bar--name {
	width: 120px;
}

.feed-skeleton__media {
	width: 100%;
	aspect-ratio: 16 / 9;
	border-radius: var(--radius-field);
}

@keyframes feed-skeleton-pulse {
	0%, 100% {
		opacity: 1;
	}
	50% {
		opacity: .55;
	}
}

/* the circle a pull brings down under the top edge, turning with the finger */
.feed-pull {
	position: fixed;
	top: 0;
	left: 50%;
	z-index: 40;
	display: flex;
	align-items: center;
	justify-content: center;
	width: 40px;
	height: 40px;
	margin-left: -20px;
	border-radius: 50%;
	color: var(--pg-muted);
	background-color: var(--bg);
	box-shadow: var(--pg-shadow);
	transform: translateY(var(--feed-pull-y, 0));
	pointer-events: none;
}

.feed-pull svg {
	transform: rotate(var(--feed-pull-turn, 0deg));
}

/* a pull let go short of the mark springs back up */
.feed-pull-leave-active {
	transition: transform 150ms ease-out, opacity 150ms ease-out;
}

.feed-pull-leave-to {
	transform: translateY(-40px);
	opacity: 0;
}

@media (prefers-reduced-motion: reduce) {
	.feed-skeleton__circle,
	.feed-skeleton__bar,
	.feed-skeleton__media {
		animation: none;
	}

	.feed-pull svg,
	.feed-pull .imageRotate {
		transform: none;
		animation: none;
	}

	.feed-pull-leave-active {
		transition: none;
	}
}

/* https://stackoverflow.com/a/20217870 */
.imageRotate{
    -moz-animation: spinVertical 1.5s infinite linear;
    -o-animation: spinVertical 1.5s infinite linear;
    -webkit-animation: spinVertical 1.5s infinite linear;
    animation: spinVertical 1.5s infinite linear;
}

@-moz-keyframes spinVertical {
    0% {
        -moz-transform: rotateZ(0deg);
    }

    100% {
        -moz-transform: rotateZ(360deg);
    }
}

@keyframes spinVertical {
	0% {
        transform: rotateZ(0deg);
	}
    100% {
        transform: rotateZ(360deg);
    }
}


@-ms-keyframes spinVertical {
	0% {
        -ms-transform: rotateZ(0deg);
	}
    100% {
        -ms-transform: rotateZ(360deg);
    }
}

@-o-keyframes spinVertical {
	0% {
        -o-transform: rotateZ(0deg);
	}
	100% {
        -o-transform: rotateZ(360deg);
	}
}

@-webkit-keyframes spinVertical {
	0% {
        -webkit-transform: rotateZ(0deg);
	}
	100% {
        -webkit-transform: rotateZ(360deg);
	}
}

.refresh-icon {
    height: 20px;
    width: 20px;
}

.inline-svg {
    height: 16px;
    width: 16px;
    fill: currentColor;
}

</style>
