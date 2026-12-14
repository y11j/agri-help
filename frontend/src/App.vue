<script>
import PageHeading from './components/PageHeading.vue';
import ProductCard from './components/ProductCard.vue';
import ProductForm from './components/ProductForm.vue';
import {api} from "./api.js";
import SideNavigation from "./components/SideNavigation.vue";
import PaginationBar from "./components/PaginationBar.vue";
import FarmerMap from './components/FarmerMap.vue';
import MarketplaceDesk from './components/MarketplaceDesk.vue';
import MarketplaceProfileFields from './components/MarketplaceProfileFields.vue';
import './marketplace.css';

export default {
 components:{PageHeading,SideNavigation,PaginationBar,ProductCard,ProductForm,FarmerMap,MarketplaceDesk,MarketplaceProfileFields},
 data(){return {user:null,page:'market',context:null,unread:0,inboxPreview:[],keyword:'',demandKeyword:'',marketTab:'supplies',favorites:[],orderFilter:'',applicationFocus:null,modal:'',registering:false,auth:{username:'',password:'',name:'',phone:'',role:'FARMER'},categories:[],products:[],total:0,currentPage:1,query:{},loading:false,busy:false,uploading:false,message:'',messageError:false,form:{},detail:null,reviewComment:'',application:{},notices:[],noticeForm:{},users:[],applications:[],profile:{},userForm:{},userKeyword:'',stats:{},roles:{FARMER:'农户',BUYER:'采购方 / 助农用户',ADMIN:'管理员'},productStates:['PENDING','APPROVED','REJECTED','WITHDRAWN','SOLD'],statLabels:[['users','注册用户'],['products','滞销登记'],['pending','待审核信息'],['approved','审核通过'],['applications','对接申请'],['completed','已完成对接']]};},
 computed:{
   orderStages(){return ['PENDING','WAITING_PAYMENT','WAITING_SHIPMENT','WAITING_RECEIPT','COMPLETED'];},
   visibleOrders(){
     return this.orderFilter
       ? this.applications.filter(order => this.orderState(order.status) === this.orderFilter)
       : this.applications;
   },
   today(){const d=new Date();return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`;},modalTitle(){return {auth:this.registering?'欢迎加入禾助农':'欢迎回来',product:this.form.id?'修改滞销登记':'登记滞销农产品',detail:'农产品详情',apply:'发起对接申请',userEdit:'修改用户资料',notice:this.noticeForm.id?'编辑公告':'发布公告'}[this.modal];}},
 async mounted(){document.addEventListener('keydown',e=>{if(e.key==='Escape')this.closeModal();});try{const [u,c]=await Promise.all([this.api('/auth/me'),this.api('/categories')]);this.user=u.guest?null:u;this.categories=c;await this.loadProducts();
    this.refreshInbox();
    this.inboxTimer = setInterval(() => { if (!document.hidden) this.refreshInbox(); }, 10000);
  }catch(e){this.toast(e.message,true);}},
 beforeUnmount(){clearInterval(this.inboxTimer);},
 methods:{api,
    orderState(status) {
      return status === 'ACCEPTED' ? 'WAITING_PAYMENT' : status;
    },
    orderStep(status) {
      return this.orderStages.indexOf(this.orderState(status));
    },

    async refreshInbox() {
      if (!this.user) { this.unread = 0; this.inboxPreview = []; return; }
      const account = this.user.id;
      try {
        const result = await this.api('/inbox');
        if (this.user?.id === account) {
          this.unread = result.unread;
          this.inboxPreview = result.items.slice(0, 3);
        }
      } catch { /* The inbox can be opened to see errors. */ }
    },
    async navigate(page) {
      if (!this.user && ['chats','inbox','mine','ownDemands','applications','favorites'].includes(page)) {
        this.openAuth();
        return;
      }
      if (page === 'chats' && this.user.role === 'ADMIN') page = 'inbox';
      if (page === 'market') {
        this.marketTab = 'supplies';
        this.keyword = '';
        this.demandKeyword = '';
      }
      await this.go(page, page === 'ownDemands' ? { own: true } : null);
      if (page === 'favorites') await this.loadFavorites();
      window.scrollTo({ top: 0 });
    },
    async searchWorkspace() {
      const value = this.keyword.trim();
      if (this.page === 'demands' || this.page === 'ownDemands') {
        await this.go(this.page, { keyword: value, own: this.page === 'ownDemands' });
        return;
      }
      if (this.page !== 'market') await this.go('market');
      if (this.marketTab === 'demands') {
        this.demandKeyword = value;
        return;
      }
      this.query.keyword = value;
      await this.search();
    },
    publishSupply() {
      if (this.marketTab === 'demands' || this.user?.role === 'BUYER') {
        this.navigate('ownDemands');
        return;
      }
      this.publish();
    },
    savedProducts() {
      if (!this.user) return [];
      try {
        return JSON.parse(localStorage.getItem('agri-favorites-' + this.user.id) || '[]');
      } catch {
        return [];
      }
    },
    saveFavorite(product) {
      if (!this.user) return this.openAuth();
      const ids = this.savedProducts();
      const saved = ids.includes(product.id);
      localStorage.setItem('agri-favorites-' + this.user.id,
        JSON.stringify(saved ? ids.filter(id => id !== product.id) : [...ids, product.id]));
      this.toast(saved ? '已取消收藏' : '已加入收藏');
      if (this.page === 'favorites') this.loadFavorites();
    },
    async loadFavorites() {
      const account = this.user?.id;
      const results = await Promise.allSettled(this.savedProducts().map(id => this.api('/products/' + id)));
      if (this.user?.id === account) {
        this.favorites = results.filter(result => result.status === 'fulfilled').map(result => result.value);
      }
    },
    openInboxItem(notification) {
      this.go('inbox', { notification });
      window.scrollTo({ top: 0 });
    },
    openFarmer(farmerId) {
      this.go('farmer', { farmerId });
    },
    openChat(peer, product) {
      if (!this.user) return this.openAuth();
      this.go('chats', { peer, product });
    },
    showApplication(id) {
      this.go('applications', { applicationId: id });
    },
 toast(msg,error=false){this.message=msg;this.messageError=error;clearTimeout(this.messageTimer);this.messageTimer=setTimeout(()=>this.message='',5000);},async action(fn){if(this.busy)return;this.busy=true;try{await fn();}catch(e){this.toast(e.message,true);}finally{this.busy=false;}},money(n){return Number(n).toFixed(2);},dateTime(s){return String(s||'').replace('T',' ').slice(0,16);},crop(id){return {1:'🍊',2:'🥬',3:'🌾',4:'🥚',5:'🌱'}[id]||'🌱';},statusName(s,date){if(s==='APPROVED'&&date&&date<this.today)return '已过供应期';return {PENDING:'待审核',APPROVED:'正在供应',REJECTED:'审核驳回',WITHDRAWN:'已撤回',SOLD:'已售出'}[s]||s;},applicationName(s){return {PENDING:'待确认',ACCEPTED:'待付款',WAITING_PAYMENT:'待付款',WAITING_SHIPMENT:'待发货',WAITING_RECEIPT:'待收货',REJECTED:'已拒绝',COMPLETED:'已完成',CANCELLED:'已取消'}[s]||s;},closeModal(){if(!this.busy&&!this.uploading)this.modal='';},openAuth(){this.registering=false;this.modal='auth';},async go(page,context=null){this.modal='';this.page=page;this.context=context;this.applicationFocus=context?.applicationId??null;this.orderFilter='';this.query={};this.currentPage=1;try{if(['market','mine','review'].includes(page))await this.loadProducts();if(page==='applications'){
      this.applications=await this.api('/applications');
      if(this.applicationFocus){
        await this.$nextTick();
        document.getElementById('application-'+this.applicationFocus)?.scrollIntoView({block:'nearest'});
      }
    }if(page==='notices')this.notices=await this.api('/notices');if(page==='users')this.users=await this.api('/admin/users');if(page==='stats')this.stats=await this.api('/admin/stats');if(page==='profile')this.profile={...this.user};}catch(e){this.toast(e.message,true);}},async loadProducts(){this.loading=true;try{const filterEntries = Object.entries(this.query).filter(([, value]) => value != null && value !== ''); const q=new URLSearchParams([...filterEntries,['page',this.currentPage],['scope',this.page==='mine'?'mine':this.page==='review'?'admin':'public']]);const out=await this.api('/products?'+q);this.products=out.items;this.total=out.total;}finally{this.loading=false;}},search(){this.currentPage=1;this.action(()=>this.loadProducts());},resetSearch(){this.query={};this.search();},category(id){this.query.category_id=id;this.search();},changePage(n){this.currentPage+=n;this.action(()=>this.loadProducts());},async submitAuth(){await this.action(async()=>{if(this.registering){await this.api('/auth/register','POST',this.auth);this.registering=false;this.toast('注册成功，请登录');}else{this.user=await this.api('/auth/login','POST',this.auth);this.modal='';this.auth.password='';this.toast('登录成功');await this.go('market');this.refreshInbox();}});},async logout(){await this.action(async()=>{await this.api('/auth/logout','POST');this.user=null;this.unread=0;this.inboxPreview=[];this.favorites=[];this.modal='';await this.go('market');});},publish(){if(!this.user)return this.openAuth();if(this.user.role!=='FARMER')return this.toast('请使用农户账号登记农产品',true);this.form={category_id:this.categories[0]?.id,unit:'斤',supply_start:this.today,supply_date:this.today,phone:this.user.phone,image:''};this.modal='product';},async showDetail(p){await this.action(async()=>{this.detail=await this.api('/products/'+p.id);this.reviewComment='';this.modal='detail';});},editProduct(){this.form={...this.detail};this.modal='product';},async uploadImage(e){const file=e.target.files[0];if(!file)return;if(file.size>3*1024*1024)return this.toast('图片不能超过3MB',true);this.uploading=true;try{const f=new FormData();f.append('file',file);this.form.image=(await this.api('/uploads','POST',f)).url;this.toast('图片上传成功');}catch(e){this.toast(e.message,true);}finally{this.uploading=false;}},async saveProduct(){if(!this.form.image)return this.toast('请上传至少一张产品图片',true);await this.action(async()=>{await this.api('/products'+(this.form.id?'/'+this.form.id:''),this.form.id?'PUT':'POST',this.form);this.modal='';this.toast('已提交，等待管理员审核');await this.go('mine');});},async review(result){if(!this.reviewComment.trim())return this.toast('请填写审核意见',true);await this.action(async()=>{await this.api('/products/'+this.detail.id+'/review','POST',{result,comment:this.reviewComment});this.modal='';this.toast('审核已保存');await this.loadProducts();});},async setProductStatus(status){if(!confirm(status==='SOLD'?'确认将此登记标记为已售出？':'确认撤回 / 下架此信息？'))return;await this.action(async()=>{await this.api('/products/'+this.detail.id+'/status','POST',{status});this.modal='';this.toast('状态已更新');await this.loadProducts();});},openApply(){this.application={phone:this.user.phone,quantity:'',note:''};this.modal='apply';},async submitApply(){await this.action(async()=>{await this.api('/products/'+this.detail.id+'/applications','POST',this.application);this.modal='';this.toast('申请已提交');await this.go('applications');});},async appStatus(a,status){if(!confirm('确认将该申请更新为“'+this.applicationName(status)+'”？'))return;await this.action(async()=>{await this.api('/applications/'+a.id+'/status','POST',{status});this.applications=await this.api('/applications');this.toast('申请状态已更新');});},async saveProfile(){await this.action(async()=>{this.user=await this.api('/profile','PUT',this.profile);window.dispatchEvent(new Event('farmer-region-changed'));this.toast('资料已保存');});},editNotice(n){this.noticeForm=n?{...n}:{title:'',content:'',status:'PUBLISHED'};this.modal='notice';},async saveNotice(){await this.action(async()=>{await this.api('/notices'+(this.noticeForm.id?'/'+this.noticeForm.id:''),this.noticeForm.id?'PUT':'POST',this.noticeForm);this.modal='';await this.go('notices');this.toast('公告已保存');});},async removeNotice(n){if(!confirm('确认删除公告“'+n.title+'”？'))return;await this.action(async()=>{await this.api('/notices/'+n.id,'DELETE');await this.go('notices');this.toast('公告已删除');});},editUser(u){this.userForm={...u};this.modal='userEdit';},async searchUsers(){await this.action(async()=>{this.users=await this.api('/admin/users?keyword='+encodeURIComponent(this.userKeyword));});},async saveUser(){await this.action(async()=>{await this.api('/admin/users/'+this.userForm.id,'PUT',{name:this.userForm.name,phone:this.userForm.phone});this.modal='';this.users=await this.api('/admin/users');this.toast('用户资料已修改');});},async toggleUser(u){if(!confirm('确认'+(u.enabled?'禁用':'启用')+'账号 '+u.username+'？'))return;await this.action(async()=>{await this.api('/admin/users/'+u.id,'PUT',{enabled:u.enabled?0:1});this.users=await this.api('/admin/users');this.toast('账号状态已更新');});}
 }
};

</script>
<template>
<div class="app-layout workspace" v-cloak>
<SideNavigation :user="user" :page="page" :unread="unread" :roles="roles"
  v-model:keyword="keyword" @navigate="navigate" @farmer="openFarmer" @login="openAuth" @logout="logout" @search="searchWorkspace"/>
<main>
<div class="content" :class="{ 'home-content': page === 'market' }">
<div v-if="page === 'market'" class="workspace-columns">
  <section id="market-products" class="workspace-panel workspace-catalog" aria-labelledby="catalog-title">
    <div class="workspace-panel-title workspace-catalog-title">
      <h1 id="catalog-title">供需大厅</h1>
      <span class="catalog-subtitle">农产品余量对接 · 产地直供 · 助农增收</span>
      <button v-if="user?.role !== 'ADMIN'" type="button" class="outline" @click="publishSupply">
        ＋ {{ marketTab === 'demands' || user?.role === 'BUYER' ? '发布需求' : '发布供给' }}
      </button>
    </div>
    <nav class="catalog-tabs" aria-label="供需类型">
      <button :class="{ selected: marketTab === 'supplies' }" @click="marketTab = 'supplies'">农产品供给</button>
      <button :class="{ selected: marketTab === 'demands' }" @click="marketTab = 'demands'">采购需求</button>
    </nav>
    <template v-if="marketTab === 'supplies'">
      <form class="catalog-filters" aria-label="供应筛选" @submit.prevent="search">
        <select v-model="query.category_id" aria-label="全部品类" @change="search">
          <option :value="undefined">全部品类</option>
          <option v-for="item in categories" :key="item.id" :value="item.id">{{ item.name }}</option>
        </select>
        <input v-model="query.origin" aria-label="产地" placeholder="全部地区" @change="search">
        <details class="catalog-price">
          <summary>价格区间</summary>
          <div>
            <input v-model="query.min_price" type="number" min="0" step="0.01" aria-label="最低单价" placeholder="最低">
            <input v-model="query.max_price" type="number" min="0" step="0.01" aria-label="最高单价" placeholder="最高">
            <button class="outline" type="submit">应用</button>
          </div>
        </details>
        <label class="available-filter"><input v-model="query.available" type="checkbox" true-value="yes" false-value="" @change="search">仅看有现货</label>
        <select v-model="query.sort" aria-label="供给排序" @change="search">
          <option :value="undefined">综合排序</option><option value="newest">最新发布</option>
          <option value="price_asc">价格从低到高</option><option value="price_desc">价格从高到低</option>
        </select>
      </form>
      <div v-if="loading" class="empty">正在读取供应信息…</div>
      <div v-else-if="!products.length" class="empty">暂无符合条件的农产品。</div>
      <div v-else class="workspace-products">
        <ProductCard v-for="product in products" :key="product.id" :p="product" page="market" :list-view="true"
          :status-name="statusName" :money="money" :crop="crop" :date-time="dateTime"
          :can-chat="!user || user.role === 'BUYER'" @detail="showDetail" @farmer="openFarmer"
          @chat="openChat({id: product.owner_id, name: product.owner_name}, product)"/>
      </div>
      <PaginationBar :page="currentPage" :total="total" @change="changePage"/>
    </template>
    <MarketplaceDesk v-else :key="'demand-tab:' + demandKeyword" page="demands" embedded :keyword="demandKeyword"
      :user="user" :categories="categories" :today="today" :date-time="dateTime" @chat="openChat"/>
  </section>
  <aside class="workspace-right">
    <FarmerMap/>
    <section class="workspace-panel workspace-inbox" aria-labelledby="workspace-inbox-title">
      <div class="workspace-panel-title">
        <h2 id="workspace-inbox-title">收件箱 <span v-if="unread" class="nav-unread">{{ unread }}</span></h2>
        <button class="text-btn" @click="navigate('inbox')">查看全部 〉</button>
      </div>
      <button v-for="item in inboxPreview" :key="item.id" type="button" class="workspace-inbox-entry"
        :class="{ unread: !item.read_at }" @click="openInboxItem(item)">
        <span class="inbox-status" aria-hidden="true"></span>
        <span class="inbox-symbol" aria-hidden="true">{{ item.kind === 'CHAT' ? '☏' : item.kind === 'DEMAND' ? '🛒' : '✉' }}</span>
        <strong>{{ item.message }}</strong>
        <time>{{ dateTime(item.created_at).slice(11) }}</time>
      </button>
      <p v-if="!inboxPreview.length" class="workspace-inbox-empty">{{ user ? '暂无站内通知。' : '登录后查看审核、私聊和交易通知。' }}</p>
    </section>
  </aside>
</div>
<section v-if="page === 'favorites'" class="subpage">
  <PageHeading title="收藏关注" description="集中查看你收藏的农产品。"><button class="outline" @click="navigate('market')">浏览农产品</button></PageHeading>
  <div v-if="!favorites.length" class="empty">可在农产品详情中收藏商品。</div>
  <div class="workspace-products">
    <ProductCard v-for="product in favorites" :key="product.id" :p="product" page="market" :list-view="true"
      :status-name="statusName" :money="money" :crop="crop" :date-time="dateTime" @detail="showDetail" @farmer="openFarmer"/>
  </div>
</section>
<div v-if="['mine','review'].includes(page)" class="subpage">
  <PageHeading :title="page === 'mine' ? '我的发布' : '商品审核'"
    :description="page === 'mine' ? '查看滞销登记的审核结果和供应状态。' : '检查待审核商品的供应信息，填写审核意见。'">
    <button v-if="page === 'mine'" class="primary" @click="publish">＋ 新增登记</button>
  </PageHeading>
  <section class="subpage-panel" aria-label="农产品供应">
    <form class="supply-search" @submit.prevent="search">
      <div class="supply-search-main">
        <span class="search-icon" aria-hidden="true"></span>
        <input v-model="query.name" aria-label="农产品名称" placeholder="搜索农产品名称">
        <button class="primary" type="submit">搜索</button>
      </div>
      <div class="supply-search-filters">
        <input v-model="query.origin" aria-label="产地" placeholder="产地 / 地区">
        <input v-model="query.min_price" type="number" min="0" step="0.01" aria-label="最低单价" placeholder="最低单价">
        <input v-model="query.max_price" type="number" min="0" step="0.01" aria-label="最高单价" placeholder="最高单价">
        <input v-model="query.since" type="date" aria-label="发布起始日期" title="发布起始日期">
        <select v-if="page !== 'market'" v-model="query.status" aria-label="状态">
          <option value="">全部状态</option>
          <option v-for="state in productStates" :key="state" :value="state">{{ statusName(state) }}</option>
        </select>
        <button type="button" class="text-btn" @click="resetSearch">重置</button>
      </div>
    </form>
    <div class="category-tabs">
      <button :class="{ selected: !query.category_id }" @click="category('')">全部农产品</button>
      <button v-for="item in categories" :key="item.id" :class="{ selected: query.category_id === item.id }" @click="category(item.id)">{{ item.name }}</button>
    </div>
    <div v-if="loading" class="empty">正在读取供应信息…</div>
    <div v-else-if="!products.length" class="empty">暂无符合条件的信息。可以调整筛选条件{{ page === 'mine' ? '，或新增一条登记' : '' }}。</div>
    <div v-else class="workspace-products">
      <ProductCard v-for="product in products" :key="product.id" :p="product" :page="page" :status-name="statusName" :list-view="true" :date-time="dateTime"
        :money="money" :crop="crop" @detail="showDetail" @farmer="openFarmer"/>
    </div>
    <PaginationBar :page="currentPage" :total="total" @change="changePage"/>
  </section>

</div>
<section v-if="page === 'applications'" class="subpage">
  <PageHeading title="交易订单" :description="user.role === 'FARMER' ? '确认采购申请并跟进发货。' : '查看对接进度并确认付款或收货。'"/>
  <nav class="subpage-tabs order-tabs" aria-label="订单状态">
    <button :class="{ selected: !orderFilter }" @click="orderFilter = ''">全部 <small>{{ applications.length }}</small></button>
    <button v-for="stage in orderStages" :key="stage" :class="{ selected: orderFilter === stage }"
      @click="orderFilter = stage">{{ applicationName(stage) }} <small>{{ applications.filter(order => orderState(order.status) === stage).length }}</small></button>
  </nav>
  <article v-for="a in visibleOrders" :key="a.id" :id="'application-'+a.id" class="subpage-panel order-card"
    :class="{ 'focused-application': applicationFocus === a.id }">
    <div class="order-card-heading"><div><h2>{{ a.product_name }}</h2><small>订单 #{{ a.id }} · {{ dateTime(a.created_at) }}</small></div>
      <span class="status-pill" :data-state="orderState(a.status)">{{ applicationName(a.status) }}</span>
    </div>
    <ol v-if="orderStep(a.status) >= 0" class="order-progress" aria-label="对接进度">
      <li v-for="(stage, index) in orderStages" :key="stage" :class="{ passed: index <= orderStep(a.status) }"
        :aria-current="index === orderStep(a.status) ? 'step' : undefined">{{ applicationName(stage) }}</li>
    </ol>
    <dl class="order-details">
      <div><dt>采购方</dt><dd>{{ a.buyer_name }}</dd></div>
      <div><dt>意向数量</dt><dd>{{ a.quantity }} {{ a.unit }}</dd></div>
      <div><dt>采购方电话</dt><dd>{{ a.phone }}</dd></div>
      <div><dt>农户电话</dt><dd>{{ a.farmer_phone }}</dd></div>
    </dl>
    <p class="order-note preserve">{{ a.note }}</p>
    <div class="order-actions actions">
      <template v-if="user.role === 'FARMER' && a.status === 'PENDING'">
        <button class="primary" @click="appStatus(a, 'WAITING_PAYMENT')">接受申请</button>
        <button class="outline" @click="appStatus(a, 'REJECTED')">拒绝</button>
      </template>
      <button v-if="user.role === 'BUYER' && orderState(a.status) === 'WAITING_PAYMENT'" class="primary" @click="appStatus(a, 'WAITING_SHIPMENT')">标记已付款</button>
      <button v-if="user.role === 'FARMER' && a.status === 'WAITING_SHIPMENT'" class="primary" @click="appStatus(a, 'WAITING_RECEIPT')">标记已发货</button>
      <button v-if="user.role === 'BUYER' && a.status === 'WAITING_RECEIPT'" class="primary" @click="appStatus(a, 'COMPLETED')">确认收货</button>
      <button v-if="(user.role === 'BUYER' && a.status === 'PENDING') || (user.role !== 'ADMIN' && orderState(a.status) === 'WAITING_PAYMENT')"
        class="outline" @click="appStatus(a, 'CANCELLED')">取消</button>
    </div>
  </article>
  <div v-if="!visibleOrders.length" class="subpage-empty"><strong>{{ orderFilter ? '此状态暂无订单' : '暂无对接订单' }}</strong>
    <button class="outline" @click="navigate('market')">浏览供需大厅</button></div>
</section>

<section v-if="page === 'notices'" class="subpage">
  <PageHeading title="公告资讯" description="查看平台公告与活动信息。">
    <button v-if="user?.role === 'ADMIN'" class="primary" @click="editNotice()">＋ 发布公告</button>
  </PageHeading>
  <div class="notice-list">
    <article v-for="n in notices" :key="n.id" class="subpage-panel notice-story">
      <time :datetime="n.created_at">{{ dateTime(n.created_at).slice(0, 10) }}</time>
      <div><h2>{{ n.title }} <span v-if="user?.role === 'ADMIN'" class="status-pill" :data-state="n.status">{{ n.status === 'DRAFT' ? '草稿' : '已发布' }}</span></h2>
        <p class="preserve">{{ n.content }}</p>
        <div v-if="user?.role === 'ADMIN'" class="actions">
          <button class="outline" @click="editNotice(n)">编辑</button><button class="text-btn" @click="removeNotice(n)">删除</button>
        </div>
      </div>
    </article>
  </div>
  <div v-if="!notices.length" class="subpage-empty"><strong>暂无公告</strong></div>
</section>

<section v-if="page === 'profile'" class="subpage">
  <PageHeading title="个人资料" description="更新联系信息和标签。"/>
  <div class="profile-layout">
    <aside class="subpage-panel profile-summary">
      <span class="subpage-avatar">{{ user.name.slice(0, 1) }}</span>
      <h2>{{ user.name }}</h2><p>@{{ user.username }}</p>
      <span class="status-pill">{{ roles[user.role] }}</span>
      <button v-if="user.role === 'FARMER'" class="outline" @click="openFarmer(user.id)">查看我的农户主页</button>
    </aside>
    <form class="subpage-panel profile-edit" @submit.prevent="saveProfile">
      <h2>基本信息</h2>
      <div class="form-grid"><label>姓名 / 机构名称<input v-model="profile.name" required maxlength="60"></label>
        <label>联系电话<input v-model="profile.phone" required maxlength="30"></label></div>
      <div v-if="user.role !== 'ADMIN'" class="profile-edit-section">
        <h2>{{ user.role === 'FARMER' ? '作物与产地' : '采购偏好' }}</h2>
        <MarketplaceProfileFields :form="profile" :role="user.role"/>
      </div>
      <div class="profile-form-actions"><button class="primary" :disabled="busy">保存资料</button></div>
    </form>
  </div>
</section>

<section v-if="page === 'users'" class="subpage">
  <PageHeading title="用户管理" description="查询账号、编辑用户资料并管理启用状态。"/>
  <div class="subpage-panel user-directory">
    <form class="workspace-search" @submit.prevent="searchUsers">
      <span class="search-icon" aria-hidden="true"></span><input v-model="userKeyword" aria-label="用户搜索" placeholder="按用户名或姓名查询">
      <button class="primary" type="submit">查询用户</button>
    </form>
    <div class="table-wrap"><table><thead><tr><th>账号</th><th>角色</th><th>联系电话</th><th>状态</th><th>操作</th></tr></thead>
      <tbody><tr v-for="u in users" :key="u.id">
        <td><div class="user-cell"><span class="subpage-avatar">{{ u.name.slice(0, 1) }}</span><div><strong>{{ u.name }}</strong><small>@{{ u.username }}</small></div></div></td>
        <td>{{ roles[u.role] }}</td><td>{{ u.phone }}</td>
        <td><span class="status-pill" :data-state="u.enabled ? 'APPROVED' : 'REJECTED'">{{ u.enabled ? '正常' : '已禁用' }}</span></td>
        <td><div class="actions"><button class="outline" @click="editUser(u)">修改资料</button><button v-if="u.role !== 'ADMIN'" class="text-btn" @click="toggleUser(u)">{{ u.enabled ? '禁用' : '启用' }}</button></div></td>
      </tr><tr v-if="!users.length"><td colspan="5">未找到符合条件的账号。</td></tr></tbody>
    </table></div>
  </div>
</section>

<section v-if="page === 'stats'" class="subpage">
  <PageHeading title="平台数据统计" description="查看用户、供应登记、审核和对接的汇总情况。"/>
  <div class="stats-overview">
    <article v-for="item in statLabels" :key="item[0]" class="subpage-panel stats-metric">
      <span>{{ item[1] }}</span><strong>{{ stats[item[0]] ?? 0 }}</strong>
    </article>
  </div>
  <section class="subpage-panel stats-chart"><h2>农产品类别分布</h2>
    <div v-for="c in stats.byCategory" :key="c.name" class="stats-bar">
      <span>{{ c.name }}</span><meter :max="Math.max(1, stats.products)" :value="c.total" :aria-label="c.name"></meter><strong>{{ c.total }}</strong>
    </div>
  </section>
</section>

<MarketplaceDesk class="subpage" v-if="['demands','ownDemands','demandReview','inbox','chats','farmer'].includes(page)"
  :key="page + ':' + (context?.peer?.id || context?.farmerId || context?.notification?.id || context?.keyword || '')"
  :page="page === 'ownDemands' ? 'demands' : page" :user="user" :context="context" :categories="categories" :today="today" :date-time="dateTime"
  @chat="openChat" @product="showDetail" @application="showApplication" @unread="unread = $event"/>
</div></main>
<div v-if="modal" class="modal-mask" @click.self="closeModal"><section class="modal" :class="{'wide':modal==='detail'||modal==='product'}" role="dialog" aria-modal="true" :aria-label="modalTitle"><div class="modal-header"><h2>{{modalTitle}}</h2><button class="close" @click="closeModal" aria-label="关闭弹窗">×</button></div>
<form v-if="modal==='auth'" @submit.prevent="submitAuth"><div class="auth-tabs"><button type="button" :class="{selected:!registering}" @click="registering=false">账号登录</button><button type="button" :class="{selected:registering}" @click="registering=true">注册账号</button></div><label>用户名<input v-model="auth.username" required autocomplete="username" pattern="[A-Za-z0-9_]{3,40}" placeholder="3至40位字母、数字或下划线"></label><label>密码<input v-model="auth.password" type="password" required minlength="8" maxlength="100" :autocomplete="registering?'new-password':'current-password'" placeholder="至少8位"></label><template v-if="registering"><label>姓名 / 机构<input v-model="auth.name" required maxlength="60"></label><label>联系电话<input v-model="auth.phone" required maxlength="30"></label><label>身份<select v-model="auth.role"><option value="FARMER">农户（发布滞销信息）</option><option value="BUYER">采购方 / 爱心助农用户</option></select></label><MarketplaceProfileFields :form="auth" :role="auth.role"/></template><button class="primary full" :disabled="busy">{{registering?'注册并返回登录':'登录'}}</button><div class="demo-accounts"><p>演示账号 · 密码均为 Demo123456</p><button v-for="a in [['farmer','农户'],['buyer','采购方'],['admin','管理员']]" type="button" @click="auth.username=a[0];auth.password='Demo123456'">填入{{a[1]}}账号</button></div></form>
<ProductForm v-if="modal==='product'" :form="form" :categories="categories" :today="today" :busy="busy" :uploading="uploading" @save="saveProduct" @upload="uploadImage"/>
<div v-if="modal==='detail'&&detail"><div class="detail-banner" :class="'crop-'+detail.category_id"><img v-if="detail.image" :src="detail.image" :alt="detail.name"><span v-else>{{crop(detail.category_id)}}</span><div><span class="badge">{{statusName(detail.status,detail.supply_date)}}</span><h2>{{detail.name}}</h2><p>{{detail.origin}} · {{detail.category_name}}</p></div></div><div class="detail-data"><div><small>预期单价</small><strong>¥{{money(detail.price)}} / {{detail.unit}}</strong></div><div><small>供应数量</small><strong>{{detail.quantity}} {{detail.unit}}</strong></div><div><small>供应时间</small><strong>{{detail.supply_start}} 至 {{detail.supply_date}}</strong></div></div><h3>产品与滞销说明</h3><p class="preserve">{{detail.reason}}</p><div class="contact-box">发布者：{{detail.owner_name}}<br>联系电话：{{detail.phone}}</div><div v-if="detail.reviews?.length"><h3>审核记录</h3><p v-for="r in detail.reviews">{{statusName(r.result)}} · {{r.comment}} <small>{{dateTime(r.created_at)}}</small></p></div><div class="actions detail-actions">
<button v-if="detail.status === 'APPROVED'" class="outline" @click="saveFavorite(detail)">{{ savedProducts().includes(detail.id) ? '取消收藏' : '☆ 收藏' }}</button>
<button v-if="user?.role==='BUYER'&&detail.status==='APPROVED'&&detail.supply_date>=today" class="outline"
  @click="openChat({id:detail.owner_id,name:detail.owner_name},detail)">私聊农户</button><button v-if="!user" class="primary" @click="openAuth">登录后发起对接</button><button v-if="user?.role==='BUYER'&&detail.status==='APPROVED'&&detail.supply_date>=today" class="primary" @click="openApply">发起对接申请</button><template v-if="user?.role==='FARMER'&&user.id===detail.owner_id&&detail.status!=='SOLD'"><button class="primary" @click="editProduct">修改登记</button><button v-if="!['WITHDRAWN','SOLD'].includes(detail.status)" @click="setProductStatus('WITHDRAWN')">撤回</button></template><template v-if="user&&(user.id===detail.owner_id||user.role==='ADMIN')&&!['SOLD','WITHDRAWN'].includes(detail.status)"><button @click="setProductStatus('SOLD')">标记已售出</button></template><template v-if="user?.role==='ADMIN'&&detail.status==='PENDING'"><label class="full">审核意见<textarea v-model="reviewComment" required maxlength="500" placeholder="填写审核通过或驳回的原因"></textarea></label><button class="primary" @click="review('APPROVED')">审核通过</button><button @click="review('REJECTED')">驳回修改</button></template><button v-if="user?.role==='ADMIN'&&!['SOLD','WITHDRAWN'].includes(detail.status)" @click="setProductStatus('WITHDRAWN')">下架信息</button></div></div>
<form v-if="modal==='apply'" @submit.prevent="submitApply"><p>对接产品：<strong>{{detail.name}}</strong></p><label>意向采购数量（{{detail.unit}}）<input v-model="application.quantity" required type="number" min="0.01" :max="detail.quantity" step="0.01"></label><label>需求说明<textarea v-model="application.note" required maxlength="1000" rows="4" placeholder="采购用途、规格要求、提货安排等"></textarea></label><label>联系电话<input v-model="application.phone" required maxlength="30"></label><button class="primary" :disabled="busy">提交对接申请</button></form>
<form v-if="modal==='userEdit'" @submit.prevent="saveUser"><label>姓名 / 机构<input v-model="userForm.name" required maxlength="60"></label><label>联系电话<input v-model="userForm.phone" required maxlength="30"></label><button class="primary" :disabled="busy">保存用户资料</button></form>
<form v-if="modal==='notice'" @submit.prevent="saveNotice"><label>公告标题<input v-model="noticeForm.title" required maxlength="120"></label><label>公告状态<select v-model="noticeForm.status"><option value="PUBLISHED">公开发布</option><option value="DRAFT">草稿（仅管理员可见）</option></select></label><label>公告内容<textarea v-model="noticeForm.content" required maxlength="5000" rows="8"></textarea></label><button class="primary" :disabled="busy">保存公告</button></form>
</section></div><div v-if="message" class="toast" role="status" :class="{error:messageError}">{{message}}</div>
</div>
</template>
