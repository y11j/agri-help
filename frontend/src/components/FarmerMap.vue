<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, useId } from 'vue';
import { api } from '../api.js';
import { cities, provinces, cityName } from '../regions.js';
import UserAvatar from './UserAvatar.vue';
const props = defineProps({ expanded:Boolean });
const emit = defineEmits(['farmer']);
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
  if(!props.expanded||zoom.value===1||event.button!==0||event.target.closest('button, [role=button]'))return;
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


const width=740, height=673;
const outline=ref([]), rows=ref([]), failed=ref(false), loading=ref(true);
const hovered=ref(''), selected=ref(''), selectedCity=ref('');
const farmers=ref([]), total=ref(0), page=ref(1), listLoading=ref(false), listError=ref('');
let request=0;
// The bundled outline preserves the national administrative-code order; the last entry is the maritime boundary.
const codes=['11','12','13','14','15','21','22','23','31','32','33','34','35','36','37','41','42','43','44','45','46','50','51','52','53','54','61','62','63','64','65','71','81','82'];
const names=new Map(provinces.map(p=>[p.code.slice(0,2),p.name]));
const palette=['#eef1eb','#cce0bb','#9bc58b','#66a56a','#397a50','#20543b'];
function project([x,y]) { return [x*Math.cos(37*Math.PI/180),-y]; }
function fit(rings,box,padding=12) {
 const points=rings.flat().map(project);
 const xs=points.map(p=>p[0]),ys=points.map(p=>p[1]);
 const left=Math.min(...xs),right=Math.max(...xs),top=Math.min(...ys),bottom=Math.max(...ys);
 const scale=Math.min((box.w-2*padding)/(right-left),(box.h-2*padding)/(bottom-top));
 return coord=>{const [x,y]=project(coord);return [box.x+box.w/2+(x-(left+right)/2)*scale,box.y+box.h/2+(y-(top+bottom)/2)*scale];};
}
function path(rings,transform) {return rings.map(r=>r.map((v,i)=>(i?'L':'M')+transform(v).join(',')).join(' ')+'Z').join(' ');}
const mapData=computed(()=>{
 if(!outline.value.length)return [];
 const main=outline.value.flat().filter(r=>r.some(p=>p[1]>=18));
 const south=outline.value.flat().filter(r=>r.every(p=>p[1]<18));
 const transform=fit(main,{x:0,y:0,w:width,h:height});
 const inset=fit(south,{x:665,y:513,w:67,h:123},9);
 const counts=new Map();
 for(const row of rows.value){const key=row.city_code.slice(0,2);counts.set(key,(counts.get(key)||0)+row.count);}
 return outline.value.map((rings,index)=>{
  const code=codes[index]||'';
  const count=counts.get(code)||0;
  const region=provinces.find(p=>p.code.startsWith(code));
  return {code,name:names.get(code)||'',count,
   color:palette[count===0?0:count===1?1:count<=5?2:count<=10?3:count<=20?4:5],
   d:path(rings.filter(r=>r.some(p=>p[1]>=18)),transform)+path(rings.filter(r=>r.every(p=>p[1]<18)),inset),
   center:region?transform(region.center):[0,0]};
 });
});
const hoverRegion=computed(()=>mapData.value.find(p=>p.code && p.code===hovered.value));
const currentRegion=computed(()=>mapData.value.find(p=>p.code && p.code===selected.value));
function cityCounts(code) {
 const counts=new Map(rows.value.map(row=>[row.city_code,row.count]));
 const result=cities.filter(city=>city.code.startsWith(code)).map(city=>({...city,count:counts.get(city.code)||0}));
 const provinceCode=code+'0000';
 if(counts.get(provinceCode) && !result.some(city=>city.code===provinceCode))result.unshift({code:provinceCode,name:'仅登记省份',count:counts.get(provinceCode)});
 return result.sort((a,b)=>b.count-a.count||a.code.localeCompare(b.code));
}
async function loadFarmers(more=false) {
 const token=++request;listLoading.value=true;listError.value='';
 const next=more?page.value+1:1;
 try {
  const result=await api('/market/farmers?'+new URLSearchParams({province:selected.value,city:selectedCity.value,page:next}));
  if(token!==request)return;
  farmers.value=more?[...farmers.value,...result.items]:result.items;total.value=result.total;page.value=next;
 }catch(error){if(token===request)listError.value=error.message;}
 finally {if(token===request)listLoading.value=false;}
}
function chooseProvince(code) {selected.value=code;selectedCity.value='';farmers.value=[];total.value=0;loadFarmers();}
function chooseCity(code) {selectedCity.value=code;farmers.value=[];total.value=0;loadFarmers();}
function visitFarmer(id) {if(viewerOpen.value)closeViewer();emit('farmer',id);}
async function refresh(){failed.value=false;try{rows.value=await api('/market/distribution');}catch{failed.value=true;}finally{loading.value=false;}}
onMounted(async()=>{
 window.addEventListener('farmer-region-changed',refresh);refresh();
 try {const r=await fetch('/china-outline.json');if(!r.ok)throw Error();outline.value=await r.json();}catch{failed.value=true;}
});
onUnmounted(()=>{request++;if(viewerOpen.value)afterClose();window.removeEventListener('farmer-region-changed',refresh);});
</script>

<template>
 <section class="workspace-map workspace-panel heatmap-panel" :class="{'expanded-map':expanded}" :aria-labelledby="titleId">
  <div class="workspace-panel-title">
   <h2 :id="titleId">全国农户分布</h2>
   <button v-if="!expanded" type="button" class="heatmap-enlarge" @click="openViewer">查看大图</button>
   <div v-else class="map-zoom-controls" role="group" aria-label="地图缩放">
    <button type="button" aria-label="缩小地图" :disabled="zoom<=1" @click="changeZoom(-.25)">−</button><output>{{ Math.round(zoom*100) }}%</output>
    <button type="button" aria-label="放大地图" :disabled="zoom>=4" @click="changeZoom(.25)">＋</button><button type="button" @click="resetView">复位</button>
   </div>
  </div>
  <div class="heatmap-layout">
   <div class="heatmap-chart" @mouseleave="hovered=''">
    <div class="map-viewport" :class="{'can-pan':expanded&&zoom>1}" @pointerdown="startDrag" @pointermove="moveDrag" @pointerup="endDrag" @pointercancel="endDrag" @wheel="wheelZoom">
     <div class="map-surface" :style="expanded?{transform:`translate(${offset.x}px,${offset.y}px) scale(${zoom})`}:undefined">
      <svg class="province-heatmap" :viewBox="`0 0 ${width} ${height}`" aria-label="中国各省农户数量热力图">
       <g v-for="region in mapData" :key="region.code||'boundary'">
        <path :d="region.d" :fill="region.code?region.color:'none'" :class="{'heatmap-province':region.code,'heatmap-selected':selected===region.code}" stroke="#fffefa" stroke-width="1.1"
         :role="region.code?'button':undefined" :tabindex="region.code?0:undefined" :aria-label="region.code?`${region.name}，${region.count}户，查看农户列表`:undefined"
         @mouseenter="hovered=region.code" @focus="hovered=region.code" @blur="hovered=''" @click="region.code && chooseProvince(region.code)" @keydown.enter.prevent="region.code && chooseProvince(region.code)" @keydown.space.prevent="region.code && chooseProvince(region.code)"/>
        <text v-if="region.name" :x="region.center[0]" :y="region.center[1]" class="heatmap-province-label">{{ region.name.replace(/(?:壮族|回族|维吾尔)?自治区$|特别行政区$|省$|市$/g,'') }}</text>
       </g>
       <rect x="665" y="513" width="67" height="123" fill="none" stroke="#97af91"/>
      </svg>
     </div>
    </div>
    <div v-if="hoverRegion" class="heatmap-hover" @mouseenter="hovered=hoverRegion.code">
     <strong>{{ hoverRegion.name }} <span>{{ hoverRegion.count }} 户</span></strong>
     <div class="heatmap-city-counts"><span v-for="city in cityCounts(hoverRegion.code)" :key="city.code">{{ city.name }}<b>{{ city.count }} 户</b></span></div>
     <small>点击省份查看农户列表</small>
    </div>
    <div class="heatmap-legend"><span>农户数量</span><span v-for="(color,index) in palette" :key="color" class="heatmap-scale"><i :style="{background:color}"></i>{{ ['0','1','2–5','6–10','11–20','21+'][index] }}</span></div>
    <p v-if="failed" role="alert">地图数据暂时无法读取。<button type="button" @click="refresh">重试</button></p>
    <p v-else-if="loading" role="status">正在读取农户分布…</p>
   </div>
   <aside v-if="selected" class="heatmap-farmers" aria-label="地区农户列表" aria-live="polite">
    <div class="heatmap-list-heading"><h3>{{ currentRegion?.name }}</h3><button type="button" aria-label="关闭农户列表" @click="selected='';request++">×</button></div>
    <label>城市<select :value="selectedCity" @change="chooseCity($event.target.value)"><option value="">全部城市</option><option v-for="city in cityCounts(selected)" :key="city.code" :value="city.code">{{ city.name }}（{{ city.count }}户）</option></select></label>
    <p>{{ listLoading ? '正在读取…' : '共 '+total+' 位农户' }}</p>
    <p v-if="listError" role="alert">{{ listError }} <button type="button" @click="loadFarmers()">重试</button></p>
    <p v-else-if="!listLoading && !farmers.length">该地区暂无登记农户</p>
    <button v-for="farmer in farmers" :key="farmer.id" type="button" class="heatmap-farmer" @click="visitFarmer(farmer.id)">
     <UserAvatar :src="farmer.avatar"/><span><strong>{{ farmer.name }}</strong><small>{{ cityName(farmer.city_code) }}</small><small>{{ farmer.tags || '暂未填写作物' }}</small></span><span aria-hidden="true">›</span>
    </button>
    <button v-if="farmers.length<total" type="button" :disabled="listLoading" @click="loadFarmers(true)">加载更多</button>
   </aside>
  </div>
 </section>
 <Teleport v-if="!expanded" to="body">
  <dialog ref="viewer" class="distribution-dialog" aria-label="农户分布大地图" @close="afterClose" @click="$event.target===viewer && closeViewer()">
   <div class="map-window-controls"><button type="button" aria-label="关闭大地图" autofocus @click="closeViewer">×</button></div>
   <FarmerMap v-if="viewerOpen" expanded @farmer="visitFarmer"/>
  </dialog>
 </Teleport>
</template>
<style>
.workspace .map-surface .map-open-overlay { position:absolute; inset:0; width:100%; height:100%; padding:0; border:0; border-radius:0; background:transparent; cursor:zoom-in; }
.workspace .map-surface .map-open-overlay:hover { background:transparent; }
.distribution-dialog { box-sizing:border-box; width:min(1240px,calc(100vw - 48px)); height:min(900px,92dvh); max-width:none; max-height:none; padding:24px; border:1px solid #cbd8c5; border-radius:6px; background:#fffefa; color:#234b36; box-shadow:0 16px 60px #16332340; }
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

.expanded-map .map-dot { z-index:1; }
@media(max-width:640px) {
  .distribution-dialog { padding:12px; width:96vw; height:94dvh; }
  .expanded-map h2 { font-size:18px; }
  .expanded-map .workspace-panel-title { gap:12px; }
  .expanded-map .map-zoom-controls { margin-left:0; width:100%; }
  .expanded-map .map-surface { width:100%; }
}

.heatmap-layout { display:flex; min-height:0; gap:16px; flex:1; }
.heatmap-chart { position:relative; flex:1; min-width:0; }
.province-heatmap { display:block; width:100%; height:auto; }
.heatmap-province { cursor:pointer; transition:fill .15s; }
.heatmap-province:hover,.heatmap-province:focus,.heatmap-selected { stroke:#e5bc49; stroke-width:2.5; outline:none; filter:brightness(1.08); }
.heatmap-province-label { font:600 12px 'Microsoft YaHei',sans-serif; fill:#203c2a; stroke:#fffefa; stroke-width:2px; paint-order:stroke; pointer-events:none; }
.heatmap-hover { position:absolute; top:8px; right:8px; z-index:4; width:220px; padding:12px; background:#fffefaf5; border:1px solid #d3dfcb; border-radius:6px; box-shadow:0 4px 16px #203c2a20; font-size:12px; }
.heatmap-hover strong { display:flex; justify-content:space-between; gap:8px; }
.heatmap-city-counts { max-height:160px; overflow:auto; margin:8px 0; }
.heatmap-city-counts>span { display:flex; justify-content:space-between; gap:12px; padding:4px 0; }
.heatmap-city-counts b { font-weight:500; white-space:nowrap; }
.heatmap-hover small { color:#748369; }
.heatmap-legend { display:flex; align-items:center; justify-content:center; gap:4px; padding:8px 0; font-size:11px; color:#64775b; }
.heatmap-legend i { width:20px; height:10px; }
.heatmap-legend span { margin:0 3px; }.heatmap-legend .heatmap-scale { display:inline-flex; align-items:center; gap:3px; }.heatmap-legend { flex-wrap:wrap; }
.heatmap-farmers { width:260px; min-width:0; max-height:560px; overflow:auto; padding:14px; border:1px solid #dce5d5; border-radius:6px; background:#fffefa; }
.heatmap-list-heading { display:flex; align-items:center; justify-content:space-between; }
.heatmap-list-heading h3 { margin:0; font-size:16px; }
.heatmap-farmers label,.heatmap-farmers p { font-size:12px; }
.heatmap-farmers select { width:100%; margin:6px 0 0; }
.heatmap-farmer { display:flex; gap:10px; align-items:center; width:100%; border:0; border-bottom:1px solid #e6ecdf; border-radius:0; padding:12px 0; background:transparent; text-align:left; }
.heatmap-farmer>span:nth-child(2) { flex:1; min-width:0; }
.heatmap-farmer strong,.heatmap-farmer small { display:block; overflow-wrap:anywhere; }
.heatmap-farmer strong { font-size:13px; }.heatmap-farmer small { font-size:11px; color:#78866d; margin-top:4px; }
.heatmap-panel .heatmap-enlarge { font-size:12px; padding:5px 10px; margin-left:auto; }
.heatmap-panel:not(.expanded-map) .heatmap-layout { flex-direction:column; }
.heatmap-panel:not(.expanded-map) .heatmap-farmers { width:100%; max-height:300px; box-sizing:border-box; }
.expanded-map .heatmap-chart { display:flex; flex-direction:column; }
.expanded-map .map-viewport { min-height:0; }
@media(max-width:760px) { .expanded-map .heatmap-layout { flex-direction:column; overflow:auto; }.expanded-map .heatmap-farmers { width:auto; max-height:280px; flex-shrink:0; }.expanded-map .heatmap-chart { flex:none; } }
</style>
