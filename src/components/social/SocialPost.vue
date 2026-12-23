<template>
	<transition name="modal" appear>
		<div class="pg-dialog__mask social-post" @click="close()" @dragenter="dragOver" @dragover="dragOver" @dragleave="dragLeave" @drop="dropFiles" @dragend="dragging = false">
			<div class="pg-dialog social-post__dialog" role="dialog" aria-modal="true" :aria-label="title" @click.stop>
				<Spinner v-if="showSpinner"></Spinner>
				<header class="pg-dialog__head">
					<h3 class="pg-dialog__title">{{title}}</h3>
					<DialogClose @close="close()"/>
				</header>
				<div class="pg-dialog__body social-post__body">
					<div class="social-post__write">
						<textarea id="social-post-text" class="pg-input social-post__text" :class="{'social-post__text--drop': dragging}" rows="6" :placeholder="textAreaPlaceholder" maxlength="1000" v-model="post" @paste="pasteFiles"></textarea>
						<!-- the count the box's maxlength keeps, once it is near -->
						<div v-if="post.length >= 900" class="social-post__count" :class="{'social-post__count--full': post.length >= 1000}" aria-live="polite">{{ translate("NEWSFEED.POST.COUNT").replace("$COUNT", post.length) }}</div>
					</div>
					<p v-if="refusal" class="social-post__refusal" role="alert">{{ refusal }}</p>
					<ShareInset v-if="socialPostAction == 'share'" :share="share" :preview="true"></ShareInset>
					<div v-if="socialPostAction=='add' || socialPostAction=='reply'" class="social-post__media">
						<button type="button" class="pg-btn" @click="triggerUpload">Upload Media</button>
						<ul v-if="mediaFilenames.length > 0" class="social-post__files">
							<!-- the label is drawn from data-label, so the row's own text stays the file's name -->
							<li v-for="(filename, index) in mediaFilenames" :key="filename" class="social-post__file" :class="{'social-post__file--image': isImageAt(index)}">
								<img v-if="isImageAt(index) && mediaPreviews[index]" class="social-post__preview" :src="mediaPreviews[index]" alt="">
								<span class="social-post__name">{{filename}}</span>
								<label v-if="isImageAt(index)" class="social-post__alt" :data-label="translate('NEWSFEED.POST.ALT.LABEL')">
									<input type="text" class="pg-input" v-model="mediaAlts[index]" maxlength="1000" :aria-label="translate('NEWSFEED.POST.ALT.LABEL')" :placeholder="translate('NEWSFEED.POST.ALT.PLACEHOLDER')">
								</label>
							</li>
						</ul>
						<input type="file" id="uploadInput" @change="uploadFiles" style="display:none;" multiple accept="audio/*,video/*,image/*" />
					</div>
					<fieldset v-if="isReady && editAudiences.length == 0" class="social-post__share">
						<legend>{{ translate("NEWSFEED.POST.SHARE.WITH") }}</legend>
						<label v-if="shareWithSharerOnly" class="social-post__option" :class="{'social-post__option--on': shareWith == 'Sharer'}">
							<input :disabled="socialPostAction=='edit'" type="radio" id="sharer-option" value="Sharer" v-model="shareWith">
							<span class="social-post__mark" aria-hidden="true"></span>
							{{currentSocialPostEntry.sharer}}
						</label>
						<label v-if="!shareWithSharerOnly" class="social-post__option" :class="{'social-post__option--on': shareWith == 'Friends'}">
							<input :disabled="socialPostAction=='edit'" type="radio" id="friends-option" value="Friends" v-model="shareWith">
							<span class="social-post__mark" aria-hidden="true"></span>
							{{ translate("NEWSFEED.POST.SHARE.WITH.FRIENDS") }}
						</label>
						<label v-if="!shareWithSharerOnly" class="social-post__option" :class="{'social-post__option--on': shareWith == 'Followers', 'social-post__option--off': !allowFollowerSharingOption || socialPostAction=='edit'}">
							<input :disabled="!allowFollowerSharingOption || socialPostAction=='edit'" type="radio" id="followers-option" value="Followers" v-model="shareWith">
							<span class="social-post__mark" aria-hidden="true"></span>
							{{ translate("NEWSFEED.POST.SHARE.WITH.FOLLOWERS") }}
						</label>
						<label v-for="uid in customGroupUids" :key="uid" class="social-post__option" :class="{'social-post__option--on': shareWith == uid}">
							<input :disabled="socialPostAction=='edit'" type="radio" :value="uid" v-model="shareWith">
							<span class="social-post__mark" aria-hidden="true"></span>
							{{ groups.groupsUidToName[uid] }}
						</label>
					</fieldset>
					<!-- editing: what the post already goes to stays as it is; any other audience can be added, with the comments on the post -->
					<fieldset v-if="isReady && editAudiences.length > 0" class="social-post__share">
						<legend>{{ translate("NEWSFEED.POST.SHARE.WITH") }}</legend>
						<label v-for="audience in editAudiences" :key="audience.uid" class="social-post__option" :class="{'social-post__option--on': audience.locked || addedReaders.indexOf(audience.uid) > -1, 'social-post__option--off': audience.locked}">
							<input type="checkbox" :disabled="audience.locked" :value="audience.uid" v-model="addedReaders">
							<span class="social-post__mark" aria-hidden="true"></span>
							{{ audience.name }}
						</label>
					</fieldset>
				</div>
				<footer class="pg-dialog__foot">
					<div class="pg-dialog__actions">
						<span class="pg-dialog__spacer"></span>
						<button type="button" class="pg-btn" @click="close()">{{ translate("PROMPT.CANCEL") }}</button>
						<button type="button" id="prompt-button-id" class="pg-btn pg-btn--primary" :disabled="!isPostingAvailable()" @click="submitPost()">{{ translate("NEWSFEED.POST.BUTTON") }}</button>
					</div>
				</footer>
			</div>
		</div>
	</transition>
</template>

<script>
const i18n = require("../../i18n/index.js");
const errors = require("../../mixins/errors/index.js");
const DialogClose = require("../dialog/DialogClose.vue");
const helpers = require("../../mixins/storage/index.js");
const ProgressBar = require("../drive/ProgressBar.vue");
const Spinner = require("../spinner/Spinner.vue");
const { makeAltMarker } = require("./alt-marker.js");
const ShareInset = require("./ShareInset.vue");
const { makeMarker } = require("../../mixins/share/marker.js");

const SHARE_TITLES = {repost: "SHARE.REPOST", quote: "SHARE.QUOTE", pointer: "SHARE.POINT.TITLE"};

module.exports = {
    components: {
        DialogClose,
        ProgressBar,
        ShareInset,
        Spinner
    },
    inject: ['feedHost'],
    mixins:[i18n, errors],
	data() {
		return {
            title: "Post a Message",
            textAreaPlaceholder: "Type in here...",
			prompt_result: '',
            showSpinner: false,
            shareWith: "Friends",
            post: "",
            isPosting: false,
            allowFollowerSharingOption: true,
            shareWithSharerOnly: false,
            thumbnailImage: "",
            mediaFiles: [],
            mediaFilenames: [],
            // index for index with mediaFiles: an image's description, and its preview's object URL (null if none)
            mediaAlts: [],
            mediaPreviews: [],
            dragging: false,
            progressMonitors: [],
            isReady: false,
            existingReaders: [],
            addedReaders: [],
            postPath: null,
            refusal: '', // why a share was not posted
		}
	},
    // share: {kind, owner, path} of the post shared, for the action 'share'
    props: ['closeSocialPostForm', 'socialFeed', 'socialPostAction', 'currentSocialPostEntry', 'share'],
    computed: {
        ...Vuex.mapState([
            'quotaBytes',
            'usageBytes',
            'context',
            'socialData',
        ]),
        groups: function() {
            return {groupsNameToUid: this.socialData.groupsNameToUid, groupsUidToName: this.socialData.groupsUidToName};
        },
        // a post can go to one of our own groups too; a reply goes where the post it answers allows
        customGroupUids: function() {
            if (this.shareWithSharerOnly || this.socialPostAction == 'reply') {
                return [];
            }
            return this.socialData.groupUids.filter(uid => this.isCustomGroup(uid));
        },
        // when editing one's own post: Friends, Followers and each of one's groups, those it already goes to locked
        editAudiences: function() {
            if (this.socialPostAction != 'edit' || this.shareWithSharerOnly) {
                return [];
            }
            let friends = this.getGroupUid(peergos.shared.user.SocialState.FRIENDS_GROUP_NAME);
            let followers = this.getGroupUid(peergos.shared.user.SocialState.FOLLOWERS_GROUP_NAME);
            let has = uid => uid != null && this.existingReaders.indexOf(String(uid)) > -1;
            let audiences = [];
            if (friends != null) {
                // followers include friends
                audiences.push({uid: friends, name: this.translate("NEWSFEED.POST.SHARE.WITH.FRIENDS"), locked: has(friends) || has(followers)});
            }
            if (followers != null) {
                audiences.push({uid: followers, name: this.translate("NEWSFEED.POST.SHARE.WITH.FOLLOWERS"), locked: has(followers)});
            }
            this.socialData.groupUids.filter(uid => this.isCustomGroup(uid)).forEach(uid => {
                audiences.push({uid: uid, name: this.groups.groupsUidToName[uid], locked: has(uid)});
            });
            return audiences;
        },
    },
    created: function() {
        let that = this;
        if (this.socialPostAction == 'reply') {
            if (this.currentSocialPostEntry != null) {
                this.title = this.translate("NEWSFEED.POST.REPLY");
                if (this.currentSocialPostEntry.socialPost != null) {
                    if (this.currentSocialPostEntry.socialPost.shareTo == peergos.shared.social.SocialPost.Resharing.Author) {
                        that.shareWith = "Sharer";
                        that.shareWithSharerOnly = true;
                    } else if (this.currentSocialPostEntry.socialPost.shareTo == peergos.shared.social.SocialPost.Resharing.Friends) {
                        this.allowFollowerSharingOption = false;
                    }
                } else {
                    that.shareWith = "Sharer";
                    that.shareWithSharerOnly = true;
                }
            }
            this.isReady = true;
        } else if (this.socialPostAction == 'edit') {
            this.title = this.translate("NEWSFEED.POST.EDIT");
            this.post = this.currentSocialPostEntry.socialPost.body.toArray([])[0].inlineText();
            let pathStr = this.currentSocialPostEntry.path;
            let dirWithoutLeadingSlash = pathStr.startsWith("/") ? pathStr.substring(1) : pathStr;
            let path = peergos.client.PathUtils.directoryToPath(dirWithoutLeadingSlash.split('/'));
            this.postPath = path;
            this.context.sharedWith(path).thenApply(function(sharedWith) {
                let readAccess = sharedWith.readAccess.toArray([]);
                that.existingReaders = readAccess.map(r => String(r));
                // what it already goes to shows ticked, and locked
                that.addedReaders = that.editAudiences.filter(a => a.locked).map(a => a.uid);
                if (readAccess[0] == that.getGroupUid(peergos.shared.user.SocialState.FRIENDS_GROUP_NAME)) {
                    that.shareWith = "Friends";
                } else if(readAccess[0] == that.getGroupUid(peergos.shared.user.SocialState.FOLLOWERS_GROUP_NAME)) {
                    that.shareWith = "Followers";
                } else if(that.isCustomGroup(readAccess[0])) {
                    that.shareWith = readAccess[0];
                } else {
                    that.shareWith = "Sharer";
                    that.shareWithSharerOnly = true;
                }
                that.isReady = true;
            }).exceptionally(function(throwable) {
                // Post waits for this, so say why it stays greyed out
                that.showMessage(throwable.getMessage());
            });
        } else if (this.socialPostAction == 'add') {
            this.isReady = true;
        } else if (this.socialPostAction == 'share') {
            this.title = this.translate(SHARE_TITLES[this.share.kind]);
            this.textAreaPlaceholder = this.translate("SHARE.POINT.PLACEHOLDER");
            this.isReady = true;
        }
        Vue.nextTick(function() {
            document.getElementById("social-post-text").focus();
        });
    },
    beforeUnmount: function() {
        this.closed = true;
        this.mediaPreviews.forEach(url => {
            if (url != null) {
                URL.revokeObjectURL(url);
            }
        });
    },
	methods: {
        isImageAt: function(index) {
            let file = this.mediaFiles[index];
            return file != null && /^image\//.test(file.type);
        },
        // a small picture of an attached image beside its name; none if the browser cannot make one
        previewOf: function(file) {
            if (! /^image\//.test(file.type)) {
                return null;
            }
            try {
                return URL.createObjectURL(file);
            } catch (e) {
                console.log("no preview for " + file.name + ": " + e);
                return null;
            }
        },
        // the last item of a post's body: the descriptions of its pictures, if any is described;
        // uploaded is index for index with mediaFiles
        altMarkerItems: function(uploaded) {
            let map = {};
            uploaded.forEach((mediaResponse, i) => {
                let path = mediaResponse.mediaItem.path;
                map[path.startsWith("/") ? path.substring(1) : path] = this.mediaAlts[i] || "";
            });
            let marker = makeAltMarker(map);
            return marker == null ? [] : [new peergos.shared.display.Text(marker)];
        },
        checkAvailableSpace: function(fileSize) {
            return Number(this.quotaBytes.toString()) - (Number(this.usageBytes.toString()) + fileSize);
        },
	    showMessage: function(msg) {
	        this.$toast.error(msg, {timeout:false});
	    },
        // choosing, dropping and pasting all add to what is already attached
        uploadFiles: function(evt) {
            // the picker has its own say in what it offers, as before
            this.addFiles(Array.from(evt.target.files || evt.dataTransfer.files), false, false);
            // so that choosing the same file again is a change the input reports
            evt.target.value = "";
        },
        mediaAllowed: function() {
            return this.socialPostAction == 'add' || this.socialPostAction == 'reply';
        },
        // the kinds the file input accepts
        isMedia: function(file) {
            return /^(audio|video|image)\//.test(file.type);
        },
        carriesFiles: function(evt) {
            let types = evt.dataTransfer == null ? [] : Array.from(evt.dataTransfer.types || []);
            return types.indexOf("Files") > -1;
        },
        // a drop anywhere on the dialog must not make the browser open the file
        dragOver: function(evt) {
            if (! this.carriesFiles(evt)) {
                return;
            }
            evt.preventDefault();
            if (this.mediaAllowed()) {
                evt.dataTransfer.dropEffect = "copy";
                this.dragging = true;
            }
        },
        dragLeave: function(evt) {
            // moving between the dialog's own parts leaves one element for another
            if (evt.relatedTarget == null || ! evt.currentTarget.contains(evt.relatedTarget)) {
                this.dragging = false;
            }
        },
        dropFiles: function(evt) {
            this.dragging = false;
            if (! this.carriesFiles(evt)) {
                return;
            }
            evt.preventDefault();
            this.addFiles(Array.from(evt.dataTransfer.files), false, true);
        },
        pasteFiles: function(evt) {
            let data = evt.clipboardData;
            if (! this.mediaAllowed() || data == null) {
                return;
            }
            let files = Array.from(data.files || []);
            if (files.length == 0) {
                files = Array.from(data.items || []).filter(i => i.kind == "file").map(i => i.getAsFile()).filter(f => f != null);
            }
            if (files.length == 0) {
                return;
            }
            // what is on the clipboard with a file is not pasted into the text
            evt.preventDefault();
            this.addFiles(files, true, true);
        },
        extensionOf: function(file) {
            let dot = file.name.lastIndexOf(".");
            if (dot > 0 && dot < file.name.length - 1) {
                return file.name.substring(dot);
            }
            let sub = (file.type.split("/")[1] || "").split("+")[0];
            return sub.length > 0 ? "." + (sub == "jpeg" ? "jpg" : sub) : "";
        },
        // two attachments never share a name: it names the file in the list and its upload's progress
        distinctName: function(file, taken, pasted) {
            let name = file.name;
            let ext = this.extensionOf(file);
            if (pasted && /^image\.[a-z0-9]+$/i.test(name)) {
                // the clipboard calls every image this
                let n = 1;
                while (taken.indexOf("pasted-" + n + ext) > -1) n++;
                return "pasted-" + n + ext;
            }
            if (taken.indexOf(name) == -1) {
                return name;
            }
            let base = name.endsWith(ext) ? name.substring(0, name.length - ext.length) : name;
            let n = 2;
            while (taken.indexOf(base + "-" + n + ext) > -1) n++;
            return base + "-" + n + ext;
        },
        // onlyMedia: a drop or a paste takes the kinds the file input is set to accept, and ignores the rest
        addFiles: function(files, pasted, onlyMedia) {
            if (! this.mediaAllowed()) {
                return;
            }
            if (onlyMedia) {
                files = files.filter(f => this.isMedia(f));
            }
            if (files.length == 0) {
                return;
            }
            let totalSize = 0;
            this.mediaFiles.concat(files).forEach(f => totalSize += f.size);
            let spaceAfterOperation = this.checkAvailableSpace(totalSize);
            if (spaceAfterOperation < 0) {
                let amountToFree = helpers.convertBytesToHumanReadable('' + -spaceAfterOperation);
                let errMsg = this.translate("NEWSFEED.POST.UPLOAD.SPACE.ERROR").replace("$SPACE", amountToFree);
                this.showMessage(errMsg);
                return;
            }
            let names = this.mediaFilenames.slice();
            let added = this.mediaFiles.slice();
            let alts = this.mediaAlts.slice();
            let previews = this.mediaPreviews.slice();
            files.forEach(file => {
                let name = this.distinctName(file, names, pasted);
                if (name != file.name) {
                    file = new File([file], name, {type: file.type, lastModified: file.lastModified});
                }
                names.push(name);
                added.push(file);
                alts.push("");
                previews.push(this.previewOf(file));
            });
            this.mediaFiles = added;
            this.mediaFilenames = names;
            this.mediaAlts = alts;
            this.mediaPreviews = previews;
        },
        triggerUpload: function() {
            document.getElementById('uploadInput').click()
        },
        close: function (result) {
            this.closeSocialPostForm("", null, null, null, null);
        },
        getGroupUid: function(groupName) {
            return this.groups.groupsNameToUid[groupName];
        },
        isCustomGroup: function(uid) {
            return this.groups.groupsUidToName[uid] != null
                && uid != this.getGroupUid(peergos.shared.user.SocialState.FRIENDS_GROUP_NAME)
                && uid != this.getGroupUid(peergos.shared.user.SocialState.FOLLOWERS_GROUP_NAME);
        },
        readerToAdd: function() {
            let readerToAdd = null;
            if (this.shareWith == 'Friends') {
                readerToAdd = this.getGroupUid(peergos.shared.user.SocialState.FRIENDS_GROUP_NAME);
            } else if(this.shareWith == 'Followers') {
                readerToAdd = this.getGroupUid(peergos.shared.user.SocialState.FOLLOWERS_GROUP_NAME);
            } else if(this.shareWith == 'Sharer') {
                readerToAdd = this.currentSocialPostEntry.sharer;
            } else if(this.isCustomGroup(this.shareWith)) {
                readerToAdd = this.shareWith;
            }
            return readerToAdd;
        },
        fromShareWithToResharingType: function() {
            let resharingType = null;
            if (this.shareWith == 'Friends') {
                resharingType = peergos.shared.social.SocialPost.Resharing.Friends;
            } else if(this.shareWith == 'Followers') {
                resharingType = peergos.shared.social.SocialPost.Resharing.Followers;
            } else if(this.shareWith == 'Sharer') {
                resharingType = peergos.shared.social.SocialPost.Resharing.Author;
            } else if(this.isCustomGroup(this.shareWith)) {
                // comments on a group post go to its author alone, whose feed adds them to the post for the group to read
                resharingType = peergos.shared.social.SocialPost.Resharing.Author;
            }
            return resharingType;
        },
        isPostingAvailable: function() {
            return this.isReady && !this.isPosting && !this.needsWords();
        },
        // a quote or a pointer says something; a repost need not
        needsWords: function() {
            return this.socialPostAction == 'share' && this.share.kind != 'repost' && this.post.trim() == '';
        },
        submitPost: function() {
            let nothing = this.socialPostAction == 'share' ? this.needsWords() : this.mediaFiles.length == 0 && this.post == '';
            if (this.isPosting || nothing) {
                return;
            }
            this.isPosting = true;
            let that = this;
            that.showSpinner = true;
            let resharingType = this.fromShareWithToResharingType();
            if (this.socialPostAction == 'add') {
                this.addPost(resharingType);
            } else if(this.socialPostAction == 'edit') {
                this.editPost();
            } else if(this.socialPostAction == 'reply') {
                this.replyToPost(resharingType);
            } else if(this.socialPostAction == 'share') {
                this.sharePost(resharingType);
            }
        },
        // the words, then the marker that names the original: no key to it. Whether its author lets
        // others point to their private posts is read again, as it can change while one writes.
        sharePost: async function(resharingType) {
            let {kind, owner, path} = this.share;
            this.refusal = '';
            if (kind == 'pointer' && owner != this.context.username && ! await this.feedHost.readPointerSetting(owner)) {
                this.refusal = this.translate("SHARE.POINT.OFF").replace("$NAME", owner);
                this.showSpinner = false;
                this.isPosting = false;
                return;
            }
            // cancelled while that was read
            if (this.closed) {
                return;
            }
            let body = [this.post, makeMarker(kind, owner, path)].map(text => new peergos.shared.display.Text(text));
            this.savePost(peergos.shared.social.SocialPost.createInitialPost(this.context.username, peergos.client.JsUtil.asList(body), resharingType));
        },
        uploadMedia: function(mediaFile, updateProgressBar) {
            let that = this;
            let future = peergos.shared.util.Futures.incomplete();
            let reader = new browserio.JSFileReader(mediaFile);
            let java_reader = new peergos.shared.user.fs.BrowserFileReader(reader);
            // a step that fails says so and gives the composer back
            let failed = function(throwable) {
                that.showMessage(throwable.getMessage());
                future.complete(null);
            };
            this.context.getSpaceUsage(false).thenApply(usageBytes => {
                that.context.getQuota().thenApply(quotaBytes => {
                    let spaceAfterOperation = Number(quotaBytes.toString()) - (Number(usageBytes.toString()) + mediaFile.size);
                    if (spaceAfterOperation <= 0) {
                        let errMsg = that.translate("NEWSFEED.POST.UPLOAD.SPACE.ERROR2").replace("$NAME", mediaFile.name);
                        that.showMessage(errMsg);
                        future.complete(null);
                    } else {
                        let postTime = peergos.client.JsUtil.now();
                        that.socialFeed.uploadMediaForPost(java_reader, mediaFile.size, postTime, updateProgressBar).thenApply(function(pair) {
                            var thumbnailAllocation = Math.min(100000, mediaFile.size / 10);
                            updateProgressBar({ value_0: thumbnailAllocation});
                            future.complete({mediaItem: pair.right});
                        }).exceptionally(failed);
                    }
                }).exceptionally(failed);
            }).exceptionally(failed);
            return future;
        },
        clearProgressStore: function(progressStore) {
            let that = this;
             progressStore.forEach(progress => {
                 let idx = that.progressMonitors.indexOf(progress);
                 if(idx >= 0) {
                     that.progressMonitors.splice(idx, 1);
                 }
                 that.$toast.dismiss(progress.name);
             });
        },
        reduceAllMediaUpload: function(index, accumulator, progressStore, future) {
            let that = this;
            if (index == this.mediaFiles.length) {
                this.clearProgressStore(progressStore);
                future.complete(accumulator);
            } else {
                let progress = progressStore[index];
                let updateProgressBar = function(len){
                    progress.done += len.value_0;

                    that.$toast.update(progress.name, {content:
                            {
                                component: ProgressBar,
                                props:  {
                                title: progress.title,
                                done: progress.done,
                                max: progress.max
                                },
                            }
                    });
                    if (progress.done >= progress.max) {
                        that.$toast.dismiss(progress.name);
                    }
                };
                this.uploadMedia(this.mediaFiles[index], updateProgressBar).thenApply(result => {
                    if (result != null) {
                        accumulator.push(result);
                        that.reduceAllMediaUpload(index+1, accumulator, progressStore, future);
                    } else {
                        that.clearProgressStore(progressStore);
                        future.complete(null);
                    }
                });
            }
        },
        uploadAllMedia: function() {
            let that = this;
            let future = peergos.shared.util.Futures.incomplete();
            let progressStore = [];
            for(var i = 0; i < this.mediaFiles.length; i++) {
                let file = this.mediaFiles[i];
                var thumbnailAllocation = Math.min(100000, file.size / 10);
                var resultingSize = file.size + thumbnailAllocation;
                let title = this.translate("NEWSFEED.POST.UPLOAD") + " " + file.name;
                var progress = {
                    title:title,
                    done:0,
                    max:resultingSize,
                    name: file.name
                };
                that.$toast({ component: ProgressBar, props:  progress} , { icon: false , timeout:false, id: file.name});
                that.progressMonitors.push(progress);
                progressStore.push(progress);
            }
            that.reduceAllMediaUpload(0, [], progressStore, future);
            return future;
        },
        addPost: function(resharingType) {
            let that = this;
            this.uploadAllMedia().thenApply(function(mediaResponseList) {
                if (mediaResponseList == null) {
                    that.showSpinner = false;
                    that.isPosting = false;
                } else if (mediaResponseList.length == 0) {
		            let body = peergos.client.JsUtil.asList([new peergos.shared.display.Text(that.post)]);
                    let socialPost = peergos.shared.social.SocialPost.createInitialPost(that.context.username, body, resharingType);
                    that.savePost(socialPost);
                } else {
                    let bodyItems = [new peergos.shared.display.Text(that.post)];
                    mediaResponseList.forEach( mediaResponse => {
                        bodyItems.push(new peergos.shared.display.Reference(mediaResponse.mediaItem));
                    });
                    bodyItems = bodyItems.concat(that.altMarkerItems(mediaResponseList));
                    let body = peergos.client.JsUtil.asList(bodyItems);
                    let socialPost = peergos.shared.social.SocialPost.createInitialPost(that.context.username, body, resharingType);
                    that.savePost(socialPost);
                }
            });
        },
        editPost: function() {
            let that = this;
            let added = this.newReaders();
            let original = this.currentSocialPostEntry.socialPost.body.toArray([])[0].inlineText();
            if (this.post == original) {
                // only audiences added: the post itself is unchanged, so it is not marked as edited
                if (added.length == 0) {
                    this.showSpinner = false;
                    this.isPosting = false;
                    this.close();
                    return;
                }
                this.shareWithAdded(this.postPath, added).thenApply(function(b) {
                    that.showSpinner = false;
                    that.isPosting = false;
                    that.close();
                }).exceptionally(function(err) {
                    that.showMessage(err.getMessage());
                    that.showSpinner = false;
                    that.isPosting = false;
                });
                return;
            }
            let postTime = peergos.client.JsUtil.now();
            this.updatePost(this.post, postTime);
        },
        replyToPost: function(resharingType) {
            let that = this;
            // the feed keeps paths without their leading slash, but the author's feed only adds a comment
            // to its post when the parent's path is absolute
            let path = this.currentSocialPostEntry.path;
            if (! path.startsWith("/")) {
                path = "/" + path;
            }
            let cap = this.currentSocialPostEntry.cap;
            this.generateContentHash().thenApply(function(hash) {
                let parent = new peergos.shared.display.FileRef(path, cap, hash);
                that.uploadAllMedia().thenApply(function(mediaResponseList) {
                    if (mediaResponseList == null) {
                       that.showSpinner = false;
                       that.isPosting = false;
                    } else if (mediaResponseList.length == 0) {
                        let body = peergos.client.JsUtil.asList([new peergos.shared.display.Text(that.post)]);
			            let replyPost = peergos.shared.social.SocialPost.createComment(parent, resharingType, that.context.username, body);
                        that.savePost(replyPost);
                    } else {
                        let postItems = [new peergos.shared.display.Text(that.post)];
                        mediaResponseList.forEach( mediaResponse => {
                            postItems.push(new peergos.shared.display.Reference(mediaResponse.mediaItem));
                        });
                        postItems = postItems.concat(that.altMarkerItems(mediaResponseList));
                        let post = peergos.client.JsUtil.asList(postItems);
                        let replyPost = peergos.shared.social.SocialPost.createComment(parent, resharingType, that.context.username, post);
                        that.savePost(replyPost);
                    }
                });
            }).exceptionally(function(throwable) {
                that.showMessage(throwable.getMessage());
                that.showSpinner = false;
                that.isPosting = false;
            });
        },
        generateContentHash: function() {
            if (this.currentSocialPostEntry.socialPost != null) {
                return this.currentSocialPostEntry.socialPost.contentHash(this.context.crypto.hasher);
            } else {
                return this.currentSocialPostEntry.file.getContentHash(this.context.network, this.context.crypto);
            }
        },
        // puts the words in the post as it is now, not as it was when the composer opened: a refresh
        // of the feed adds each new comment to this same file, and an older copy would drop it.
        // The copy read is the one written over, so a change in between refuses the write.
        writeEdit: function(words, postTime) {
            let network = this.context.network, crypto = this.context.crypto;
            return this.context.getByPath(this.currentSocialPostEntry.path).thenCompose(found => {
                let file = found.get();
                let props = file.getFileProperties();
                let data = convertToByteArray(new Int8Array(props.sizeLow()));
                return file.getInputStream(network, crypto, props.sizeHigh(), props.sizeLow(), read => {})
                    .thenCompose(reader => reader.readIntoArray(data, 0, data.length))
                    .thenCompose(read => {
                        let current = peergos.shared.util.Serialize.parse(data, c => peergos.shared.social.SocialPost.fromCbor(c));
                        let parts = current.body.toArray([]);
                        // Assume element 0 is text for now
                        parts[0] = new peergos.shared.display.Text(words);
                        let edited = current.edit(peergos.client.JsUtil.asList(parts), postTime);
                        let raw = edited.serialize();
                        return file.overwriteFileJS(peergos.shared.user.fs.AsyncReader.build(raw), 0, raw.length, network, crypto, len => {})
                            .thenApply(written => ({socialPost: edited, file: written}));
                    });
            });
        },
        updatePost: function(words, postTime) {
           let that = this;
           let added = this.newReaders();
           this.retryOnConflict(() => this.writeEdit(words, postTime)).thenCompose(function(result) {
                return that.shareWithAdded(that.postPath, added).thenApply(b => result);
           }).thenApply(function(result) {
                   that.showSpinner = false;
                   that.closeSocialPostForm("edit", that.postPath.toString(), result.socialPost, result.file
                        , that.currentSocialPostEntry == null ? null : that.currentSocialPostEntry.path);
                   that.isPosting = false;
            }).exceptionally(function(throwable) {
                that.showMessage(throwable.getMessage());
                that.showSpinner = false;
                that.isPosting = false;
            });
        },
        // the ticked audiences the post does not already go to
        newReaders: function() {
            let locked = this.editAudiences.filter(a => a.locked).map(a => a.uid);
            return this.addedReaders.filter(uid => locked.indexOf(uid) == -1);
        },
        // share the post, with the comments it holds, with more readers; none is a no-op
        shareWithAdded: function(path, readers) {
            if (readers.length == 0) {
                return peergos.shared.util.Futures.of(true);
            }
            return this.retryOnConflict(() => this.context.shareReadAccessWith(path, peergos.client.JsUtil.asSet(readers)));
        },
        savePost: function(socialPost) {
            let that = this;
            let readerToAdd = this.readerToAdd();
            // each step taken again on its own, so a share that loses does not post twice
            this.retryOnConflict(() => this.socialFeed.createNewPost(socialPost)).thenApply(function(result) {
                that.retryOnConflict(() => that.context.shareReadAccessWith(result.left, peergos.client.JsUtil.asSet([readerToAdd]))).thenApply(function(b) {
                    that.showSpinner = false;
                    that.closeSocialPostForm("save", result.left.toString(), socialPost, result.right
                        , that.currentSocialPostEntry == null ? null : that.currentSocialPostEntry.path);
                    that.isPosting = false;
                }).exceptionally(function(err) {
                    that.showSpinner = false;
                    that.showMessage(err.getMessage());
                    that.isPosting = false;
                });
            }).exceptionally(function(throwable) {
                that.showMessage(throwable.getMessage());
                that.showSpinner = false;
                that.isPosting = false;
            });
        },
	}
}
</script>
<style>
/* A post, a reply or an edit, on the surface the other dialogs use: the words, what goes
   with them, and who sees it, as one row of choices. */

.social-post__dialog {
	width: 480px;
}

.social-post__body {
	display: flex;
	flex-direction: column;
	gap: 14px;
}

/* over the page-wide textarea rules this file has long carried, which ring it in green and
   paint a wide inset shadow on focus: here it is a field like the others */
.social-post .social-post__text,
.social-post .social-post__text:focus,
.social-post .social-post__text:active,
.social-post .social-post__text:focus-visible {
	width: 100%;
	min-height: 140px;
	padding: 10px 12px;
	resize: vertical;
	font-size: 15px;
	line-height: 1.4;
	color: var(--color);
	-webkit-text-fill-color: var(--color);
	background-color: var(--bg-2);
	border: 1px solid var(--border-color);
	border-radius: var(--radius-control);
	box-shadow: none;
	-webkit-box-shadow: none;
}

.social-post .social-post__text:focus-visible {
	outline: 2px solid var(--pg-focus);
	outline-offset: 1px;
}

/* a file dragged over the dialog: the box it will go with takes the app's green */
.social-post .social-post__text.social-post__text--drop,
.social-post .social-post__text.social-post__text--drop:focus {
	background-color: var(--pg-tint-ok);
	outline: 2px dashed var(--green-500);
	outline-offset: 1px;
}

.social-post__media {
	display: flex;
	flex-direction: column;
	align-items: flex-start;
	gap: 6px;
}

.social-post__files {
	margin: 0;
	padding: 0;
	list-style: none;
	font-size: var(--text-small);
	color: var(--pg-muted);
	overflow-wrap: anywhere;
}

/* an attached image: its preview beside its name and, under the name, the field for its description */
.social-post__media .social-post__files {
	align-self: stretch;
	display: flex;
	flex-direction: column;
	gap: 8px;
}

.social-post__file--image {
	display: grid;
	grid-template-columns: 48px minmax(0, 1fr);
	column-gap: 12px;
	row-gap: 6px;
	align-items: start;
}

.social-post__file--image .social-post__name {
	grid-column: 2;
}

.social-post__preview {
	grid-column: 1;
	grid-row: 1 / span 2;
	width: 48px;
	height: 48px;
	object-fit: cover;
	border-radius: var(--radius-control);
	background-color: var(--pg-surface-2);
}

.social-post .social-post__alt {
	grid-column: 2;
	display: flex;
	flex-direction: column;
	gap: 2px;
	margin: 0;
	font-size: var(--text-small);
	font-weight: var(--regular);
	color: var(--pg-muted);
}

.social-post__alt::before {
	content: attr(data-label);
}

.social-post__share {
	display: flex;
	flex-wrap: wrap;
	gap: 8px;
	margin: 0;
	padding: 0;
	border: 0;
}

.social-post__share legend {
	width: 100%;
	margin: 0 0 2px;
	padding: 0;
	border: 0;
	font-size: 10px;
	text-transform: uppercase;
	letter-spacing: .07em;
	color: var(--pg-muted);
}

.social-post__option {
	position: relative;
	display: inline-flex;
	align-items: center;
	gap: 8px;
	min-height: 40px;
	margin: 0;
	padding: 6px 14px 6px 10px;
	font-size: var(--text-small);
	font-weight: var(--regular);
	border: 1px solid var(--border-color);
	border-radius: var(--radius-pill);
	cursor: pointer;
}

.social-post__option--on {
	border-color: var(--green-500);
	background-color: var(--pg-tint-ok);
}

.social-post__option--off {
	opacity: .55;
	cursor: default;
}

.social-post__option input {
	position: absolute;
	opacity: 0;
	width: 0;
	height: 0;
}

.social-post__mark {
	position: relative;
	flex: none;
	width: 16px;
	height: 16px;
	border: 2px solid var(--pg-muted);
	border-radius: 50%;
}

.social-post__option--on .social-post__mark {
	border-color: var(--green-500);
}

.social-post__option--on .social-post__mark:after {
	content: "";
	position: absolute;
	top: 2px;
	left: 2px;
	width: 8px;
	height: 8px;
	border-radius: 50%;
	background-color: var(--green-500);
}

.social-post__option input:focus-visible + .social-post__mark {
	outline: 2px solid var(--pg-focus);
	outline-offset: 2px;
}

/* the box and, from 900 characters, how many of the 1000 it takes are used */
.social-post__write {
	display: flex;
	flex-direction: column;
	gap: 2px;
}

.social-post__count {
	align-self: flex-end;
	font-size: var(--text-small);
	font-variant-numeric: tabular-nums;
	color: var(--pg-muted);
}

.social-post__count--full {
	color: var(--pg-on-error);
}

.social-post .social-post__refusal {
	margin: 0;
	font-size: var(--text-small);
	color: var(--pg-on-error);
}

/* on a phone the composer is a sheet over the whole screen, the box taking the room the rest
   leaves; the app's other dialogs stay centred (2_status-cards.css). 100vh first, for a browser
   without dvh */
@media (max-width: 600px) {
	.pg-dialog__mask.social-post {
		padding: 0;
	}

	.social-post .social-post__dialog {
		width: 100%;
		height: 100vh;
		height: 100dvh;
		max-height: none;
		border: 0;
		border-radius: 0;
	}

	.social-post .social-post__write {
		flex: 1 0 auto;
	}

	.social-post .social-post__text {
		flex: 1 1 auto;
	}
}


textarea {
	width:100%;

	font-size: var(--text);
	border-radius: 4px;

	-webkit-appearance:none;
    -moz-appearance:none;
    appearance: none;

	outline: none;
	box-shadow: none;

	border: 2px solid var(--green-500);
	color: var(--color);
    background-color: var(--bg);
}
textarea:focus,
textarea:active,
textarea:focus-visible{
	outline:none;
	border: 2px solid var(--pg-focus)!important;
}
/* TODO: quick reset, we shopuld properly remove other styles */
textarea:-webkit-autofill,
textarea:-webkit-autofill:hover,
textarea:-webkit-autofill:focus,
textarea:-webkit-autofill:active,
textarea:focus,
textarea:active,
textarea:focus-visible{
	color:var(--color);
	font-size: var(--text);
	box-shadow:none;
	-webkit-text-fill-color: var(--color);
	-webkit-box-shadow:0 0 0 30px var(--bg-2) inset;
	border-color: var(--bg-2);
}

</style>