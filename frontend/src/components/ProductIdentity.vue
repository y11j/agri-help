<script setup>
import { computed, ref } from 'vue';
import HomeIcon from './HomeIcon.vue';
const props=defineProps({product:Object,showPeriod:Boolean,showNumber:Boolean,showOwner:{type:Boolean,default:true}});
const broken=ref('');
const image=computed(()=>props.product.product_image ?? props.product.image);
const price=computed(()=>props.product.unit_price ?? props.product.price);
const productId=computed(()=>props.product.product_id ?? props.product.id);
</script>
<template>
  <span class="product-identity">
    <img v-if="image && broken!==image" :src="image" alt="" loading="lazy" @error="broken=image">
    <span v-else class="identity-placeholder"><HomeIcon name="basket"/></span>
    <span class="identity-copy">
      <strong>{{ product.product_name ?? product.name }}</strong>
      <span class="identity-meta"><span v-if="product.product_origin || product.origin">{{ product.product_origin ?? product.origin }}</span><span v-if="price!=null">¥{{ Number(price).toFixed(2) }}/{{ product.unit }}</span></span>
      <span v-if="showOwner && (product.owner_name || product.farmer_name)" class="identity-meta">{{ product.owner_name || product.farmer_name }}</span>
      <span v-if="showPeriod && product.supply_start" class="identity-meta">{{ product.supply_start }} — {{ product.supply_date }}</span>
      <span v-if="showNumber" class="identity-meta">商品 #{{ productId }}</span>
    </span>
  </span>
</template>
<style>
.product-identity { display:flex; align-items:center; gap:12px; min-width:0; text-align:left; }
.product-identity > img,.product-identity > .identity-placeholder { display:grid; place-items:center; width:64px; height:64px; flex:0 0 64px; object-fit:cover; background:#edf2e7; border-radius:3px; }
.identity-placeholder svg { width:24px; height:24px; }
.identity-copy { display:flex; flex:1; min-width:0; flex-direction:column; gap:4px; }
.identity-copy > strong { font-size:15px; color:#234b36; line-height:1.5; overflow-wrap:anywhere; }
.identity-copy > .identity-meta { display:flex; flex-wrap:wrap; gap:4px 12px; font-size:12px; line-height:1.5; color:#687565; overflow-wrap:anywhere; }
</style>
