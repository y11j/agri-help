<script setup>
import { onMounted, onUnmounted, ref } from 'vue';
import { api } from '../api.js';
import InfoTip from './InfoTip.vue';
const props=defineProps({kind:String});
const emit=defineEmits(['changed']);
const status=ref(null),error=ref(''),busy=ref(false),message=ref('');
const labels={QUEUED:'等待AI审核',PROCESSING:'AI审核中',APPROVED:'AI已通过',REJECTED:'AI已驳回',HUMAN:'人工复查',STALE:'已失效'};
let timer,previous=new Map(),disposed=false,fetching=false;
async function refresh(){
  if(fetching)return;fetching=true;
  try{
    const data=await api('/admin/ai-reviews?kind='+props.kind);
    if(disposed)return;
    const completed=data.items.some(item=>['APPROVED','REJECTED'].includes(item.state)&&previous.has(item.id)&&previous.get(item.id)!==item.state);
    previous=new Map(data.items.map(item=>[item.id,item.state]));status.value=data;error.value='';
    if(completed)emit('changed');
  }catch(failure){if(!disposed)error.value=failure.message;}
  finally{fetching=false;}
}
async function queue(){
  if(busy.value)return;busy.value=true;message.value='';error.value='';
  try{const result=await api('/admin/ai-reviews/queue?kind='+props.kind,'POST');message.value=result.count?'已加入 '+result.count+' 条审核任务':'暂无可加入的待审核内容';await refresh();}
  catch(failure){error.value=failure.message;}finally{busy.value=false;}
}
defineExpose({refresh});
onMounted(()=>{refresh();timer=setInterval(()=>{if(!document.hidden)refresh();},8000);});
onUnmounted(()=>{disposed=true;clearInterval(timer);});
</script>

<template>
  <div class="ai-review-panel">
    <div class="ai-review-heading">
      <strong>AI审核</strong>
      <span>{{ !status?'读取中…':status.ready?'DeepSeek · 已启用':!status.configured?'未配置Key':'未启用' }}</span>
      <InfoTip label="AI审核规则" text="明确合格且置信度达标才自动通过；疑似违规、不确定、图片无法确认或接口异常均转人工。AI结果只适用于对应版本，人工审核优先。"/>
      <button class="outline small" :disabled="busy || !status?.ready" @click="queue">{{ busy?'加入中…':'AI审核待审内容' }}</button>
    </div>
    <p v-if="error" class="ai-error" role="alert">{{ error }} <button type="button" class="text-btn" @click="refresh">重试</button></p>
    <p v-if="message" role="status">{{ message }}</p>
    <details v-if="status?.items.length">
      <summary>审核记录 <span>{{ status.items.filter(item=>item.state==='HUMAN' && item.target_status==='PENDING').length }} 条待人工复查</span></summary>
      <div class="ai-review-records">
        <article v-for="item in status.items" :key="item.id">
          <div><strong>{{ item.name }}</strong><small>#{{ item.target_id }}</small>
            <span class="ai-state">{{ item.target_status!=='PENDING' && ['HUMAN','QUEUED','PROCESSING'].includes(item.state)?'已由人工处理':labels[item.state] }}</span></div>
          <p v-if="item.reason">{{ item.reason }}</p>
          <small v-if="item.confidence!==null">AI置信度 {{ Math.round(Number(item.confidence)*100) }}% · {{ item.model }}</small>
        </article>
      </div>
    </details>
  </div>
</template>

<style scoped>
.ai-review-panel { margin:0 0 18px; padding:12px 0; border-bottom:1px solid #dce5da; color:#34543d; font-size:13px; }
.ai-review-heading { display:flex; flex-wrap:wrap; align-items:center; gap:10px; }
.ai-review-heading>button { margin-left:auto; }
.ai-review-panel p { margin:8px 0 0; }
.ai-review-panel details { margin-top:10px; }
.ai-review-panel summary { cursor:pointer; }
.ai-review-panel summary>span { margin-left:12px; color:#7a6a3f; }
.ai-review-records { max-height:320px; overflow:auto; margin-top:8px; }
.ai-review-records article { padding:10px 4px; border-top:1px solid #e5ebdf; }
.ai-review-records article>div { display:flex; align-items:center; flex-wrap:wrap; gap:10px; }
.ai-state { margin-left:auto; }
.ai-review-records small { color:#78846e; }
.ai-error { color:#a43f36; }
</style>
