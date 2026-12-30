<script setup>
import InfoTip from './InfoTip.vue';
import { computed, ref, useId, watch } from 'vue';
import RegionSelect from './RegionSelect.vue';
import { api } from '../api.js';

const props = defineProps({ form: Object, role: String, hideBuyerTip:Boolean });
const groups = ref([]);
const tagError = ref('');
const editingTags = ref(false);
const tagOptionsId = useId();
const selectedTags = computed(() => (props.form.tags || '').split(/[,，、；;\s]+/).filter(Boolean));
const allowedTags = computed(() => new Set(groups.value.flatMap(group => group.tags)));
const oldTags = computed(() => groups.value.length ? selectedTags.value.filter(tag => !allowedTags.value.has(tag)) : []);
async function loadTags() {
  const role=props.role;
  try { const result = await api(role === 'FARMER' ? '/farmer-tags' : '/buyer-tags'); if(props.role===role){groups.value=result;tagError.value='';} }
  catch { if(props.role===role)tagError.value = '标签暂时加载失败，请重试'; }
}
watch(()=>props.role,()=>{groups.value=[];tagError.value='';editingTags.value=false;loadTags();},{immediate:true});
function toggleTag(tag) {
  const tags = selectedTags.value;
  if (tags.includes(tag)) props.form.tags = tags.filter(item => item !== tag).join(',');
  else if (tags.length < 12) props.form.tags = [...tags, tag].join(',');
}
</script>

<template>
  <template v-if="role === 'FARMER' || role === 'BUYER'">
    <fieldset class="buyer-tag-picker">
      <legend>{{ role === 'FARMER' ? '主要作物' : '采购兴趣' }}</legend>
      <div class="tag-picker-toolbar" :class="{'is-editing':editingTags}">
        <div v-if="!editingTags" class="selected-tag-summary">
          <span v-for="tag in selectedTags" :key="tag" class="selected-tag-chip">{{ tag }}</span>
          <span v-if="!selectedTags.length" class="muted">未选择标签</span>
        </div>
        <span v-if="editingTags" class="tag-selection-count">{{ selectedTags.length }}/12</span>
        <InfoTip v-if="!hideBuyerTip" :label="role === 'FARMER' ? '主要作物说明' : '采购兴趣说明'" :text="role === 'FARMER' ? '从分类标签中最多选择12项，将展示在农户主页。' : '最多选择12项，用于推荐货源。'"/>
        <button type="button" class="outline tag-edit-button" :aria-expanded="editingTags" :aria-controls="tagOptionsId"
          @click="editingTags = !editingTags">{{ editingTags ? '收起' : selectedTags.length ? '修改标签' : '选择标签' }}</button>
      </div>
      <div v-if="editingTags" :id="tagOptionsId" class="tag-options-editor">
      <p v-if="tagError" role="alert">{{ tagError }} <button type="button" class="outline" @click="loadTags">重试</button></p>
      <div v-for="group in groups" :key="group.name" class="buyer-tag-group">
        <strong>{{ group.name }}</strong>
        <div class="buyer-tag-options">
          <button v-for="tag in group.tags" :key="tag" type="button" :aria-pressed="selectedTags.includes(tag)"
            :class="{ selected: selectedTags.includes(tag) }" :disabled="selectedTags.length >= 12 && !selectedTags.includes(tag)"
            @click="toggleTag(tag)">{{ tag }}<span v-if="selectedTags.includes(tag)" aria-hidden="true"> ✓</span></button>
        </div>
      </div>
      <div v-if="oldTags.length" class="buyer-tag-options"><span>请移除旧自定义标签后重新选择：</span>
        <button v-for="tag in oldTags" :key="tag" type="button" @click="toggleTag(tag)">{{ tag }} ×</button>
      </div>
      <button v-if="selectedTags.length" type="button" class="outline" @click="form.tags = ''">清空选择</button>
      </div>
    </fieldset>
    <label v-if="role === 'FARMER'">所在地区
      <RegionSelect v-model="form.city_code" value-mode="code" label="所在地区" placeholder="选择省份或城市"/>
    </label>
  </template>
</template>

<style scoped>
.buyer-tag-picker { min-width: 0; margin: 8px 0; padding: 16px; border: 1px solid #dbe5d6; border-radius: 8px; }
.buyer-tag-picker legend { font-weight: 650; color: #315b38; padding: 0 6px; }
.buyer-tag-picker p { font-size: 12px; line-height: 1.7; margin: 0 0 12px; }
.tag-picker-toolbar { display:flex; align-items:center; gap:16px; }
.tag-picker-toolbar.is-editing { margin-bottom:12px; }
.tag-picker-toolbar .tag-selection-count { margin:0; }
.tag-edit-button { flex-shrink:0; margin-left:auto; font-size:13px; padding:6px 12px; }
.selected-tag-summary { display:flex; flex:1; min-width:0; flex-wrap:wrap; align-items:center; gap:8px; }
.selected-tag-chip { display:inline-block; padding:5px 10px; border:1px solid #dce5d6; border-radius:3px; background:#edf3e5; color:#345b2c; font-size:14px; }
.buyer-tag-group { margin-bottom: 15px; }
.buyer-tag-group strong { display: block; font-size: 12px; margin-bottom: 8px; }
.buyer-tag-options { display: flex; flex-wrap: wrap; gap: 7px; margin-bottom: 10px; }
.buyer-tag-options button { padding: 6px 11px; border: 1px solid #dce4d7; border-radius: 18px; background: #fff; color: #506148; font-size: 12px; }
.buyer-tag-options button.selected { border-color: #63884d; background: #eaf2df; color: #345b2c; }
.buyer-tag-options button:disabled { opacity: .45; cursor: not-allowed; }
.buyer-tag-options button:focus-visible { outline: 2px solid #63884d; outline-offset: 2px; }
</style>
