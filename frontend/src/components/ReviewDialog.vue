<script setup>
import { computed, onMounted, onUnmounted, ref, useId } from 'vue';

const props = defineProps({ result: String, subject: String, submit: Function, anchor:Object, title:String, confirmLabel:String, placeholder:String, commentLabel:{type:String,default:'审核意见'}, placement:{type:String,default:'below'}, initialComment: { type: String, default: '' } });
const titleId=useId();
const emit = defineEmits(['cancel', 'complete']);
const dialog = ref(null), comment = ref(props.initialComment), busy = ref(false), error = ref('');
const rejecting = computed(() => props.result === 'REJECTED');
let resizeObserver;
function positionPanel() {
  if(!props.anchor?.isConnected || !dialog.value)return;
  const panel=dialog.value, anchor=props.anchor.getBoundingClientRect(), padding=12;
  const width=Math.min(anchor.width,document.documentElement.clientWidth-padding*2);
  panel.style.width=width+'px';
  const bounds=panel.getBoundingClientRect();
  const left=Math.max(padding,Math.min(anchor.left,document.documentElement.clientWidth-width-padding));
  let top=anchor.top>=bounds.height+padding+8 ? anchor.top-bounds.height-8 : anchor.bottom+8;
  if(top+bounds.height>window.innerHeight-padding && anchor.top>=bounds.height+padding+8)top=anchor.top-bounds.height-8;
  top=Math.max(padding,Math.min(top,window.innerHeight-bounds.height-padding));
  panel.style.left=left+'px';panel.style.top=top+'px';
}
onMounted(() => {
  dialog.value.showModal();
  if(props.anchor){
    positionPanel();dialog.value.querySelector('textarea')?.focus({preventScroll:true});
    resizeObserver=new ResizeObserver(positionPanel);resizeObserver.observe(dialog.value);resizeObserver.observe(props.anchor);
    window.addEventListener('scroll',positionPanel,true);window.addEventListener('resize',positionPanel);
  }
});
onUnmounted(()=>{resizeObserver?.disconnect();window.removeEventListener('scroll',positionPanel,true);window.removeEventListener('resize',positionPanel);});
function outside(event) {
  if(!props.anchor || event.target!==dialog.value)return;
  const box=dialog.value.getBoundingClientRect();
  if(event.clientX<box.left || event.clientX>box.right || event.clientY<box.top || event.clientY>box.bottom)cancel();
}
function cancel() { if (!busy.value) emit('cancel'); }
async function confirm() {
  if (busy.value) return;
  const value = comment.value.trim();
  if (rejecting.value && !value) { error.value = props.placeholder || '请填写驳回原因'; return; }
  busy.value = true; error.value = '';
  try { await props.submit(value); emit('complete'); }
  catch (failure) { error.value = failure.message; }
  finally { busy.value = false; }
}
</script>

<template>
  <Teleport to="body">
    <dialog ref="dialog" class="review-decision-dialog" :class="{'anchored-review':anchor,'rejecting-review':rejecting}" :aria-labelledby="anchor ? undefined : titleId" :aria-label="anchor ? (rejecting ? '填写驳回意见' : '填写通过意见') : undefined"
      @cancel.prevent="cancel" @keydown.stop @click="outside">
      <form @submit.prevent="confirm" :aria-busy="busy">
        <header v-if="!anchor"><h2 :id="titleId">{{ title || (rejecting ? '审核驳回' : '审核通过') }}</h2>
          <button type="button" :aria-label="'关闭'+commentLabel" :disabled="busy" @click="cancel">×</button></header>
        <p v-if="!anchor" class="review-subject">{{ subject }}</p>
        <p v-if="initialComment && !anchor" class="review-reference">已填入AI参考意见，请核实并编辑后提交。</p>
        <label><span><span v-if="rejecting && anchor" class="required-mark" aria-hidden="true">* </span>{{ commentLabel }}<template v-if="!anchor">{{ rejecting ? '（必填）' : '（选填）' }}</template></span>
          <textarea v-model="comment" :autofocus="!anchor" :required="rejecting" :disabled="busy" maxlength="500" :rows="anchor ? 2 : 3"
            :placeholder="placeholder || (rejecting ? '请输入驳回原因' : '请输入审核意见（选填）')" @input="error = ''"></textarea>
        </label>
        <p v-if="error" class="review-decision-error" role="alert">{{ error }}</p>
        <footer><button type="button" class="outline" :disabled="busy" @click="cancel">取消</button>
          <button type="submit" class="primary" :disabled="busy || (rejecting && !comment.trim())">
            {{ busy ? '提交中…' : confirmLabel || (anchor ? (rejecting ? '驳回' : '通过') : (rejecting ? '确认驳回' : '确认通过')) }}
          </button></footer>
      </form>
    </dialog>
  </Teleport>
</template>

<style scoped>
.review-decision-dialog { box-sizing:border-box; width:min(440px,calc(100vw - 32px)); max-height:calc(100dvh - 32px); margin:auto; padding:20px; border:1px solid #d9e2d0; border-radius:10px; background:#fffefa; color:#294832; box-shadow:0 16px 50px #17311e26; overflow:auto; }
.review-decision-dialog::backdrop { background:#16372455; }
.review-decision-dialog.anchored-review { position:fixed; inset:auto; margin:0; padding:20px; border-radius:5px; background:white; box-shadow:0 4px 18px #234b3620; }
.anchored-review::backdrop { background:transparent; }
.review-decision-dialog.anchored-review header { padding-bottom:10px; margin-bottom:10px; border-bottom:1px solid #d9e2d0; }
.review-decision-dialog.anchored-review h2 { font-size:16px; }
.anchored-review .review-subject { margin:0 0 10px; padding:0; background:transparent; }
.review-decision-dialog.anchored-review textarea { min-height:86px; border-color:#d8e0d6; }
.review-decision-dialog.anchored-review footer { margin-top:12px; justify-content:flex-start; }
.anchored-review footer .primary { order:-1; }
.anchored-review.rejecting-review footer .primary { background:#c85650; border-color:#c85650; color:white; }
.required-mark { color:#c85650; }
.review-decision-dialog header { display:flex; align-items:center; justify-content:space-between; gap:16px; height:auto; padding:0; margin:0; border:0; background:transparent; }
.review-decision-dialog h2 { margin:0; font-size:18px; line-height:1.5; color:#234b36; }
.review-decision-dialog header button { display:grid; place-items:center; flex-shrink:0; width:28px; height:28px; padding:0; font-size:22px; border:0; background:transparent; color:#78856f; }
.review-subject { margin:12px 0 16px; padding:9px 12px; border-radius:5px; background:#edf3e5; font-size:13px; overflow-wrap:anywhere; }
.review-reference { color:#6b786a; font-size:13px; }
label { display:flex; flex-direction:column; gap:8px; margin:0; font-size:14px; }
.review-decision-dialog textarea { box-sizing:border-box; width:100%; min-height:82px; max-height:220px; padding:10px; border:1px solid #cdd9c0; border-radius:5px; background:white; font:inherit; color:inherit; resize:vertical; }
.review-decision-dialog footer { display:flex; justify-content:flex-end; gap:10px; margin:16px 0 0; padding:0; border:0; background:transparent; }
.review-decision-dialog footer button { min-height:36px; padding:7px 16px; border-radius:5px; font-size:13px; white-space:nowrap; }
.review-decision-error { color:#ac3c35; margin:10px 0 0; }
</style>
