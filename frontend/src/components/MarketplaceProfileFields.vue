<script setup>
import { computed, onMounted, ref, watch } from 'vue';
import { cities } from '../regions.js';
import { api } from '../api.js';

const props = defineProps({ form: Object, role: String });
const provinces = [...new Set(cities.map(city => city.province))];
const province = ref('');
const groups = ref([]);
const tagError = ref('');
const selectedTags = computed(() => (props.form.tags || '').split(/[,，、；;\s]+/).filter(Boolean));
const allowedTags = computed(() => new Set(groups.value.flatMap(group => group.tags)));
const oldTags = computed(() => groups.value.length ? selectedTags.value.filter(tag => !allowedTags.value.has(tag)) : []);
async function loadTags() {
  try { groups.value = await api('/buyer-tags'); tagError.value = ''; }
  catch { tagError.value = '采购标签暂时加载失败，请重试'; }
}
onMounted(loadTags);
function toggleTag(tag) {
  const tags = selectedTags.value;
  if (tags.includes(tag)) props.form.tags = tags.filter(item => item !== tag).join(',');
  else if (tags.length < 12) props.form.tags = [...tags, tag].join(',');
}
watch(() => props.form.city_code, code => {
  const city = cities.find(item => item.code === code);
  if (city) province.value = city.province;
}, { immediate: true });
const visibleCities = computed(() => cities.filter(city => city.province === province.value));

function chooseProvince(event) {
  province.value = event.target.value;
  props.form.city_code = cities.filter(city => city.province === province.value).length === 1
    ? cities.find(city => city.province === province.value).code : '';
}
</script>

<template>
  <template v-if="role === 'FARMER' || role === 'BUYER'">
    <fieldset v-if="role === 'BUYER'" class="buyer-tag-picker">
      <legend>选择你的采购兴趣</legend>
      <p class="muted">按行业、常购品类选择，帮助发现合适货源。已选 {{ selectedTags.length }}/12，可稍后修改。</p>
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
    </fieldset>
    <label v-else>种植作物标签
      <input v-model="form.tags" maxlength="240"
        :placeholder="role === 'FARMER' ? '例如：蜜橘、油菜' : '例如：果汁加工、蜜橘'">
      <small class="muted">多个标签用逗号分隔。</small>
    </label>
    <div v-if="role === 'FARMER'" class="form-grid">
      <label>省级地区
        <select :value="province" @change="chooseProvince">
          <option value="">暂未选择</option>
          <option v-for="region in provinces" :key="region">{{ region }}</option>
        </select>
      </label>
      <label>市级地区
        <select v-model="form.city_code" :disabled="!province">
          <option value="" disabled>选择城市</option>
          <option v-for="city in visibleCities" :key="city.code" :value="city.code">{{ city.name }}</option>
        </select>
      </label>
    </div>
  </template>
</template>

<style scoped>
.buyer-tag-picker { min-width: 0; margin: 8px 0; padding: 16px; border: 1px solid #dbe5d6; border-radius: 8px; }
.buyer-tag-picker legend { font-weight: 650; color: #315b38; padding: 0 6px; }
.buyer-tag-picker p { font-size: 12px; line-height: 1.7; margin: 0 0 12px; }
.buyer-tag-group { margin-bottom: 15px; }
.buyer-tag-group strong { display: block; font-size: 12px; margin-bottom: 8px; }
.buyer-tag-options { display: flex; flex-wrap: wrap; gap: 7px; margin-bottom: 10px; }
.buyer-tag-options button { padding: 6px 11px; border: 1px solid #dce4d7; border-radius: 18px; background: #fff; color: #506148; font-size: 12px; }
.buyer-tag-options button.selected { border-color: #63884d; background: #eaf2df; color: #345b2c; }
.buyer-tag-options button:disabled { opacity: .45; cursor: not-allowed; }
.buyer-tag-options button:focus-visible { outline: 2px solid #63884d; outline-offset: 2px; }
</style>
