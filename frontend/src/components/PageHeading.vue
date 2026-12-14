<script setup>
defineProps({ title: String, description: String });
</script>

<template>
  <div class="subpage-heading">
    <div><h1>{{ title }}</h1><p v-if="description">{{ description }}</p></div>
    <div v-if="$slots.default" class="subpage-heading-actions"><slot/></div>
  </div>
</template>
