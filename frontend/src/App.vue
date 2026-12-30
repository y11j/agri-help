<script>
import ConfirmationDialog from './components/ConfirmationDialog.vue';
import { confirmation, requestConfirmation, finishConfirmation } from './confirmation.js';
import { buildMarketQuery } from './market-filters.js';
import UserAvatar from './components/UserAvatar.vue';
import RegionSelect from './components/RegionSelect.vue';
import ChineseDateInput from './components/ChineseDateInput.vue';
import PageHeading from './components/PageHeading.vue';
import ProductDetail from './components/ProductDetail.vue';
import HomeIcon from './components/HomeIcon.vue';
import ReviewDialog from './components/ReviewDialog.vue';
import AiReviewPanel from './components/AiReviewPanel.vue';
import InfoTip from './components/InfoTip.vue';
import ProductCard from './components/ProductCard.vue';
import ProductReviewRow from './components/ProductReviewRow.vue';
import OrderShipping from './components/OrderShipping.vue';
import QuantityInput from './components/QuantityInput.vue';
import ProductIdentity from './components/ProductIdentity.vue';
import MarketFeed from './components/MarketFeed.vue';
import ProductForm from './components/ProductForm.vue';
import OrderProgressDialog from './components/OrderProgressDialog.vue';
import ExpiryBadge from './components/ExpiryBadge.vue';
import { createNavigation } from './navigation.js';
import {api} from "./api.js";
import {subscribeDataChanges} from './data-sync.js';
import {liveRefreshMethods} from './live-refresh.js';
import SideNavigation from "./components/SideNavigation.vue";
import PaginationBar from "./components/PaginationBar.vue";
import HomeDashboard from './components/HomeDashboard.vue';
import MarketplaceDesk from './components/MarketplaceDesk.vue';
import MarketplaceProfileFields from './components/MarketplaceProfileFields.vue';
import './marketplace.css';
import { connectChat, disconnectChat } from './chat.js';

export default {
 provide(){return {currentDate:()=>this.today};},
 components:{ConfirmationDialog,QuantityInput,OrderShipping,ProductReviewRow,HomeIcon,ProductDetail,AiReviewPanel,ReviewDialog,ProductIdentity,InfoTip,RegionSelect,ChineseDateInput,ExpiryBadge,OrderProgressDialog,PageHeading,SideNavigation,PaginationBar,ProductCard,MarketFeed,ProductForm,HomeDashboard,MarketplaceDesk,MarketplaceProfileFields},
 watch: {'user.id'(){ connectChat(this.user); this.loadFavorites().catch(e => this.toast(e.message,true)); }},
 data(){return {liveClock:Date.now(),editProductBaseline:null,productEditChanged:false,liveEditingProduct:null,liveDisposed:false,liveDirty:false,liveRefreshing:false,liveTimer:null,productListQuery:"",productListPage:null,productRefreshRequest:0,detailRequest:0,detailUnavailable:false,homeRequest:0,favoriteRequest:0,orderRejection:null,orderRequest:0,orderRefreshing:false,inboxRequest:0,orderProgress:null,favoriteIds:[],homeRecommendationMode:'recommended',user:null,page:'home',homeProducts:[],homeLoading:false,context:null,chatUnread:0,unread:0,inboxPreview:[],keyword:'',demandKeyword:'',marketTab:'supplies',marketFilters:{},marketFilterError:'',marketLoadingMore:false,marketLoadError:'',productRequest:0,favorites:[],orderFilter:'',applicationFocus:null,modal:'',registering:false,auth:{username:'',password:'',name:'',phone:'',role:'FARMER'},categories:[],products:[],total:0,currentPage:1,query:{},loading:false,busy:false,uploading:false,message:'',messageError:false,form:{},detail:null,application:{},sale:{quantity:''},selectedReviewIds:[],reviewPendingTotal:null,reviewRequest:null,notices:[],noticeForm:{},users:[],applications:[],profile:{},userForm:{},userKeyword:'',stats:{},roles:{FARMER:'农户',BUYER:'采购方 / 助农用户',ADMIN:'管理员'},productStates:['PENDING','APPROVED','REJECTED','WITHDRAWN','SOLD'],statLabels:[['users','注册用户'],['products','滞销登记'],['pending','待审核信息'],['approved','审核通过'],['applications','对接申请'],['completed','已完成对接']]};},
 computed:{
   pendingConfirmation(){return confirmation.value;},
   marketFiltersDirty(){
     try { const {name,keyword,selection,available,sort,...applied} = this.query; return JSON.stringify(buildMarketQuery(this.marketFilters)) !== JSON.stringify(buildMarketQuery(applied)); }
     catch { return true; }
   },
   pendingReviewProducts(){return this.page==='review'?this.products.filter(p=>p.status==='PENDING'):[];},
   allReviewsSelected(){return this.pendingReviewProducts.length>0&&this.pendingReviewProducts.every(p=>this.selectedReviewIds.includes(p.id));},
   orderStages(){return ['PENDING','WAITING_PAYMENT','WAITING_SHIPMENT','WAITING_RECEIPT','COMPLETED'];},
   visibleOrders(){
     return this.orderFilter
       ? this.applications.filter(order => this.orderState(order.status) === this.orderFilter)
       : this.applications;
   },
   today(){const d=new Date(this.liveClock);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`;},modalTitle(){return {orderProgress:'订单进度',auth:this.registering?'注册账号':'账号登录',product:this.form.id?'修改滞销登记':'登记滞销农产品',detail:'农产品详情',apply:'发起对接申请',sale:'登记售出数量',userEdit:'修改用户资料',notice:this.noticeForm.id?'编辑公告':'发布公告'}[this.modal];}},
 async mounted(){document.addEventListener('keydown',e=>{if(e.key==='Escape')this.closeModal();});try{const [u,c]=await Promise.all([this.api('/auth/me'),this.api('/categories')]);this.user=u.guest?null:u;this.categories=c;
    this.navigation = createNavigation(window, route => this.restoreNavigation(route));
    await this.restoreNavigation(this.navigation.initial);
    this.stopDataSync=subscribeDataChanges(this.scheduleLiveRefresh);
    this.refreshInbox();
    window.addEventListener('chat-message', this.refreshInbox);
    window.addEventListener('chat-ready', this.refreshInbox);
    window.addEventListener('chat-read', this.refreshInbox);
    window.addEventListener('inbox-read', this.refreshInbox);
    window.addEventListener('focus', this.refreshLiveState);
    document.addEventListener('visibilitychange', this.refreshLiveState);
    this.inboxTimer = setInterval(this.refreshLiveState, 10000);
  }catch(e){this.toast(e.message,true);}},
 beforeUnmount(){finishConfirmation(false);this.liveDisposed=true;this.stopDataSync?.();clearTimeout(this.liveTimer);this.navigation?.dispose();clearInterval(this.inboxTimer);disconnectChat();window.removeEventListener('chat-message',this.refreshInbox);window.removeEventListener('chat-ready',this.refreshInbox);window.removeEventListener('chat-read',this.refreshInbox);window.removeEventListener('inbox-read',this.refreshInbox);window.removeEventListener('focus',this.refreshLiveState);document.removeEventListener('visibilitychange',this.refreshLiveState);},
 methods:{...liveRefreshMethods,api,
    async applyMarketFilters() {
      this.marketFilterError = '';
      let query;
      try { query = buildMarketQuery({...this.marketFilters,selection:this.query.selection,available:this.query.available,sort:this.query.sort}, this.keyword); }
      catch (error) { this.marketFilterError = error.message; return; }
      await this.action(async () => {
        this.query = query;
        this.currentPage = 1;
        await this.loadProducts();
      });
    },
    async searchMarketName() {
      await this.action(async () => {
        const query = {...this.query};
        delete query.keyword;
        if (this.keyword.trim()) query.name = this.keyword.trim();
        else delete query.name;
        this.query = query;
        this.currentPage = 1;
        await this.loadProducts();
      });
    },
    async chooseMarketSort(sort) {
      await this.action(async () => {
        const query = {...this.query};
        if (sort === 'recommended') delete query.sort;
        else query.sort = sort;
        this.query = query;
        this.currentPage = 1;
        await this.loadProducts();
      });
    },
    async chooseMarketTag(tag) {
      await this.action(async () => {
        const query = {...this.query};
        if (tag === 'all') { delete query.selection; delete query.available; }
        else if (tag === 'available') {
          if (query.available === 'yes') delete query.available;
          else { query.available = 'yes'; if (query.selection === 'presale') delete query.selection; }
        } else {
          if (query.selection === tag) delete query.selection;
          else query.selection = tag;
          if (tag === 'presale') delete query.available;
        }
        this.query = query;
        this.currentPage = 1;
        await this.loadProducts();
      });
    },
    async clearMarketFilters() {
      await this.action(async () => {
        this.marketFilters = {};
        this.marketFilterError = '';
        this.keyword = '';
        this.query = {};
        this.currentPage = 1;
        await this.loadProducts();
      });
    },
    switchMarketTab(tab) {
      if (tab === this.marketTab) return;
      const context = { marketTab: tab };
      this.navigation?.visit(this.navigationSnapshot(), { page: 'market', context, userId: this.user?.id ?? null });
      this.context = context;
      this.marketTab = tab;
    },
    async uploadAvatar(event) {
      const file = event.target.files?.[0];
      if (!file) return;
      if (file.size > 3 * 1024 * 1024) { this.toast('头像不能超过3MB', true); event.target.value = ''; return; }
      this.uploading = true;
      try {
        const body = new FormData(); body.append('file', file);
        const updated = await this.api('/profile/avatar', 'POST', body);
        this.user = updated;
        this.profile.avatar = updated.avatar;
        this.toast('头像已更新');
      } catch (error) { this.toast(error.message, true); }
      finally { this.uploading = false; event.target.value = ''; }
    },
    navigationSnapshot() {
      return { page: this.page, context: ['chats','farmer'].includes(this.page)
        ? (this.$refs.marketplaceDesk?.navigationContext() || this.context) : this.page === 'market' ? { marketTab: this.marketTab } : this.context,
        userId: this.user?.id ?? null };
    },
    async restoreNavigation(route) {
      const privatePages = ['mine','ownDemands','chats','inbox','applications','favorites','review','demandReview','users','stats','profile'];
      if ((route.userId != null && route.userId !== this.user?.id) || (!this.user && privatePages.includes(route.page)) || (route.page==='favorites' && this.user?.role!=='BUYER')) {
        await this.go('home', null, false);
        return;
      }
      await this.go(route.page, route.context, false);
    },
    async choosePublication(value) {
      this.query.publication=value; this.query.status=''; this.currentPage=1;
      await this.action(() => this.loadProducts());
    },
    async editListing(product) {
      await this.action(async () => {
        const detail=await this.api('/products/'+product.id);
        if (Number(detail.active_applications)>0) throw Error('请先处理该登记所有进行中的对接申请，再修改登记');
        this.detail=detail;this.editProduct();
      });
    },
    async withdrawListing(product) {
      if (!(await requestConfirmation('确认撤回“'+product.name+'”？撤回后不再公开，后续可修改并重新提交审核。'))) return;
      await this.action(async () => {
        await this.api('/products/'+product.id+'/status','POST',{status:'WITHDRAWN'});
        await this.loadProducts(); this.toast('登记已撤回');
      });
    },
    async showOrderProgress(order) {
      await this.action(async () => {
        this.orderProgress = await this.api('/applications/' + order.id + '/progress');
        this.modal = 'orderProgress';
      });
    },
    async appStatus(order,status) {
      if(status==='REJECTED'){this.orderRejection=order;return;}
      if (!(await requestConfirmation('确认将该申请更新为“'+this.applicationName(status)+'”？'))) return;
      await this.action(async () => {
        await this.api('/applications/'+order.id+'/status','POST',{status});
        await this.refreshOrders();
        this.refreshInbox();
        this.toast('申请状态已更新');
      });
    },
    async submitOrderRejection(reason) {
      await this.api('/applications/'+this.orderRejection.id+'/status','POST',{status:'REJECTED',rejection_reason:reason});
    },
    async orderRejectionCompleted() {
      this.orderRejection=null;
      this.toast('已拒绝订单');
      await this.action(async()=>{await this.refreshOrders();await this.refreshInbox();});
    },
    async loadMoreMarket() {
      if(this.page!=='market'||this.marketTab!=='supplies'||this.loading||this.marketLoadingMore||this.currentPage*9>=this.total)return;
      const request=this.productRequest;
      const next=this.currentPage+1;
      this.marketLoadingMore=true;
      this.marketLoadError='';
      try {
        const filters=Object.entries(this.query).filter(([,value])=>value!=null&&value!=='');
        const q=new URLSearchParams([...filters,['page',next],['scope','public']]);
        const out=await this.api('/products?'+q);
        if(request!==this.productRequest||this.page!=='market')return;
        const ids=new Set(this.products.map(p=>p.id));
        this.products.push(...out.items.filter(p=>!ids.has(p.id)));
        this.total=out.total;
        this.currentPage=next;
      }catch(e){if(request===this.productRequest&&this.page==='market')this.marketLoadError=e.message;}
      finally{if(request===this.productRequest)this.marketLoadingMore=false;}
    },
    toggleReviewSelection(event) {
      this.selectedReviewIds = event.target.checked ? this.pendingReviewProducts.map(p => p.id) : [];
    },
    async selectAllPendingReviews() {
      await this.action(async () => {
        const filters = Object.entries(this.query).filter(([, value]) => value != null && value !== '');
        const query = new URLSearchParams(filters);
        query.set('scope', 'admin');
        query.set('status', 'PENDING');
        query.set('page', '1');
        const first = await this.api('/products?' + query);
        if (first.total > 100) return this.toast('每批最多审核100件，请缩小筛选范围后再全选', true);
        const ids = first.items.map(p => p.id);
        for (let page = 2; page <= Math.ceil(first.total / 9); page++) {
          query.set('page', String(page));
          const result = await this.api('/products?' + query);
          ids.push(...result.items.map(p => p.id));
        }
        this.selectedReviewIds = [...new Set(ids)];
      });
    },
    openBatchReview(result, event) {
      if (!this.selectedReviewIds.length || this.busy || this.loading) return;
      this.reviewRequest = { ids: [...this.selectedReviewIds], result, batch: true, anchor:event?.currentTarget.closest('.batch-review-toolbar') };
    },
    review(result, product = null, source = null) {
      if (this.busy) return;
      const target = product || this.detail;
      this.reviewRequest = { ids: [target.id], result, name: target.name, batch: false, anchor:source?.closest('.review-product-row,.product-detail-footer') };
    },
    async submitReview(comment) {
      const request = this.reviewRequest;
      if (request.batch) return this.api('/products/batch-review', 'POST', { ids: request.ids, result: request.result, comment });
      return this.api('/products/' + request.ids[0] + '/review', 'POST', { result: request.result, comment });
    },
    async reviewCompleted() {
      const request = this.reviewRequest;
      this.reviewRequest = null;
      this.$refs.aiReviewPanel?.refresh();
      this.modal = '';
      this.toast((request.batch ? '已批量' : '已') + (request.result === 'APPROVED' ? '通过' : '驳回') + (request.batch ? ` ${request.ids.length} 件商品` : ''));
      await this.action(async () => {
        if (this.page === 'home') await this.loadHome();
        else if (['market', 'mine', 'review'].includes(this.page)) await this.loadProducts();
        await this.refreshInbox();
      });
    },
    async openSale() {
      await this.action(async () => {
        this.detail = await this.api('/products/' + this.detail.id);
        this.detailUnavailable=false;
        this.sale = { quantity: '' };
        this.modal = 'sale';
      });
    },
    async submitSale() {
      await this.action(async () => {
        await this.api('/products/' + this.detail.id + '/sales', 'POST', this.sale);
        this.modal = '';
        this.toast('售出数量已登记，库存已更新；售罄商品自动下架');
        if (this.page === 'home') await this.loadHome();
        else if (['market', 'mine', 'review'].includes(this.page)) await this.loadProducts();
        else if (this.page === 'favorites') await this.loadFavorites();
      });
    },
    async browseHomeCategory(categoryId) {
      await this.navigate('market');
      this.marketFilters.category_id = categoryId;
      this.query.category_id = categoryId;
      await this.loadProducts();
    },
    async loadHome() {
      const request=++this.homeRequest,account=this.user?.id,mode=this.homeRecommendationMode;
      this.homeLoading = true;
      try {
        const result = await this.api('/products?scope=public&page=1&sort='+this.homeRecommendationMode);
        if(request===this.homeRequest && account===this.user?.id && mode===this.homeRecommendationMode)this.homeProducts = result.items.slice(0, 6);
      } finally {
        if(request===this.homeRequest)this.homeLoading = false;
      }
    },
    orderState(status) {
      return status === 'ACCEPTED' ? 'WAITING_PAYMENT' : status;
    },
    orderStep(status) {
      return this.orderStages.indexOf(this.orderState(status));
    },

    refreshLiveState() { return this.refreshVisibleState(); },
    async refreshOrders() {
      if(!this.user || this.page!=='applications')return;
      const account=this.user.id,request=++this.orderRequest;
      const progressId=this.modal==='orderProgress' ? this.orderProgress?.order.id : null;
      this.orderRefreshing=true;
      try {
        const orders=await this.api('/applications');
        if(this.user?.id!==account || request!==this.orderRequest || this.page!=='applications')return;
        this.applications=orders;
        if(progressId && this.modal==='orderProgress' && this.orderProgress?.order.id===progressId){
          const progress=await this.api('/applications/'+progressId+'/progress');
          if(this.user?.id===account && request===this.orderRequest && this.modal==='orderProgress' && this.orderProgress?.order.id===progressId)this.orderProgress=progress;
        }
      } finally { if(request===this.orderRequest)this.orderRefreshing=false; }
    },
    async refreshInbox() {
      if (!this.user) { this.chatUnread=0; this.unread = 0; this.inboxPreview = []; return; }
      const account = this.user.id;
      const request=++this.inboxRequest;
      try {
        const [result,chat]=await Promise.all([this.api('/inbox'),this.user.role==='ADMIN'?Promise.resolve({total:0}):this.api('/chats/unread')]);
        if (this.user?.id === account && request===this.inboxRequest) {
          this.chatUnread=chat.total; this.unread = result.unread;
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
      if (page === 'favorites' && this.user?.role !== 'BUYER') return;
      if (page === 'market') {
        this.keyword = '';
      }
      await this.go(page, page === 'ownDemands' ? { own: true } : null);
      window.scrollTo({ top: 0 });
    },
    savedProducts() { return this.favoriteIds; },
    async saveFavorite(product) {
      if (!this.user) return this.openAuth();
      if (this.user.role !== 'BUYER') return this.toast('请使用采购方账号收藏商品', true);
      await this.action(async () => {
        const saved = this.favoriteIds.includes(product.id);
        await this.api('/favorites/' + product.id, saved ? 'DELETE' : 'PUT');
        await this.loadFavorites();
        this.toast(saved ? '已取消收藏' : '已加入收藏');
      });
    },
    async loadFavorites() {
      const request=++this.favoriteRequest;
      const account = this.user?.id;
      if (this.user?.role !== 'BUYER') { this.favoriteIds=[]; this.favorites=[]; return; }
      const result = await this.api('/favorites');
      if (this.user?.id === account && request===this.favoriteRequest) { this.favoriteIds=result.ids; this.favorites=result.items; }
    },
    async chooseHomeRecommendation(mode) {
      this.homeRecommendationMode=mode;
      await this.action(() => this.loadHome());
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
 toast(msg,error=false){this.message=msg;this.messageError=error;clearTimeout(this.messageTimer);this.messageTimer=setTimeout(()=>this.message='',5000);},async action(fn){if(this.busy)return;this.busy=true;try{await fn();}catch(e){this.toast(e.message,true);this.scheduleLiveRefresh();}finally{this.busy=false;}},money(n){return Number(n).toFixed(2);},dateTime(s){return String(s||'').replace('T',' ').slice(0,16);},crop(id){return {1:'🍊',2:'🥬',3:'🌾',4:'🥚',5:'🌱'}[id]||'🌱';},statusName(s,date){if(s==='APPROVED'&&date&&date<this.today)return '已过供应期';return {PENDING:'待审核',APPROVED:'正在供应',REJECTED:'审核驳回',WITHDRAWN:'已撤回',SOLD:'已售出'}[s]||s;},applicationName(s){return {PENDING:'待确认',ACCEPTED:'待付款',WAITING_PAYMENT:'待付款',WAITING_SHIPMENT:'待发货',WAITING_RECEIPT:'待收货',REJECTED:'已拒绝',COMPLETED:'已完成',CANCELLED:'已取消'}[s]||s;},closeModal(){if(!this.busy&&!this.uploading){this.modal='';if(this.reviewRequest && !this.reviewRequest.batch)this.reviewRequest=null;}},openAuth(){this.registering=false;this.modal='auth';},async go(page,context=null,recordHistory=true){if(page==='demands'){page='market';context={...context,marketTab:'demands'};}if(recordHistory)this.navigation?.visit(this.navigationSnapshot(),{page,context,userId:this.user?.id??null});this.modal='';this.reviewRequest=null;this.orderRejection=null;this.page=page;this.selectedReviewIds=[];this.context=context;this.applicationFocus=context?.applicationId??null;this.orderFilter='';this.query={};if(page==='market'){this.marketTab=context?.marketTab==='demands'?'demands':'supplies';this.marketFilters={};this.marketFilterError='';}this.currentPage=1;try{if(page==='home'){await this.loadHome();await this.refreshInbox();}if(['market','mine','review'].includes(page))await this.loadProducts();if(page==='applications'){
      await this.refreshOrders();
      if(this.applicationFocus){
        await this.$nextTick();
        document.getElementById('application-'+this.applicationFocus)?.scrollIntoView({block:'nearest'});
      }
    }if(page==='favorites')await this.loadFavorites();if(page==='notices')this.notices=await this.api('/notices');if(page==='users')this.users=await this.api('/admin/users');if(page==='stats')this.stats=await this.api('/admin/stats');if(page==='profile')this.profile={...this.user};}catch(e){this.toast(e.message,true);}},async loadProducts(){
      const request=++this.productRequest, scopePage=this.page;
      this.marketLoadingMore=false;this.marketLoadError='';this.selectedReviewIds=[];this.loading=true;
      if(scopePage==='review')this.reviewPendingTotal=null;
      try {
        const filterEntries=Object.entries(this.query).filter(([,value])=>value!=null&&value!=='');
        const q=new URLSearchParams([...filterEntries,['page',this.currentPage],['scope',scopePage==='mine'?'mine':scopePage==='review'?'admin':'public']]);
        let pendingRequest=Promise.resolve(null);
        if(scopePage==='review'&&!q.get('status')) {
          const pendingQuery=new URLSearchParams(q);pendingQuery.set('status','PENDING');pendingQuery.set('page','1');
          pendingRequest=this.api('/products?'+pendingQuery);
        }
        const [out,pending]=await Promise.all([this.api('/products?'+q),pendingRequest]);
        if(request===this.productRequest&&scopePage===this.page){
          this.productListQuery=q.toString();this.productListPage=scopePage;
          this.products=out.items;this.total=out.total;
          if(scopePage==='review')this.reviewPendingTotal=q.get('status')==='PENDING'?out.total:pending?.total??0;
        }
      }finally{if(request===this.productRequest)this.loading=false;}
    },search(){this.currentPage=1;this.action(()=>this.loadProducts());},resetSearch(){this.query={};if(this.page==='market'){this.keyword='';}this.search();},category(id){this.query.category_id=id;this.search();},changePage(n){this.currentPage+=n;this.action(()=>this.loadProducts());},async submitAuth(){await this.action(async()=>{if(this.registering){await this.api('/auth/register','POST',this.auth);this.registering=false;this.toast('注册成功，请登录');}else{this.user=await this.api('/auth/login','POST',this.auth);this.modal='';this.auth.password='';this.toast('登录成功');await this.go('home');this.refreshInbox();}});},async logout(){await this.action(async()=>{await this.api('/auth/logout','POST');this.user=null;this.unread=0;this.inboxPreview=[];this.favorites=[];this.modal='';await this.go('home');});},publish(){if(!this.user)return this.openAuth();if(this.user.role!=='FARMER')return this.toast('请使用农户账号登记农产品',true);this.form={category_id:this.categories[0]?.id,unit:'斤',supply_start:this.today,supply_date:this.today,phone:this.user.phone,image:''};this.modal='product';},async showDetail(p){await this.action(async()=>{const request=++this.detailRequest,page=this.page,account=this.user?.id;const detail=await this.api('/products/'+p.id);if(request!==this.detailRequest || page!==this.page || account!==this.user?.id)return;this.detail=detail;this.detailUnavailable=false;this.modal='detail';});},editProduct(){this.form={...this.detail};this.liveEditingProduct=this.detail;this.editProductBaseline=this.productLiveKey(this.detail);this.productEditChanged=false;this.detailUnavailable=false;this.modal='product';},async uploadImage(e){const file=e.target.files[0];if(!file)return;if(file.size>3*1024*1024)return this.toast('图片不能超过3MB',true);this.uploading=true;try{const f=new FormData();f.append('file',file);this.form.image=(await this.api('/uploads','POST',f)).url;this.toast('图片上传成功');}catch(e){this.toast(e.message,true);}finally{this.uploading=false;}},async saveProduct(){if(!this.form.image)return this.toast('请上传至少一张产品图片',true);await this.action(async()=>{await this.api('/products'+(this.form.id?'/'+this.form.id:''),this.form.id?'PUT':'POST',this.form);this.modal='';this.toast('已提交，等待管理员审核');await this.go('mine');});},async setProductStatus(status){const product=this.detail;if(!(await requestConfirmation(status==='SOLD'?'确认将此登记标记为已售出？':'确认撤回 / 下架此信息？')))return;await this.action(async()=>{await this.api('/products/'+product.id+'/status','POST',{status});this.modal='';this.toast('状态已更新');await this.loadProducts();});},openApply(){this.application={recipient_name:this.user.name,shipping_address:'',phone:this.user.phone,quantity:'',note:''};this.modal='apply';},async submitApply(){await this.action(async()=>{await this.api('/products/'+this.detail.id+'/applications','POST',this.application);this.modal='';this.toast('申请已提交');await this.go('applications');});},async saveProfile(){await this.action(async()=>{this.user=await this.api('/profile','PUT',this.profile);window.dispatchEvent(new Event('farmer-region-changed'));this.toast('资料已保存');});},editNotice(n){this.noticeForm=n?{...n}:{title:'',content:'',status:'PUBLISHED'};this.modal='notice';},async saveNotice(){await this.action(async()=>{await this.api('/notices'+(this.noticeForm.id?'/'+this.noticeForm.id:''),this.noticeForm.id?'PUT':'POST',this.noticeForm);this.modal='';await this.go('notices');this.toast('公告已保存');});},async removeNotice(n){if(!(await requestConfirmation('确认删除公告“'+n.title+'”？')))return;await this.action(async()=>{await this.api('/notices/'+n.id,'DELETE');await this.go('notices');this.toast('公告已删除');});},editUser(u){this.userForm={...u};this.modal='userEdit';},async searchUsers(){await this.action(async()=>{this.users=await this.api('/admin/users?keyword='+encodeURIComponent(this.userKeyword));});},async saveUser(){await this.action(async()=>{await this.api('/admin/users/'+this.userForm.id,'PUT',{name:this.userForm.name,phone:this.userForm.phone});this.modal='';this.users=await this.api('/admin/users');this.toast('用户资料已修改');});},async toggleUser(u){if(!(await requestConfirmation('确认'+(u.enabled?'禁用':'启用')+'账号 '+u.username+'？')))return;await this.action(async()=>{await this.api('/admin/users/'+u.id,'PUT',{enabled:u.enabled?0:1});this.users=await this.api('/admin/users');this.toast('账号状态已更新');});}
 }
};

</script>
<template>
<div class="app-layout workspace" :class="{ 'is-home': page === 'home' }" v-cloak>
<SideNavigation :user="user" :page="page" :unread="unread" :chat-unread="chatUnread" :roles="roles"
  @navigate="navigate" @farmer="openFarmer" @login="openAuth" @logout="logout"/>
<main>
<div class="content" :class="{ 'home-content': page === 'home' }">
<HomeDashboard :recommendation-mode="homeRecommendationMode" @recommendation="chooseHomeRecommendation" v-if="page === 'home'" :products="homeProducts" :loading="homeLoading" :user="user"
  :unread="unread" :inbox-preview="inboxPreview" :categories="categories" :status-name="statusName" :money="money" :crop="crop" :date-time="dateTime"
  @navigate="navigate" @detail="showDetail" @farmer="openFarmer" @notification="openInboxItem" @login="openAuth" @category="browseHomeCategory"/>
<div v-if="page === 'market'" class="market-page">
  <section id="market-products" class="workspace-panel workspace-catalog" aria-label="供需大厅">
    <div class="market-heading-row">
    <nav class="catalog-tabs market-type-tabs" aria-label="供需类型">
      <button type="button" :class="{ selected: marketTab === 'supplies' }" :aria-pressed="marketTab === 'supplies'" @click="switchMarketTab('supplies')">农产品供给</button>
      <button type="button" :class="{ selected: marketTab === 'demands' }" :aria-pressed="marketTab === 'demands'" @click="switchMarketTab('demands')">采购需求</button>
    </nav>
    <button v-if="marketTab === 'supplies' && (!user || user.role === 'FARMER')" type="button" class="outline" @click="publish">＋ 发布供给</button>
    </div>
    <template v-if="marketTab === 'supplies'">
      <form class="market-filter-panel market-compact-search" role="search" aria-label="供应筛选" @submit.prevent="applyMarketFilters">
        <div class="market-compact-fields">
          <div class="supply-search-main">
            <span class="search-icon" aria-hidden="true"></span>
            <input v-model="keyword" aria-label="商品名称" placeholder="搜索农产品名称" maxlength="100">
          </div>
          <select v-model="marketFilters.category_id" aria-label="品类">
            <option :value="undefined">全部品类</option>
            <option v-for="item in categories" :key="item.id" :value="item.id">{{ item.name }}</option>
          </select>
          <RegionSelect v-model="marketFilters.origin" placeholder="产地 / 地区"/>
          <input v-model="marketFilters.min_price" type="number" min="0" step="0.01" aria-label="最低单价（元）" placeholder="最低单价" :aria-invalid="!!marketFilterError" aria-describedby="market-price-error">
          <input v-model="marketFilters.max_price" type="number" min="0" step="0.01" aria-label="最高单价（元）" placeholder="最高单价" :aria-invalid="!!marketFilterError" aria-describedby="market-price-error">
          <button type="submit" class="primary" :disabled="busy || loading">{{ loading ? '搜索中…' : '搜索' }}</button>
          <button type="button" class="text-btn" :disabled="busy || loading" @click="clearMarketFilters">重置</button>
        </div>
        <p v-if="marketFilterError" id="market-price-error" class="market-filter-error" role="alert">{{ marketFilterError }}</p>
      </form>
      <div class="market-quick-tags" role="group" aria-label="快捷筛选，点击立即生效">
        <span class="market-quick-label">快捷筛选</span>
        <button type="button" :aria-pressed="!query.selection && !query.available" :disabled="busy || loading" @click="chooseMarketTag('all')">全部</button>
        <button v-for="[value,label] in [['popular','热门采购'],['seasonal','当季鲜品'],['presale','预售好物']]" :key="value" type="button"
          :aria-pressed="query.selection === value" :disabled="busy || loading" @click="chooseMarketTag(value)">{{ label }}</button>
        <button type="button" :aria-pressed="query.available === 'yes'" :disabled="busy || loading" @click="chooseMarketTag('available')">仅看现货</button>
        <span class="market-quick-divider" aria-hidden="true"></span>
        <span class="market-quick-label">排序</span>
        <button v-for="[value,label] in [['recommended','综合推荐'],['newest','最新发布'],['price_asc','价格从低到高'],['price_desc','价格从高到低']]" :key="value" type="button"
          :aria-pressed="(query.sort || 'recommended') === value" :disabled="busy || loading" @click="chooseMarketSort(value)">{{ label }}</button>
      </div>
      <div class="market-results-heading" aria-live="polite">{{ loading ? '正在查找农产品…' : '共 ' + total + ' 件农产品' }}</div>
      <div v-if="loading" class="empty">正在读取供应信息…</div>
      <div v-else-if="!products.length" class="empty">暂无符合条件的农产品。</div>
      <MarketFeed v-else :products="products" :total="total" :has-more="currentPage * 9 < total" :loading="marketLoadingMore"
        :error="marketLoadError" :status-name="statusName" :money="money" :crop="crop" :date-time="dateTime"
        @detail="showDetail" @farmer="openFarmer" @more="loadMoreMarket"/>
    </template>
    <template v-else>
      <form class="workspace-search catalog-search demand-public-search" role="search" @submit.prevent="demandKeyword=$event.target.elements.demandSearch.value.trim()">
        <input name="demandSearch" :value="demandKeyword" aria-label="搜索采购需求" placeholder="搜索采购需求" maxlength="100">
        <button class="primary" type="submit">搜索</button>
        <button type="button" class="demand-reset" @click="demandKeyword='';$event.currentTarget.form.elements.demandSearch.value=''">重置</button>
        <button type="button" class="demand-refresh" title="刷新列表" aria-label="刷新列表" @click="$refs.demandMarketplace?.refreshDemands()"><HomeIcon name="refresh"/></button>
      </form>
      <MarketplaceDesk ref="demandMarketplace" page="demands" embedded :keyword="demandKeyword"
        :user="user" :categories="categories" :today="today" :date-time="dateTime" @chat="openChat"/>
    </template>
  </section>

</div>
<section v-if="page === 'favorites' && user?.role==='BUYER'" class="subpage">
  <PageHeading title="收藏关注" hide-title><button class="outline" @click="navigate('market')">浏览农产品</button></PageHeading>
  <div v-if="!favorites.length" class="empty">可在农产品详情中收藏商品。</div>
  <div class="workspace-products">
    <ProductCard v-for="product in favorites" :key="product.id" :p="product" page="market" :list-view="true"
      :status-name="statusName" :money="money" :crop="crop" :date-time="dateTime" @detail="showDetail" @farmer="openFarmer"/>
  </div>
</section>
<div v-if="['mine','review'].includes(page)" class="subpage">
  <PageHeading v-if="page==='review'" title="商品审核"/>
  <div v-if="page==='mine'" class="publication-toolbar">
  <nav class="subpage-tabs publication-tabs" aria-label="发布状态">
    <button v-for="[value,label] in [['','全部登记'],['pending','待审核'],['published','已公开'],['rejected','已驳回'],['expiring','即将截止'],['expired','已过期'],['ended','已结束']]" :key="value"
      :class="{selected:(query.publication || '')===value}" :disabled="busy || loading" @click="choosePublication(value)">{{ label }}</button>
  </nav>
  <button type="button" class="primary" :disabled="busy" @click="publish">＋ 新增登记</button>
  </div>
  <section class="subpage-panel" :class="{'review-catalog':page==='review'}" aria-label="农产品供应">
    <form class="supply-search" @submit.prevent="search">
      <div class="supply-search-main">
        <span class="search-icon" aria-hidden="true"></span>
        <input v-model="query.name" aria-label="农产品名称" placeholder="搜索农产品名称">
      </div>
      <div class="supply-search-filters">
        <RegionSelect v-model="query.origin"/>
        <input v-model="query.min_price" type="number" min="0" step="0.01" aria-label="最低单价" placeholder="最低单价">
        <input v-model="query.max_price" type="number" min="0" step="0.01" aria-label="最高单价" placeholder="最高单价">
        <ChineseDateInput v-model="query.since"/>
        <select v-if="page === 'review'" v-model="query.status" aria-label="状态">
          <option :value="undefined">全部状态</option>
          <option v-for="state in productStates" :key="state" :value="state">{{ statusName(state) }}</option>
        </select>
      </div>
      <button class="primary" type="submit">搜索</button>
      <button type="button" class="text-btn" @click="resetSearch">重置</button>
    </form>
    <div class="category-tabs">
      <button :class="{ selected: !query.category_id }" @click="category('')">全部农产品</button>
      <button v-for="item in categories" :key="item.id" :class="{ selected: query.category_id === item.id }" @click="category(item.id)">{{ item.name }}</button>
      <span v-if="page === 'review'" class="review-pending-count" role="status" title="当前筛选条件下的待审核商品总数">
        待审核 <strong>{{ loading || reviewPendingTotal === null ? '—' : reviewPendingTotal }}</strong> 件
      </span>
    </div>
    <AiReviewPanel v-if="page==='review'" ref="aiReviewPanel" compact kind="PRODUCT" @changed="scheduleLiveRefresh"/>
    <div v-if="page === 'review'" class="batch-review-toolbar">
      <label class="batch-review-select-all"><input type="checkbox" :checked="allReviewsSelected"
        :indeterminate="selectedReviewIds.length > 0 && !allReviewsSelected" :disabled="loading || busy || !pendingReviewProducts.length"
        @change="toggleReviewSelection">全选当前页待审核商品</label>
      <span class="muted" role="status">已选 {{ selectedReviewIds.length }} 件</span>
      <button class="text-btn" :disabled="busy || loading || (query.status && query.status !== 'PENDING')" @click="selectAllPendingReviews">全选筛选结果中的待审核商品</button>
      <div class="batch-review-actions">
        <button class="primary" :disabled="!selectedReviewIds.length || busy || loading" @click="openBatchReview('APPROVED',$event)">批量通过</button>
        <button class="outline batch-reject" :disabled="!selectedReviewIds.length || busy || loading" @click="openBatchReview('REJECTED',$event)">批量驳回</button>
      </div>
    </div>
    <div v-if="loading" class="empty">正在读取供应信息…</div>
    <div v-else-if="!products.length" class="empty">暂无符合条件的信息。可以调整筛选条件{{ page === 'mine' ? '，或新增一条登记' : '' }}。</div>
    <div v-else class="workspace-products">
      <div v-for="product in products" :key="product.id" :class="{ 'review-product-row': page === 'review', 'review-product-selected': selectedReviewIds.includes(product.id) }">
        <label v-if="page === 'review'" class="review-product-selection">
          <input v-model="selectedReviewIds" type="checkbox" :value="product.id" :disabled="product.status !== 'PENDING' || busy"
            :aria-label="'选择商品：' + product.name" :title="product.status === 'PENDING' ? '选择此商品' : '仅待审核商品可选择'">
        </label>
        <ProductReviewRow v-if="page==='review'" :product="product" :status-name="statusName" :date-time="dateTime" :money="money" :busy="busy"
          @detail="showDetail" @farmer="openFarmer" @review="review"/>
        <ProductCard v-else :p="product" :page="page" :status-name="statusName" :list-view="true" :date-time="dateTime" :manageable="page==='mine'" :busy="busy"
          :money="money" :crop="crop" @detail="showDetail" @farmer="openFarmer" @edit="editListing" @withdraw="withdrawListing"/>
      </div>
    </div>
    <PaginationBar :page="currentPage" :total="total" @change="changePage"/>
  </section>

</div>
<section v-if="page === 'applications'" class="subpage">
  <nav class="subpage-tabs order-tabs" aria-label="订单状态">
    <button :class="{ selected: !orderFilter }" @click="orderFilter = ''">全部 <small>{{ applications.length }}</small></button>
    <button v-for="stage in orderStages" :key="stage" :class="{ selected: orderFilter === stage }"
      @click="orderFilter = stage">{{ applicationName(stage) }} <small>{{ applications.filter(order => orderState(order.status) === stage).length }}</small></button>
  </nav>
  <article v-for="a in visibleOrders" :key="a.id" :id="'application-'+a.id" class="subpage-panel order-card"
    :class="{ 'focused-application': applicationFocus === a.id }">
    <div class="order-card-meta">
      <span>订单 #{{ a.id }}<span class="order-meta-divider">·</span>{{ dateTime(a.created_at) }}</span>
      <span class="status-pill" :data-state="orderState(a.status)">{{ applicationName(a.status) }}</span>
    </div>
    <div class="order-card-heading">
      <div class="order-product-summary">
        <button type="button" class="order-identity-link" @click="showDetail({id:a.product_id})"><ProductIdentity :product="a" name-only/></button>
        <InfoTip v-if="!a.snapshot_version" label="历史订单资料说明" text="此订单创建于商品快照启用前，图片、名称和单价按当前商品资料展示。"/>
      </div>
      <div class="order-amount-summary">
        <span class="order-amount-label">总金额</span>
        <strong><span>¥</span>{{ money(Number(a.unit_price) * Number(a.quantity)) }}</strong>
        <p><span>单价 ¥{{ money(a.unit_price) }}/{{ a.unit }}</span><span>数量 {{ a.quantity }} {{ a.unit }}</span></p>
      </div>
    </div>
    <ol v-if="orderStep(a.status) >= 0" class="order-progress" aria-label="对接进度">
      <li v-for="(stage, index) in orderStages" :key="stage" :class="{ passed: index <= orderStep(a.status) }"
        :aria-current="index === orderStep(a.status) ? 'step' : undefined">{{ applicationName(stage) }}</li>
    </ol>
    <div class="order-information">
      <OrderShipping :order="a"/>
      <section class="order-requirements" aria-label="需求说明"><h4>需求说明</h4><p class="preserve">{{ a.note || '未填写' }}</p></section>
    </div>
    <p v-if="a.status==='REJECTED'" class="order-rejection preserve"><strong>拒绝理由：</strong>{{ a.rejection_reason || '历史订单未记录拒绝理由' }}</p>
    <div class="order-actions actions">
      <button type="button" class="outline" :disabled="busy" @click="showOrderProgress(a)">查看进度</button>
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
  <PageHeading title="公告资讯">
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
  <PageHeading title="个人资料"/>
  <div class="profile-layout">
    <aside class="subpage-panel profile-summary">
      <button type="button" class="profile-avatar-button" :disabled="busy || uploading" aria-label="更换头像" title="点击更换头像（JPG、PNG，最大3MB）" @click="$refs.avatarFile.click()">
        <UserAvatar class="profile-avatar-image" :src="user.avatar"/>
        <span class="profile-avatar-overlay">{{ uploading ? '上传中…' : '更换头像' }}</span>
      </button>
      <input ref="avatarFile" class="profile-avatar-file" type="file" accept="image/png,image/jpeg" :disabled="busy || uploading" aria-label="选择头像图片" @change="uploadAvatar">
      <span v-if="uploading" class="muted" role="status">正在上传头像…</span>
      <h2>{{ user.name }}</h2><p>@{{ user.username }}</p>
      <span class="status-pill">{{ roles[user.role] }}</span>
      <button v-if="user.role === 'FARMER'" class="outline" @click="openFarmer(user.id)">查看我的农户主页</button>
    </aside>
    <form class="subpage-panel profile-edit" @submit.prevent="saveProfile">
      <h2>基本信息</h2>
      <div class="form-grid"><label>姓名 / 机构名称<input v-model="profile.name" required maxlength="60"></label>
        <label>联系电话<input v-model="profile.phone" required maxlength="30"></label></div>
      <div v-if="user.role !== 'ADMIN'" class="profile-edit-section">
        <h2>{{ user.role === 'FARMER' ? '作物与产地' : '采购偏好' }}<InfoTip v-if="user.role === 'BUYER'" label="采购偏好说明" text="最多选择12项，用于推荐货源。"/></h2>
        <MarketplaceProfileFields :form="profile" :role="user.role" hide-buyer-tip/>
      </div>
      <div class="profile-form-actions"><button class="primary" :disabled="busy || uploading">保存资料</button></div>
    </form>
  </div>
</section>

<section v-if="page === 'users'" class="subpage">
  <PageHeading title="用户管理"/>
  <div class="subpage-panel user-directory">
    <form class="workspace-search" @submit.prevent="searchUsers">
      <span class="search-icon" aria-hidden="true"></span><input v-model="userKeyword" aria-label="用户搜索" placeholder="按用户名或姓名查询">
      <button class="primary" type="submit">查询用户</button>
    </form>
    <div class="table-wrap"><table><thead><tr><th>账号</th><th>角色</th><th>联系电话</th><th>状态</th><th>操作</th></tr></thead>
      <tbody><tr v-for="u in users" :key="u.id">
        <td><div class="user-cell"><UserAvatar class="subpage-avatar" :src="u.avatar"/><div><strong>{{ u.name }}</strong><small>@{{ u.username }}</small></div></div></td>
        <td>{{ roles[u.role] }}</td><td>{{ u.phone }}</td>
        <td><span class="status-pill" :data-state="u.enabled ? 'APPROVED' : 'REJECTED'">{{ u.enabled ? '正常' : '已禁用' }}</span></td>
        <td><div class="actions"><button class="outline" @click="editUser(u)">修改资料</button><button v-if="u.role !== 'ADMIN'" class="text-btn" @click="toggleUser(u)">{{ u.enabled ? '禁用' : '启用' }}</button></div></td>
      </tr><tr v-if="!users.length"><td colspan="5">未找到符合条件的账号。</td></tr></tbody>
    </table></div>
  </div>
</section>

<section v-if="page === 'stats'" class="subpage">
  <PageHeading title="平台数据统计"/>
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
  ref="marketplaceDesk"
  :overlay-open="Boolean(modal)"
  :key="page + ':' + (context?.peer?.id || context?.farmerId || context?.notification?.id || context?.keyword || '')"
  :page="page === 'ownDemands' ? 'demands' : page" :user="user" :context="context" :categories="categories" :today="today" :date-time="dateTime"
  @chat="openChat" @farmer="openFarmer" @product="showDetail" @application="showApplication" @unread="unread = $event"/>
</div></main>
<div v-if="modal" class="modal-mask" @click.self="closeModal"><section class="modal" :class="{'wide':modal==='detail'||modal==='product','product-detail-modal':modal==='detail'}" role="dialog" aria-modal="true" :aria-label="modalTitle"><div class="modal-header"><h2 v-if="modal!=='detail'">{{modalTitle}}</h2><button class="close" @click="closeModal" aria-label="关闭弹窗">×</button></div>
<form v-if="modal==='auth'" @submit.prevent="submitAuth"><div class="auth-tabs"><button type="button" :class="{selected:!registering}" @click="registering=false">账号登录</button><button type="button" :class="{selected:registering}" @click="registering=true">注册账号</button></div><label>用户名<input v-model="auth.username" required autocomplete="username" pattern="[A-Za-z0-9_]{3,40}" placeholder="3至40位字母、数字或下划线"></label><label>密码<input v-model="auth.password" type="password" required minlength="8" maxlength="100" :autocomplete="registering?'new-password':'current-password'" placeholder="至少8位"></label><template v-if="registering"><label>姓名 / 机构<input v-model="auth.name" required maxlength="60"></label><label>联系电话<input v-model="auth.phone" required maxlength="30"></label><label>身份<select v-model="auth.role"><option value="FARMER">农户（发布滞销信息）</option><option value="BUYER">采购方 / 爱心助农用户</option></select></label><MarketplaceProfileFields :form="auth" :role="auth.role"/></template><button class="primary full" :disabled="busy">{{registering?'注册并返回登录':'登录'}}</button></form>
<OrderProgressDialog v-if="modal==='orderProgress' && orderProgress" :progress="orderProgress" :busy="busy" :application-name="applicationName"
  @transition="appStatus(orderProgress.order,$event)" @refresh="showOrderProgress(orderProgress.order)"/>
<p v-if="modal==='product' && form.id && productEditChanged" class="product-live-notice" role="alert">商品信息已更新，当前库存 {{ liveEditingProduct?.quantity }} {{ liveEditingProduct?.unit }}。你填写的内容已保留，请核对后保存。<span v-if="Number(liveEditingProduct?.active_applications)>0">该商品有进行中的对接申请，请处理后再修改。</span></p>
<ProductForm v-if="modal==='product'" :form="form" :categories="categories" :today="today" :busy="busy" :blocked="!!form.id && (detailUnavailable || liveEditingProduct?.status==='SOLD' || Number(liveEditingProduct?.active_applications)>0)" :uploading="uploading" @save="saveProduct" @upload="uploadImage" @cancel="closeModal"/>
<p v-if="detailUnavailable && (['detail','apply','sale'].includes(modal) || modal==='product' && form.id)" class="product-live-notice" role="alert">该商品已下架、售罄或失效，请重新选择商品。</p>
<ProductDetail v-if="modal==='detail' && detail && !detailUnavailable" :key="detail.id" :detail="detail" :user="user" :today="today" :money="money" :status-name="statusName" @farmer="openFarmer">
<template #favorite>
<button v-if="detail.status === 'APPROVED' && (!user || user.role === 'BUYER')" class="outline" @click="saveFavorite(detail)">{{ savedProducts().includes(detail.id) ? '取消收藏' : '☆ 收藏' }}</button>
</template>
<button v-if="user?.role==='BUYER'&&detail.status==='APPROVED'&&detail.supply_date>=today&&Number(detail.quantity)>0" class="outline"
  @click="openChat({id:detail.owner_id,name:detail.owner_name,avatar:detail.owner_avatar},detail)">私聊农户</button><button v-if="!user" class="primary" @click="openAuth">登录后发起对接</button><button v-if="user?.role==='BUYER'&&detail.status==='APPROVED'&&detail.supply_date>=today&&Number(detail.available_quantity)>0" class="primary" @click="openApply">发起对接申请</button><template v-if="user?.role==='FARMER'&&user.id===detail.owner_id&&detail.status!=='SOLD'"><button class="primary" :disabled="Number(detail.active_applications)>0" @click="editProduct">修改登记</button><button v-if="!['WITHDRAWN','SOLD'].includes(detail.status)" @click="setProductStatus('WITHDRAWN')">撤回</button></template><button v-if="user?.role==='FARMER'&&user.id===detail.owner_id&&detail.status!=='SOLD'&&Number(detail.quantity)>0" @click="openSale">登记售出数量</button><template v-if="user?.role==='ADMIN'&&detail.status==='PENDING'"><button class="primary" @click="review('APPROVED',null,$event.currentTarget)">审核通过</button><button @click="review('REJECTED',null,$event.currentTarget)">驳回修改</button></template><button v-if="user?.role==='ADMIN'&&!['SOLD','WITHDRAWN'].includes(detail.status)" @click="setProductStatus('WITHDRAWN')">下架信息</button></ProductDetail>
<form v-if="modal==='sale'" @submit.prevent="submitSale">
  <p>登记产品：<strong>{{detail.name}}</strong></p>
  <p v-if="!detailUnavailable" class="sale-stock-summary"><span>剩余库存 {{detail.quantity}} {{detail.unit}}，可登记售出 {{detail.available_quantity}} {{detail.unit}}。</span><InfoTip label="库存扣减规则" text="平台订单完成后自动扣减，请勿重复登记。预留库存不可手动售出，库存归零自动下架。"/></p>
  <label for="sale-quantity">平台外售出数量（{{detail.unit}}）</label>
  <div class="sale-quantity-control">
    <QuantityInput id="sale-quantity" v-model="sale.quantity" required :disabled="detailUnavailable" :max="detail.available_quantity"/>
    <button type="button" :disabled="busy || detailUnavailable || Number(detail.available_quantity)<=0" @click="sale.quantity=detail.available_quantity">全部</button>
  </div>
  <p v-if="!detailUnavailable && Number(sale.quantity)>Number(detail.available_quantity)" class="product-live-notice" role="alert">可登记售出数量已变化，请调整数量后提交。</p>
  <div class="sale-form-actions"><button class="primary" :disabled="busy || detailUnavailable || Number(detail.available_quantity)<=0">确认登记并扣减库存</button></div>
</form>
<form v-if="modal==='apply'" @submit.prevent="submitApply">
  <p>对接产品：<strong>{{detail.name}}</strong></p>
  <p v-if="!detailUnavailable" class="muted">可购买 {{detail.available_quantity}} {{detail.unit}} <InfoTip label="可购买数量说明" text="已扣除进行中订单的预留数量。"/></p>
  <label>购买数量（{{detail.unit}}）<QuantityInput v-model="application.quantity" required :disabled="detailUnavailable" :max="detail.available_quantity" :aria-label="'购买数量（'+detail.unit+'）'"/></label>
  <p v-if="!detailUnavailable && Number(application.quantity)>Number(detail.available_quantity)" class="product-live-notice" role="alert">可采购数量已变化，请调整购买数量后提交。</p>
  <label>需求说明<textarea v-model="application.note" required maxlength="1000" rows="3" placeholder="采购用途、规格要求、提货安排等"></textarea></label>
  <div class="form-grid">
    <label>收货人<input v-model="application.recipient_name" required maxlength="60" autocomplete="shipping name"></label>
    <label>收货电话<input v-model="application.phone" type="tel" required maxlength="30" autocomplete="shipping tel"></label>
  </div>
  <label>收货地址<textarea v-model="application.shipping_address" required maxlength="300" rows="2" autocomplete="shipping street-address" placeholder="请填写省、市、区、街道及详细门牌号"></textarea></label>
  <button class="primary" :disabled="busy || detailUnavailable">提交对接申请</button>
</form>
<form v-if="modal==='userEdit'" @submit.prevent="saveUser"><label>姓名 / 机构<input v-model="userForm.name" required maxlength="60"></label><label>联系电话<input v-model="userForm.phone" required maxlength="30"></label><button class="primary" :disabled="busy">保存用户资料</button></form>
<form v-if="modal==='notice'" @submit.prevent="saveNotice"><label>公告标题<input v-model="noticeForm.title" required maxlength="120"></label><label>公告状态<select v-model="noticeForm.status"><option value="PUBLISHED">公开发布</option><option value="DRAFT">草稿（仅管理员可见）</option></select></label><label>公告内容<textarea v-model="noticeForm.content" required maxlength="5000" rows="8"></textarea></label><button class="primary" :disabled="busy">保存公告</button></form>
</section></div>
<ReviewDialog v-if="reviewRequest" :key="reviewRequest.ids.join(',')+reviewRequest.result" :result="reviewRequest.result"
  :anchor="reviewRequest.anchor"
  :subject="reviewRequest.batch ? `所选 ${reviewRequest.ids.length} 件商品` : reviewRequest.name" :submit="submitReview" @cancel="reviewRequest=null" @complete="reviewCompleted"/>
<ReviewDialog v-if="orderRejection" :key="orderRejection.id" result="REJECTED" title="拒绝订单" comment-label="拒绝理由" confirm-label="确认拒绝" placeholder="请填写拒绝理由"
  :subject="(orderRejection.product_name || '农产品')+' · 订单 #'+orderRejection.id" :submit="submitOrderRejection" @cancel="orderRejection=null" @complete="orderRejectionCompleted"/>
<ConfirmationDialog v-if="pendingConfirmation"/>
<div v-if="message" class="toast" role="status" :class="{error:messageError}">{{message}}</div>
</div>
</template>
