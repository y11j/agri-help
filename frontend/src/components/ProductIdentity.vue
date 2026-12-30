<script setup>
import { computed, ref } from 'vue';
import HomeIcon from './HomeIcon.vue';
const props=defineProps({product:Object,showPeriod:Boolean,showQuantity:Boolean,showNumber:Boolean,compact:Boolean,nameOnly:Boolean,selectableImage:Boolean,showOwner:{type:Boolean,default:true}});
defineEmits(['select']);
const broken=ref('');
const image=computed(()=>props.product.product_image ?? props.product.image);
const price=computed(()=>props.product.unit_price ?? props.product.price);
const productId=computed(()=>props.product.product_id ?? props.product.id);
</script>
<template>
  <span class="product-identity" :class="{'compact-product-identity':compact}">
    <button v-if="selectableImage" type="button" class="product-identity-image" :aria-label="'选择'+(product.product_name ?? product.name)+'，商品'+productId" @click="$emit('select')">
      <img v-if="image && broken!==image" :src="image" alt="" loading="lazy" @error="broken=image">
      <HomeIcon v-else name="basket"/>
    </button>
    <img v-else-if="image && broken!==image" :src="image" alt="" loading="lazy" @error="broken=image">
    <span v-else class="identity-placeholder"><HomeIcon name="basket"/></span>
    <template v-if="compact">
      <strong class="compact-product-name" :title="product.product_name ?? product.name">{{ product.product_name ?? product.name }}</strong>
      <strong v-if="price!=null" class="compact-product-price">¥{{ Number(price).toFixed(2) }}/{{ product.unit }}</strong>
      <span v-if="showQuantity && product.quantity!=null" class="compact-product-meta">剩余 {{ product.quantity }}{{ product.unit }}</span>
      <span v-if="showPeriod && product.supply_start" class="compact-product-meta">{{ product.supply_start }} — {{ product.supply_date }}</span>
      <span v-if="showNumber" class="compact-product-meta">商品 #{{ productId }}</span>
    </template>
    <span v-else class="identity-copy">
      <strong>{{ product.product_name ?? product.name }}</strong>
      <span v-if="!nameOnly" class="identity-meta"><span v-if="product.product_origin || product.origin">{{ product.product_origin ?? product.origin }}</span><span v-if="price!=null">¥{{ Number(price).toFixed(2) }}/{{ product.unit }}</span></span>
      <span v-if="!nameOnly && showOwner && (product.owner_name || product.farmer_name)" class="identity-meta">{{ product.owner_name || product.farmer_name }}</span>
      <span v-if="showPeriod && product.supply_start" class="identity-meta">{{ product.supply_start }} — {{ product.supply_date }}</span>
      <span v-if="showQuantity && product.quantity!=null" class="identity-meta">剩余 {{ product.quantity }}{{ product.unit }}</span>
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
.compact-product-identity { gap:10px; overflow-x:auto; white-space:nowrap; }
.compact-product-identity > img,.compact-product-identity > .identity-placeholder { width:40px; height:40px; flex:0 0 40px; }
.product-identity > button.product-identity-image { display:grid; place-items:center; width:40px; height:40px; flex:0 0 40px; padding:0; border:0; border-radius:3px; background:#edf2e7; overflow:hidden; cursor:pointer; }
.product-identity-image img { display:block; width:100%; height:100%; object-fit:cover; }
.product-identity-image svg { width:24px; height:24px; }
.product-identity-image:hover { opacity:.85; }
.product-identity-image:focus-visible { outline:2px solid #315b38; outline-offset:2px; }
.compact-product-name { min-width:64px; max-width:160px; flex:1 0 64px; overflow:hidden; text-overflow:ellipsis; font-size:15px; color:#234b36; }
.compact-product-price { flex-shrink:0; font-size:15px; color:#234b36; }
.compact-product-meta { flex-shrink:0; font-size:11px; color:#78816f; }
</style>
