<script setup>
import OrderShipping from './OrderShipping.vue';
import InfoTip from './InfoTip.vue';
import ProductIdentity from './ProductIdentity.vue';
import { computed } from 'vue';

const props = defineProps({ progress: Object, busy: Boolean, applicationName: Function });
defineEmits(['transition', 'refresh']);
const order = computed(() => props.progress.order);
const stages = ['PENDING', 'WAITING_PAYMENT', 'WAITING_SHIPMENT', 'WAITING_RECEIPT', 'COMPLETED'];
const titles = {
  PENDING: '采购方提交申请', WAITING_PAYMENT: '农户接受申请', ACCEPTED: '农户接受申请',
  WAITING_SHIPMENT: '采购方标记已付款', WAITING_RECEIPT: '农户标记已发货', COMPLETED: '采购方确认收货', REJECTED: '农户拒绝申请'
};
const waiting = { WAITING_PAYMENT: '等待农户确认申请', WAITING_SHIPMENT: '等待采购方标记付款', WAITING_RECEIPT: '等待农户标记发货', COMPLETED: '等待采购方确认收货' };
function state(status) { return status === 'ACCEPTED' ? 'WAITING_PAYMENT' : status; }
function time(value) { return String(value || '').replace('T', ' ').slice(0, 19); }
const rows = computed(() => {
  const events = props.progress.events;
  const result = events.map(event => ({
    key: event.id, title: event.to_status === 'CANCELLED' ? (event.actor_role === 'FARMER' ? '农户' : '采购方') + '取消申请' : titles[event.to_status] || event.to_status,
    timestamp: event.created_at, actor: event.actor_name,
    note: event.to_status === 'WAITING_PAYMENT' || event.to_status === 'ACCEPTED' ? `已预留 ${order.value.quantity} ${order.value.unit} 库存` : '',
    kind: ['CANCELLED', 'REJECTED'].includes(event.to_status) ? 'ended' : 'done'
  }));
  if (!events.some(event => event.to_status === 'PENDING')) result.unshift({
    key: 'submitted', title: titles.PENDING, timestamp: order.value.created_at, actor: order.value.buyer_name, kind: 'done'
  });
  if (!events.length || events.at(-1).to_status !== order.value.status) {
    if (order.value.status !== 'PENDING') result.push({ key: 'historical', title: '当前状态：' + props.applicationName(order.value.status), note: '历史记录未记录操作时间', kind: 'historical' });
  }
  const index = stages.indexOf(state(order.value.status));
  if (index >= 0) stages.slice(index + 1).forEach((status, i) => result.push({
    key: 'future-' + status, title: titles[status], note: i === 0 ? waiting[status] : '尚未进行', kind: i === 0 ? 'current' : 'future',
    actions: i === 0 ? props.progress.actions : []
  }));
  return result;
});
</script>

<template>
  <div class="order-progress-dialog">
    <div class="order-timeline-summary">
      <div><ProductIdentity :product="order" show-number/><p>订单 #{{ order.id }} · {{ order.quantity }} {{ order.unit }}</p></div>
      <span class="status-pill" :data-state="state(order.status)">{{ applicationName(order.status) }}</span>
    </div>
    <OrderShipping :order="order"/>
    <p v-if="order.status==='REJECTED'" class="order-rejection preserve"><strong>拒绝理由：</strong>{{ order.rejection_reason || '历史订单未记录拒绝理由' }}</p>
    <p v-if="progress.legacy_history" class="order-history-notice">此订单部分操作发生在进度记录启用前，缺失时间不作补填。</p>
    <ol class="order-timeline" aria-label="订单操作时间线" aria-live="polite">
      <li v-for="row in rows" :key="row.key" :class="row.kind" :aria-current="row.kind === 'current' ? 'step' : undefined">
        <span class="order-timeline-dot" aria-hidden="true">{{ row.kind === 'done' ? '✓' : row.kind === 'ended' ? '×' : '' }}</span>
        <div class="order-timeline-content">
          <h4>{{ row.title }} <span v-if="row.kind === 'current'" class="order-timeline-current">当前待办</span></h4>
          <time v-if="row.timestamp" :datetime="row.timestamp">{{ time(row.timestamp) }}</time>
          <p v-if="row.actor">操作人：{{ row.actor }}</p>
          <p v-if="row.note">{{ row.note }}</p>
          <div v-if="row.actions?.length" class="actions order-timeline-actions">
            <button v-for="action in row.actions" :key="action.status" type="button" :class="action.primary ? 'primary' : 'outline'"
              :disabled="busy" @click="$emit('transition', action.status)">{{ action.label }}</button>
          </div>
        </div>
      </li>
    </ol>
    <div class="order-timeline-footer"><InfoTip label="进度说明" text="付款与发货进度由双方手动确认。"/><button type="button" class="text-btn" :disabled="busy" @click="$emit('refresh')">刷新进度</button></div>
  </div>
</template>

<style scoped>
.order-timeline-summary { display:flex; justify-content:space-between; align-items:flex-start; gap:12px; padding:4px 0 18px; border-bottom:1px solid var(--line); }
.order-timeline-summary h3 { font-size:19px; margin:0 0 7px; overflow-wrap:anywhere; }
.order-timeline-summary p { margin:0; color:var(--muted); font-size:12px; }
.order-timeline-summary .status-pill { flex-shrink:0; }
.order-history-notice { background:#fff8e8; color:#87652d; border:1px solid #ebddbb; border-radius:5px; padding:10px 12px; font-size:12px; line-height:1.7; }
.order-timeline { list-style:none; margin:24px 0 6px; padding:0; }
.order-timeline li { position:relative; min-height:85px; margin-left:12px; padding:0 0 24px 31px; border-left:2px solid #dce6d6; }
.order-timeline li:last-child { border-left-color:transparent; padding-bottom:8px; }
.order-timeline-dot { position:absolute; left:-12px; top:0; width:22px; height:22px; display:grid; place-items:center; border:2px solid #dce6d6; border-radius:50%; background:#fff; color:#fff; font-size:13px; }
.done .order-timeline-dot { background:#4d7542; border-color:#4d7542; }
.ended .order-timeline-dot { background:#996348; border-color:#996348; }
.current .order-timeline-dot { border-color:#4d7542; box-shadow:0 0 0 4px #ecf3e5; }
.historical .order-timeline-dot { border-color:#b49861; }
.order-timeline-content h4 { margin:0 0 8px; font-size:14px; line-height:1.6; }
.order-timeline-content p,.order-timeline-content time { display:block; font-size:12px; line-height:1.7; color:var(--muted); margin:3px 0; overflow-wrap:anywhere; }
.future { color:#97a18e; }
.order-timeline-current { display:inline-block; font-size:10px; margin-left:6px; padding:1px 6px; border-radius:4px; background:#eaf1df; color:#4d7542; font-weight:400; }
.order-timeline-actions { margin-top:12px; flex-wrap:wrap; }
.order-timeline-actions button { font-size:12px; padding:7px 12px; }
.order-timeline-footer { display:flex; flex-wrap:wrap; align-items:center; justify-content:space-between; gap:8px; border-top:1px solid var(--line); padding-top:12px; }
.order-timeline-footer span { font-size:11px; color:var(--muted); line-height:1.7; }
@media(max-width:480px) { .order-timeline-current { margin-left:0; } .order-timeline li { padding-left:25px; } }
</style>
