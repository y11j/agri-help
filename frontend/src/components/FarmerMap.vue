<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { api } from '../api.js';
import { cities } from '../regions.js';


const width = 740;
const height = 673;
const margin = 12;
const rows = ref([]);
const active = ref('');
const pinned = ref('');
const grouping = ref('city');
const canvas = ref(null);
const outline = ref([]);
const failed = ref(false);
const cityIndex = new Map(cities.map(city => [city.code, city]));

const longitudeScale = Math.cos(37 * Math.PI / 180);
const inset = { x: 665, y: 513, width: 67, height: 123 };
const terrain = new Image();

// Use one projection and one scale for the outlines and all city coordinates.
function project([longitude, latitude]) {
  return [longitude * longitudeScale, -latitude];
}

function fit(regions, box, padding) {
  let left = Infinity, top = Infinity, right = -Infinity, bottom = -Infinity;
  for (const [x, y] of regions.flat(2)) {
    left = Math.min(left, x);
    right = Math.max(right, x);
    top = Math.min(top, y);
    bottom = Math.max(bottom, y);
  }
  const scale = Math.min((box.width - 2 * padding) / (right - left), (box.height - 2 * padding) / (bottom - top));
  return ([x, y]) => [
    box.x + box.width / 2 + (x - (left + right) / 2) * scale,
    box.y + box.height / 2 + (y - (top + bottom) / 2) * scale
  ];
}

const geometry = computed(() => {
  if (!outline.value.length) return null;
  const regions = outline.value.map(province => province
    .filter(ring => ring.some(([, latitude]) => latitude >= 18)).map(ring => ring.map(project)));
  const southernRegions = outline.value.map(province => province
    .filter(ring => ring.every(([, latitude]) => latitude < 18)).map(ring => ring.map(project)));
  return {
    regions,
    southernRegions,
    point: fit(regions, { x: 0, y: 0, width, height }, margin),
    southernPoint: fit(southernRegions, inset, 9)
  };
});

const locations = computed(() => {
  const points = rows.value.flatMap(row => {
    const city = cityIndex.get(row.city_code);
    return city ? [{ ...row, city }] : [];
  });
  if (grouping.value === 'city') return points;
  const provinces = new Map();
  for (const point of points) {
    const name = point.city.province;
    if (!provinces.has(name)) {
      provinces.set(name, { city_code: name, city: { name, center: point.city.center }, count: 0, crops: new Set() });
    }
    const province = provinces.get(name);
    province.count += point.count;
    point.crops.forEach(crop => province.crops.add(crop));
  }
  return [...provinces.values()].map(point => ({ ...point, crops: [...point.crops].slice(0, 6) }));
});
const dots = computed(() => locations.value.flatMap(row => {
  if (!geometry.value) return [];
  const point = row.city.center[1] < 18 ? geometry.value.southernPoint : geometry.value.point;
  const [x, y] = point(project(row.city.center));
  return [{ ...row, x: x / width * 100, y: y / height * 100 }];
}));
const selected = computed(() => dots.value.find(dot => dot.city_code === (active.value || pinned.value)));
const provinceLabels = [
  ['新疆', 86, 43], ['西藏', 88, 31], ['青海', 96, 36], ['甘肃', 103, 37],
  ['内蒙古', 111, 43.1], ['宁夏', 106, 37.1], ['陕西', 109, 34.6], ['四川', 102, 30.6],
  ['云南', 101, 24.5], ['贵州', 107, 26.4], ['重庆', 108.5, 29.9], ['广西', 108, 23.1],
  ['广东', 113, 23.1], ['海南', 109.8, 19.2], ['山西', 112, 37.8], ['河北', 116, 38.3],
  ['河南', 114, 34], ['湖北', 113, 30.8], ['湖南', 112, 27.2], ['山东', 118, 36.2],
  ['江苏', 119.7, 33.1], ['安徽', 117, 31.9], ['江西', 116, 27.6], ['浙江', 120, 29.3],
  ['福建', 118.3, 25.8], ['辽宁', 123.2, 41.6], ['吉林', 126.2, 44.1], ['黑龙江', 128.4, 48.6],
  ['北京', 116.6, 40.5], ['台湾', 121, 23.5]
];

function terrainPath(regions, point) {
  const path = new Path2D();
  for (const province of regions) {
    for (const ring of province) {
      ring.forEach((vertex, index) => {
        const [x, y] = point(vertex);
        path[index ? 'lineTo' : 'moveTo'](x, y);
      });
      path.closePath();
    }
  }
  return path;
}

function drawTerrain(context, regions, point, lineWidth) {
  const path = terrainPath(regions, point);
  context.fillStyle = '#e7efd7';
  context.fill(path);
  if (terrain.complete && terrain.naturalWidth) {
    const [left, top] = point(project([-180, 90]));
    const [right, bottom] = point(project([180, -90]));
    context.save();
    context.clip(path);
    context.globalAlpha = 0.20;
    context.filter = 'grayscale(0.45) brightness(1.44)';
    context.drawImage(terrain, left, top, right - left, bottom - top);
    context.restore();
  }
  context.lineWidth = lineWidth;
  context.strokeStyle = '#447343';
  context.stroke(path);
}

function redraw() {
  if (!canvas.value || !geometry.value) return;
  const context = canvas.value.getContext('2d');
  context.setTransform(2, 0, 0, 2, 0, 0);
  context.clearRect(0, 0, width, height);
  const { regions, point, southernRegions, southernPoint } = geometry.value;
  drawTerrain(context, regions, point, 0.8);
  drawTerrain(context, southernRegions, southernPoint, 0.65);
  context.strokeStyle = '#61865b';
  context.lineWidth = 1;
  context.strokeRect(inset.x, inset.y, inset.width, inset.height);
  context.font = '700 14px Microsoft YaHei, sans-serif';
  context.textAlign = 'center';
  context.textBaseline = 'middle';
  context.lineJoin = 'round';
  context.lineWidth = 2.5;
  context.strokeStyle = '#fbfdf5';
  context.fillStyle = '#1d3023';
  for (const [name, longitude, latitude] of provinceLabels) {
    const [x, y] = point(project([longitude, latitude]));
    context.strokeText(name, x, y);
    context.fillText(name, x, y);
  }
}

async function refresh() {
  try {
    rows.value = await api('/market/distribution');
  } catch {
    failed.value = true;
  }
}

watch(geometry, redraw, { flush: 'post' });
onMounted(async () => {
  window.addEventListener('farmer-region-changed', refresh);
  refresh();
  terrain.onload = redraw;
  terrain.src = '/china-terrain-source.png';
  try {
    const response = await fetch('/china-outline.json');
    if (!response.ok) throw Error();
    outline.value = await response.json();
  } catch {
    failed.value = true;
  }
});
onUnmounted(() => {
  window.removeEventListener('farmer-region-changed', refresh);
  terrain.onload = null;
});
</script>

<template>
  <section class="workspace-map workspace-panel" aria-labelledby="distribution-title">
    <div class="workspace-panel-title">
      <h2 id="distribution-title">全国农产品分布</h2>
      <select v-model="grouping" aria-label="分布查看方式">
        <option value="city">按城市查看</option>
        <option value="province">按省份查看</option>
      </select>
    </div>
    <div class="map-surface">
      <canvas ref="canvas" :width="width * 2" :height="height * 2" aria-label="中国农产品分布地图"></canvas>
      <button v-for="dot in dots" :key="dot.city_code" type="button" class="map-dot"
        :class="{ 'is-active': selected?.city_code === dot.city_code }"
        :style="{ left: dot.x + '%', top: dot.y + '%' }" :aria-label="dot.city.name + ' ' + dot.count + '户'"
        @mouseenter="active = dot.city_code" @focus="active = dot.city_code"
        @mouseleave="active = ''" @blur="active = ''" @click="pinned = pinned === dot.city_code ? '' : dot.city_code"
        @keydown.esc="active = pinned = ''"></button>
      <div v-if="selected" class="map-tooltip" role="status"
        :style="{ '--point-x': selected.x + '%', '--point-y': selected.y + '%' }">
        <strong>{{ selected.city.name }} · {{ selected.count }} 户</strong>
        <div>主要作物：{{ selected.crops.join('、') || '暂未填写' }}</div>
      </div>
    </div>
    <p v-if="failed || !dots.length" class="distribution-caption">
      {{ failed ? '地图数据暂时无法读取。' : '农户填写所在城市后将在地图显示。' }}
    </p>
  </section>
</template>
