<script setup>
import { ref } from 'vue';
defineOptions({inheritAttrs:false});
const props=defineProps({modelValue:[String,Number],min:{type:Number,default:0.01},max:{type:[String,Number],default:9999999999},disabled:Boolean,readonly:Boolean});
const emit=defineEmits(['update:modelValue']);
const input=ref(null);
function nextValue(direction) {
  const current=props.modelValue==='' || props.modelValue==null ? 0 : Number(props.modelValue);
  return Math.round((current+direction)*100)/100;
}
function canChange(direction) {
  const value=nextValue(direction);
  return Number.isFinite(value) && value>=props.min && value<=Number(props.max);
}
function change(direction) {
  if(props.disabled || props.readonly || !canChange(direction))return;
  emit('update:modelValue',nextValue(direction));
  input.value?.focus({preventScroll:true});
}
function edit(event) {
  const value=event.target.value;
  emit('update:modelValue',value==='' ? '' : Number(value));
}
</script>

<template>
  <div class="quantity-input">
    <!-- Decimal validation is independent of the arrows' one-unit increment. -->
    <input ref="input" v-bind="$attrs" type="number" step="0.01" :min="min" :max="max" :value="modelValue" :disabled="disabled" :readonly="readonly"
      @input="edit" @keydown.up.prevent="change(1)" @keydown.down.prevent="change(-1)">
    <span class="quantity-stepper">
      <button type="button" aria-label="增加数量" title="增加1" :disabled="disabled || readonly || !canChange(1)" @click="change(1)"><svg viewBox="0 0 10 10" aria-hidden="true"><path d="m2 6 3-3 3 3"/></svg></button>
      <button type="button" aria-label="减少数量" title="减少1" :disabled="disabled || readonly || !canChange(-1)" @click="change(-1)"><svg viewBox="0 0 10 10" aria-hidden="true"><path d="m2 4 3 3 3-3"/></svg></button>
    </span>
  </div>
</template>

<style>
.quantity-input { position:relative; width:100%; min-width:0; }
.quantity-input > input { width:100%; padding-right:30px; -moz-appearance:textfield; }
.quantity-input > input::-webkit-inner-spin-button,.quantity-input > input::-webkit-outer-spin-button { -webkit-appearance:none; margin:0; }
.quantity-input > .quantity-stepper { position:absolute; top:4px; right:5px; bottom:4px; display:flex; flex-direction:column; width:18px; }
.quantity-stepper > button { display:grid; place-items:center; flex:1; min-height:0; width:18px; padding:0; border:0; border-radius:2px; background:transparent; color:#7b8475; line-height:1; }
.quantity-stepper > button:hover:not(:disabled) { background:#edf3e5; color:#234b36; }
.quantity-stepper svg { display:block; width:10px; height:10px; fill:none; stroke:currentColor; stroke-width:1.5; stroke-linecap:round; stroke-linejoin:round; }
</style>
