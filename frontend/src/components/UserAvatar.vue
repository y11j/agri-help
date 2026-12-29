<script setup>
import { ref, watch } from 'vue';
const props = defineProps({ src: String });
const failed = ref(false);
watch(() => props.src, () => failed.value = false);
</script>

<template>
  <span class="user-avatar"><img :src="src && !failed ? src : '/demo/avatar.svg'" alt="" @error="failed = true"></span>
</template>

<style scoped>
.user-avatar { display:inline-flex; align-items:center; justify-content:center; width:36px; height:36px; overflow:hidden; border-radius:5px; flex-shrink:0; }
.user-avatar img { display:block; width:100%; height:100%; object-fit:cover; }
</style>
