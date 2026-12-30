import test from 'node:test';
import assert from 'node:assert/strict';
import {liveRefreshMethods} from '../src/live-refresh.js';
import {isDomainMutation} from '../src/data-sync.js';

function model(overrides={}) {
  const vm={user:{id:1},page:'mine',modal:'',query:{name:'尚未提交的搜索'},currentPage:2,productListQuery:'scope=mine&page=2&name=苹果',productListPage:'mine',productRequest:1,productRefreshRequest:0,detailRequest:0,liveDisposed:false,loading:false,marketLoadingMore:false,products:[{id:10,quantity:100}],selectedReviewIds:[],detailUnavailable:false,...overrides};
  for(const [name,method] of Object.entries(liveRefreshMethods))vm[name]=method.bind(vm);
  return vm;
}
test('inventory refresh retains applied filters, current page and unsubmitted search',async()=>{
  const vm=model({api:async path=>{const q=new URL('http://local'+path).searchParams;assert.equal(q.get('name'),'苹果');assert.equal(q.get('page'),'2');return {total:18,items:[{id:10,quantity:37}]};}});
  await vm.refreshProductList();
  assert.equal(vm.products[0].quantity,37);assert.equal(vm.currentPage,2);assert.equal(vm.query.name,'尚未提交的搜索');
});
test('market refresh keeps all loaded pages and removes no-longer-public products',async()=>{
  const vm=model({page:'market',productListPage:'market',productListQuery:'scope=public&page=1',products:Array.from({length:18},(_,i)=>({id:i+1,quantity:100})),api:async path=>{
    const page=Number(new URL('http://local'+path).searchParams.get('page'));
    return {total:12,items:Array.from({length:page===1?9:3},(_,i)=>({id:(page-1)*9+i+1,quantity:37}))};
  }});
  await vm.refreshProductList();
  assert.equal(vm.products.length,12);assert.equal(vm.currentPage,2);assert.equal(vm.total,12);assert.equal(vm.products[9].quantity,37);
});
test('late inventory responses cannot overwrite newer results or a different page',async()=>{
  let release;let calls=0;
  const vm=model({api:()=>++calls===1?new Promise(resolve=>release=resolve):Promise.resolve({total:18,items:[{id:10,quantity:37}]})});
  const old=vm.refreshProductList();await vm.refreshProductList();release({total:18,items:[{id:10,quantity:100}]});await old;
  assert.equal(vm.products[0].quantity,37);
  vm.api=()=>new Promise(resolve=>release=resolve);const leaving=vm.refreshProductList();vm.page='favorites';release({total:18,items:[{id:10,quantity:2}]});await leaving;
  assert.equal(vm.products[0].quantity,37);
});
test('availability refresh preserves application quantity, address and notes',async()=>{
  const application={quantity:80,note:'我的采购说明',shipping_address:'我的收货地址'};
  const vm=model({modal:'apply',detail:{id:5,quantity:100,available_quantity:100},application,api:async()=>({id:5,quantity:37,available_quantity:20})});
  await vm.refreshActiveProduct();
  assert.equal(vm.detail.quantity,37);assert.equal(vm.detail.available_quantity,20);assert.deepEqual(vm.application,application);
});
test('unavailable products block stale applications while temporary errors do not mark them as removed',async()=>{
  const vm=model({modal:'apply',detail:{id:5,quantity:100},application:{quantity:80},api:async()=>{throw Object.assign(Error('失效'),{status:403});}});
  await vm.refreshActiveProduct();assert.equal(vm.detailUnavailable,true);assert.equal(vm.application.quantity,80);
  vm.detailUnavailable=false;vm.api=async()=>{throw Object.assign(Error('暂时失败'),{status:500});};await vm.refreshActiveProduct();assert.equal(vm.detailUnavailable,false);
});
test('product edit refresh reports the new inventory without replacing the edit draft',async()=>{
  const vm=model({modal:'product',form:{id:5,quantity:80},api:async()=>({id:5,quantity:37,available_quantity:37,status:'APPROVED'})});
  vm.editProductBaseline=vm.productLiveKey({id:5,quantity:100,status:'APPROVED'});
  await vm.refreshActiveProduct();assert.equal(vm.form.quantity,80);assert.equal(vm.liveEditingProduct.quantity,37);assert.equal(vm.productEditChanged,true);
});
test('review refresh preserves valid selections and selections on other pages',async()=>{
  const vm=model({page:'review',productListPage:'review',currentPage:1,productListQuery:'scope=admin&status=PENDING&page=1',products:[{id:1,status:'PENDING'},{id:2,status:'PENDING'}],selectedReviewIds:[1,2,99],api:async()=>({total:1,items:[{id:1,status:'PENDING',quantity:37}]})});
  await vm.refreshProductList();assert.deepEqual(vm.selectedReviewIds,[1,99]);assert.equal(vm.reviewPendingTotal,1);
});
test('business writes trigger shared refresh but chat read receipts and reads do not create refresh loops',()=>{
  for(const [path,method] of [['/products/1','PUT'],['/products/1/sales','POST'],['/applications/1/status','POST'],['/demands/1/review','POST'],['/favorites/1','DELETE'],['/farmers/posts','POST']])assert.equal(isDomainMutation(path,method),true,path);
  for(const [path,method] of [['/products','GET'],['/applications','GET'],['/chats/1/read','POST'],['/inbox/read-all','POST'],['/auth/login','POST']])assert.equal(isDomainMutation(path,method),false,path);
});
