<script setup>
import { requestConfirmation } from '../confirmation.js';
import UserAvatar from './UserAvatar.vue';
import RegionSelect from './RegionSelect.vue';
import ChineseDateInput from './ChineseDateInput.vue';
import DemandReviewRow from './DemandReviewRow.vue';
import InfoTip from './InfoTip.vue';
import { computed, nextTick, onMounted, onUnmounted, ref, useId, watch } from 'vue';
import PageHeading from './PageHeading.vue';
import ReviewDialog from './ReviewDialog.vue';
import AiReviewPanel from './AiReviewPanel.vue';
import ProductIdentity from './ProductIdentity.vue';
import ProductCard from './ProductCard.vue';
import QuantityInput from './QuantityInput.vue';
import HomeIcon from './HomeIcon.vue';
import ExpiryBadge from './ExpiryBadge.vue';
import { api } from '../api.js';
import { chatState, sendChat } from '../chat.js';
import { cityName } from '../regions.js';

const props = defineProps({
  page: String, embedded: Boolean, overlayOpen: Boolean, keyword: String, user: Object, context: Object, categories: Array, today: String, dateTime: Function
});
const money = value => Number(value).toFixed(2);
const crop = () => '🌱';
const supplyStatus = () => '正在供应';
const emit = defineEmits(['chat', 'product', 'application', 'unread', 'farmer']);
const scope = ref(props.page === 'demandReview' ? 'review' : props.context?.own ? 'mine' : 'public');
const reviewForm = ref({ keyword:'', region:'', since:'', status:'' });
const reviewFilters = ref({ keyword:'', region:'', since:'', status:'' });
const reviewCategory = ref(0);
const entries = ref([]);
const inboxTotal = ref(0);
const unreadOnly = ref(false);
const inboxEntries = computed(() => unreadOnly.value ? entries.value.filter(item => !item.read_at) : entries.value);
const thread = ref(null);
let disposed=false,collectionRequest=0,farmerRequest=0,peersRequest=0;
const notificationDemandId=ref(null);
const collectionKey=()=>JSON.stringify([props.page,scope.value,props.keyword || props.context?.keyword || '',props.user?.id,scope.value==='review' ? reviewFilters.value : null,reviewCategory.value]);
const notificationIcons = { CHAT: '☏', PRODUCT: '▱', DEMAND: '▤', APPLICATION: '▣' };

const error = ref('');
const busy = ref(false);
const hasMore = ref(false);
const demandOpen = ref(false);
const blankDemand = () => ({ category_id: props.categories[0]?.id, unit: '斤', deadline: props.today, delivery_region:'' });
const demandForm = ref(blankDemand());
const expandedDemands = ref(new Set());
const demandEditor = ref(null);
function newDemand() {
  if (demandOpen.value && !demandForm.value.id) { demandOpen.value=false; return; }
  demandForm.value=blankDemand();demandOpen.value=true;
}
async function editDemand(demand) {
  await action(async () => {
    demandForm.value={...await api('/demands/'+demand.id)};
    demandOpen.value=true;
    await nextTick();demandEditor.value?.scrollIntoView({behavior:'smooth',block:'start'});
  });
}
async function closeDemand(demand) {
  if (!(await requestConfirmation('关闭“'+demand.name+'”后不再公开，也不能修改。已有私聊和订单将保留。确认关闭？'))) return;
  await action(async () => {
    await api('/demands/'+demand.id+'/close','POST');
    if (demandForm.value.id===demand.id) {demandOpen.value=false;demandForm.value=blankDemand();}
    await listDemands();
  });
}
function toggleDemand(id) {
  const next=new Set(expandedDemands.value);
  if(next.has(id))next.delete(id);else next.add(id);
  expandedDemands.value=next;
}
function demandLabel(demand) {
  if(demand.status==='APPROVED')return demand.deadline<props.today?'已截止':'采购中';
  return demandStatus[demand.status] || demand.status;
}
const reviewRequest = ref(null);
const farmer = ref(null);
const farmerTab = ref(props.context?.farmerTab === 'posts' ? 'posts' : 'supplies');
const farmerTabsId = useId();
const farmerCropTags = computed(() => [...new Set((farmer.value?.tags || '').split(/[,，、；;\s]+/).filter(Boolean))]);
async function farmerTabKeydown(event) {
  if(!['ArrowLeft','ArrowRight','Home','End'].includes(event.key))return;
  event.preventDefault();
  farmerTab.value=event.key==='Home' ? 'supplies' : event.key==='End' ? 'posts' : farmerTab.value==='supplies' ? 'posts' : 'supplies';
  await nextTick();
  document.getElementById(farmerTabsId+'-'+farmerTab.value+'-tab')?.focus();
}
const postBody = ref('');
const postImages = ref([]);
const postUploading = ref(false);
async function uploadPostImages(event) {
  const input=event.target, files=Array.from(input.files || []);
  if(!files.length)return;
  if(files.length+postImages.value.length>9){error.value='每条动态最多9张图片';input.value='';return;}
  if(files.some(file=>!['image/png','image/jpeg'].includes(file.type)||file.size>3*1024*1024)){
    error.value='请选择不超过3MB的 PNG 或 JPEG 图片';input.value='';return;
  }
  postUploading.value=true;error.value='';
  try{
    for(const file of files){const form=new FormData();form.append('file',file);const result=await api('/uploads','POST',form);postImages.value.push(result.url);}
  }catch(e){error.value=e.message;}
  finally{postUploading.value=false;input.value='';}
}
const peers = ref([]);
const peerSearch = ref('');
const visiblePeers = computed(() => {
  const term = peerSearch.value.trim().toLocaleLowerCase();
  return peers.value.filter(item => !term || (item.name + ' ' + (item.username || '')).toLocaleLowerCase().includes(term));
});
function composerKeydown(event) {
  if ((event.ctrlKey || event.metaKey) && event.key === 'Enter' && !event.isComposing) {
    event.preventDefault();
    send();
  }
}
const peer = ref(props.context?.peer || null);
const messages = ref([]);
const older = ref(false);
const chatBody = ref(props.context?.draft || '');
const attachment = ref(props.context?.attachment ?? props.context?.product?.id ?? '');
const shareables = ref(props.context?.product ? [props.context.product] : []);
const productSearch = ref('');
const productPickerOpen=ref(false), productSearchLoading=ref(false), productSearchError=ref('');
const productPicker=ref(null),productPickerToggle=ref(null);
function closeProductPickerOutside(event) {
  if(props.overlayOpen)return;
  if(productPickerOpen.value && !productPicker.value?.contains(event.target) && !productPickerToggle.value?.contains(event.target))productPickerOpen.value=false;
}
const selectedProduct=ref(props.context?.product || null);
const selectedProductUnavailable=ref(false);
let productSearchTimer, productSearchRequest=0;
function chooseProduct(product){ selectedProduct.value=product;selectedProductUnavailable.value=false; attachment.value=product.id; productPickerOpen.value=false; }
function viewPickerProduct(product){ emit('product',product); }
function removeProduct(){ selectedProduct.value=null;selectedProductUnavailable.value=false; attachment.value=''; }
watch(productSearch,()=>{clearTimeout(productSearchTimer);productSearchTimer=setTimeout(()=>loadShareables(),250);});
defineExpose({
  refreshVisibleData,
  refreshDemands: () => action(() => listDemands()),
  navigationContext: () => ({ ...props.context, farmerTab:farmerTab.value, peer: peer.value, draft: chatBody.value, attachment: attachment.value, product:selectedProduct.value })
});
let refreshTimer;
async function loadChatPeers() {
  const request=++peersRequest,account=props.user?.id;
  const [list,unread]=await Promise.all([api('/chats'),api('/chats/unread')]);
  if(disposed || request!==peersRequest || account!==props.user?.id)return;
  const counts=new Map(unread.peers.map(item=>[item.peer_id,item.unread]));
  peers.value=list.map(item=>({...item,unread:counts.get(item.id)||0}));
}
async function markDisplayedChatRead() {
  if(disposed || props.page!=='chats' || document.hidden || !peer.value || !messages.value.length)return;
  const selected=peer.value.id;
  await api('/chats/'+selected+'/read','POST',{through:messages.value.at(-1).id});
  window.dispatchEvent(new Event('chat-read'));
  await loadChatPeers();
}
function chatVisibilityChanged() {if(!document.hidden)markDisplayedChatRead().catch(()=>{});}
function receiveMessage(event) {
  if (props.page !== 'chats') return;
  const message = event.detail;
  const belongs = peer.value && ((message.sender_id === props.user.id && message.recipient_id === peer.value.id) || (message.recipient_id === props.user.id && message.sender_id === peer.value.id));
  if (belongs && !messages.value.some(item => item.id === message.id)) messages.value = [...messages.value, message].sort((a,b) => a.id-b.id);
  if(belongs)markDisplayedChatRead().catch(()=>{});
  clearTimeout(refreshTimer);
  refreshTimer = setTimeout(() => loadChatPeers().catch(() => {}), 150);
}
function reconnected() {
  if (props.page === 'chats') loadMessages().catch(failure => error.value = failure.message);
}

watch(() => messages.value.at(-1)?.id, async () => {
  const before = thread.value;
  if (!before || before.scrollHeight - before.scrollTop - before.clientHeight < 100) {
    await nextTick();
    if (thread.value) thread.value.scrollTop = thread.value.scrollHeight;
  }
}, { flush: 'pre' });


async function action(operation) {
  if (busy.value) return;
  busy.value = true;
  error.value = '';
  try {
    await operation();
  } catch (failure) {
    error.value = failure.message;
  } finally {
    busy.value = false;
  }
}

async function listDemands(more = false) {
  const request=++collectionRequest,key=collectionKey();
  const query = demandQuery();
  if (more) query.set('before', entries.value.at(-1).id);
  const result = await api('/demands?' + query);
  if(disposed || request!==collectionRequest || key!==collectionKey())return;
  entries.value = more ? [...entries.value, ...result] : result;
  hasMore.value = result.length === 30;
}

function demandQuery() {
  const query=new URLSearchParams({scope:scope.value,keyword:scope.value==='review' ? reviewFilters.value.keyword : props.keyword || props.context?.keyword || ''});
  if(scope.value==='review'){
    if(reviewCategory.value)query.set('category_id',reviewCategory.value);
    if(reviewFilters.value.region)query.set('delivery_region',reviewFilters.value.region);
    if(reviewFilters.value.since)query.set('since',reviewFilters.value.since);
    if(reviewFilters.value.status)query.set('status',reviewFilters.value.status);
  }
  return query;
}
function searchReviewDemands() {
  reviewFilters.value={keyword:reviewForm.value.keyword.trim(),region:reviewForm.value.region.trim(),since:reviewForm.value.since,status:reviewForm.value.status};
  action(() => listDemands());
}
function resetReviewDemands() {
  reviewForm.value={keyword:'',region:'',since:'',status:''};reviewFilters.value={...reviewForm.value};reviewCategory.value=0;
  action(() => listDemands());
}
function chooseReviewCategory(id) { reviewCategory.value=id;action(() => listDemands()); }

watch(() => props.keyword, () => {
  if (props.page === 'demands') listDemands().catch(failure=>error.value=failure.message);
});

async function submitDemand() {
  await action(async () => {
    const id=demandForm.value.id;
    if(id && !(await requestConfirmation('保存后需求将重新审核，审核通过前不公开。确认提交？')))return;
    await api('/demands'+(id?'/'+id:''), id?'PUT':'POST', demandForm.value);
    demandOpen.value = false;
    demandForm.value = blankDemand();
    scope.value = 'mine';
    await listDemands();
  });
}

function review(demand, result, event) {
  if (!busy.value) reviewRequest.value = { demand, result, anchor:event?.currentTarget.closest('.audit-demand, .demand-review-note') };
}
async function submitReview(comment) {
  const { demand, result } = reviewRequest.value;
  await api('/demands/' + demand.id + '/review', 'POST', { result, comment });
}
async function reviewCompleted() {
  reviewRequest.value = null;
  await action(() => listDemands());
}

async function listInbox(more = false) {
  const request=++collectionRequest,key=collectionKey();
  const query = more ? '?before=' + entries.value.at(-1).id : '';
  const result = await api('/inbox' + query);
  if(disposed || request!==collectionRequest || key!==collectionKey())return;
  entries.value = more ? [...entries.value, ...result.items] : result.items;
  hasMore.value = result.items.length === 50;
  inboxTotal.value = result.unread;
  emit('unread', result.unread);
}

async function markAllInboxRead() {
  await action(async()=>{
    await api('/inbox/read-all','POST');
    await listInbox();
    window.dispatchEvent(new Event('inbox-read'));
  });
}

async function openNotification(notification) {
  await action(async () => {
    if (!notification.read_at) {
      await api('/inbox/' + notification.id + '/read', 'POST');
      notification.read_at = new Date().toISOString();
      const result = await api('/inbox');
      inboxTotal.value = result.unread;
      emit('unread', result.unread);
    }
    if (notification.kind === 'PRODUCT') emit('product', { id: notification.target_id });
    if (notification.kind === 'CHAT') emit('chat', { id: notification.target_id, name: notification.message.split(' 发来')[0] });
    if (notification.kind === 'APPLICATION') emit('application', notification.target_id);
    if (notification.kind === 'DEMAND') {
      collectionRequest++;
      notificationDemandId.value=notification.target_id;
      const demand = await api('/demands/' + notification.target_id);
      entries.value = [demand];
      hasMore.value = false;
      scope.value = 'notification';
    }
  });
}

async function loadMessages(before = null) {
  const selected = peer.value?.id;
  if (!selected) return;
  const result = await api('/chats/' + selected + (before ? '?before=' + before : ''));
  if (disposed || selected !== peer.value?.id) return;
  if (before || messages.value.length <= 50) older.value = result.length === 50;
  const merged = new Map(messages.value.map(message => [message.id, message]));
  for (const message of result) merged.set(message.id, message);
  messages.value = [...merged.values()].sort((a,b) => a.id-b.id);
  await markDisplayedChatRead();
}

async function loadShareables(options={}) {
  const silent=options.silent===true;
  if(!silent)clearTimeout(productSearchTimer);
  if(!peer.value)return;
  const request=++productSearchRequest, peerId=peer.value.id,term=productSearch.value.trim(),selectedId=attachment.value;
  const current=()=>!disposed && request===productSearchRequest && peerId===peer.value?.id && term===productSearch.value.trim();
  if(!silent)productSearchLoading.value=true;
  productSearchError.value='';
  try{
    const result=await api('/chats/'+peerId+'/products?name='+encodeURIComponent(term));
    if(!current())return;
    shareables.value=result;
    if(selectedId && selectedId===attachment.value){
      const match=result.find(p=>p.id===selectedId);
      if(match){selectedProduct.value=match;selectedProductUnavailable.value=false;}
      else {
        try {
          const detail=await api('/products/'+selectedId);
          if(current() && selectedId===attachment.value){selectedProduct.value=detail;selectedProductUnavailable.value=detail.status!=='APPROVED' || Number(detail.quantity)<=0 || detail.supply_date<props.today;}
        }catch(error){if(current() && selectedId===attachment.value && [403,404].includes(error.status))selectedProductUnavailable.value=true;}
      }
    }
  }catch(e){if(current() && !silent){productSearchError.value=e.message;shareables.value=[];}}
  finally{if(request===productSearchRequest)productSearchLoading.value=false;}
}

async function pickPeer(selected) {
  await action(async () => {
    peer.value = selected;
    if (thread.value) thread.value.scrollTop = thread.value.scrollHeight;
    messages.value = [];
    attachment.value = '';
    selectedProduct.value=null;
    productPickerOpen.value=false;
    shareables.value=[];
    productSearch.value = '';
    chatBody.value = '';
    await Promise.all([loadMessages(), loadShareables()]);
  });
}

async function send() {
  if (busy.value || !peer.value || (attachment.value && selectedProductUnavailable.value) || (!chatBody.value.trim() && !attachment.value)) return;
  await action(async () => {
    await sendChat(peer.value.id, {
      body: chatBody.value, product_id: attachment.value || null
    });
    chatBody.value = '';
    attachment.value = '';
    selectedProduct.value=null;
    await loadMessages();
    await loadChatPeers();
    await nextTick();
    if (thread.value) thread.value.scrollTop = thread.value.scrollHeight;
  });
}

async function post() {
  if(postUploading.value)return;
  await action(async () => {
    await api('/farmers/posts', 'POST', { body: postBody.value, images:postImages.value });
    postBody.value = '';
    postImages.value = [];
    await loadFarmer();
  });
}

async function loadFarmer() {
  const request=++farmerRequest,id=props.context?.farmerId;
  const data=await api('/farmers/'+id);
  if(!disposed && request===farmerRequest && id===props.context?.farmerId)farmer.value=data;
}

async function refreshCollection(inbox) {
  const request=++collectionRequest,key=collectionKey(),pageSize=inbox?50:30,pages=Math.max(1,Math.ceil(entries.value.length/pageSize));
  const items=[];
  let cursor=null,lastSize=0,unread=0;
  for(let page=0;page<pages;page++){
    const query=inbox ? new URLSearchParams() : demandQuery();
    if(cursor)query.set('before',cursor);
    const result=await api((inbox?'/inbox':'/demands')+'?'+query);
    if(disposed || request!==collectionRequest || key!==collectionKey())return;
    const batch=inbox?result.items:result;
    if(page===0 && inbox)unread=result.unread;
    items.push(...batch);lastSize=batch.length;
    if(lastSize<pageSize)break;
    cursor=batch.at(-1).id;
  }
  if(disposed || request!==collectionRequest || key!==collectionKey())return;
  entries.value=[...new Map(items.map(item=>[item.id,item])).values()];hasMore.value=lastSize===pageSize;
  if(inbox){inboxTotal.value=unread;emit('unread',unread);}
}

async function refreshVisibleData() {
  if(busy.value || disposed)return;
  if(scope.value==='notification'){
    const id=notificationDemandId.value || entries.value[0]?.id,request=++collectionRequest;
    if(!id)return;
    try{const data=await api('/demands/'+id);if(!disposed && request===collectionRequest && scope.value==='notification'){entries.value=[data];if(error.value==='该采购需求已关闭或失效。')error.value='';}}
    catch(failure){if(!disposed && request===collectionRequest && [403,404].includes(failure.status)){entries.value=[];error.value='该采购需求已关闭或失效。';}}
  }else if(['demands','demandReview'].includes(props.page))await refreshCollection(false);
  else if(props.page==='inbox')await refreshCollection(true);
  else if(props.page==='farmer')await loadFarmer();
  else if(props.page==='chats')await Promise.all([loadChatPeers(),peer.value?loadShareables({silent:true}):Promise.resolve(),peer.value?loadMessages():Promise.resolve()]);
}

onMounted(async () => {
  document.addEventListener('visibilitychange',chatVisibilityChanged);
  document.addEventListener('pointerdown',closeProductPickerOutside,true);
  window.addEventListener('chat-message', receiveMessage);
  window.addEventListener('chat-ready', reconnected);
  await action(async () => {
    if (['demands', 'demandReview'].includes(props.page)) await listDemands();
    if (props.page === 'inbox') await listInbox();
    if (props.page === 'farmer') await loadFarmer();
    if (props.page === 'chats') {
      await loadChatPeers();
      const existing = peers.value.find(item => item.id === peer.value?.id);
      if (existing) peer.value = existing;
      if (peer.value) await Promise.all([loadMessages(), loadShareables()]);
    }
  });
  if (props.page === 'inbox' && props.context?.notification) {
    const item = entries.value.find(entry => entry.id === props.context.notification.id) || props.context.notification;
    await openNotification(item);
  }
});
onUnmounted(() => {
  disposed=true;collectionRequest++;farmerRequest++;
  document.removeEventListener('visibilitychange',chatVisibilityChanged);
  document.removeEventListener('pointerdown',closeProductPickerOutside,true);
  clearTimeout(productSearchTimer);
  productSearchRequest++;
  clearTimeout(refreshTimer);
  window.removeEventListener('chat-message', receiveMessage);
  window.removeEventListener('chat-ready', reconnected);
});

async function returnToInbox() {
  await action(async () => {
    scope.value = 'public';
    await listInbox();
  });
}

const demandStatus = { PENDING: '待审核', APPROVED: '采购中', REJECTED: '已驳回', CLOSED:'已关闭' };
</script>

<template>
  <section class="marketplace-desk" :class="{ 'embedded-desk': embedded }">
    <p v-if="error" class="market-error" role="alert">{{ error }}</p>

    <template v-if="page === 'demands' || page === 'demandReview' || scope === 'notification'">
      <PageHeading v-if="!embedded && scope === 'notification'" title="采购需求通知">
        <button class="outline" @click="returnToInbox">返回收件箱</button>
      </PageHeading>
      <div v-if="!embedded && page==='demands'" class="demand-toolbar">
        <div class="demand-toolbar-actions">
          <button type="button" class="inbox-refresh" title="刷新列表" aria-label="刷新列表" :aria-busy="busy" :disabled="busy" @click="action(() => listDemands())"><HomeIcon name="refresh"/></button>
          <button v-if="!embedded && context?.own && page === 'demands' && user?.role === 'BUYER'" type="button" class="primary" :disabled="busy" @click="newDemand">{{ demandOpen && !demandForm.id ? '收起表单' : '＋ 发布采购需求' }}</button>
        </div>
      </div>
      <section v-if="page==='demandReview'" class="subpage-panel demand-review-catalog" aria-label="采购需求审核">
        <form class="supply-search" role="search" @submit.prevent="searchReviewDemands">
          <div class="supply-search-main"><span class="search-icon" aria-hidden="true"></span>
            <input v-model="reviewForm.keyword" aria-label="搜索采购需求名称" placeholder="搜索采购需求名称" maxlength="100"></div>
          <div class="supply-search-filters">
            <RegionSelect v-model="reviewForm.region" label="收货地区" placeholder="收货地区"/>
            <ChineseDateInput v-model="reviewForm.since"/>
            <select v-model="reviewForm.status" aria-label="需求状态">
              <option value="">全部状态</option><option value="PENDING">待审核</option>
              <option value="APPROVED">采购中</option><option value="REJECTED">已驳回</option><option value="CLOSED">已关闭</option>
            </select>
          </div>
          <button class="primary" type="submit" :disabled="busy">搜索</button>
          <button class="text-btn" type="button" :disabled="busy" @click="resetReviewDemands">重置</button>
        </form>
        <div class="category-tabs">
          <button type="button" :class="{selected:!reviewCategory}" :disabled="busy" @click="chooseReviewCategory(0)">全部农产品</button>
          <button v-for="category in categories" :key="category.id" type="button" :class="{selected:reviewCategory===category.id}" :disabled="busy" @click="chooseReviewCategory(category.id)">{{ category.name }}</button>
          <span class="review-pending-count" role="status">已加载 <strong>{{ entries.length }}</strong> 条</span>
        </div>
        <AiReviewPanel compact kind="DEMAND" @changed="action(() => listDemands())"/>
        <div class="demand-review-list">
          <DemandReviewRow v-for="demand in entries" :key="demand.id" :demand="demand" :date-time="dateTime" :busy="busy"
            :expanded="expandedDemands.has(demand.id)" @toggle="toggleDemand" @review="review"/>
        </div>
        <div v-if="!entries.length" class="subpage-empty"><strong>{{ busy ? '正在读取需求…' : '暂无符合条件的待审需求' }}</strong></div>
        <button v-if="hasMore" type="button" class="outline subpage-more" :disabled="busy" @click="action(() => listDemands(true))">加载更多</button>
      </section>
      <template v-else>
      <form v-if="!embedded && context?.own && demandOpen" ref="demandEditor" class="subpage-panel demand-editor" @submit.prevent="submitDemand">
        <h2>{{ demandForm.id ? '修改采购需求' : '发布采购需求' }}</h2>
        <InfoTip label="需求审核规则" :text="demandForm.id ? '修改后重新审核，审核通过前不公开。' : '填写所需农产和收货地区，审核通过后农户可以联系你。'"/>
        <div class="form-grid">
          <label>采购品名<input v-model="demandForm.name" required maxlength="100"></label>
          <label>类别<select v-model="demandForm.category_id" required>
            <option v-for="category in categories" :key="category.id" :value="category.id">{{ category.name }}</option>
          </select></label>
          <label>数量<QuantityInput v-model="demandForm.quantity" aria-label="数量" required/></label>
          <label>单位<input v-model="demandForm.unit" required maxlength="10"></label>
          <label>截止日期<input v-model="demandForm.deadline" type="date" :min="today" required></label>
          <label>收货地区<RegionSelect v-model="demandForm.delivery_region" value-mode="path" required label="收货地区" placeholder="选择或搜索收货地区"/></label>
        </div>
        <label>采购说明<textarea v-model="demandForm.description" required maxlength="1500" rows="3" placeholder="品种、规格及交货安排"></textarea></label>
        <div class="profile-form-actions"><button class="outline" type="button" :disabled="busy" @click="demandOpen = false">取消</button>
          <button class="primary" :disabled="busy">{{ busy ? '正在提交…' : demandForm.id ? '保存并重新提交审核' : '提交审核' }}</button></div>
      </form>
      <p v-if="embedded" class="demand-results-count">已展示 {{ entries.length }} 条采购需求</p>
      <div class="demand-grid">
        <article v-for="demand in entries" :key="demand.id" :data-demand-id="demand.id" class="subpage-panel demand-card">
          <div class="demand-card-heading">
            <h2><span class="demand-category">{{ demand.category_name }} · </span>{{ demand.name }}</h2>
            <span class="status-pill" :data-state="demand.status">{{ demandLabel(demand) }}</span>
          </div>
          <dl class="demand-metrics">
            <div><dt>意向采购</dt><dd class="demand-quantity">{{ demand.quantity }} <small>{{ demand.unit }}</small></dd></div>
            <div><dt>收货地区</dt><dd>{{ demand.delivery_region || '未填写' }}</dd></div>
            <div><dt>截止时间</dt><dd>{{ demand.deadline }}</dd><ExpiryBadge :end="demand.deadline" :status="demand.status" kind="demand" :today="today"/></div>
          </dl>
          <p :id="'demand-description-'+demand.id" class="preserve demand-description" :class="{'is-expanded':expandedDemands.has(demand.id)}">{{ demand.description }}</p>
          <div class="demand-card-footer">
            <div class="user-cell"><UserAvatar class="subpage-avatar" :src="demand.buyer_avatar"/>
              <span class="demand-buyer-copy"><strong :title="demand.buyer_name">{{ demand.buyer_name }}</strong><small class="demand-date">{{ demand.closed_at ? '关闭于 '+dateTime(demand.closed_at) : demand.updated_at ? '更新于 '+dateTime(demand.updated_at) : '发布于 '+dateTime(demand.created_at) }}</small></span></div>
            <div class="demand-card-actions">
              <button type="button" class="outline" :aria-expanded="expandedDemands.has(demand.id)" :aria-controls="'demand-description-'+demand.id" @click="toggleDemand(demand.id)">{{ expandedDemands.has(demand.id) ? '收起详情' : '查看详情' }}</button>
              <button v-if="user?.role === 'FARMER' && demand.status === 'APPROVED' && demand.deadline>=today" class="primary"
                @click="emit('chat', { id: demand.buyer_id, name: demand.buyer_name, avatar: demand.buyer_avatar })">私聊</button>
            </div>
          </div>
          <div v-if="!embedded && context?.own && page==='demands' && user?.id===demand.buyer_id && demand.status!=='CLOSED'" class="actions demand-owner-actions">
            <button type="button" class="outline" :disabled="busy" @click="editDemand(demand)">{{ demand.status==='REJECTED' ? '修改后重提' : '修改需求' }}</button>
            <button type="button" class="text-btn" :disabled="busy" @click="closeDemand(demand)">关闭需求</button>
          </div>
          <div v-if="user?.role === 'ADMIN' && demand.review_comment && scope !== 'public'" class="demand-review-note">
            <strong>审核意见</strong><p class="preserve">{{ demand.review_comment }}</p>
          </div>
          <div v-if="user?.role === 'ADMIN' && demand.status === 'PENDING'" class="demand-review-note">
            <div class="actions">
              <button class="primary" :disabled="busy" @click="review(demand, 'APPROVED',$event)">审核通过</button>
              <button class="outline" :disabled="busy" @click="review(demand, 'REJECTED',$event)">驳回</button>
            </div>
          </div>
        </article>
      </div>
      <div v-if="!entries.length" class="subpage-empty"><strong>{{ busy ? '正在读取需求…' : '暂无采购需求' }}</strong></div>
      <button v-if="hasMore" class="outline subpage-more" :disabled="busy" @click="action(() => listDemands(true))">加载更多</button>
      </template>
    </template>

    <template v-else-if="page === 'inbox'">
      <section class="subpage-panel inbox-list">
        <div class="inbox-toolbar">
        <div class="subpage-tabs">
          <button :class="{ selected: !unreadOnly }" @click="unreadOnly = false">全部消息</button>
          <button :class="{ selected: unreadOnly }" @click="unreadOnly = true">未读 <small>{{ inboxTotal }}</small></button>
        </div>
        <button type="button" class="inbox-refresh" title="刷新通知" aria-label="刷新通知" :aria-busy="busy" :disabled="busy" @click="action(listInbox)"><HomeIcon name="refresh"/></button>
        <button type="button" class="inbox-read-all" :disabled="busy || !inboxTotal" @click="markAllInboxRead">一键已读</button>
        </div>
        <button v-for="notification in inboxEntries" :key="notification.id" class="inbox-row"
          :class="{ unread: !notification.read_at }" :disabled="busy" @click="openNotification(notification)">
          <span class="inbox-row-icon" aria-hidden="true">{{ notificationIcons[notification.kind] || '✉' }}</span>
          <span class="inbox-row-content"><strong>{{ notification.message }}</strong></span>
          <time :datetime="notification.created_at">{{ dateTime(notification.created_at) }}</time>
          <span aria-hidden="true">›</span>
        </button>
        <div v-if="!inboxEntries.length" class="subpage-empty">
          <strong>{{ busy ? '正在读取通知…' : unreadOnly ? '当前列表没有未读消息' : '暂无站内通知' }}</strong>
        </div>
        <button v-if="hasMore" class="outline subpage-more" :disabled="busy" @click="action(() => listInbox(true))">加载更多</button>
      </section>
    </template>

    <template v-else-if="page === 'chats'">
      <p v-if="chatState.status !== 'online'" class="muted" role="status">{{ {online:'● 实时连接中',connecting:'正在连接…',reconnecting:'连接中断，正在重连…',offline:'尚未连接'}[chatState.status] }}</p>
      <div class="subpage-panel chat-workspace">
        <aside class="chat-contact-list" aria-label="会话列表">
          <div class="chat-list-heading"><h2>消息</h2><span>{{ peers.length }}</span></div>
          <label class="chat-contact-search"><HomeIcon name="search"/><input v-model="peerSearch" aria-label="搜索会话" placeholder="搜索联系人"></label>
          <div class="chat-contacts-scroll">
            <button v-if="peer && !peers.some(item => item.id === peer.id)" class="chat-contact selected" aria-pressed="true">
              <UserAvatar class="subpage-avatar" :src="peer.avatar"/><span class="chat-contact-copy"><strong>{{ peer.name }}</strong></span>
            </button>
            <button v-for="item in visiblePeers" :key="item.id" class="chat-contact"
              :class="{ selected: peer?.id === item.id }" :aria-pressed="peer?.id === item.id" :disabled="busy" @click="pickPeer(item)">
              <UserAvatar class="subpage-avatar" :src="item.avatar"/>
              <span class="chat-contact-copy"><strong>{{ item.name }}</strong><small>{{ item.username ? '@' + item.username : '' }}</small></span>
              <span v-if="item.unread" class="contact-unread-dot" aria-label="有未读消息"></span>
            </button>
            <div v-if="!visiblePeers.length && !peer" class="chat-list-empty"><HomeIcon name="chat"/><strong>{{ peerSearch ? '没有匹配的联系人' : '暂无会话' }}</strong></div>
          </div>
        </aside>
        <section v-if="peer" class="chat-thread" :aria-label="'与' + peer.name + '的会话'">
          <div class="chat-thread-heading">
            <component :is="user?.role === 'BUYER' ? 'button' : 'div'" class="chat-peer-profile"
              :type="user?.role === 'BUYER' ? 'button' : undefined"
              :aria-label="user?.role === 'BUYER' ? '查看' + peer.name + '的主页' : undefined"
              @click="user?.role === 'BUYER' && emit('farmer', peer.id)">
              <UserAvatar class="subpage-avatar" :src="peer.avatar"/>
              <span class="chat-peer-copy"><strong class="chat-peer-name">{{ peer.name }}</strong><span v-if="peer.username">@{{ peer.username }}</span></span>
            </component>
            <HomeIcon class="chat-header-icon" name="chat"/>
          </div>
          <div ref="thread" class="chat-messages" aria-label="聊天记录" aria-live="polite">
            <button v-if="older" class="text-btn earlier-messages" :disabled="busy" @click="action(() => loadMessages(messages[0].id))">查看更早消息</button>
            <article v-for="message in messages" :key="message.id" class="chat-message" :class="{ 'mine-message': message.sender_id === user.id }">
              <UserAvatar class="chat-message-avatar" :src="message.sender_id === user.id ? user.avatar : peer.avatar"/>
              <div class="chat-message-body">
                <div class="chat-message-meta"><strong>{{ message.sender_id === user.id ? '我' : peer.name }}</strong><time>{{ dateTime(message.created_at) }}</time></div>
                <div class="chat-bubble"><p v-if="message.body" class="preserve">{{ message.body }}</p>
                  <button v-if="message.product_id" type="button" class="chat-product-link rich-product-link" @click="emit('product', { id: message.product_id })"><ProductIdentity :product="message"/></button>
                </div>
              </div>
            </article>
            <div v-if="!messages.length" class="chat-conversation-start"><HomeIcon name="sprout"/><strong>从一句问候，开始对接</strong><span>可以沟通数量、价格和提货安排。</span></div>
          </div>
          <form class="chat-composer" @submit.prevent="send">
            <button ref="productPickerToggle" type="button" class="text-btn product-picker-toggle" :aria-expanded="productPickerOpen" @click="productPickerOpen=!productPickerOpen;productPickerOpen && loadShareables()"><HomeIcon name="basket"/>{{ attachment ? '更换商品' : '分享商品' }}</button>
            <div v-if="productPickerOpen" ref="productPicker" class="chat-product-picker">
              <input v-model="productSearch" aria-label="搜索当前农户商品" placeholder="搜索商品名称" maxlength="100" @keydown.enter.prevent="loadShareables" @keydown.esc.prevent.stop="productPickerOpen=false">
              <p v-if="productSearchLoading" role="status">加载中…</p>
              <p v-else-if="productSearchError" role="alert">{{ productSearchError }} <button type="button" @click="loadShareables">重试</button></p>
              <div v-else-if="shareables.length" class="chat-product-results" aria-label="商品搜索结果">
                <div v-for="product in shareables" :key="product.id" class="chat-product-option" role="group" :aria-label="product.name+'，商品'+product.id" @click="chooseProduct(product)">
                  <button type="button" class="product-pick-select" :aria-label="'选择'+product.name+'，商品'+product.id" @click.stop="chooseProduct(product)"><ProductIdentity :product="product" compact show-quantity show-number/></button>
                  <div class="product-pick-actions"><button type="button" class="text-btn product-pick-action" :disabled="busy" :aria-label="'查看'+product.name+'详情'" @click.stop="viewPickerProduct(product)">详情</button></div>
                </div>
              </div>
              <p v-else role="status">{{ productSearch.trim() ? '没有匹配的商品' : '暂无可分享商品' }}</p>
            </div>
            <div v-if="attachment && selectedProduct" class="chat-selected-product"><ProductIdentity :product="selectedProduct" compact :show-quantity="!selectedProductUnavailable" show-number/><button type="button" :disabled="busy" aria-label="移除已选商品" @click="removeProduct">×</button></div>
            <p v-if="attachment && selectedProductUnavailable" class="product-live-notice" role="alert">已选商品已下架、售罄或失效，请移除或更换商品后发送。</p>
            <textarea v-model="chatBody" aria-label="消息" placeholder="输入消息，聊聊供货与采购细节…" maxlength="1000" rows="3" @keydown="composerKeydown"></textarea>
            <div class="chat-composer-bottom"><InfoTip label="发送快捷键" text="Ctrl 或 Cmd + Enter 发送。"/><span class="chat-character-count">{{ chatBody.length }} / 1000</span><button class="primary chat-send-button" :disabled="busy || (attachment && selectedProductUnavailable) || chatState.status !== 'online' || (!chatBody.trim() && !attachment)">发送<HomeIcon name="send"/></button></div>
          </form>
        </section>
        <div v-else class="chat-empty"><span class="chat-empty-icon"><HomeIcon name="chat"/></span><h2>选择一个会话</h2></div>
      </div>
    </template>

    <template v-else-if="page === 'farmer' && farmer">
      <div class="subpage-panel farmer-home-profile">
      <div class="farmer-profile-header">
        <UserAvatar class="subpage-avatar" :src="farmer.avatar"/>
        <div class="farmer-profile-copy"><h1>{{ farmer.name }}</h1><p>@{{ farmer.username }}</p><p v-if="farmer.city_code" class="farmer-profile-location"><HomeIcon name="pin"/>{{ cityName(farmer.city_code) }}</p></div>
        <button v-if="user?.role === 'BUYER'" class="primary" @click="emit('chat', farmer)">私聊农户</button>
      </div>
        <div class="farmer-home-crops">
          <span class="farmer-crops-label">主要作物</span>
          <div v-if="farmerCropTags.length" class="crop-tags">
            <span v-for="tag in farmerCropTags" :key="tag" class="status-pill">{{ tag }}</span>
          </div>
          <p v-else class="muted">暂未填写作物标签。</p>
        </div>
      </div>
      <div class="farmer-home-tabs" role="tablist" aria-label="农户主页内容" @keydown="farmerTabKeydown">
        <button :id="farmerTabsId+'-supplies-tab'" type="button" role="tab" :aria-selected="farmerTab==='supplies'" :aria-controls="farmerTabsId+'-supplies'" :tabindex="farmerTab==='supplies' ? 0 : -1" @click="farmerTab='supplies'">正在供应 <span>{{ farmer.products?.length || 0 }}</span></button>
        <button :id="farmerTabsId+'-posts-tab'" type="button" role="tab" :aria-selected="farmerTab==='posts'" :aria-controls="farmerTabsId+'-posts'" :tabindex="farmerTab==='posts' ? 0 : -1" @click="farmerTab='posts'">农场动态</button>
      </div>
          <section v-show="farmerTab==='supplies'" :id="farmerTabsId+'-supplies'" class="farmer-supplies market-page" role="tabpanel" :aria-labelledby="farmerTabsId+'-supplies-tab'" tabindex="0">
            <div v-if="farmer.products?.length" class="market-masonry">
              <ProductCard v-for="product in farmer.products" :key="product.id" :p="product" page="market" masonry
                :status-name="supplyStatus" :money="money" :crop="crop" :date-time="dateTime"
                @detail="emit('product',$event)" @farmer="emit('farmer',$event)"/>
            </div>
            <div v-else class="subpage-empty"><strong>暂无正在供应的商品</strong></div>
          </section>
        <section v-show="farmerTab==='posts'" :id="farmerTabsId+'-posts'" class="farmer-timeline" role="tabpanel" :aria-labelledby="farmerTabsId+'-posts-tab'" tabindex="0">
          <form v-if="user?.id === farmer.id" class="subpage-panel demand-editor" @submit.prevent="post">
            <label>发布农场动态<textarea v-model="postBody" maxlength="1500" rows="3" :required="!postImages.length" :disabled="busy"></textarea></label>
            <div v-if="postImages.length" class="post-image-previews">
              <div v-for="(image,index) in postImages" :key="image" class="post-image-preview">
                <img :src="image" :alt="'待发布图片 '+(index+1)">
                <button type="button" :aria-label="'移除图片 '+(index+1)" :disabled="busy || postUploading" @click="postImages.splice(index,1)">×</button>
              </div>
            </div>
            <div class="post-editor-actions">
              <label class="post-upload-label">添加图片<input type="file" aria-label="上传动态图片" accept="image/png,image/jpeg" multiple :disabled="busy || postUploading || postImages.length>=9" @change="uploadPostImages"></label>
              <InfoTip label="动态图片要求" text="最多9张，支持PNG、JPEG，每张不超过3MB。"/>
              <span v-if="postUploading" role="status">上传中…</span>
              <button class="primary" :disabled="busy || postUploading || (!postBody.trim() && !postImages.length)">发布动态</button>
            </div>
          </form>
          <article v-for="entry in farmer.posts" :key="entry.id" class="subpage-panel timeline-entry">
            <time :datetime="entry.created_at">{{ dateTime(entry.created_at) }}</time><p v-if="entry.body" class="preserve">{{ entry.body }}</p>
            <div v-if="entry.images?.length" class="post-image-gallery" :class="{'single-image':entry.images.length===1}">
              <a v-for="(image,index) in entry.images" :key="index" :href="image" target="_blank" rel="noopener" :aria-label="'查看动态图片 '+(index+1)"><img :src="image" :alt="'农场动态图片 '+(index+1)" loading="lazy"></a>
            </div>
          </article>
          <div v-if="!farmer.posts.length" class="subpage-empty"><strong>暂无农场动态</strong></div>
        </section>
    </template>
    <ReviewDialog v-if="reviewRequest" :key="reviewRequest.demand.id+reviewRequest.result" :result="reviewRequest.result" :subject="reviewRequest.demand.name"
      :anchor="reviewRequest.anchor" placement="overlap"
      :submit="submitReview" @cancel="reviewRequest=null" @complete="reviewCompleted"/>
  </section>
</template>

<style scoped>
.contact-unread-dot { width:7px; height:7px; border-radius:50%; background:#e65345; margin-left:auto; flex-shrink:0; }
.workspace .farmer-home-profile { padding:20px 24px; margin-bottom:16px; border-radius:10px; background:#fffefa; box-shadow:none; }
.workspace .farmer-home-profile .farmer-profile-header { background:transparent; padding:0; margin:0; flex-wrap:wrap; }
.farmer-profile-copy { flex:1; min-width:140px; }
.farmer-profile-copy h1 { font-size:24px; line-height:1.4; }
.farmer-profile-copy p { font-size:13px; color:#74806b; line-height:1.7; }
.farmer-profile-location { display:flex; align-items:center; gap:5px; }
.farmer-profile-location svg { width:14px; height:14px; }
.farmer-home-crops { display:flex; align-items:baseline; gap:12px; margin-top:16px; }
.farmer-crops-label { flex-shrink:0; font-size:13px; color:#6a7b60; }
.farmer-home-crops > p { margin:0; }
.farmer-home-crops .crop-tags { min-width:0; }
.farmer-home-crops .status-pill { background:#edf3e5; color:#345b2c; border:1px solid #dce5d6; }
.farmer-home-tabs { display:flex; gap:28px; margin:0 0 20px; border-bottom:1px solid var(--line); }
.farmer-home-tabs > button { display:flex; align-items:center; gap:8px; padding:12px 0; border:0; border-bottom:2px solid transparent; border-radius:0; background:transparent; color:#78816f; font-size:16px; }
.farmer-home-tabs > button[aria-selected="true"] { border-bottom-color:#426d38; color:#234b36; font-weight:600; }
.farmer-home-tabs > button span { font-size:12px; padding:1px 6px; border-radius:4px; background:#edf3e5; }
.farmer-home-tabs > button:focus-visible { outline:2px solid #547541; outline-offset:3px; }
.farmer-timeline > .demand-editor { margin-bottom:16px; }
@media(max-width:480px) { .workspace .farmer-home-profile { padding:16px; }.farmer-profile-copy h1 { font-size:20px; }.farmer-home-crops { gap:8px; }.farmer-profile-header > button { padding:8px 12px; } }
.workspace .farmer-supplies .market-masonry { grid-template-columns:repeat(3,minmax(0,1fr)); }
.farmer-supplies { margin-bottom:24px; }
@media(max-width:1100px) { .workspace .farmer-supplies .market-masonry { grid-template-columns:repeat(2,minmax(0,1fr)); } }
@media(max-width:480px) { .workspace .farmer-supplies .market-masonry { grid-template-columns:minmax(0,1fr); } }
.demand-toolbar { display:flex; flex-wrap:wrap; align-items:center; justify-content:space-between; gap:8px 16px; margin:0 0 16px; border-bottom:1px solid var(--line); }
.workspace .demand-toolbar .subpage-tabs { min-width:0; margin:0; border:0; }
.demand-toolbar-actions { display:flex; align-items:center; gap:10px; margin-left:auto; padding-bottom:5px; }
.demand-toolbar-actions > button { height:44px; box-sizing:border-box; }
.demand-toolbar-actions .inbox-refresh { width:44px; margin:0; }
@media(max-width:480px) { .demand-toolbar { gap:6px; }.demand-toolbar-actions { gap:6px; }.demand-toolbar-actions > .primary { padding:8px 10px; font-size:12px; } }
.inbox-toolbar { display:flex; align-items:center; gap:12px; margin-bottom:16px; border-bottom:1px solid var(--line); }
.workspace .inbox-toolbar .subpage-tabs { flex:1; min-width:0; margin:0; border:0; }
.inbox-refresh { display:grid; place-items:center; width:34px; height:34px; flex-shrink:0; padding:6px; margin-bottom:5px; border:1px solid var(--line); border-radius:4px; background:transparent; color:var(--green); }
.inbox-refresh:hover { background:#edf3e7; }
.inbox-refresh .home-icon { width:18px; height:18px; }
.inbox-read-all { flex-shrink:0; height:34px; padding:5px 12px; margin-bottom:5px; border:1px solid var(--line); border-radius:4px; background:transparent; color:var(--green); font-size:12px; white-space:nowrap; }
.post-editor-actions { display:flex; align-items:center; flex-wrap:wrap; gap:8px; margin-top:16px; }
.post-editor-actions > button.primary { margin-left:auto; }
.post-upload-label { position:relative; display:inline-flex; align-items:center; overflow:hidden; margin:0; padding:8px 14px; border:1px solid #cedcc5; border-radius:3px; color:#315b38; cursor:pointer; }
.post-upload-label input { position:absolute; inset:0; width:100%; height:100%; opacity:0; cursor:pointer; }
.post-upload-label:focus-within { outline:2px solid #547541; outline-offset:3px; }
.post-upload-label:has(input:disabled) { opacity:.5; cursor:not-allowed; }
.post-image-previews { display:flex; flex-wrap:wrap; gap:12px; margin-top:12px; }
.post-image-preview { position:relative; width:96px; height:96px; }
.post-image-preview img { width:100%; height:100%; object-fit:cover; border-radius:3px; }
.post-image-preview button { position:absolute; top:2px; right:2px; padding:0; width:26px; height:26px; background:#fffefa; border-radius:3px; }
.post-image-gallery { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:12px; max-width:720px; margin-top:16px; }
.post-image-gallery a { display:block; min-width:0; }
.post-image-gallery img { display:block; width:100%; aspect-ratio:1; object-fit:cover; border-radius:3px; }
.post-image-gallery.single-image { grid-template-columns:minmax(0,420px); }
.post-image-gallery.single-image img { aspect-ratio:auto; max-height:520px; object-fit:contain; object-position:left center; }
@media(max-width:480px){.post-image-gallery { gap:8px; }.post-image-preview { width:80px; height:80px; }}
.demand-grid,.embedded-desk .demand-grid { grid-template-columns:repeat(2,minmax(0,1fr)); gap:20px; }
.demand-review-catalog { padding:24px; }
.demand-review-list { display:grid; gap:12px; }
.demand-review-catalog .category-tabs { align-items:center; }
@media(max-width:650px) { .demand-review-catalog { padding:14px; } }
.demand-results-count { margin:0 0 16px; font-size:13px; color:#65745e; }
.workspace .demand-card { display:flex; flex-direction:column; min-width:0; padding:22px; border:1px solid #dce4d7; border-radius:10px; background:#fffefa; box-shadow:none; }
.workspace .demand-card-heading h2 { margin:0; font-size:19px; line-height:1.5; overflow-wrap:anywhere; }
.demand-category { font-size:14px; font-weight:500; color:#6a7b60; }
.demand-card-heading .status-pill { flex-shrink:0; }
.workspace .demand-card .demand-metrics { grid-template-columns:minmax(0,1fr) minmax(0,1.25fr) minmax(0,1.15fr); gap:14px; padding:0; margin:20px 0 14px; background:transparent; border-radius:0; align-items:center; }
.demand-metrics > div { min-width:0; }
.demand-metrics > div + div { border-left:1px solid #dce4d7; padding-left:14px; }
.demand-metrics dt { color:#7b8574; font-size:12px; margin-bottom:5px; }
.demand-metrics dd { font-size:14px; line-height:1.6; font-weight:500; }
.demand-metrics dd.demand-quantity { font-size:30px; line-height:1.3; font-weight:600; color:#315c35; font-variant-numeric:tabular-nums; }
.demand-quantity small { font-size:13px; font-weight:400; }
.demand-delivery { display:flex; align-items:flex-start; gap:6px; font-size:12px; line-height:1.8; margin:14px 0 10px; color:#68765c; }
.demand-delivery svg { width:15px; height:15px; margin-top:3px; flex-shrink:0; }
.demand-delivery strong { color:#465a3d; font-weight:500; overflow-wrap:anywhere; }
.demand-description { display:-webkit-box; -webkit-box-orient:vertical; -webkit-line-clamp:2; overflow:hidden; font-size:14px; line-height:1.8; min-height:50px; margin:0 0 16px; flex:0 0 auto; }
.demand-description.is-expanded { display:block; overflow:visible; }
.demand-expand { align-self:flex-start; padding:5px 0; margin:3px 0 12px; font-size:12px; }
.demand-card-footer { margin-top:auto; padding-top:14px; gap:12px; }
.demand-card-footer .user-cell { flex:1 1 150px; }
.demand-card-footer .subpage-avatar { width:32px; height:32px; }
.demand-buyer-copy { min-width:0; }
.demand-buyer-copy strong { display:block; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; font-size:13px; font-weight:500; }
.demand-card-actions { display:flex; flex-shrink:0; gap:8px; }
.demand-card-actions > button { min-height:34px; padding:6px 12px; font-size:12px; white-space:nowrap; }
.demand-date { font-size:11px; margin:3px 0 0; line-height:1.6; }
@media(max-width:1100px) { .demand-grid,.embedded-desk .demand-grid { grid-template-columns:minmax(0,1fr); } }
@media(max-width:480px) { .workspace .demand-card { padding:16px; }.workspace .demand-card .demand-metrics { gap:10px; }.demand-metrics > div + div { padding-left:10px; }.demand-metrics dd.demand-quantity { font-size:25px; }.demand-metrics dd { font-size:12px; }.demand-card-actions { margin-left:auto; } }
.demand-owner-actions { border-top:1px solid var(--line); padding-top:12px; margin-top:12px; flex-wrap:wrap; }
.demand-editor { scroll-margin-top:90px; }
.demand-editor-hint { font-size:12px; line-height:1.8; margin-bottom:16px; }
.demand-editor label small { font-size:11px; line-height:1.7; }
</style>
