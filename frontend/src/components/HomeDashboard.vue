<script setup>
import InfoTip from './InfoTip.vue';
import FarmerMap from './FarmerMap.vue';
import ProductCard from './ProductCard.vue';
import HomeIcon from './HomeIcon.vue';
import './home-dashboard.css';

defineProps({ recommendationMode: String, products: Array, loading: Boolean, user: Object, unread: Number, inboxPreview: Array,
  categories: Array, statusName: Function, money: Function, crop: Function, dateTime: Function });
defineEmits(['navigate', 'category', 'detail', 'farmer', 'notification', 'login', 'recommendation']);
const categoryIcons = { 1: 'fruit', 2: 'leaf', 3: 'grain', 4: 'egg', 5: 'basket' };
</script>

<template>
  <div class="home-dashboard harvest-home">
<section class="harvest-hero" aria-labelledby="home-hero-title">
      <div class="harvest-hero-copy">
        <h1 id="home-hero-title">农产品供需</h1>
        <div class="harvest-hero-actions">
          <button class="harvest-primary" @click="$emit('navigate', 'market')">浏览供应<HomeIcon name="arrow"/></button>
          <button class="harvest-secondary" @click="$emit('navigate', 'demands')">采购需求<HomeIcon name="northeast"/></button>
        </div>
      </div>
      <div class="harvest-hero-visual">
        <img src="/home/harvest.jpg" alt="枝叶间成熟的红色西红柿，农产品实物参考照片" fetchpriority="high" width="640" height="421">
      </div>
    </section>

    <nav v-if="categories?.length" class="home-category-nav" aria-label="按农产品分类浏览">
      <button v-for="category in categories" :key="category.id" @click="$emit('category', category.id)">
        <span class="home-category-symbol"><HomeIcon :name="categoryIcons[category.id]"/></span>
        <span>{{ category.name }}</span>
      </button>
    </nav>

    <div class="home-overview">
      <div class="home-map-wrap">
        <FarmerMap/>
        <div class="home-map-legend"><span><i></i> 农户所在产地</span><InfoTip label="地图说明" text="选择地图上的产地标记，可查看当地农户和作物。"/></div>
      </div>
      <section class="workspace-panel workspace-inbox home-inbox" aria-labelledby="home-inbox-title">
        <div class="home-section-heading">
          <div><h2 id="home-inbox-title">收件箱<span v-if="unread" class="home-unread">{{ unread }}</span></h2></div>
          <button class="home-link" @click="$emit('navigate', 'inbox')" aria-label="查看全部收件箱消息"><HomeIcon name="northeast"/></button>
        </div>
        <div v-if="inboxPreview.length" class="home-message-list">
          <button v-for="item in inboxPreview" :key="item.id" type="button" class="home-message"
            :class="{ unread: !item.read_at }" @click="$emit('notification', item)">
            <span class="home-message-icon"><HomeIcon :name="item.kind === 'PRODUCT' ? 'basket' : 'mail'"/></span>
            <span class="home-message-copy"><strong>{{ item.message }}</strong><time>{{ dateTime(item.created_at) }}</time></span>
            <span v-if="!item.read_at" class="home-message-dot" aria-label="未读"></span>
          </button>
        </div>
        <div v-else class="home-inbox-empty">
          <span class="home-envelope"><HomeIcon name="mail"/></span>
          <h3>{{ user ? '暂无消息' : '登录查看消息' }}</h3>
          <button v-if="!user" class="home-login-button" @click="$emit('login')">登录 / 注册<HomeIcon name="arrow"/></button>
        </div>
        <button class="home-inbox-footer" @click="$emit('navigate', 'inbox')"><span>查看全部</span><HomeIcon name="arrow"/></button>
      </section>
    </div>

    <section class="home-recommendations" aria-labelledby="home-recommendations-title">
      <div class="home-section-heading">
        <div><h2 id="home-recommendations-title">推荐商品<InfoTip label="推荐依据" :text="recommendationMode === 'recommended' ? '结合采购标签与收藏、购买偏好，发现合适货源。新用户优先展示热门与当季供应。' : recommendationMode === 'popular' ? '根据平台采购与收藏热度排序。' : recommendationMode === 'seasonal' ? '按当前月份筛选常见当季农产，具体成熟时间以产地说明为准。' : '提前发现供应开始日期在未来的农产品。'"/></h2>
        </div>
        <button class="home-all-products" @click="$emit('navigate', 'market')">查看全部<HomeIcon name="arrow"/></button>
      </div>
      <div class="recommendation-tabs" role="group" aria-label="推荐类型">
        <button v-for="[mode,label] in [['recommended','为你推荐'],['popular','热门采购'],['seasonal','当季鲜品'],['presale','预售好物']]" :key="mode"
          :aria-pressed="recommendationMode === mode" :disabled="loading" @click="$emit('recommendation',mode)">{{ label }}</button>
      </div>
      <div v-if="loading" class="home-catalog-empty" role="status"><span class="home-empty-symbol"><HomeIcon name="sprout"/></span><h3>加载中…</h3></div>
      <div v-else-if="!products.length" class="home-catalog-empty">
        <span class="home-empty-symbol"><HomeIcon name="basket"/></span>
        <h3>暂无商品</h3>
        <button class="home-empty-action" @click="$emit('navigate', user?.role === 'ADMIN' ? 'review' : 'market')">{{ user?.role === 'ADMIN' ? '前往商品审核' : '浏览供应' }}<HomeIcon name="arrow"/></button>
      </div>
      <div v-else class="home-product-grid">
        <ProductCard v-for="product in products" :key="product.id" :p="product" page="market"
          :status-name="statusName" :money="money" :crop="crop" :date-time="dateTime"
          @detail="$emit('detail', $event)" @farmer="$emit('farmer', $event)"/>
      </div>
    </section>
  </div>
</template>
