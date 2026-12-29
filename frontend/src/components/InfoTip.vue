<script setup>
import { nextTick, onMounted, onUnmounted, ref, useId } from 'vue';
defineProps({ text:String, label:{type:String,default:'补充说明'} });
const id=useId(), trigger=ref(null), tip=ref(null), open=ref(false), position=ref({});
let timer;
function hide(){ clearTimeout(timer); open.value=false; }
function keepOpen(){ clearTimeout(timer); }
async function show(){
  clearTimeout(timer); open.value=true;
  position.value={width:Math.min(280,document.documentElement.clientWidth-24)+'px'};
  await nextTick();
  if(!trigger.value||!tip.value)return;
  const box=trigger.value.getBoundingClientRect(), bounds=tip.value.getBoundingClientRect();
  const left=Math.max(12,Math.min(box.left,document.documentElement.clientWidth-bounds.width-12));
  const top=box.bottom+bounds.height+10<window.innerHeight?box.bottom+8:Math.max(12,box.top-bounds.height-8);
  position.value={...position.value,left:left+'px',top:top+'px'};
}
function leave(){ if(document.activeElement!==trigger.value)timer=setTimeout(hide,120); }
function outside(event){ if(!trigger.value?.contains(event.target)&&!tip.value?.contains(event.target))hide(); }
onMounted(()=>{document.addEventListener('pointerdown',outside);window.addEventListener('scroll',hide,true);window.addEventListener('resize',hide);});
onUnmounted(()=>{hide();document.removeEventListener('pointerdown',outside);window.removeEventListener('scroll',hide,true);window.removeEventListener('resize',hide);});
</script>
<template>
  <button ref="trigger" type="button" class="info-tip-trigger" :aria-label="label" :aria-describedby="open?id:undefined"
    @mouseenter="show" @mouseleave="leave" @focus="show" @blur="hide" @click.prevent.stop="show" @keydown.esc.prevent.stop="hide">
    <svg aria-hidden="true" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.5"><circle cx="10" cy="10" r="7.5"/><path d="M10 9v5M10 5.8v1.4"/></svg>
  </button>
  <Teleport to="body"><span v-if="open" :id="id" ref="tip" role="tooltip" class="info-tip-content" :style="position"
    @mouseenter="keepOpen" @mouseleave="leave">{{ text }}</span></Teleport>
</template>
<style>
button.info-tip-trigger { display:inline-flex; align-items:center; justify-content:center; vertical-align:middle; flex:0 0 auto; width:28px; height:28px; padding:4px; margin:0 2px; border:0; border-radius:3px; background:transparent; color:#687967; cursor:help; }
button.info-tip-trigger:hover,button.info-tip-trigger:focus-visible { background:#e9efe5; color:#234b36; }
.info-tip-trigger svg { width:18px; height:18px; }
.info-tip-content { position:fixed; z-index:200; max-width:min(280px,calc(100vw - 24px)); padding:10px 12px; border:1px solid #dce5d6; border-radius:4px; background:#fffefa; color:#38533b; box-shadow:0 4px 16px #20372b1a; font:400 13px/1.65 'Microsoft YaHei','PingFang SC',sans-serif; overflow-wrap:anywhere; }
</style>
