<script setup>
import HomeIcon from './HomeIcon.vue';
import UserAvatar from './UserAvatar.vue';

defineProps({ demand:Object, dateTime:Function, busy:Boolean, expanded:Boolean });
defineEmits(['toggle', 'review']);
</script>

<template>
  <article class="audit-demand" :aria-label="demand.name+'审核信息'">
    <div class="audit-demand-visual" aria-hidden="true"><HomeIcon name="basket"/></div>
    <div class="audit-demand-copy">
      <div class="audit-demand-heading"><h3>{{ demand.name }}</h3><span class="status-pill" :data-state="demand.status">{{ {PENDING:'待审核',APPROVED:'采购中',REJECTED:'已驳回',CLOSED:'已关闭'}[demand.status] || demand.status }}</span></div>
      <p class="audit-demand-category">{{ demand.category_name }} · 需求 #{{ demand.id }}</p>
      <div class="audit-demand-buyer"><UserAvatar :src="demand.buyer_avatar"/><span>{{ demand.buyer_name }}</span></div>
      <p v-if="!expanded" class="audit-demand-description preserve">{{ demand.description }}</p>
      <time v-if="demand.created_at" class="audit-demand-date" :datetime="demand.created_at">提交于 {{ dateTime(demand.created_at) }}</time>
    </div>
    <div class="audit-demand-metrics">
      <strong>{{ demand.quantity }} <small>{{ demand.unit }}</small></strong>
      <span>收货 {{ demand.delivery_region || '未填写' }}</span>
      <span>截止 {{ demand.deadline }}</span>
    </div>
    <div class="audit-demand-actions">
      <button type="button" class="outline" :aria-expanded="expanded" :aria-controls="'review-demand-detail-'+demand.id" @click="$emit('toggle',demand.id)">{{ expanded ? '收起详情' : '查看详情' }}</button>
      <div v-if="demand.status==='PENDING'" class="demand-review-actions">
        <button type="button" class="primary" :disabled="busy" @click="$emit('review',demand,'APPROVED',$event)">审核通过</button>
        <button type="button" class="outline audit-demand-reject" :disabled="busy" @click="$emit('review',demand,'REJECTED',$event)">驳回</button>
      </div>
    </div>
    <div v-show="expanded" :id="'review-demand-detail-'+demand.id" class="audit-demand-detail">
      <dl>
        <div><dt>采购方账号</dt><dd>@{{ demand.username }}</dd></div>
        <div><dt>采购方电话</dt><dd>{{ demand.buyer_phone || '未填写' }}</dd></div>
        <div><dt>采购类别</dt><dd>{{ demand.category_name }}</dd></div>
        <div><dt>采购数量</dt><dd>{{ demand.quantity }} {{ demand.unit }}</dd></div>
        <div><dt>收货地区</dt><dd>{{ demand.delivery_region || '未填写' }}</dd></div>
        <div><dt>采购截止</dt><dd>{{ demand.deadline }}</dd></div>
        <div><dt>提交时间</dt><dd>{{ dateTime(demand.created_at) }}</dd></div>
        <div v-if="demand.updated_at"><dt>更新时间</dt><dd>{{ dateTime(demand.updated_at) }}</dd></div>
        <div v-if="demand.closed_at"><dt>关闭时间</dt><dd>{{ dateTime(demand.closed_at) }}</dd></div>
      </dl>
      <div class="audit-demand-detail-text"><strong>采购说明</strong><p class="preserve">{{ demand.description }}</p></div>
      <div v-if="demand.review_comment" class="audit-demand-detail-text"><strong>审核意见</strong><p class="preserve">{{ demand.review_comment }}</p></div>
    </div>
  </article>
</template>

<style scoped>
.audit-demand { display:grid; grid-template-columns:112px minmax(0,1fr) minmax(170px,.7fr) auto; gap:18px; align-items:center; padding:16px; border:1px solid #dce4d7; border-radius:3px; background:#fffefa; min-width:0; }
.audit-demand-visual { display:grid; place-items:center; width:112px; height:112px; background:#edf3e5; color:#5b7b4f; }
.audit-demand-visual :deep(svg) { width:44px; height:44px; }
.audit-demand-copy,.audit-demand-metrics { min-width:0; }
.audit-demand-heading { display:flex; align-items:center; flex-wrap:wrap; gap:8px; }
.audit-demand-heading h3 { margin:0; font-size:18px; line-height:1.5; color:#234b36; }
.audit-demand-category,.audit-demand-date { color:#7b8574; font-size:11px; }
.audit-demand-category { margin:4px 0 7px; }
.audit-demand-buyer { display:flex; align-items:center; gap:6px; margin-bottom:7px; color:#53664a; font-size:12px; }
.audit-demand-buyer :deep(.user-avatar) { width:22px; height:22px; }
.audit-demand-description { overflow:hidden; text-overflow:ellipsis; white-space:nowrap; margin:0 0 5px; font-size:12px; line-height:1.7; color:#596851; }
.audit-demand-metrics { display:flex; flex-direction:column; gap:5px; padding-left:16px; border-left:1px solid #e0e7d9; color:#65745e; font-size:12px; overflow-wrap:anywhere; }
.audit-demand-metrics strong { color:#234b36; font-size:20px; font-weight:600; font-variant-numeric:tabular-nums; }
.audit-demand-metrics small { font-size:12px; font-weight:400; }
.audit-demand-actions,.demand-review-actions { display:flex; flex-wrap:wrap; align-items:center; justify-content:flex-end; gap:8px; }
.audit-demand-actions { flex-direction:column; align-items:flex-end; }
.audit-demand-actions button { min-height:36px; padding:7px 12px; font-size:12px; white-space:nowrap; border-radius:3px; }
.audit-demand-reject { color:#914b3c; border-color:#ddc3b9; }
.audit-demand-detail { grid-column:1/-1; border-top:1px solid #e0e7d9; padding-top:14px; }
.audit-demand-detail dl { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:14px 22px; margin:0 0 14px; }
.audit-demand-detail dl > div { min-width:0; }
.audit-demand-detail dt { color:#78856f; font-size:11px; }
.audit-demand-detail dd { margin:4px 0 0; color:#35513a; font-size:13px; overflow-wrap:anywhere; }
.audit-demand-detail-text { padding-top:12px; border-top:1px solid #e8ede2; font-size:13px; color:#35513a; }
.audit-demand-detail-text + .audit-demand-detail-text { margin-top:12px; }
.audit-demand-detail-text strong { font-size:12px; }
.audit-demand-detail-text p { margin:7px 0 0; line-height:1.7; }
@media(max-width:1200px) { .audit-demand { grid-template-columns:96px minmax(0,1fr) minmax(140px,.7fr); gap:12px; }.audit-demand-visual { width:96px; height:96px; }.audit-demand-actions { grid-column:2/-1; flex-direction:row; } }
@media(max-width:650px) { .audit-demand { grid-template-columns:72px minmax(0,1fr); }.audit-demand-visual { width:72px; height:72px; align-self:start; }.audit-demand-visual :deep(svg) { width:32px; height:32px; }.audit-demand-heading h3 { font-size:16px; }.audit-demand-metrics { grid-column:1/-1; flex-direction:row; flex-wrap:wrap; align-items:baseline; gap:6px 14px; border:0; padding:0; }.audit-demand-actions { grid-column:1/-1; justify-content:flex-start; }.audit-demand-detail dl { grid-template-columns:repeat(2,minmax(0,1fr)); } }
</style>
