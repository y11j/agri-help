import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { buildMarketQuery } from '../src/market-filters.js';
import { createNavigation } from '../src/navigation.js';
import { requestConfirmation, finishConfirmation, confirmation } from '../src/confirmation.js';
import { liveRefreshMethods } from '../src/live-refresh.js';

function browserHistory() {
  const entries = [{ state: null, url: '/' }];
  const listeners = new Map();
  let index = 0;
  return {
    entries,
    addEventListener: (type, handler) => listeners.set(type, handler),
    removeEventListener: type => listeners.delete(type),
    history: {
      get state() { return entries[index].state; },
      replaceState(state, _, url) { entries[index] = { state: structuredClone(state), url }; },
      pushState(state, _, url) { entries.splice(++index, Infinity, { state: structuredClone(state), url }); }
    },
    async move(delta) {
      index += delta;
      assert.ok(index >= 0 && index < entries.length);
      await listeners.get('popstate')?.({ state: entries[index].state });
    }
  };
}

// Exercise the actual App methods with a browser history adapter and API stubs.
function app() {
  const source = readFileSync(new URL('../src/App.vue', import.meta.url), 'utf8')
    .split('<script>')[1].split('</script>')[0]
    .replace(/^import .*;\r?$/gm, '')
    .replace(/components:\{[^\n]+\},/, 'components:{},')
    .replace('export default', 'return');
  const options = new Function('api', 'createNavigation', 'buildMarketQuery', 'liveRefreshMethods', 'requestConfirmation', source)(async () => [], createNavigation, buildMarketQuery, liveRefreshMethods, requestConfirmation);
  const instance = { ...options.data(), $refs: {}, user: { id: 3, role: 'BUYER' } };
  for (const [name, method] of Object.entries(options.methods)) instance[name] = method.bind(instance);
  const browser = browserHistory();
  instance.navigation = createNavigation(browser, instance.restoreNavigation);
  return { instance, browser };
}

test('back from farmer profile restores the selected chat and unsent draft; forward reopens profile', async () => {
  const { instance, browser } = app();
  await instance.go('chats');
  const chat = { peer: { id: 42, name: '农户' }, draft: '请问还有库存吗', attachment: '' };
  instance.$refs.marketplaceDesk = { navigationContext: () => chat };
  await instance.go('farmer', { farmerId: 42 });
  assert.equal(browser.entries.at(-1).url, '#/farmer/42');
  await browser.move(-1);
  assert.equal(instance.page, 'chats');
  assert.deepEqual(instance.context, chat);
  await browser.move(1);
  assert.equal(instance.page, 'farmer');
  assert.equal(instance.context.farmerId, 42);
  assert.equal(browser.entries.length, 3, 'restoration must not create history entries');
});

test('refresh keeps the current route and navigation after going back replaces the forward branch', async () => {
  const browser = browserHistory();
  const nav = createNavigation(browser, () => {});
  nav.visit(nav.initial, { page: 'chats', context: { peer: { id: 42 } } });
  nav.visit({ page: 'chats', context: { peer: { id: 42 } } }, { page: 'farmer', context: { farmerId: 42 } });
  nav.dispose();
  const refreshed = createNavigation(browser, () => {});
  assert.equal(refreshed.initial.page, 'farmer');
  await browser.move(-1);
  refreshed.visit(browser.history.state.agriNavigation, { page: 'market', context: null });
  assert.equal(browser.entries.length, 3);
  assert.equal(browser.entries.at(-1).url, '#/market');
});

test('history from another signed-in account does not reopen its private page', async () => {
  const { instance } = app();
  instance.loadHome = async () => {};
  instance.refreshInbox = async () => {};
  await instance.restoreNavigation({ page: 'chats', context: { peer: { id: 42 } }, userId: 99 });
  assert.equal(instance.page, 'home');
  assert.equal(instance.context, null);
});


test('market applies all draft filters together, rejects reversed prices and clears everything', async () => {
  const { instance } = app();
  instance.page = 'market';
  let requests = 0;
  instance.loadProducts = async () => { requests++; };
  instance.query = { origin: '北京', name: '已搜索商品', available: 'yes', sort: 'price_asc' };
  instance.marketFilters = { category_id: 1, origin: '广东', min_price: '0', max_price: '10' };
  instance.keyword = ' 苹果 ';
  instance.currentPage = 3;
  assert.equal(requests, 0);
  await instance.applyMarketFilters();
  assert.equal(requests, 1);
  assert.equal(instance.currentPage, 1);
  assert.deepEqual(instance.query, { category_id: '1', origin: '广东', min_price: '0', max_price: '10', available: 'yes', sort: 'price_asc', name: '苹果' });
  instance.marketFilters.min_price = '20';
  assert.equal(instance.query.min_price, '0', 'editing a draft must not change pagination filters');
  await instance.applyMarketFilters();
  assert.equal(requests, 1);
  assert.match(instance.marketFilterError, /最低单价/);
  await instance.clearMarketFilters();
  assert.equal(requests, 2);
  assert.deepEqual(instance.query, {});
  assert.deepEqual(instance.marketFilters, {});
  assert.equal(instance.keyword, '');
  assert.equal(instance.currentPage, 1);
  assert.equal(instance.marketFilterError, '');
});


test('name search and instant tags preserve applied filters without applying edited drafts', async () => {
  const { instance } = app();
  instance.page = 'market';
  let requests = 0;
  instance.loadProducts = async () => { requests++; };
  instance.query = { origin: '广东', sort: 'price_asc' };
  instance.marketFilters = { origin: '北京', min_price: '99' };
  instance.keyword = ' 苹果 ';
  await instance.searchMarketName();
  assert.deepEqual(instance.query, { origin: '广东', sort: 'price_asc', name: '苹果' });
  await instance.chooseMarketTag('presale');
  assert.equal(instance.query.selection, 'presale');
  assert.equal(instance.query.origin, '广东');
  assert.equal(instance.query.min_price, undefined);
  await instance.chooseMarketTag('available');
  assert.equal(instance.query.selection, undefined);
  assert.equal(instance.query.available, 'yes');
  await instance.chooseMarketTag('presale');
  assert.equal(instance.query.available, undefined);
  assert.equal(instance.query.selection, 'presale');
  await instance.chooseMarketTag('presale');
  assert.equal(instance.query.selection, undefined);
  assert.equal(instance.query.name, '苹果');
  assert.equal(requests, 5);
});


test('sorting tags take effect immediately and survive applying other filters', async () => {
  const { instance } = app();
  instance.page = 'market';
  let requests = 0;
  instance.loadProducts = async () => { requests++; };
  instance.query = { name: '苹果', origin: '广东', selection: 'seasonal' };
  instance.keyword = '苹果';
  instance.marketFilters = { origin: '北京' };
  instance.currentPage = 3;
  await instance.chooseMarketSort('price_asc');
  assert.deepEqual(instance.query, { name: '苹果', origin: '广东', selection: 'seasonal', sort: 'price_asc' });
  assert.equal(instance.currentPage, 1);
  assert.equal(requests, 1);
  await instance.applyMarketFilters();
  assert.equal(instance.query.origin, '北京');
  assert.equal(instance.query.sort, 'price_asc');
  await instance.chooseMarketSort('recommended');
  assert.equal(instance.query.sort, undefined);
  assert.equal(instance.query.name, '苹果');
  assert.equal(instance.query.selection, 'seasonal');
  assert.equal(requests, 3);
});

test('public demand links open the market demand tab and back restores that tab', async () => {
  const { instance, browser } = app();
  instance.loadProducts = async () => {};
  instance.loadHome = async () => {};
  instance.refreshInbox = async () => {};
  await instance.go('demands');
  assert.equal(instance.page, 'market');
  assert.equal(instance.marketTab, 'demands');
  assert.equal(browser.entries.at(-1).url, '#/market');
  instance.switchMarketTab('supplies');
  assert.equal(instance.marketTab, 'supplies');
  await browser.move(-1);
  assert.equal(instance.page, 'market');
  assert.equal(instance.marketTab, 'demands');
  await instance.go('home');
  await browser.move(-1);
  assert.equal(instance.marketTab, 'demands');
});

test('review count uses all matching pending products rather than the current page', async () => {
  const { instance } = app();
  instance.page = 'review'; instance.currentPage = 2;
  instance.query = { category_id: 2, origin: '湖南', name: '土豆' };
  const requests=[];
  instance.api=async url=>{
    const query=new URLSearchParams(url.split('?')[1]);requests.push(query);
    return { items:[], total:query.get('status')==='PENDING'?23:40 };
  };
  await instance.loadProducts();
  assert.equal(instance.reviewPendingTotal,23);assert.equal(instance.total,40);
  const pending=requests.find(query=>query.get('status')==='PENDING');
  assert.equal(pending.get('page'),'1');assert.equal(pending.get('scope'),'admin');
  assert.equal(pending.get('category_id'),'2');assert.equal(pending.get('origin'),'湖南');assert.equal(pending.get('name'),'土豆');
  requests.length=0;instance.query.status='PENDING';await instance.loadProducts();
  assert.equal(requests.length,1);assert.equal(instance.reviewPendingTotal,23);
  instance.query.status='APPROVED';await instance.loadProducts();assert.equal(instance.reviewPendingTotal,0);
});


test('market search submits the current name and clearing it removes the stale name', async () => {
  const { instance } = app();
  instance.page='market';
  instance.query={name:'鸡蛋',sort:'price_asc',selection:'popular'};
  instance.marketFilters={category_id:2};
  const requests=[];
  instance.loadProducts=async()=>requests.push(structuredClone(instance.query));
  instance.keyword=' 西 ';
  await instance.applyMarketFilters();
  assert.equal(requests[0].name,'西');
  assert.equal(requests[0].keyword,undefined);
  assert.equal(requests[0].category_id,'2');
  assert.equal(requests[0].sort,'price_asc');
  assert.equal(requests[0].selection,'popular');
  instance.keyword='  ';
  await instance.applyMarketFilters();
  assert.equal(requests[1].name,undefined);
});


test('site confirmation cancellation never submits; approval updates the originally selected product', async () => {
  const { instance } = app();
  const requests = [];
  instance.api = async (...args) => { requests.push(args); return {}; };
  instance.loadProducts = async () => {};
  instance.toast = () => {};
  instance.detail = { id: 42 };
  const canceled = instance.setProductStatus('WITHDRAWN');
  assert.match(confirmation.value.message, /撤回/);
  assert.equal(requests.length, 0);
  finishConfirmation(false);
  await canceled;
  assert.equal(requests.length, 0);
  const accepted = instance.setProductStatus('WITHDRAWN');
  instance.detail = { id: 99 };
  finishConfirmation(true);
  await accepted;
  assert.deepEqual(requests, [['/products/42/status', 'POST', { status: 'WITHDRAWN' }]]);
  assert.equal(confirmation.value, null);
});

test('duplicate confirmation requests do not replace the pending action', async () => {
  const first = requestConfirmation('确认撤回？');
  assert.equal(await requestConfirmation('其他操作'), false);
  assert.equal(confirmation.value.message, '确认撤回？');
  finishConfirmation(false);
  assert.equal(await first, false);
});
