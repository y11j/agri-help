<script setup>
import { computed, ref } from "vue";
const failedImage = ref(null);
const props = defineProps({ p: Object, page: String, statusName: Function, money: Function, crop: Function, listView: Boolean, masonry: Boolean, canChat: Boolean, dateTime: Function });
defineEmits(['detail', 'farmer', 'chat']);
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
      <div class="supply-row-meta"><span class="supply-badge">供给</span><span>{{ p.origin }}</span><span>余量 {{ p.quantity }} {{ p.unit }}</span></div>
      <p class="supply-description">{{ p.reason || '暂无供给说明' }}</p>
      <div class="supply-row-footer">
        <span v-if="p.created_at">{{ dateTime(p.created_at) }} 发布</span>
        <button v-if="p.owner_username" class="text-btn" @click="$emit('farmer', p.owner_id)">@{{ p.owner_username }}</button>
        <span v-if="p.recommendation_score > 0" class="recommendation-label">为你推荐</span>
      </div>
    </div>
    <div v-if="listView" class="supply-row-actions">
      <strong>¥ {{ money(p.price) }}<small> / {{ p.unit }}</small></strong>
      <button v-if="canChat" class="outline" @click="$emit('chat')">☏ 私聊</button>
      <button v-else class="outline" @click="$emit('detail', p)">查看详情</button>
    </div>
    <div v-else-if="masonry" class="masonry-card-body">
      <h3><button class="title-button" @click="$emit('detail', p)">{{ p.name }}</button></h3>
      <p class="masonry-origin" :title="p.origin">{{ p.origin }}</p>
      <div class="masonry-card-footer"><strong>¥{{ money(p.price) }}<small>/{{ p.unit }}</small></strong><span>余 {{ p.quantity }}{{ p.unit }}</span></div>
    </div>
    <div v-else class="card-body">
      <div class="origin"><span>⌖ {{ p.origin }}</span><span v-if="p.recommendation_score > 0" class="recommendation-label">为你推荐</span></div>
      <h3><button class="title-button" @click="$emit('detail', p)">{{ p.name }}</button></h3>
      <div class="supply">供应 {{ p.quantity }} {{ p.unit }}</div>
      <div class="card-bottom"><strong>¥{{ money(p.price) }}<small> / {{ p.unit }}</small></strong>
        <button class="outline small" @click="$emit('detail', p)">{{ page === 'review' ? '查看并审核' : '查看详情' }} ↗</button>
      </div>
      <div class="deadline">供应期 {{ p.supply_start }} 至 {{ p.supply_date }}</div>
      <button v-if="p.owner_username" class="text-btn product-publisher" @click="$emit('farmer',p.owner_id)">@{{ p.owner_username }}</button>
    </div>
  </article>
</template>
