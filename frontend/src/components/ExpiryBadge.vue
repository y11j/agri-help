<script setup>
import { computed, inject } from 'vue';
import { expiryNotice } from '../deadlines.js';
const props=defineProps({end:String,start:String,status:String,kind:{type:String,default:'supply'},today:String});
const currentDate=inject('currentDate',()=>undefined);
const notice=computed(()=>expiryNotice(props.end,{start:props.start,status:props.status,kind:props.kind,today:props.today || currentDate()}));
</script>
<template><span v-if="notice" class="expiry-badge" :class="notice.tone">{{ notice.text }}</span></template>
<style scoped>
.expiry-badge { display:inline-block; max-width:100%; font-size:11px; line-height:1.6; padding:3px 8px; border-radius:4px; overflow-wrap:anywhere; }
.urgent { color:#96591d; background:#fff1d9; }
.expired { color:#7c7770; background:#eeeae4; }
.upcoming { color:#547048; background:#edf3e5; }
</style>
