<template>
    <div class="post-content"><template v-for="(part, i) in parts" :key="i"><a v-if="part.href" class="post-content__link" :href="part.href" :title="part.title" target="_blank" rel="noopener noreferrer nofollow" @click.stop>{{ part.text }}</a><template v-else>{{ part.text }}</template></template></div>
</template>

<script>
const links = require("./post-links.js");

/** The words of a post or a comment, web addresses in them as links. Shown only when there are
 *  some: the parent decides. The words are other members' input, so they are drawn as text and
 *  link elements, never as markup. The template is on one line because the words keep their
 *  own white space (pre-wrap), so none may come from the template. */
module.exports = {
    name: 'PostText',
    props: {
        text: {type: String, required: true},
    },
    computed: {
        parts() {
            return links.segments(this.text);
        },
    },
}
</script>

<style>
.post-content {
	margin: 0;
	white-space: pre-wrap;
	font-size: 15px;
	line-height: 1.5;
	overflow-wrap: anywhere;
}

.post-content .post-content__link {
	color: var(--pg-link);
	overflow-wrap: anywhere;
	text-decoration: none;
}

/* hover only where something can hover: on a touch screen it sticks after the tap */
@media (hover: hover) {
	.post-content .post-content__link:hover {
		color: var(--pg-link);
		text-decoration: underline;
	}
}
</style>
