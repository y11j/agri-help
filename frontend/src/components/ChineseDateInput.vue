<script setup>
import { computed } from 'vue';
const props = defineProps({ modelValue: String });
const emit = defineEmits(['update:modelValue']);
const display = computed(() => props.modelValue ? props.modelValue.replace(/^(\d{4})-(\d{2})-(\d{2})$/, '$1年$2月$3日') : '日期');
function openCalendar(event) {
  try { event.target.showPicker?.(); } catch { /* Native keyboard selection remains available. */ }
}
</script>

<template>
  <label class="chinese-date" title="发布起始日期">
    <span :class="{ 'date-placeholder': !modelValue }" aria-hidden="true">{{ display }}</span>
    <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5"><rect x="3" y="5" width="18" height="16" rx="2"/><path d="M7 3v4m10-4v4M3 11h18M7 15h2m3 0h2m3 0h1"/></svg>
    <input type="date" lang="zh-CN" aria-label="发布起始日期" :value="modelValue || ''"
      @input="emit('update:modelValue', $event.target.value)" @click="openCalendar">
  </label>
</template>

<style scoped>
.chinese-date { position:relative; display:flex; align-items:center; justify-content:space-between; gap:8px; margin:0; padding:8px 10px; border:1px solid var(--line); border-radius:5px; background:white; color:var(--ink); font:inherit; cursor:pointer; }
.chinese-date svg { width:18px; height:18px; flex-shrink:0; }
.date-placeholder { color:#757575; }
.chinese-date input { position:absolute; inset:0; width:100%; height:100%; margin:0; opacity:0; cursor:pointer; }
.chinese-date:focus-within { outline:2px solid #91b596; outline-offset:1px; }
</style>
