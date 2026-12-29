<script setup>
import { computed, nextTick, ref, useId, watch } from 'vue';
import { cities } from '../regions.js';
import { buildRegionTree } from '../region-options.js';
const props = defineProps({ modelValue: String, placeholder: { type: String, default: '产地 / 地区' },
  valueMode: { type: String, default: 'filter' }, required: Boolean, label: { type: String, default: '产地 / 地区' } });
const emit = defineEmits(['update:modelValue', 'change']);
const id = useId();
const open = ref(false);
const active = ref(-1);
const keyword = ref('');
const searching = ref(false);
const expanded = ref(new Set());
const provinces = buildRegionTree(cities, props.valueMode);
const displayValue = computed(() => {
  if (open.value && searching.value) return keyword.value;
  if (props.valueMode !== 'code') return props.modelValue || '';
  for (const province of provinces) {
    if (province.value === props.modelValue) return province.label;
    const city = province.children.find(city => city.value === props.modelValue);
    if (city) return province.label + ' · ' + city.label;
  }
  return '';
});
const rows = computed(() => {
  const term = keyword.value.trim();
  const result = props.required ? [] : [{ label: props.valueMode === 'filter' ? '全部地区' : '清空选择', value: '', key: 'all', level: 1 }];
  for (const province of provinces) {
    const children = province.children.filter(city => !term || (province.label + city.label).includes(term));
    if (term && !province.label.includes(term) && !children.length) continue;
    const isExpanded = Boolean(term) || expanded.value.has(province.key);
    result.push({ ...province, expanded: isExpanded });
    if (isExpanded) result.push(...children);
  }
  return result;
});
watch(() => props.modelValue, value => {
  const parent = provinces.find(province => province.value === value || province.children.some(city => city.value === value));
  if (parent) expanded.value.add(parent.key);
}, { immediate: true });
function show() {
  keyword.value = '';
  searching.value = false;
  active.value = -1;
  open.value = true;
}
function choose(row) {
  emit('update:modelValue', row.value);
  emit('change', row.value);
  keyword.value = '';
  open.value = false;
  active.value = -1;
}
function toggle(row) {
  if (expanded.value.has(row.key)) expanded.value.delete(row.key);
  else expanded.value.add(row.key);
}
function input(event) {
  keyword.value = event.target.value;
  searching.value = true;
  if (props.valueMode !== 'code') emit('update:modelValue', event.target.value);
  open.value = true;
  active.value = -1;
}
async function move(event, delta) {
  event.preventDefault();
  open.value = true;
  active.value = Math.max(0, Math.min(rows.value.length - 1, active.value + delta));
  await nextTick();
  document.getElementById(id + '-' + active.value)?.scrollIntoView({ block: 'nearest' });
}
function branch(event, expand) {
  if (!open.value || active.value < 0) return;
  const row = rows.value[active.value];
  event.preventDefault();
  if (row.children) {
    if (expand) expanded.value.add(row.key);
    else { keyword.value = ''; expanded.value.delete(row.key); }
  } else if (!expand && row.province) {
    active.value = rows.value.findIndex(item => item.key === row.province);
  }
}
function enter(event) {
  if (open.value && active.value >= 0) { event.preventDefault(); choose(rows.value[active.value]); }
  else open.value = false;
}
function leave(event) {
  if (!event.currentTarget.contains(event.relatedTarget)) open.value = false;
}
</script>

<template>
  <div class="region-select" @focusout="leave">
    <input :value="displayValue" :placeholder="placeholder" :aria-label="label" :required="required" maxlength="120" role="combobox"
      autocomplete="off" :aria-expanded="open" :aria-controls="id" aria-autocomplete="list" aria-haspopup="tree"
      :aria-activedescendant="active >= 0 && open ? id + '-' + active : undefined"
      @input="input" @focus="show"
      @keydown.down="move($event, 1)" @keydown.up="move($event, -1)" @keydown.enter="enter"
      @keydown.right="branch($event, true)" @keydown.left="branch($event, false)"
      @keydown.esc.stop="open = false">
    <button type="button" class="region-toggle" aria-label="展开地区列表" :aria-expanded="open" @click="open ? open = false : show()">
      <svg aria-hidden="true" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.5"><path d="m5 7 5 5 5-5"/></svg>
    </button>
    <div v-if="open" :id="id" class="region-options" role="tree" aria-label="省市地区">
      <div v-for="(row, index) in rows" :id="id + '-' + index" :key="row.key" class="region-row"
        role="treeitem" :aria-level="row.level" :aria-expanded="row.children ? row.expanded : undefined"
        :aria-selected="modelValue === row.value" :class="{ active: index === active, child: row.level === 2 }">
        <button v-if="row.children" type="button" class="region-branch" :aria-label="(row.expanded ? '收起' : '展开') + row.label"
          :aria-expanded="row.expanded" @mousedown.prevent @click="toggle(row)">
          <svg aria-hidden="true" viewBox="0 0 16 16" :class="{ expanded: row.expanded }"><path d="m6 3 5 5-5 5z"/></svg>
        </button>
        <span v-else class="region-spacer" aria-hidden="true"></span>
        <button type="button" class="region-label" :title="row.province ? row.province + ' · ' + row.label : row.label"
          @mousedown.prevent @click="choose(row)">{{ row.label }}</button>
      </div>
      <p v-if="rows.every(row => row.key === 'all')">无匹配地区，可直接输入搜索</p>
    </div>
  </div>
</template>

<style scoped>
.region-select { position:relative; min-width:0; margin-top:6px; height:42px; }
.region-select > input { width:100%; height:100%; min-width:0; margin:0; padding:8px 30px 8px 10px; }
.region-toggle { position:absolute; right:2px; top:2px; bottom:2px; width:28px; padding:0; border:0; background:transparent; display:grid; place-items:center; }
.region-toggle svg { width:16px; height:16px; }
.region-options { position:absolute; top:calc(100% + 5px); left:0; z-index:30; min-width:100%; width:max-content; max-width:min(320px,80vw); max-height:300px; overflow:auto; padding:6px; border:1px solid var(--line); border-radius:5px; background:white; box-shadow:0 6px 20px #20372b20; }
.region-row { display:flex; align-items:center; min-height:34px; border-radius:3px; }
.region-row.child { padding-left:22px; }
.region-row:hover,.region-row.active { background:#f3f6ef; }
.region-row[aria-selected=true] { background:#edf3e7; color:#256044; font-weight:600; }
.region-row button { margin:0; border:0; border-radius:3px; background:transparent; color:inherit; font:inherit; }
.region-branch,.region-spacer { flex:0 0 24px; width:24px; }
.region-branch { display:grid; place-items:center; align-self:stretch; padding:0; }
.region-branch svg { width:12px; height:12px; fill:#8a9687; transition:transform .15s; }
.region-branch svg.expanded { transform:rotate(90deg); }
.region-label { flex:1; padding:7px 12px 7px 2px; text-align:left; white-space:nowrap; }
.region-options p { margin:8px; color:var(--muted); font-size:12px; }
</style>
