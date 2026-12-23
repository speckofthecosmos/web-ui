/** What a member can do about another: follow, unfollow, follow again, block and unblock, with
 *  their confirms and toasts, for a member's own page. The view maps context and socialData, has
 *  the i18n mixin, and draws Spinner and Confirm from the data here. */
module.exports = {
    data() {
        return {
            showSpinner: false,
            showConfirm: false,
            confirm_message: "",
            confirm_body: "",
            confirm_consumer_cancel_func: () => {},
            confirm_consumer_func: () => {},
        };
    },
    methods: {
        ...Vuex.mapActions([
            'updateSocial'
        ]),

        // A change to whom I follow or block, then the lists as they now are and the toast
        changeRelation(action, toast) {
            this.showSpinner = true;
            action().thenApply(x => {
                this.updateSocial(() => {
                    this.showSpinner = false;
                    this.$toast(toast);
                });
                return null;
            }).exceptionally(t => {
                this.failed(t);
                return null;
            });
        },

        // show what went wrong, and the lists as they now are, rather than leave the spinner going
        failed(throwable) {
            this.$toast.error(throwable != null && typeof throwable.getMessage === "function" ? throwable.getMessage() : String(throwable));
            this.updateSocial(() => {
                this.showSpinner = false;
            });
        },

        // asks them; what they share is mine to see once they allow it
        follow(username) {
            this.changeRelation(() => this.context.sendInitialFollowRequest(username), this.translate("SOCIAL.SENT"));
        },

        // what they share stops reaching me; they may still follow me
        unfollow(username) {
            this.changeRelation(() => this.context.unfollow(username), this.translate("SOCIAL.STOPPED") + ` ${username}`);
        },

        followAgain(username) {
            this.changeRelation(() => this.context.followAgain(username), this.translate("SOCIAL.FOLLOWING.AGAIN") + ` ${username}`);
        },

        // A block takes back more than its name says, and an unblock gives none of it back
        confirmBlock(username) {
            this.confirm_message = this.translate("SOCIAL.BLOCK.CONFIRM").replace("$USER", username);
            this.confirm_body = this.translate("SOCIAL.BLOCK.CONFIRM.BODY");
            this.confirm_consumer_cancel_func = () => { this.showConfirm = false; };
            this.confirm_consumer_func = () => {
                this.showConfirm = false;
                this.block(username);
            };
            this.showConfirm = true;
        },

        block(username) {
            this.changeRelation(() => this.context.block(username), `${username} ` + this.translate("SOCIAL.BLOCKED.DONE"));
        },

        unblock(username) {
            this.changeRelation(() => this.context.unblock(username), `${username} ` + this.translate("SOCIAL.UNBLOCKED"));
        },
    },
}
