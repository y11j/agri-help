<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import PageHeading from './PageHeading.vue';
import HomeIcon from './HomeIcon.vue';
import { api } from '../api.js';
import { cityName } from '../regions.js';

const props = defineProps({
  page: String, embedded: Boolean, keyword: String, user: Object, context: Object, categories: Array, today: String, dateTime: Function
});
const emit = defineEmits(['chat', 'product', 'application', 'unread']);
const scope = ref(props.page === 'demandReview' ? 'review' : props.context?.own ? 'mine' : 'public');
const entries = ref([]);
const inboxTotal = ref(0);
const unreadOnly = ref(false);
const inboxEntries = computed(() => unreadOnly.value ? entries.value.filter(item => !item.read_at) : entries.value);
const thread = ref(null);
const notificationTitles = { CHAT: '站内私聊', PRODUCT: '商品审核或推荐', DEMAND: '采购需求', APPLICATION: '对接订单' };
const notificationIcons = { CHAT: '☏', PRODUCT: '▱', DEMAND: '▤', APPLICATION: '▣' };

const error = ref('');
const busy = ref(false);
const hasMore = ref(false);
const demandOpen = ref(false);
const demandForm = ref({ category_id: props.categories[0]?.id, unit: '斤', deadline: props.today });
const reviewComments = ref({});
const farmer = ref(null);
const postBody = ref('');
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
const chatBody = ref('');
const attachment = ref(props.context?.product?.id || '');
const shareables = ref(props.context?.product ? [props.context.product] : []);
const productSearch = ref('');
let timer;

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
  const query = new URLSearchParams({ scope: scope.value, keyword: props.keyword || props.context?.keyword || '' });
  if (more) query.set('before', entries.value.at(-1).id);
  const result = await api('/demands?' + query);
  entries.value = more ? [...entries.value, ...result] : result;
  hasMore.value = result.length === 30;
}

async function setScope(next) {
  await action(async () => {
    scope.value = next;
    await listDemands();
  });
}

async function submitDemand() {
  await action(async () => {
    await api('/demands', 'POST', demandForm.value);
    demandOpen.value = false;
    demandForm.value = { category_id: props.categories[0]?.id, unit: '斤', deadline: props.today };
    scope.value = 'mine';
    await listDemands();
  });
}

async function review(demand, result) {
  await action(async () => {
    const comment = (reviewComments.value[demand.id] || '').trim();
    if (!comment) throw Error('请填写审核意见');
    await api('/demands/' + demand.id + '/review', 'POST', { result, comment });
    await listDemands();
  });
}

async function listInbox(more = false) {
  const query = more ? '?before=' + entries.value.at(-1).id : '';
  const result = await api('/inbox' + query);
  entries.value = more ? [...entries.value, ...result.items] : result.items;
  hasMore.value = result.items.length === 50;
  inboxTotal.value = result.unread;
  emit('unread', result.unread);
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
  if (selected !== peer.value?.id) return;
  if (before) {
    messages.value = [...result, ...messages.value];
    older.value = result.length === 50;
  } else if (messages.value.length > 50) {
    const latestIds = new Set(result.map(message => message.id));
    messages.value = [...messages.value.filter(message => !latestIds.has(message.id)), ...result];
  } else {
    messages.value = result;
    older.value = result.length === 50;
  }
}

async function loadShareables() {
  const result = await api('/chats/' + peer.value.id + '/products?name=' + encodeURIComponent(productSearch.value));
  if (attachment.value && !result.some(product => product.id === attachment.value)) {
    const current = shareables.value.find(product => product.id === attachment.value);
    if (current) result.unshift(current);
  }
  shareables.value = result;
}

async function pickPeer(selected) {
  await action(async () => {
    peer.value = selected;
    if (thread.value) thread.value.scrollTop = thread.value.scrollHeight;
    messages.value = [];
    attachment.value = '';
    productSearch.value = '';
    chatBody.value = '';
    await Promise.all([loadMessages(), loadShareables()]);
  });
}

async function send() {
  if (busy.value || !peer.value || (!chatBody.value.trim() && !attachment.value)) return;
  await action(async () => {
    await api('/chats/' + peer.value.id, 'POST', {
      body: chatBody.value, product_id: attachment.value || null
    });
    chatBody.value = '';
    attachment.value = '';
    await loadMessages();
    peers.value = await api('/chats');
    await nextTick();
    if (thread.value) thread.value.scrollTop = thread.value.scrollHeight;
  });
}

async function post() {
  await action(async () => {
    await api('/farmers/posts', 'POST', { body: postBody.value });
    postBody.value = '';
    farmer.value = await api('/farmers/' + props.context.farmerId);
  });
}

onMounted(async () => {
  await action(async () => {
    if (['demands', 'demandReview'].includes(props.page)) await listDemands();
    if (props.page === 'inbox') await listInbox();
    if (props.page === 'farmer') farmer.value = await api('/farmers/' + props.context.farmerId);
    if (props.page === 'chats') {
      peers.value = await api('/chats');
      const existing = peers.value.find(item => item.id === peer.value?.id);
      if (existing) peer.value = existing;
      if (peer.value) await Promise.all([loadMessages(), loadShareables()]);
    }
  });
  if (props.page === 'inbox' && props.context?.notification) {
    const item = entries.value.find(entry => entry.id === props.context.notification.id) || props.context.notification;
    await openNotification(item);
  }
  if (props.page === 'chats') timer = setInterval(() => {
    if (!busy.value && !document.hidden) loadMessages().catch(() => {});
  }, 3000);
});
onUnmounted(() => clearInterval(timer));

async function returnToInbox() {
  await action(async () => {
    scope.value = 'public';
    await listInbox();
  });
}

const demandStatus = { PENDING: '待审核', APPROVED: '审核通过', REJECTED: '已驳回' };
</script>

<template>
  <section class="marketplace-desk" :class="{ 'embedded-desk': embedded }">
    <p v-if="error" class="market-error" role="alert">{{ error }}</p>

    <template v-if="page === 'demands' || page === 'demandReview' || scope === 'notification'">
      <PageHeading v-if="!embedded"
        :title="scope === 'notification' ? '采购需求通知' : page === 'demandReview' ? '采购需求审核' : context?.own ? '我的需求' : '采购需求'">
        <button v-if="scope === 'notification'" class="outline" @click="returnToInbox">返回收件箱</button>
        <button v-if="page === 'demands' && user?.role === 'BUYER'" class="primary" @click="demandOpen = !demandOpen">
          {{ demandOpen ? '收起表单' : '＋ 发布采购需求' }}
        </button>
      </PageHeading>
      <div v-else-if="user?.role === 'BUYER'" class="embedded-toolbar">
        <button class="outline" @click="demandOpen = !demandOpen">{{ demandOpen ? '收起表单' : '＋ 发布采购需求' }}</button>
      </div>
      <div v-if="page === 'demands' && user?.role === 'BUYER'" class="subpage-tabs">
        <button :class="{ selected: scope === 'public' }" @click="setScope('public')">公开需求</button>
        <button :class="{ selected: scope === 'mine' }" @click="setScope('mine')">我的需求</button>
      </div>
      <form v-if="demandOpen" class="subpage-panel demand-editor" @submit.prevent="submitDemand">
        <h2>采购信息</h2>
        <div class="form-grid">
          <label>采购品名<input v-model="demandForm.name" required maxlength="100"></label>
          <label>类别<select v-model="demandForm.category_id" required>
            <option v-for="category in categories" :key="category.id" :value="category.id">{{ category.name }}</option>
          </select></label>
          <label>数量<input v-model="demandForm.quantity" type="number" min="0.01" max="9999999999" step="0.01" required></label>
          <label>单位<input v-model="demandForm.unit" required maxlength="10"></label>
          <label>截止日期<input v-model="demandForm.deadline" type="date" :min="today" required></label>
        </div>
        <label>采购说明<textarea v-model="demandForm.description" required maxlength="1500" rows="3"></textarea></label>
        <div class="profile-form-actions"><button class="outline" type="button" @click="demandOpen = false">取消</button>
          <button class="primary" :disabled="busy">提交审核</button></div>
      </form>
      <div class="demand-grid">
        <article v-for="demand in entries" :key="demand.id" class="subpage-panel demand-card">
          <div class="demand-card-heading">
            <div><span class="demand-category">{{ demand.category_name }}</span><h2>{{ demand.name }}</h2></div>
            <span class="status-pill" :data-state="demand.status">{{ demandStatus[demand.status] }}</span>
          </div>
          <dl class="demand-metrics">
            <div><dt>采购数量</dt><dd>{{ demand.quantity }} {{ demand.unit }}</dd></div>
            <div><dt>截止日期</dt><dd>{{ demand.deadline }}</dd></div>
          </dl>
          <p class="preserve demand-description">{{ demand.description }}</p>
          <div class="demand-card-footer">
            <div class="user-cell"><span class="subpage-avatar">{{ demand.buyer_name.slice(0,1) }}</span>
              <span>{{ demand.buyer_name }}<small>@{{ demand.username }}</small></span></div>
            <button v-if="user?.role === 'FARMER' && demand.status === 'APPROVED'" class="outline"
              @click="emit('chat', { id: demand.buyer_id, name: demand.buyer_name })">私聊采购方</button>
          </div>
          <div v-if="demand.review_comment && scope !== 'public'" class="demand-review-note">
            <strong>审核意见</strong><p class="preserve">{{ demand.review_comment }}</p>
          </div>
          <div v-if="user?.role === 'ADMIN' && demand.status === 'PENDING'" class="demand-review-note">
            <label>审核意见<textarea v-model="reviewComments[demand.id]" maxlength="500" rows="2"></textarea></label>
            <div class="actions">
              <button class="primary" :disabled="busy" @click="review(demand, 'APPROVED')">审核通过</button>
              <button class="outline" :disabled="busy" @click="review(demand, 'REJECTED')">驳回</button>
            </div>
          </div>
        </article>
      </div>
      <div v-if="!entries.length" class="subpage-empty"><strong>{{ busy ? '正在读取需求…' : '暂无采购需求' }}</strong></div>
      <button v-if="hasMore" class="outline subpage-more" :disabled="busy" @click="action(() => listDemands(true))">加载更多</button>
    </template>

    <template v-else-if="page === 'inbox'">
      <PageHeading title="收件箱">
        <button class="outline" :disabled="busy" @click="action(listInbox)">刷新通知</button>
      </PageHeading>
      <section class="subpage-panel inbox-list">
        <div class="subpage-tabs">
          <button :class="{ selected: !unreadOnly }" @click="unreadOnly = false">全部消息</button>
          <button :class="{ selected: unreadOnly }" @click="unreadOnly = true">未读 <small>{{ inboxTotal }}</small></button>
        </div>
        <button v-for="notification in inboxEntries" :key="notification.id" class="inbox-row"
          :class="{ unread: !notification.read_at }" :disabled="busy" @click="openNotification(notification)">
          <span class="inbox-row-icon" aria-hidden="true">{{ notificationIcons[notification.kind] || '✉' }}</span>
          <span class="inbox-row-content"><small>{{ notificationTitles[notification.kind] || '系统通知' }}</small><strong>{{ notification.message }}</strong></span>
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
      <PageHeading title="私聊"/>
      <div class="subpage-panel chat-workspace">
        <aside class="chat-contact-list" aria-label="会话列表">
          <div class="chat-list-heading"><h2>消息</h2><span>{{ peers.length }}</span></div>
          <label class="chat-contact-search"><HomeIcon name="search"/><input v-model="peerSearch" aria-label="搜索会话" placeholder="搜索联系人"></label>
          <div class="chat-contacts-scroll">
            <button v-if="peer && !peers.some(item => item.id === peer.id)" class="chat-contact selected" aria-pressed="true">
              <span class="subpage-avatar">{{ peer.name.slice(0,1) }}</span><span class="chat-contact-copy"><strong>{{ peer.name }}</strong><small>新会话</small></span>
            </button>
            <button v-for="item in visiblePeers" :key="item.id" class="chat-contact"
              :class="{ selected: peer?.id === item.id }" :aria-pressed="peer?.id === item.id" :disabled="busy" @click="pickPeer(item)">
              <span class="subpage-avatar">{{ item.name.slice(0,1) }}</span>
              <span class="chat-contact-copy"><strong>{{ item.name }}</strong><small>{{ item.username ? '@' + item.username : '站内会话' }}</small></span>
            </button>
            <div v-if="!visiblePeers.length && !peer" class="chat-list-empty"><HomeIcon name="chat"/><strong>{{ peerSearch ? '没有匹配的联系人' : '暂无会话' }}</strong></div>
          </div>
        </aside>
        <section v-if="peer" class="chat-thread" :aria-label="'与' + peer.name + '的会话'">
          <div class="chat-thread-heading"><span class="subpage-avatar">{{ peer.name.slice(0,1) }}</span><div><h2>{{ peer.name }}</h2><span>站内会话{{ peer.username ? ' · @' + peer.username : '' }}</span></div><HomeIcon class="chat-header-icon" name="chat"/></div>
          <div ref="thread" class="chat-messages" aria-label="聊天记录" aria-live="polite">
            <button v-if="older" class="text-btn earlier-messages" :disabled="busy" @click="action(() => loadMessages(messages[0].id))">查看更早消息</button>
            <article v-for="message in messages" :key="message.id" class="chat-message" :class="{ 'mine-message': message.sender_id === user.id }">
              <span class="chat-message-avatar">{{ (message.sender_id === user.id ? user.name : peer.name).slice(0,1) }}</span>
              <div class="chat-message-body">
                <div class="chat-message-meta"><strong>{{ message.sender_id === user.id ? '我' : peer.name }}</strong><time>{{ dateTime(message.created_at) }}</time></div>
                <div class="chat-bubble"><p v-if="message.body" class="preserve">{{ message.body }}</p>
                  <button v-if="message.product_id" class="chat-product-link" @click="emit('product', { id: message.product_id })"><HomeIcon name="basket"/><span><small>商品链接</small><strong>{{ message.product_name }}</strong></span><HomeIcon name="northeast"/></button>
                </div>
              </div>
            </article>
            <div v-if="!messages.length" class="chat-conversation-start"><HomeIcon name="sprout"/><strong>从一句问候，开始对接</strong><span>可以沟通数量、价格和提货安排。</span></div>
          </div>
          <form class="chat-composer" @submit.prevent="send">
            <details class="chat-attachment">
              <summary><HomeIcon name="basket"/>{{ attachment ? '已附上商品' : '分享商品' }}</summary>
              <div>
                <div class="actions"><input v-model="productSearch" aria-label="搜索可分享商品" maxlength="100" placeholder="输入商品名称" @keydown.enter.prevent="action(loadShareables)"><button type="button" class="outline" :disabled="busy" @click="action(loadShareables)">搜索</button></div>
                <select v-model="attachment" aria-label="附上商品链接"><option value="">不附链接</option><option v-for="product in shareables" :key="product.id" :value="product.id">{{ product.name }}</option></select>
              </div>
            </details>
            <textarea v-model="chatBody" aria-label="消息" placeholder="输入消息，聊聊供货与采购细节…" maxlength="1000" rows="3" @keydown="composerKeydown"></textarea>
            <div class="chat-composer-bottom"><span class="chat-keyboard-hint">Ctrl + Enter 发送</span><span class="chat-character-count">{{ chatBody.length }} / 1000</span><button class="primary chat-send-button" :disabled="busy || (!chatBody.trim() && !attachment)">发送<HomeIcon name="send"/></button></div>
          </form>
        </section>
        <div v-else class="chat-empty"><span class="chat-empty-icon"><HomeIcon name="chat"/></span><h2>选择一个会话</h2><p>从商品详情或采购需求联系对方，<br>在这里继续沟通。</p></div>
      </div>
    </template>

    <template v-else-if="page === 'farmer' && farmer">
      <div class="subpage-panel farmer-profile-header">
        <span class="subpage-avatar">{{ farmer.name.slice(0, 1) }}</span>
        <div><h1>{{ farmer.name }}</h1><p>@{{ farmer.username }} <span v-if="farmer.city_code">· {{ cityName(farmer.city_code) }}</span></p></div>
        <button v-if="user?.role === 'BUYER'" class="outline" @click="emit('chat', farmer)">私聊农户</button>
      </div>
      <div class="farmer-profile-grid">
        <aside class="subpage-panel farmer-crop-panel">
          <h2>主要作物</h2>
          <div v-if="farmer.tags" class="crop-tags">
            <span v-for="tag in farmer.tags.split(/[,，、；;]+/).filter(item => item.trim())" :key="tag" class="status-pill">{{ tag.trim() }}</span>
          </div>
          <p v-else class="muted">暂未填写作物标签。</p>
        </aside>
        <section class="farmer-timeline">
          <h2>农场动态</h2>
          <form v-if="user?.id === farmer.id" class="subpage-panel demand-editor" @submit.prevent="post">
            <label>发布农场动态<textarea v-model="postBody" maxlength="1500" rows="3" required></textarea></label>
            <button class="primary" :disabled="busy || !postBody.trim()">发布动态</button>
          </form>
          <article v-for="entry in farmer.posts" :key="entry.id" class="subpage-panel timeline-entry">
            <time :datetime="entry.created_at">{{ dateTime(entry.created_at) }}</time><p class="preserve">{{ entry.body }}</p>
          </article>
          <div v-if="!farmer.posts.length" class="subpage-empty"><strong>暂无农场动态</strong></div>
        </section>
      </div>
    </template>
  </section>
</template>
