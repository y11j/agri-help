export const liveRefreshMethods={
  scheduleLiveRefresh() {
    if(this.liveDisposed)return;
    this.liveDirty=true;
    clearTimeout(this.liveTimer);
    this.liveTimer=setTimeout(()=>this.refreshLiveState(),180);
  },
  async refreshVisibleState() {
    if(document.hidden || this.liveDisposed)return;
    this.liveClock=Date.now();
    this.refreshInbox();
    if(this.busy || this.loading || this.marketLoadingMore){if(this.liveDirty)this.scheduleLiveRefresh();return;}
    if(this.liveRefreshing){this.liveDirty=true;return;}
    this.liveRefreshing=true;this.liveDirty=false;
    const jobs=[];
    if(this.page==='home' && !this.homeLoading)jobs.push(this.refreshHomeProducts());
    if(['mine','review'].includes(this.page) || this.page==='market' && this.marketTab==='supplies')jobs.push(this.refreshProductList());
    if(this.page==='applications' && !this.orderRefreshing)jobs.push(this.refreshOrders());
    if(this.user?.role==='BUYER' && (this.page==='favorites' || this.modal==='detail'))jobs.push(this.loadFavorites());
    if(['detail','apply','sale'].includes(this.modal) || this.modal==='product' && this.form.id)jobs.push(this.refreshActiveProduct());
    const desk=this.$refs.marketplaceDesk || this.$refs.demandMarketplace;
    if(desk?.refreshVisibleData)jobs.push(desk.refreshVisibleData());
    try { await Promise.allSettled(jobs); }
    finally {this.liveRefreshing=false;if(this.liveDirty)this.scheduleLiveRefresh();}
  },
  async refreshHomeProducts() {
    const account=this.user?.id,mode=this.homeRecommendationMode,request=++this.homeRequest;
    const out=await this.api('/products?scope=public&page=1&sort='+mode);
    if(!this.liveDisposed && this.page==='home' && account===this.user?.id && mode===this.homeRecommendationMode && request===this.homeRequest)this.homeProducts=out.items.slice(0,6);
  },
  async refreshProductList() {
    if(!this.productListQuery || this.productListPage!==this.page)return;
    const account=this.user?.id,page=this.page,loadedPage=this.currentPage,query=this.productListQuery,version=this.productRequest,request=++this.productRefreshRequest;
    const current=()=>!this.liveDisposed && account===this.user?.id && page===this.page && loadedPage===this.currentPage && query===this.productListQuery && version===this.productRequest && request===this.productRefreshRequest && !this.loading && !this.marketLoadingMore;
    const q=new URLSearchParams(query),market=page==='market';
    q.set('page',market?'1':String(loadedPage));
    let out=await this.api('/products?'+q),items=out.items,nextPage=loadedPage;
    const lastPage=Math.max(1,Math.ceil(out.total/9));
    if(market){
      nextPage=Math.min(loadedPage,lastPage);
      const rest=await Promise.all(Array.from({length:nextPage-1},(_,i)=>{const next=new URLSearchParams(q);next.set('page',String(i+2));return this.api('/products?'+next);}));
      items=[...new Map([out,...rest].flatMap(result=>result.items).map(item=>[item.id,item])).values()];
    }else if(loadedPage>lastPage){
      nextPage=lastPage;q.set('page',String(lastPage));out=await this.api('/products?'+q);items=out.items;
    }
    let pending=null;
    if(page==='review' && !q.get('status')){const pendingQuery=new URLSearchParams(q);pendingQuery.set('status','PENDING');pendingQuery.set('page','1');pending=await this.api('/products?'+pendingQuery);}
    if(!current())return;
    const previous=new Set(this.products.map(item=>item.id)),fresh=new Map(items.map(item=>[item.id,item]));
    this.products=items;this.total=out.total;this.currentPage=nextPage;
    if(page==='review'){
      this.reviewPendingTotal=q.get('status')==='PENDING'?out.total:pending?.total??0;
      this.selectedReviewIds=this.selectedReviewIds.filter(id=>!previous.has(id) || fresh.get(id)?.status==='PENDING');
    }
  },
  productLiveKey(product) {
    return JSON.stringify(['quantity','available_quantity','active_applications','status','name','price','unit','origin','image','reason','supply_start','supply_date'].map(key=>String(product?.[key]??'')));
  },
  async refreshActiveProduct() {
    const page=this.page,modal=this.modal,editing=modal==='product',id=editing?this.form.id:this.detail?.id,account=this.user?.id,request=++this.detailRequest;
    if(!id)return;
    const current=()=>!this.liveDisposed && this.page===page && this.modal===modal && (editing?this.form.id:this.detail?.id)===id && this.user?.id===account && request===this.detailRequest;
    try {
      const detail=await this.api('/products/'+id);
      if(current()){
        if(editing){this.liveEditingProduct=detail;this.productEditChanged=this.editProductBaseline!==this.productLiveKey(detail);}
        else this.detail=detail;
        this.detailUnavailable=false;
      }
    }catch(error){
      if(current() && [403,404].includes(error.status))this.detailUnavailable=true;
    }
  }
};
