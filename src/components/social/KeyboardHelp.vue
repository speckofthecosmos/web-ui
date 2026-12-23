<template>
    <div class="pg-dialog__mask" @click="close">
        <div class="pg-dialog pg-dialog--prompt keyboard-help" role="dialog" aria-modal="true" :aria-label="translate('NEWSFEED.KEYS')" @click.stop>
            <header class="pg-dialog__head">
                <h3 class="pg-dialog__title">{{ translate("NEWSFEED.KEYS") }}</h3>
                <DialogClose @close="close"/>
            </header>
            <div class="pg-dialog__body">
                <dl class="keyboard-help__list">
                    <div v-for="row in rows" :key="row.key" class="keyboard-help__row">
                        <dt><kbd class="keyboard-help__key">{{ row.key }}</kbd></dt>
                        <dd>{{ translate(row.label) }}</dd>
                    </div>
                </dl>
            </div>
        </div>
    </div>
</template>

<script>
const DialogClose = require("../dialog/DialogClose.vue");
const i18n = require("../../i18n/index.js");

/** The feed's keys, listed: what the feed's own keydown listener does with each. */
module.exports = {
    name: 'KeyboardHelp',
    components: { DialogClose },
    mixins: [i18n],
    emits: ['close'],
    data() {
        return {
            rows: [
                {key: "n", label: "NEWSFEED.KEYS.NEW"},
                {key: "j", label: "NEWSFEED.KEYS.NEXT"},
                {key: "k", label: "NEWSFEED.KEYS.PREVIOUS"},
                {key: "r", label: "NEWSFEED.KEYS.REPLY"},
                {key: "?", label: "NEWSFEED.KEYS.HELP"},
            ],
        };
    },
    methods: {
        close: function() {
            this.$emit("close");
        },
    },
}
</script>

<style>
.keyboard-help__list {
	display: flex;
	flex-direction: column;
	gap: 8px;
	margin: 0 0 12px;
}

.keyboard-help__row {
	display: flex;
	align-items: center;
	gap: 12px;
}

.keyboard-help__row dt,
.keyboard-help__row dd {
	margin: 0;
}

/* a key cap: the field's surface, the field's radius */
.keyboard-help__key {
	display: inline-flex;
	align-items: center;
	justify-content: center;
	min-width: 28px;
	height: 28px;
	padding: 0 8px;
	font-family: inherit;
	font-size: var(--text-small);
	font-weight: var(--bold);
	color: var(--color);
	background-color: var(--pg-surface-2);
	border: 1px solid var(--border-color);
	border-radius: var(--radius-field);
}
</style>
