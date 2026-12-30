<script setup>
import { computed, onMounted, ref, useId } from 'vue';

const props = defineProps({ inline: Boolean, result: String, subject: String, submit: Function, initialComment: { type: String, default: '' } });
const titleId=useId();
const emit = defineEmits(['cancel', 'complete']);
const dialog = ref(null), comment = ref(props.initialComment), busy = ref(false), error = ref('');
const rejecting = computed(() => props.result === 'REJECTED');
onMounted(() => { if(props.inline){dialog.value.scrollIntoView({block:'nearest'});dialog.value.querySelector('textarea')?.focus({preventScroll:true});}else dialog.value.showModal(); });
function cancel() { if (!busy.value) emit('cancel'); }
async function confirm() {
  if (busy.value) return;
  const value = comment.value.trim();
  if (rejecting.value && !value) { error.value = '请填写驳回原因'; return; }
  busy.value = true; error.value = '';
  try { await props.submit(value); emit('complete'); }
  catch (failure) { error.value = failure.message; }
  finally { busy.value = false; }
}
</script>

<template>
  <Teleport to="body" :disabled="inline">
    <component :is="inline ? 'section' : 'dialog'" ref="dialog" class="review-decision-dialog" :class="{'inline-review-decision':inline}" :aria-labelledby="titleId"
      @cancel.prevent="cancel" @keydown.stop>
      <form @submit.prevent="confirm" :aria-busy="busy">
        <header><h2 :id="titleId">{{ rejecting ? '审核驳回' : '审核通过' }}</h2>
          <button type="button" aria-label="关闭审核意见" :disabled="busy" @click="cancel">×</button></header>
        <p class="review-subject">{{ subject }}</p>
        <p v-if="initialComment" class="review-reference">已填入AI参考意见，请核实并编辑后提交。</p>
        <label>审核意见{{ rejecting ? '（必填）' : '（选填）' }}
          <textarea v-model="comment" :autofocus="!inline" :required="rejecting" :disabled="busy" maxlength="500" :rows="inline ? 2 : 4"
            :placeholder="rejecting ? '请填写驳回原因' : '可填写审核意见'" @input="error = ''"></textarea>
        </label>
        <p v-if="error" class="review-decision-error" role="alert">{{ error }}</p>
        <footer><button type="button" class="outline" :disabled="busy" @click="cancel">取消</button>
          <button type="submit" class="primary" :disabled="busy || (rejecting && !comment.trim())">
            {{ busy ? '提交中…' : rejecting ? '确认驳回' : '确认通过' }}
          </button></footer>
      </form>
    </component>
  </Teleport>
</template>

<style scoped>
.review-decision-dialog { width:min(480px,calc(100vw - 32px)); max-height:calc(100dvh - 32px); margin:auto; padding:24px; border:1px solid #d9e2d0; border-radius:4px; background:#fffefa; color:#294832; box-shadow:0 20px 60px #17311e33; overflow:auto; }
.review-decision-dialog::backdrop { background:#16372488; }
.review-decision-dialog.inline-review-decision { width:100%; max-height:none; box-sizing:border-box; margin:12px 0 0; padding:14px; border-radius:6px; background:#f1f6eb; box-shadow:none; overflow:visible; }
.inline-review-decision header { padding:0 0 10px; margin:0 0 10px; border-bottom:1px solid #d9e2d0; height:auto; background:transparent; }
.inline-review-decision h2 { font-size:16px; }
.inline-review-decision .review-subject { margin:0 0 10px; font-size:13px; }
.inline-review-decision textarea { box-sizing:border-box; font:inherit; min-height:64px; }
.inline-review-decision footer { margin:12px 0 0; padding:0; border:0; background:transparent; }
.inline-review-decision footer button { min-height:36px; padding:7px 14px; font-size:13px; }
header { display:flex; align-items:center; justify-content:space-between; gap:16px; }
h2 { margin:0; font-size:23px; }
header button { padding:0 8px; font-size:24px; border:0; background:transparent; }
.review-subject { margin:14px 0 20px; overflow-wrap:anywhere; }
.review-reference { color:#6b786a; font-size:13px; }
label { display:flex; flex-direction:column; gap:8px; margin:0; font-size:14px; }
textarea { width:100%; padding:10px; border:1px solid #cdd9c0; border-radius:3px; background:white; color:inherit; resize:vertical; }
footer { display:flex; justify-content:flex-end; gap:10px; margin-top:20px; }
footer button { border-radius:3px; }
.review-decision-error { color:#ac3c35; margin:10px 0 0; }
</style>
