<script setup>
import { ref } from 'vue';
import UserAvatar from './UserAvatar.vue';
const props=defineProps({product:Object,money:Function,dateTime:Function,statusName:Function,busy:Boolean});
defineEmits(['detail','farmer','review']);
const imageFailed=ref(false);
</script>

<template>
  <article class="audit-product" :aria-label="product.name+'审核信息'">
    <button type="button" class="audit-image" :aria-label="'查看'+product.name+'详情'" @click="$emit('detail',product)">
      <img v-if="product.image && !imageFailed" :src="product.image" :alt="product.name" loading="lazy" @error="imageFailed=true">
      <span v-else>暂无图片</span>
    </button>
    <div class="audit-copy">
      <div class="audit-heading"><h3>{{ product.name }}</h3><span class="status-pill" :data-state="product.status">{{ statusName(product.status,product.supply_date) }}</span></div>
      <button type="button" class="audit-farmer" @click="$emit('farmer',product.owner_id)"><UserAvatar :src="product.owner_avatar" :farmer-id="product.owner_id"/><span>{{ product.owner_name || product.owner_username }}</span></button>
      <p class="audit-description" :title="product.reason">{{ product.reason || '暂无产品说明' }}</p>
      <time v-if="product.created_at" class="audit-submitted" :datetime="product.created_at">提交于 {{ dateTime(product.created_at) }}</time>
    </div>
    <div class="audit-metrics">
      <strong class="audit-price">¥{{ money(product.price) }}<small>/{{ product.unit }}</small></strong>
      <span>{{ product.origin }}</span>
      <span>余量 {{ product.quantity }} {{ product.unit }}</span>
      <span class="audit-period">供应 {{ product.supply_start }} 至 {{ product.supply_date }}</span>
    </div>
    <div class="audit-actions">
      <button type="button" class="outline" @click="$emit('detail',product)">查看详情</button>
      <template v-if="product.status==='PENDING'">
        <button type="button" class="primary" :disabled="busy" @click="$emit('review','APPROVED',product,$event.currentTarget)">审核通过</button>
        <button type="button" class="outline audit-reject" :disabled="busy" @click="$emit('review','REJECTED',product,$event.currentTarget)">驳回</button>
      </template>
    </div>
  </article>
</template>

<style scoped>
.audit-product { display:grid; grid-template-columns:112px minmax(0,1fr) minmax(170px,.7fr) auto; gap:18px; align-items:center; min-width:0; }
.audit-image { display:grid; place-items:center; width:112px; height:112px; padding:0; border:0; border-radius:6px; background:#edf3e5; overflow:hidden; color:#87947c; font-size:12px; }
.audit-image img { display:block; width:100%; height:100%; object-fit:cover; }
.audit-copy,.audit-metrics { min-width:0; }
.audit-heading { display:flex; align-items:center; flex-wrap:wrap; gap:8px; }
.audit-heading h3 { margin:0; font-size:18px; line-height:1.5; color:#234b36; }
.audit-farmer { display:flex; align-items:center; gap:6px; max-width:100%; margin:6px 0; padding:0; border:0; background:transparent; color:#53664a; text-align:left; font-size:12px; }
.audit-farmer :deep(.user-avatar) { width:22px; height:22px; }
.audit-farmer > span { overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.audit-description { display:-webkit-box; -webkit-box-orient:vertical; -webkit-line-clamp:2; overflow:hidden; margin:0 0 5px; font-size:12px; line-height:1.7; color:#596851; overflow-wrap:anywhere; }
.audit-submitted { font-size:11px; color:#87917e; }
.audit-metrics { display:flex; flex-direction:column; gap:5px; padding-left:16px; border-left:1px solid #e0e7d9; color:#65745e; font-size:12px; overflow-wrap:anywhere; }
.audit-price { color:#234b36; font:600 20px/1.4 Inter,system-ui,-apple-system,'Segoe UI','Microsoft YaHei',sans-serif; font-variant-numeric:tabular-nums; }
.audit-price small { margin-left:3px; font-size:12px; font-weight:400; }
.audit-period { font-size:11px; }
.audit-actions { display:flex; flex-wrap:wrap; align-items:center; justify-content:flex-end; gap:8px; }
.audit-actions > button { height:36px; padding:7px 12px; font-size:12px; white-space:nowrap; border-radius:5px; }
.audit-reject { color:#914b3c; border-color:#ddc3b9; }
@media(max-width:1200px) {
 .audit-product { grid-template-columns:96px minmax(0,1fr) minmax(140px,.7fr); gap:12px; }
 .audit-image { width:96px; height:96px; }
 .audit-actions { grid-column:2 / -1; }
}
@media(max-width:650px) {
 .audit-product { grid-template-columns:80px minmax(0,1fr); }
 .audit-image { width:80px; height:80px; align-self:start; }
 .audit-heading h3 { font-size:16px; }
 .audit-metrics { grid-column:1 / -1; flex-direction:row; flex-wrap:wrap; align-items:baseline; gap:6px 14px; border:0; padding:0; }
 .audit-period { flex-basis:100%; }
 .audit-actions { grid-column:1 / -1; justify-content:flex-end; }
}
</style>
