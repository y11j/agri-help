<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, useId, watch } from 'vue';
import { api } from '../api.js';
import { locations as cities } from '../regions.js';
const props = defineProps({ expanded:Boolean, initialGrouping:{type:String,default:'city'} });
const titleId=useId();
const viewer=ref(null), viewerOpen=ref(false), zoom=ref(1), offset=ref({x:0,y:0});
let drag=null, previousOverflow='';
function changeZoom(delta){
  const before=zoom.value;
  zoom.value=Math.max(1,Math.min(4,+(before+delta).toFixed(2)));
  if(zoom.value===1)offset.value={x:0,y:0};
  else if(zoom.value<before){const ratio=(zoom.value-1)/(before-1);offset.value={x:offset.value.x*ratio,y:offset.value.y*ratio};}
}
function resetView(){zoom.value=1;offset.value={x:0,y:0};}
async function openViewer(){
  if(props.expanded)return;
  await nextTick();
  if(!viewer.value.open){previousOverflow=document.body.style.overflow;document.body.style.overflow='hidden';viewerOpen.value=true;viewer.value.showModal();}
}
function closeViewer(){viewer.value?.close();}
function afterClose(){document.body.style.overflow=previousOverflow;viewerOpen.value=false;}
function startDrag(event){
  if(!props.expanded||zoom.value===1||event.button!==0||event.target.closest('button'))return;
  drag={id:event.pointerId,x:event.clientX,y:event.clientY,origin:{...offset.value}};
  event.currentTarget.setPointerCapture(event.pointerId);
}
function moveDrag(event){
  if(!drag||drag.id!==event.pointerId)return;
  const dx=event.clientX-drag.x,dy=event.clientY-drag.y;
  const limitX=event.currentTarget.clientWidth*(zoom.value-1)/2;
  const limitY=event.currentTarget.clientHeight*(zoom.value-1)/2;
  offset.value={x:Math.max(-limitX,Math.min(limitX,drag.origin.x+dx)),y:Math.max(-limitY,Math.min(limitY,drag.origin.y+dy))};
}
function endDrag(){drag=null;}
function wheelZoom(event){if(props.expanded){event.preventDefault();changeZoom(event.deltaY<0?.2:-.2);}}

const width = 740;
const height = 673;
const margin = 12;
const rows = ref([]);
const active = ref('');
const pinned = ref('');
const grouping = ref(props.initialGrouping);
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
  if(viewerOpen.value)afterClose();
  window.removeEventListener('farmer-region-changed', refresh);
  terrain.onload = null;
});
</script>

<template>
  <section class="workspace-map workspace-panel" :class="{'expanded-map':expanded}" :aria-labelledby="titleId">
    <div class="workspace-panel-title">
      <h2 :id="titleId">全国农产品分布</h2>
      <select v-model="grouping" aria-label="分布查看方式">
        <option value="city">按城市查看</option>
        <option value="province">按省份查看</option>
      </select>
      <div v-if="expanded" class="map-zoom-controls" role="group" aria-label="地图缩放">
        <button type="button" aria-label="缩小地图" :disabled="zoom<=1" @click="changeZoom(-.25)">−</button>
        <output aria-live="polite">{{ Math.round(zoom*100) }}%</output>
        <button type="button" aria-label="放大地图" :disabled="zoom>=4" @click="changeZoom(.25)">＋</button>
        <button type="button" @click="resetView">复位</button>
      </div>
    </div>
    <div class="map-viewport" :class="{'can-pan':expanded&&zoom>1}" @pointerdown="startDrag" @pointermove="moveDrag" @pointerup="endDrag" @pointercancel="endDrag" @wheel="wheelZoom">
    <div class="map-surface" :style="expanded?{transform:`translate(${offset.x}px,${offset.y}px) scale(${zoom})`}:undefined">
      <canvas ref="canvas" :width="width * 2" :height="height * 2" aria-label="中国农产品分布地图"></canvas>
      <button v-if="!expanded" type="button" class="map-open-overlay" aria-label="打开大地图" @click="openViewer"></button>
      <button v-for="dot in dots" :key="dot.city_code" type="button" class="map-dot"
        :class="{ 'is-active': selected?.city_code === dot.city_code }"
        :style="{ left: dot.x + '%', top: dot.y + '%' }" :aria-label="dot.city.name + ' ' + dot.count + '户'"
        @mouseenter="active = dot.city_code" @focus="active = dot.city_code"
        @mouseleave="active = ''" @blur="active = ''" @click="expanded ? pinned = pinned === dot.city_code ? '' : dot.city_code : openViewer()"
        @keydown.esc="active = pinned = ''"></button>
      <div v-if="selected" class="map-tooltip" role="status"
        :style="{ '--point-x': selected.x + '%', '--point-y': selected.y + '%' }">
        <strong>{{ selected.city.name }} · {{ selected.count }} 户</strong>
        <div>主要作物：{{ selected.crops.join('、') || '暂未填写' }}</div>
      </div>
    </div>
    </div>
    <p v-if="failed || !dots.length" class="distribution-caption">
      {{ failed ? '地图数据暂时无法读取。' : '暂无产地数据' }}
    </p>
  </section>
  <Teleport v-if="!expanded" to="body">
    <dialog ref="viewer" class="distribution-dialog" aria-label="农产品分布大地图" @close="afterClose" @click="$event.target===viewer && closeViewer()">
      <div class="map-window-controls">
        <button type="button" aria-label="关闭大地图" autofocus @click="closeViewer">×</button>
      </div>
      <FarmerMap v-if="viewerOpen" expanded :initial-grouping="grouping"/>
    </dialog>
  </Teleport>
</template>

<style>
.workspace .map-surface .map-open-overlay { position:absolute; inset:0; width:100%; height:100%; padding:0; border:0; border-radius:0; background:transparent; cursor:zoom-in; }
.workspace .map-surface .map-open-overlay:hover { background:transparent; }
.distribution-dialog { width:min(1240px,96vw); height:min(900px,92dvh); max-width:none; max-height:none; padding:24px; border:1px solid #cbd8c5; border-radius:6px; background:#fffefa; color:#234b36; box-shadow:0 16px 60px #16332340; }
.distribution-dialog::backdrop { background:#14251e88; }
.map-window-controls { display:flex; justify-content:flex-end; gap:8px; margin-bottom:8px; }
.map-window-controls button { font-size:14px; border-radius:3px; }
.map-window-controls button:last-child { font-size:24px; line-height:1; width:36px; padding:4px; }
.distribution-dialog .expanded-map { display:flex; flex-direction:column; height:calc(100% - 44px); border:0; background:transparent; }
.expanded-map .workspace-panel-title { display:flex; align-items:center; flex-wrap:wrap; gap:16px; padding:0 0 16px; }
.expanded-map h2 { margin:0; font-size:22px; }
.expanded-map .map-zoom-controls { display:flex; align-items:center; gap:8px; margin-left:auto; }
.map-zoom-controls button { height:36px; min-width:36px; padding:4px 10px; border-radius:3px; }
.map-zoom-controls output { min-width:52px; text-align:center; font-size:14px; font-variant-numeric:tabular-nums; }
.expanded-map .map-viewport { display:flex; flex:1; align-items:center; justify-content:center; overflow:hidden; min-height:0; border:1px solid #e1e8dc; background:#f8faf5; }
.expanded-map .map-viewport.can-pan { cursor:grab; touch-action:none; }
.expanded-map .map-viewport.can-pan:active { cursor:grabbing; }
.expanded-map .map-surface { flex:none; margin:0; width:min(100%,calc((92dvh - 190px)*740/673)); transform-origin:center; }
.expanded-map .map-surface canvas { pointer-events:none; user-select:none; }
.expanded-map .map-dot { z-index:1; }
@media(max-width:640px) {
  .distribution-dialog { padding:12px; width:96vw; height:94dvh; }
  .expanded-map h2 { font-size:18px; }
  .expanded-map .workspace-panel-title { gap:12px; }
  .expanded-map .map-zoom-controls { margin-left:0; width:100%; }
  .expanded-map .map-surface { width:100%; }
}
</style>
