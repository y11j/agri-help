<script setup>
import RegionSelect from './RegionSelect.vue';
import InfoTip from './InfoTip.vue';
import PriceHint from './PriceHint.vue';
import QuantityInput from './QuantityInput.vue';
defineProps({ form:Object, categories:Array, today:String, busy:Boolean, blocked:Boolean, uploading:Boolean });
defineEmits(['save','upload','cancel']);
</script>
<template>
  <form class="product-editor" @submit.prevent="$emit('save')">
    <fieldset>
      <legend>产品信息</legend>
      <div class="form-grid">
        <label>农产品名称<input v-model="form.name" required maxlength="100" placeholder="如：红富士苹果"></label>
        <label>类别<select v-model="form.category_id" required><option v-for="category in categories" :key="category.id" :value="category.id">{{ category.name }}</option></select></label>
        <label class="product-full-field">产地<RegionSelect v-model="form.origin" value-mode="path" required placeholder="选择或搜索产地"/></label>
      </div>
      <label>产品图片 <InfoTip label="图片要求" text="必填，PNG 或 JPEG，最大3MB。"/><input type="file" accept="image/png,image/jpeg" :disabled="busy || uploading" @change="$emit('upload',$event)"></label>
      <div v-if="form.image" class="product-image-preview"><img :src="form.image" alt="产品图片预览"></div>
      <p v-if="uploading" class="muted" role="status">上传中…</p>
    </fieldset>
    <fieldset>
      <legend>供应与价格<InfoTip label="供应规则" text="未来开始的供应审核后按预售展示；按箱、件供货时，请在产品说明中填写包装规格。"/></legend>
      <div class="form-grid">
        <label>供应数量<QuantityInput v-model="form.quantity" required aria-label="供应数量"/></label>
        <label>计量单位<input v-model="form.unit" required maxlength="10" list="product-unit-options" placeholder="斤 / 公斤 / 吨 / 箱"><datalist id="product-unit-options"><option v-for="unit in ['斤','公斤','吨','件','箱']" :key="unit" :value="unit"/></datalist></label>
        <label class="product-full-field">预期单价（元 / {{ form.unit || '单位' }}）<input v-model="form.price" required type="number" min="0" max="9999999999" step="0.01"><PriceHint :name="form.name" :unit="form.unit" :product-id="form.id"/></label>
        <label>供应开始日期<input v-model="form.supply_start" type="date" :max="form.supply_date" required></label>
        <label>供应截止日期<input v-model="form.supply_date" type="date" :min="form.supply_start > today ? form.supply_start : today" required></label>
      </div>
    </fieldset>
    <fieldset>
      <legend>产品说明与联系</legend>
      <label>产品说明<textarea v-model="form.reason" required maxlength="1500" rows="4" placeholder="品质、规格、包装及提货安排"></textarea><small class="muted product-word-count">{{ (form.reason || '').length }} / 1500</small></label>
      <label>联系电话<input v-model="form.phone" required maxlength="30" autocomplete="tel"></label>
    </fieldset>
    <div class="product-form-actions"><InfoTip label="审核规则" :text="form.id ? '修改后重新审核，通过前不公开。' : '提交后需审核，通过后公开。'"/><button type="button" class="outline" :disabled="busy || uploading" @click="$emit('cancel')">取消</button><button class="primary" :disabled="busy || uploading || blocked">{{ uploading ? '图片上传中…' : busy ? '正在提交…' : form.id ? '保存并重新提交审核' : '提交审核' }}</button></div>
  </form>
</template>
<style scoped>
.product-form-intro { color:var(--muted); font-size:13px; line-height:1.7; margin:0 0 18px; }
.product-editor fieldset { min-width:0; border:1px solid var(--line); border-radius:6px; padding:16px; margin:0 0 20px; }
.product-editor legend { font-size:15px; font-weight:650; padding:0 8px; color:var(--green); }
.product-editor legend span { font-size:11px; margin-right:7px; color:#7c936b; }
.product-full-field { grid-column:1 / -1; }
.product-image-preview { display:flex; align-items:center; gap:14px; flex-wrap:wrap; }
.product-image-preview img { width:130px; height:105px; object-fit:cover; border-radius:5px; border:1px solid var(--line); }
.product-image-preview span,.product-field-hint,.product-word-count { font-size:12px; line-height:1.7; }
.product-word-count { display:block; text-align:right; }
.product-field-hint { margin-bottom:0; }
.product-review-hint { padding:10px 12px; background:#eef3e7; border-radius:5px; font-size:12px; line-height:1.7; color:#506b40; }
.product-form-actions { display:flex; justify-content:flex-end; gap:10px; flex-wrap:wrap; margin-top:16px; }
@media(max-width:480px) { .product-editor fieldset { padding:12px; } }
</style>
