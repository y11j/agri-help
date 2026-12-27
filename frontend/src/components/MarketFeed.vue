<script setup>
import { onMounted, onUnmounted, ref, watch } from 'vue';
import ProductCard from './ProductCard.vue';

const props = defineProps({ products:Array, total:Number, hasMore:Boolean, loading:Boolean, error:String,
  statusName:Function, money:Function, crop:Function, dateTime:Function });
const emit = defineEmits(['detail','farmer','more']);
const sentinel = ref(null);
let observer;
let visible = false;
function requestMore() { if (props.hasMore && !props.loading && !props.error) emit('more'); }
onMounted(() => {
  if (!('IntersectionObserver' in window)) return;
  observer = new IntersectionObserver(entries => {
    visible = entries[0].isIntersecting;
    if (visible) requestMore();
  }, { rootMargin:'240px' });
  observer.observe(sentinel.value);
});
watch(() => [props.loading, props.hasMore, props.error], () => { if (visible) requestMore(); }, { flush:'post' });
onUnmounted(() => observer?.disconnect());
</script>

<template>
  <div class="market-feed">
    <div class="market-masonry" aria-label="农产品供应">
      <ProductCard v-for="product in products" :key="product.id" :p="product" page="market" masonry
        :status-name="statusName" :money="money" :crop="crop" :date-time="dateTime"
        @detail="emit('detail',$event)" @farmer="emit('farmer',$event)"/>
    </div>
    <div ref="sentinel" class="market-feed-footer" aria-live="polite" aria-atomic="true">
      <p v-if="error" role="alert">{{ error }}</p>
      <button v-if="hasMore" class="outline" :disabled="loading" @click="emit('more')">{{ loading ? '正在加载…' : error ? '重新加载' : '加载更多' }}</button>
      <span>{{ hasMore ? '已展示' : '已展示全部' }} {{ products.length }} 件农产品<span v-if="hasMore"> · 共 {{ total }} 件</span></span>
    </div>
  </div>
</template>
