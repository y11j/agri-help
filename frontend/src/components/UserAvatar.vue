<script>
const farmerAvatars = new Map();
</script>
<script setup>
import { ref, watch } from 'vue';
import { api } from '../api.js';
const props = defineProps({ src: String, farmerId: [Number,String] });
const failed = ref(false);
const farmerAvatar = ref('');
watch(() => props.src, () => failed.value = false);
watch(() => [props.src,props.farmerId], async ([src,id],_,onCleanup) => {
  farmerAvatar.value='';failed.value=false;
  if(src || !id)return;
  let current=true;onCleanup(()=>current=false);
  if(!farmerAvatars.has(id))farmerAvatars.set(id,api('/farmers/'+id).then(user=>user.avatar || '').catch(()=>{farmerAvatars.delete(id);return '';}));
  const avatar=await farmerAvatars.get(id);
  if(current)farmerAvatar.value=avatar;
},{immediate:true});
</script>

<template>
  <span class="user-avatar"><img :src="!failed && (src || farmerAvatar) ? (src || farmerAvatar) : '/demo/avatar.svg'" alt="" @error="failed = true"></span>
</template>

<style scoped>
.user-avatar { display:inline-flex; align-items:center; justify-content:center; width:36px; height:36px; overflow:hidden; border-radius:5px; flex-shrink:0; }
.user-avatar img { display:block; width:100%; height:100%; object-fit:cover; }
</style>
