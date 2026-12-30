<script setup>
defineProps({order:Object});
</script>

<template>
  <section v-if="order.shipping_address" class="order-shipping" aria-label="收货信息">
    <h4>收货信息</h4>
    <dl class="order-shipping-fields">
      <div><dt>收货人：</dt><dd>{{ order.recipient_name || order.buyer_name || '未填写' }}</dd></div>
      <div><dt>联系电话：</dt><dd>{{ order.phone || '未填写' }}</dd></div>
      <div class="order-shipping-address"><dt>收货地址：</dt><dd class="preserve">{{ order.shipping_address }}</dd></div>
    </dl>
  </section>
  <p v-else class="order-shipping-legacy">历史订单未填写收货地址</p>
</template>

<style scoped>
.order-shipping { margin:14px 0; padding:12px 14px; background:#f3f6ee; border:1px solid #e0e7d9; border-radius:5px; color:#3b5736; }
.order-shipping h4 { margin:0 0 7px; font-size:12px; font-weight:500; color:#78856d; }
.order-shipping-fields { display:flex; flex-wrap:wrap; gap:6px 28px; margin:0; font-size:13px; line-height:1.8; }
.order-shipping-fields > div { display:flex; align-items:baseline; min-width:0; }
.order-shipping-fields dt { flex-shrink:0; color:#78856d; }
.order-shipping-fields dd { margin:0; min-width:0; overflow-wrap:anywhere; }
.order-shipping-fields .order-shipping-address { flex-basis:100%; }
.order-shipping-legacy { margin:12px 0; color:#87947c; font-size:12px; }
</style>
