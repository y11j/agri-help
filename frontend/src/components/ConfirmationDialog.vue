<script setup>
import { onMounted, onUnmounted, ref, useId } from 'vue';
import { confirmation, finishConfirmation } from '../confirmation.js';
const dialog = ref(null);
const titleId = useId(), descriptionId = useId();
onMounted(() => dialog.value.showModal());
onUnmounted(() => finishConfirmation(false));
</script>

<template>
  <Teleport to="body">
    <dialog ref="dialog" class="site-confirmation" :aria-labelledby="titleId" :aria-describedby="descriptionId"
      @cancel.prevent="finishConfirmation(false)" @keydown.esc.stop.prevent="finishConfirmation(false)"
      @click="$event.target === dialog && finishConfirmation(false)">
      <div class="site-confirmation-content">
        <div class="site-confirmation-heading"><h2 :id="titleId">操作确认</h2><button type="button" class="site-confirmation-close" aria-label="关闭确认弹窗" @click="finishConfirmation(false)">×</button></div>
        <p :id="descriptionId">{{ confirmation?.message }}</p>
        <div class="site-confirmation-actions">
          <button type="button" autofocus @click="finishConfirmation(false)">取消</button>
          <button type="button" class="primary" @click="finishConfirmation(true)">确认</button>
        </div>
      </div>
    </dialog>
  </Teleport>
</template>

<style scoped>
.site-confirmation { width:min(420px,calc(100vw - 32px)); max-height:calc(100dvh - 40px); box-sizing:border-box; padding:0; border:1px solid #d5dfd2; border-radius:8px; background:#fffefa; color:#20372b; box-shadow:0 16px 56px #16332338; }
.site-confirmation::backdrop { background:#14251e66; }
.site-confirmation-content { padding:24px; }
.site-confirmation-heading { display:flex; align-items:center; justify-content:space-between; gap:16px; }
.site-confirmation-heading h2 { margin:0; color:#234b36; font-size:20px; line-height:1.4; }
.site-confirmation-close { padding:0; border:0; background:transparent; color:#74836b; font-size:24px; line-height:1; }
.site-confirmation-content p { margin:20px 0 28px; font-size:15px; line-height:1.7; overflow-wrap:anywhere; white-space:pre-wrap; }
.site-confirmation-actions { display:flex; justify-content:flex-end; gap:10px; }
.site-confirmation-actions button { min-width:76px; border-radius:5px; font-size:14px; }
</style>
