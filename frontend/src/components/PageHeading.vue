<script setup>
import { Comment, Fragment, Text, useSlots } from 'vue';
defineProps({ title: String, hideTitle: Boolean });
const slots = useSlots();
function hasContent(nodes = []) {
  return nodes.some(node => {
    if (node.type === Comment) return false;
    if (node.type === Fragment) return hasContent(node.children || []);
    if (node.type === Text) return String(node.children || '').trim().length > 0;
    return true;
  });
}
function hasActions() { return hasContent(slots.default?.() || []); }
</script>

<template>
  <div v-if="hasActions()" class="subpage-heading compact-heading" :aria-label="title + '操作'">
    <div class="subpage-heading-actions"><slot/></div>
  </div>
</template>
<style>
.workspace .subpage-heading.compact-heading { justify-content:flex-end; padding:0; margin:0 0 12px; border:0; min-height:0; }
</style>
