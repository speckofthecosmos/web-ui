<template>
    <div class="post-content">{{ text }}</div>
</template>

<script>
/** The words of a post or a comment. Shown only when there are some: the parent decides. */
module.exports = {
    name: 'PostText',
    props: {
        text: {type: String, required: true},
    },
}
</script>
