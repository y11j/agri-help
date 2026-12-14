<script setup>
import { computed, ref, watch } from 'vue';
import { cities } from '../regions.js';

const props = defineProps({ form: Object, role: String });
const provinces = [...new Set(cities.map(city => city.province))];
const province = ref('');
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
    <label>{{ role === 'FARMER' ? '种植作物标签' : '行业或采购标签' }}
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
