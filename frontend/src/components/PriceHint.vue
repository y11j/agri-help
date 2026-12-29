<script setup>
import InfoTip from './InfoTip.vue';
import { ref, watch } from 'vue';
import { api } from '../api.js';

const props = defineProps({ name: String, unit: String, productId: [Number, String] });
const hint = ref('');

watch(() => [props.name, props.unit, props.productId], ([name, unit, productId], _, onCleanup) => {
  hint.value = '';
  if (!name?.trim() || !unit?.trim()) return;
  let current = true;
  const timer = setTimeout(async () => {
    const query = new URLSearchParams({ name: name.trim(), unit: unit.trim() });
    if (productId) query.set('exclude', productId);
    try {
      const result = await api('/market/average?' + query);
      if (!current) return;
      hint.value = result.samples
        ? '平台参考均价 ¥' + Number(result.average).toFixed(2) + '/' + unit + '（' + result.samples + ' 条同品名供应）'
        : '暂无同品名、同单位的有效供应报价';
    } catch {
      if (current) hint.value = '暂时无法读取参考均价';
    }
  }, 350);
  onCleanup(() => { current = false; clearTimeout(timer); });
}, { immediate: true });
</script>

<template><InfoTip v-if="hint" label="参考均价" :text="hint"/></template>
