<script setup>
import { computed, ref } from "vue";
import ExpiryBadge from './ExpiryBadge.vue';
import UserAvatar from './UserAvatar.vue';
const failedImage = ref(null);
const props = defineProps({ p: Object, page: String, statusName: Function, money: Function, crop: Function, listView: Boolean, masonry: Boolean, canChat: Boolean, dateTime: Function, manageable:Boolean, busy:Boolean });
defineEmits(['detail', 'farmer', 'chat','edit','withdraw']);
const samplePhoto = computed(() => {
  const name = props.p.name;
  if (/橙|橘|柑/.test(name)) return 'citrus';
  if (/白菜|青菜/.test(name)) return 'greens';
  if (/米|稻谷/.test(name)) return 'rice';
  if (/红薯|蜜薯|甘薯|地瓜/.test(name)) return 'yam';
  return '';
});
</script>
<template>
  <article class="product-card" :class="{ 'supply-row': listView, 'masonry-card': masonry }">
    <button class="product-image" @click="$emit('detail', p)" :aria-label="'查看' + p.name" :class="'crop-' + p.category_id">
      <img v-if="p.image && failedImage !== p.image && !(page === 'market' && samplePhoto && p.image.startsWith('/demo/'))"
        :src="p.image" :alt="p.name" :loading="masonry ? 'lazy' : undefined" :decoding="masonry ? 'async' : undefined" @error="failedImage = p.image">
      <span v-else-if="page === 'market' && samplePhoto" class="sample-photo" :class="samplePhoto" aria-label="农产品示意照片" role="img"></span>
      <template v-else><span class="crop-icon">{{ crop(p.category_id) }}</span><span class="illustration-label">{{ p.category_name }} · 示意图</span></template>
      <span v-if="page !== 'market'" class="image-tag">{{ statusName(p.status, p.supply_date) }}</span>
    </button>
    <div v-if="listView" class="supply-row-main">
      <h3><button class="title-button" @click="$emit('detail', p)">{{ p.name }}</button></h3>
      <div class="supply-row-meta"><span>{{ p.origin }}</span><span>余量 {{ p.quantity }} {{ p.unit }}</span></div>
      <div class="product-supply-period"><span>供应 {{ p.supply_start }} 至 {{ p.supply_date }}</span><ExpiryBadge :end="p.supply_date" :start="p.supply_start" :status="p.status"/></div>
      <p class="supply-description">{{ p.reason || '暂无供给说明' }}</p>
      <p v-if="manageable && p.status==='REJECTED'" class="product-review-feedback"><strong>审核未通过：</strong>{{ p.latest_review_comment || '请打开详情查看审核意见' }}</p>
      <p v-if="manageable && Number(p.active_applications)>0" class="product-management-hint">有 {{ p.active_applications }} 条进行中的对接申请，请先处理后再修改或撤回。</p>
      <div class="supply-row-footer">
        <span v-if="p.created_at">{{ dateTime(p.created_at) }} 发布</span>
        <button v-if="p.owner_username" class="text-btn" @click="$emit('farmer', p.owner_id)">@{{ p.owner_username }}</button>
        <span v-if="p.recommendation_reason" class="recommendation-label">{{ p.recommendation_reason }}</span>
      </div>
    </div>
    <div v-if="listView" class="supply-row-actions">
      <strong>¥ {{ money(p.price) }}<small> / {{ p.unit }}</small></strong>
      <button v-if="canChat" class="outline" @click="$emit('chat')">☏ 私聊</button>
      <button v-else class="outline" @click="$emit('detail', p)">查看详情</button>
      <template v-if="manageable && p.status!=='SOLD'">
        <button type="button" class="outline" :disabled="busy || Number(p.active_applications)>0" @click="$emit('edit',p)">{{ p.status==='REJECTED' ? '修改后重提' : p.status==='WITHDRAWN' ? '修改并重新发布' : '修改登记' }}</button>
        <button v-if="p.status!=='WITHDRAWN'" type="button" class="text-btn" :disabled="busy || Number(p.active_applications)>0" @click="$emit('withdraw',p)">撤回登记</button>
      </template>
    </div>
    <div v-else-if="masonry" class="masonry-card-body">
      <h3><button class="title-button" @click="$emit('detail', p)">{{ p.name }}</button></h3>
      <p class="masonry-origin" :title="p.origin">{{ p.origin }}</p>
      <ExpiryBadge :end="p.supply_date" :start="p.supply_start" :status="p.status"/>
      <div class="masonry-card-footer"><strong>¥{{ money(p.price) }}<small>/{{ p.unit }}</small></strong><span>余 {{ p.quantity }}{{ p.unit }}</span></div>
      <button v-if="p.owner_name || p.owner_username" type="button" class="text-btn identity-publisher" @click="$emit('farmer',p.owner_id)"><UserAvatar :src="p.owner_avatar" :farmer-id="p.owner_id"/><span class="publisher-name">{{ p.owner_name || p.owner_username }}</span></button>
    </div>
    <div v-else class="card-body">
      <div class="origin"><span>⌖ {{ p.origin }}</span><span v-if="p.recommendation_reason" class="recommendation-label">{{ p.recommendation_reason }}</span></div>
      <h3><button class="title-button" @click="$emit('detail', p)">{{ p.name }}</button></h3>
      <div class="supply">供应 {{ p.quantity }} {{ p.unit }}</div>
      <div class="card-bottom"><strong>¥{{ money(p.price) }}<small> / {{ p.unit }}</small></strong>
        <button class="outline small" @click="$emit('detail', p)">{{ page === 'review' ? '查看并审核' : '查看详情' }} ↗</button>
      </div>
      <div class="deadline">供应期 {{ p.supply_start }} 至 {{ p.supply_date }}</div>
      <ExpiryBadge :end="p.supply_date" :start="p.supply_start" :status="p.status"/>
      <button v-if="p.owner_name || p.owner_username" class="text-btn product-publisher" @click="$emit('farmer',p.owner_id)"><UserAvatar :src="p.owner_avatar" :farmer-id="p.owner_id"/><span>{{ p.owner_name || p.owner_username }}</span></button>
    </div>
  </article>
</template>
<style scoped>
.identity-publisher :deep(.user-avatar) { width:24px; height:24px; }
.product-publisher { display:flex; align-items:center; gap:7px; max-width:100%; text-align:left; }
.product-publisher :deep(.user-avatar) { width:24px; height:24px; }
.product-publisher > span { min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.publisher-name { min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.product-supply-period { display:flex; align-items:center; flex-wrap:wrap; gap:8px; font-size:11px; color:var(--muted); margin:7px 0; }
.product-review-feedback { margin:8px 0; padding:8px 10px; background:#fff2e7; color:#875b36; font-size:12px; line-height:1.7; border-radius:4px; overflow-wrap:anywhere; }
.product-management-hint { font-size:11px; color:#8a7250; line-height:1.7; margin:5px 0; }
</style>
