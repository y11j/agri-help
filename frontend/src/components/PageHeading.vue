<script setup>
defineProps({ title: String });
</script>

<template>
  <div class="subpage-heading">
    <div><h1>{{ title }}</h1></div>
    <div v-if="$slots.default" class="subpage-heading-actions"><slot/></div>
  </div>
</template>
