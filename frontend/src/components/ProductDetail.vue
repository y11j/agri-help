<script setup>
import { computed, ref, watch } from 'vue';
import UserAvatar from './UserAvatar.vue';
import ExpiryBadge from './ExpiryBadge.vue';
import InfoTip from './InfoTip.vue';
const props=defineProps({detail:Object,user:Object,today:String,money:Function,statusName:Function});
defineEmits(['farmer']);
const imageFailed=ref(false),phoneVisible=ref(false);
watch(()=>props.detail.image,()=>imageFailed.value=false);
const phone=computed(()=>{
  const value=String(props.detail.phone || '');
  return phoneVisible.value || value.length<7 ? value : value.slice(0,3)+'****'+value.slice(-4);
});
</script>

<template>
  <div class="product-detail-a">
    <div class="product-detail-grid">
      <div class="product-detail-visual">
        <img v-if="detail.image && !imageFailed" :src="detail.image" :alt="detail.name" @error="imageFailed=true">
        <div v-else class="product-detail-no-image">暂无产品图片</div>
      </div>
      <div class="product-detail-summary">
        <div class="product-detail-heading"><h2>{{ detail.name }}</h2><span class="status-pill" :data-state="detail.status">{{ statusName(detail.status,detail.supply_date) }}</span></div>
        <p class="product-detail-meta">{{ detail.origin }} <span>·</span> {{ detail.category_name }} <span>｜</span> 商品 #{{ detail.id }}</p>
        <div class="product-detail-price"><strong>¥{{ money(detail.price) }}</strong><span>/ {{ detail.unit }}</span></div>
        <dl class="product-detail-stock">
          <div><dt>当前库存</dt><dd>{{ detail.quantity }}<small>{{ detail.unit }}</small></dd></div>
          <div><dt>可采购数量</dt><dd>{{ detail.available_quantity ?? detail.quantity }}<small>{{ detail.unit }}</small></dd></div>
          <InfoTip label="库存数量说明" text="当前库存包含进行中订单已预留的数量；可采购数量已扣除这些预留。没有预留时，两者相同。"/>
        </dl>
        <div class="product-detail-period"><span>供应时间</span><div><time>{{ detail.supply_start }}</time> — <time>{{ detail.supply_date }}</time><ExpiryBadge :end="detail.supply_date" :start="detail.supply_start" :status="detail.status" :today="today"/></div></div>
        <div class="product-detail-description"><h3>产品说明</h3><p class="preserve">{{ detail.reason }}</p></div>
        <div class="product-detail-farmer">
          <button type="button" class="product-detail-farmer-link" @click="$emit('farmer',detail.owner_id)"><UserAvatar :src="detail.owner_avatar"/><span>{{ detail.owner_name }}</span></button>
          <div class="product-detail-phone"><span>{{ phone }}</span><button v-if="detail.phone" type="button" class="text-btn" :aria-expanded="phoneVisible" @click="phoneVisible=!phoneVisible">{{ phoneVisible ? '收起电话' : '查看电话' }}</button></div>
        </div>
        <details v-if="detail.reviews?.length" class="product-detail-reviews"><summary>审核记录（{{ detail.reviews.length }}）</summary>
          <div v-for="(review,index) in detail.reviews" :key="review.id ?? index"><strong>{{ statusName(review.result) }}</strong><span>{{ review.admin_name }}</span><p>{{ review.comment || '无补充意见' }}</p><time>{{ String(review.created_at || '').replace('T',' ').slice(0,19) }}</time></div>
        </details>
      </div>
    </div>
    <footer class="product-detail-footer"><div class="product-detail-favorite"><slot name="favorite"/></div><div class="product-detail-operations"><slot/></div></footer>
  </div>
</template>

<style>
.modal-mask .modal.product-detail-modal { position:relative; width:min(1080px,100%); max-width:1080px; padding:30px; background:#fffefa; }
.modal-mask .product-detail-modal .modal-header { position:absolute; top:12px; right:12px; margin:0; padding:0; border:0; z-index:1; }
.product-detail-grid { display:grid; grid-template-columns:minmax(0,.85fr) minmax(0,1.15fr); gap:30px; align-items:start; }
.product-detail-visual { padding-top:12px; }
.product-detail-visual > img,.product-detail-no-image { display:block; width:100%; aspect-ratio:1/1; object-fit:cover; border-radius:5px; background:#f0f3e9; }
.product-detail-no-image { display:grid; place-items:center; color:#87947b; }
.product-detail-summary { min-width:0; padding-top:8px; }
.product-detail-heading { display:flex; flex-wrap:wrap; align-items:center; gap:10px 14px; padding-right:24px; }
.product-detail-heading h2 { color:#234b36; font-size:28px; line-height:1.4; margin:0; }
.product-detail-meta { color:#7b8574; font-size:12px; margin:10px 0 15px; line-height:1.8; }
.product-detail-meta > span { padding:0 5px; color:#c2cabb; }
.product-detail-price { display:flex; align-items:baseline; gap:8px; color:#234b36; margin:0 0 18px; }
.product-detail-price strong { font-size:38px; line-height:1.2; font-weight:700; font-variant-numeric:tabular-nums; }
.product-detail-price > span { font-size:15px; color:#6a7b60; }
.product-detail-stock { display:flex; flex-wrap:wrap; align-items:center; gap:6px 16px; padding:0; margin:0 0 12px; }
.product-detail-stock > div { display:flex; flex-wrap:wrap; align-items:baseline; gap:4px 6px; }
.product-detail-stock dt { color:#65765b; font-size:12px; }
.product-detail-stock dd { margin:0; font-size:14px; font-weight:600; color:#315c35; overflow-wrap:anywhere; }
.product-detail-stock small { margin-left:5px; font-size:12px; font-weight:400; }
.product-detail-period { display:flex; align-items:baseline; gap:18px; font-size:12px; line-height:1.9; padding-bottom:14px; border-bottom:1px solid var(--line); }
.product-detail-period > span { flex-shrink:0; color:#78856d; }
.product-detail-period > div { display:flex; flex-wrap:wrap; align-items:center; gap:4px 7px; }
.product-detail-description { padding:14px 0; border-bottom:1px solid var(--line); }
.product-detail-description h3 { font-size:12px; color:#78856d; font-weight:400; margin:0 0 7px; }
.product-detail-description p { font-size:13px; line-height:1.9; margin:0; color:#455840; }
.product-detail-farmer { display:flex; flex-wrap:wrap; align-items:center; justify-content:space-between; gap:8px 14px; padding-top:16px; }
.product-detail-farmer-link { display:flex; align-items:center; gap:10px; min-width:0; padding:0; background:transparent; border:0; color:#315136; font-size:14px; text-align:left; }
.product-detail-farmer-link span { overflow-wrap:anywhere; }
.product-detail-phone { display:flex; flex-wrap:wrap; align-items:center; gap:8px; font-size:12px; }
.product-detail-phone button { padding:0; border:0; font-size:12px; text-decoration:underline; }
.product-detail-reviews { margin-top:15px; font-size:12px; color:#6c7b62; }
.product-detail-reviews summary { cursor:pointer; }
.product-detail-reviews > div { padding:10px 0; border-bottom:1px solid var(--line); }
.product-detail-reviews strong { margin-right:10px; }
.product-detail-reviews p { margin:4px 0; white-space:pre-wrap; overflow-wrap:anywhere; }
.product-detail-footer { display:flex; align-items:center; justify-content:space-between; gap:12px; border-top:1px solid var(--line); margin-top:24px; padding-top:18px; }
.product-detail-operations { display:flex; justify-content:flex-end; flex-wrap:wrap; gap:10px; }
.product-detail-footer button { font-size:13px; padding:9px 17px; }
@media(max-width:760px) {
 .modal-mask .modal.product-detail-modal { padding:22px 18px; }
 .product-detail-grid { grid-template-columns:minmax(0,1fr); gap:18px; }
 .product-detail-visual { padding:12px 15px 0; }
 .product-detail-visual > img,.product-detail-no-image { max-height:280px; aspect-ratio:4/3; }
 .product-detail-heading h2 { font-size:23px; }
 .product-detail-price strong { font-size:32px; }
 .product-detail-footer { flex-wrap:wrap; gap:12px; }
 .product-detail-operations { flex:1; }
 .product-detail-footer button { padding:8px 12px; }
}
</style>
