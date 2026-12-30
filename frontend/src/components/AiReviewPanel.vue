<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { api } from '../api.js';
import InfoTip from './InfoTip.vue';
import ReviewDialog from './ReviewDialog.vue';
const props = defineProps({ kind: { type: String, required: true }, compact:Boolean });
const expanded=ref(false);
const emit = defineEmits(['changed']);
const status = ref(null), error = ref(''), busy = ref(false), message = ref(''), filter = ref('ALL');
const selected = ref(null), detail = ref(null), reviewRequest = ref(null);
const feedback = ref(null);
let feedbackTimer;
function notify(text, failed = false) {
  clearTimeout(feedbackTimer);
  feedback.value = { text, failed };
  feedbackTimer = setTimeout(() => { feedback.value = null; }, 6000);
}
const labels = { QUEUED: '等待AI审核', PROCESSING: 'AI审核中', APPROVED: 'AI已通过', REJECTED: 'AI已驳回', HUMAN: '待人工复查', STALE: '已失效' };
const decisions = { APPROVE: '建议通过', REJECT: '建议驳回', HUMAN: '建议人工复查', ERROR: '分析未完成' };
const fields = { name: '名称', category: '分类', origin: '产地', quantity: '数量', unit: '单位', price: '单价（元）', reason: '滞销说明', supply_start: '供应开始', supply_date: '供应截止', deadline: '采购截止', description: '采购说明', delivery_region: '收货地区' };
const items = computed(() => (status.value?.items || []).filter(item => filter.value === 'ALL' || (filter.value === 'HUMAN' ? item.state === 'HUMAN' && item.target_status === 'PENDING' : filter.value === 'ERROR' ? item.decision === 'ERROR' && item.target_status === 'PENDING' : ['QUEUED', 'PROCESSING'].includes(item.state) && item.target_status === 'PENDING')));
let timer, previous = new Map(), initialized = false, disposed = false, fetching = false, generation = 0;
const route = suffix => '/admin/ai-reviews' + suffix + '?kind=' + encodeURIComponent(props.kind);
const percent = value => (Number(value) * 100).toFixed(1) + '%';
const time = value => {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleString('zh-CN', { hour12: false });
};
async function refresh() {
  if (fetching) return;
  fetching = true;
  const requestGeneration = generation;
  try {
    const data = await api(route(''));
    if (disposed || requestGeneration !== generation) return;
    const completed = initialized && data.items.some(item => {
      const old = previous.get(item.id);
      return (['APPROVED', 'REJECTED'].includes(item.state) && old?.state !== item.state) || (old && old.target_status !== item.target_status);
    });
    previous = new Map(data.items.map(item => [item.id, item]));
    initialized = true; status.value = data; error.value = '';
    if (completed) emit('changed');
  } catch (failure) { if (!disposed && requestGeneration === generation) error.value = failure.message; }
  finally { fetching = false; }
}
async function mutate(work) {
  if (busy.value) return;
  busy.value = true; message.value = ''; error.value = '';
  try { await work(); if (message.value) notify(message.value); await refresh(); }
  catch (failure) { error.value = failure.message; notify(failure.message, true); }
  finally { busy.value = false; }
}
function queue() {
  return mutate(async () => {
    const result = await api(route('/queue'), 'POST');
    if (result.count) message.value = '已加入 ' + result.count + ' 条AI审核任务，审核进度将自动更新。';
    else if (status.value?.summary?.human > 0)
      message.value = '没有尚未分析的待审内容。需人工复查的内容已分析过，请展开“最近审核记录”，点击对应内容的“重新分析”。';
    else if (status.value?.summary?.queued > 0 || status.value?.summary?.processing > 0)
      message.value = '没有新的待审内容可加入，现有任务正在排队或分析中，请等待结果。';
    else message.value = '暂无可加入AI审核的内容，已处理的内容不会重复加入。';
  });
}
function retry(item) {
  return mutate(async () => {
    await api(route('/' + item.target_id + '/retry'), 'POST');
    message.value = '已重新加入审核队列';
    if (selected.value === item.id) { selected.value = null; detail.value = null; }
  });
}
async function inspect(item) {
  if (selected.value === item.id) { selected.value = null; detail.value = null; return; }
  selected.value = item.id; detail.value = null; error.value = '';
  const requestGeneration = generation;
  try {
    const result = await api(route('/' + item.target_id));
    if (!disposed && requestGeneration === generation && selected.value === item.id) detail.value = result;
  } catch (failure) { if (!disposed && requestGeneration === generation) { error.value = failure.message; selected.value = null; } }
}
function openReview(item, result, event) { reviewRequest.value = { item, result, anchor:event?.currentTarget.closest('.ai-actions') }; }
async function submitReview(comment) {
  const { item, result } = reviewRequest.value;
  await api((props.kind === 'PRODUCT' ? '/products/' : '/demands/') + item.target_id + '/review', 'POST', { result, comment });
}
async function reviewCompleted() {
  reviewRequest.value = null; selected.value = null; detail.value = null;
  message.value = '人工审核已提交';
  await refresh(); emit('changed');
}
watch(() => props.kind, () => {
  generation++; previous = new Map(); initialized = false; status.value = null;
  selected.value = null; detail.value = null; reviewRequest.value = null;
  message.value = ''; error.value = ''; filter.value = 'ALL'; refresh();
});
defineExpose({ refresh });
onMounted(() => { refresh(); timer = setInterval(() => { if (!document.hidden) refresh(); }, 5000); });
onUnmounted(() => { disposed = true; generation++; clearInterval(timer); clearTimeout(feedbackTimer); });
</script>

<template>
  <section class="ai-review-panel" :class="{'is-compact':compact}" aria-label="AI辅助审核">
    <div class="ai-review-heading">
      <strong>AI辅助审核</strong>
      <span>{{ !status ? '读取中…' : status.ready ? status.model + ' · 已启用' : !status.configured ? '未配置Key' : '未启用' }}</span>
      <InfoTip label="AI审核规则" text="信息明确合格、图片已核对且置信度达标才自动通过；建议驳回、不确定、低置信度或接口异常均由管理员复核。人工处理后原AI任务立即失效。历史结果按当时规则生成，调整门槛后需重新分析，不会自动改变旧审核决定。"/>
      <button v-if="!compact || expanded" type="button" class="outline small" :disabled="busy || !status?.ready" @click="queue">{{ busy ? '处理中…' : 'AI审核待审内容' }}</button>
      <button v-if="compact" type="button" class="text-btn ai-panel-toggle" :aria-expanded="expanded" @click="expanded=!expanded">{{ expanded ? '收起审核面板' : '展开审核面板' }}</button>
    </div>
    <div v-show="!compact || expanded" class="ai-review-body">
    <p v-if="status" class="ai-policy">自动通过阈值 {{ percent(status.threshold) }} · AI建议驳回须人工确认</p>
    <p v-if="status && !status.ready">请在后端配置 DeepSeek Key 并启用 AI 审核，重启后端后生效。当前可继续人工审核。</p>
    <div v-if="status?.summary" class="ai-counts" aria-label="待审统计">
      <span>待审核 <b>{{ status.summary.pending }}</b></span><span>排队 <b>{{ status.summary.queued }}</b></span>
      <span>分析中 <b>{{ status.summary.processing }}</b></span><span>人工复查 <b>{{ status.summary.human }}</b></span>
      <span>待加入 <b>{{ status.summary.unqueued }}</b></span>
    </div>
    <p v-if="error" class="ai-error" role="alert">{{ error }} <button type="button" class="text-btn" @click="refresh">刷新状态</button></p>
    <p v-if="message" role="status">{{ message }}</p>
    <details v-if="status?.items.length" open>
      <summary>最近审核记录（最多100条，每条内容显示最新任务）</summary>
      <div class="ai-filters" aria-label="审核记录筛选">
        <button v-for="option in [['ALL','全部'],['HUMAN','待人工复查'],['ACTIVE','排队及分析中'],['ERROR','分析失败']]" :key="option[0]" type="button" class="text-btn" :aria-pressed="filter === option[0]" @click="filter = option[0]">{{ option[1] }}</button>
      </div>
      <div class="ai-review-records">
        <p v-if="!items.length">当前筛选下没有审核任务。</p>
        <article v-for="item in items" :key="item.id">
          <div class="ai-record-heading"><strong>{{ item.name }}</strong><small>#{{ item.target_id }}</small>
            <span class="ai-state" :class="{ 'ai-human': item.state === 'HUMAN' && item.target_status === 'PENDING' }">{{ labels[item.state] }}</span>
          </div>
          <p v-if="item.decision"><b>{{ decisions[item.decision] }}</b><span v-if="item.decision !== 'ERROR' && item.confidence != null"> · 置信度 {{ percent(item.confidence) }}</span></p>
          <p v-if="item.reason">{{ item.reason }}</p>
          <small>{{ time(item.finished_at || item.created_at) }}<template v-if="item.model"> · {{ item.model }}</template><template v-if="item.policy_version?.startsWith('agri-v3-t')"> · 本次门槛 {{ item.policy_version.slice(9) }}%</template></small>
          <div class="ai-actions">
            <button type="button" class="text-btn" :aria-expanded="selected === item.id" @click="inspect(item)">{{ selected === item.id ? '收起详情' : '查看内容与历史' }}</button>
            <button v-if="item.target_status === 'PENDING' && !['QUEUED','PROCESSING'].includes(item.state)" type="button" class="outline small" :disabled="busy || !status.ready" @click="retry(item)">重新分析</button>
          </div>
          <div v-if="selected === item.id" class="ai-inspection">
            <p v-if="!detail" role="status">正在读取内容…</p>
            <template v-else>
              <p>当前内容 · {{ detail.target_status === 'PENDING' ? '待审核' : '已处理' }}</p>
              <img v-if="detail.snapshot.image" :src="detail.snapshot.image" alt="待审核商品图片" loading="lazy"/>
              <dl><template v-for="(label, field) in fields" :key="field"><template v-if="detail.snapshot[field] !== undefined"><dt>{{ label }}</dt><dd>{{ detail.snapshot[field] }}</dd></template></template></dl>
              <p v-if="detail.snapshot.owner_enabled !== '1' || detail.snapshot.category_enabled !== '1'" class="ai-error">发布账号或分类已停用，请核实后处理。</p>
              <div v-if="detail.target_status === 'PENDING' && item.target_status === 'PENDING'" class="ai-actions">
                <button type="button" class="primary small" :disabled="busy" @click="openReview(item, 'APPROVED',$event)">人工确认通过</button>
                <button type="button" class="outline small" :disabled="busy" @click="openReview(item, 'REJECTED',$event)">人工驳回</button>
              </div>
              <details><summary>历史任务（最近30次）</summary><ol class="ai-history"><li v-for="job in detail.history" :key="job.id">{{ labels[job.state] }} · {{ time(job.created_at) }}<span v-if="job.decision"> · {{ decisions[job.decision] }}</span><p>{{ job.reason || '等待分析结果' }}</p></li></ol></details>
            </template>
          </div>
        </article>
      </div>
    </details>
    <p v-else-if="status">暂无AI审核记录。</p>
    </div>
    <ReviewDialog v-if="reviewRequest" :key="reviewRequest.item.id+reviewRequest.result" :result="reviewRequest.result" :subject="reviewRequest.item.name"
      :anchor="reviewRequest.anchor" placement="overlap"
      :initial-comment="reviewRequest.item.decision && reviewRequest.item.decision !== 'ERROR' ? reviewRequest.item.reason : ''" :submit="submitReview" @cancel="reviewRequest=null" @complete="reviewCompleted"/>
  </section>
  <Teleport to="body">
    <div v-if="feedback" class="ai-feedback-toast" :class="{'is-error':feedback.failed}" role="status" aria-live="polite">
      <span>{{ feedback.text }}</span><button type="button" aria-label="关闭提示" @click="feedback=null">×</button>
    </div>
  </Teleport>
</template>

<style scoped>
.ai-feedback-toast { position:fixed; top:24px; left:50%; transform:translateX(-50%); z-index:10000; display:flex; align-items:start; gap:16px; width:max-content; max-width:min(600px,calc(100vw - 32px)); box-sizing:border-box; padding:16px 20px; border:1px solid #cadbc4; border-radius:8px; background:#f4f9ef; color:#234b36; box-shadow:0 6px 24px #20372b25; font-size:14px; line-height:1.65; }
.ai-feedback-toast.is-error { background:#fff5f1; border-color:#e3c7bf; color:#9b3e32; }
.ai-feedback-toast button { border:0; background:transparent; color:inherit; font-size:20px; padding:0; line-height:1.2; }
</style>

<style scoped>
.ai-review-panel { margin:0 0 18px; padding:16px; border:1px solid #dce5da; border-radius:4px; background:#fffefa; color:#34543d; font-size:13px; }
.ai-review-panel.is-compact { padding:9px 14px; border-radius:6px; }
.ai-panel-toggle { margin-left:auto; font-size:12px; white-space:nowrap; }
.ai-review-body { min-width:0; }
.ai-review-heading,.ai-record-heading,.ai-actions,.ai-counts,.ai-filters { display:flex; flex-wrap:wrap; align-items:center; gap:10px; }
.ai-review-heading>button.outline { margin-left:auto; }
.ai-review-panel p { margin:8px 0; overflow-wrap:anywhere; }
.ai-policy,.ai-review-records small { color:#6b786a; }
.ai-counts { margin:12px 0; gap:16px; }
.ai-counts b { margin-left:4px; }
.ai-review-panel details { margin-top:10px; }
.ai-review-panel summary { cursor:pointer; }
.ai-filters { margin-top:10px; }
.ai-filters button { border:0; border-bottom:2px solid transparent; border-radius:0; }
.ai-filters button[aria-pressed="true"] { border-bottom-color:#234b36; font-weight:700; }
.ai-review-records { max-height:560px; overflow:auto; margin-top:8px; }
.ai-review-records article { padding:12px 4px; border-top:1px solid #e5ebdf; }
.ai-state { margin-left:auto; }
.ai-human { color:#8a591c; }
.ai-actions { margin-top:10px; }
.ai-error { color:#a43f36; }
.ai-inspection { margin-top:12px; padding:12px; background:#edf3e8; }
.ai-inspection img { max-width:220px; width:100%; max-height:180px; object-fit:contain; }
dl { display:grid; grid-template-columns:90px minmax(0,1fr); gap:8px; }
dt { color:#6b786a; } dd { margin:0; white-space:pre-wrap; overflow-wrap:anywhere; }
.ai-history { padding-left:20px; }
.ai-history li { padding:6px 0; }
@media(max-width:640px) { .ai-review-panel { padding:12px; } .ai-review-heading>button.outline { margin-left:0; } }
</style>
