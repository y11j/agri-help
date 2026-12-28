<script setup>
import FarmerMap from './FarmerMap.vue';
import ProductCard from './ProductCard.vue';
import HomeIcon from './HomeIcon.vue';
import './home-dashboard.css';

defineProps({ recommendationMode: String, products: Array, loading: Boolean, user: Object, unread: Number, inboxPreview: Array,
  categories: Array, statusName: Function, money: Function, crop: Function, dateTime: Function });
defineEmits(['navigate', 'category', 'detail', 'farmer', 'notification', 'login', 'recommendation']);
const categoryIcons = { 1: 'fruit', 2: 'leaf', 3: 'grain', 4: 'egg', 5: 'basket' };
const now = new Date();
const dateLabel = new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' }).format(now);
</script>

<template>
  <div class="home-dashboard harvest-home">
    <div class="home-dayline">
      <p><span class="home-live-dot"></span>{{ user ? user.name + '，欢迎回来' : '欢迎来到乡遇' }}</p>
      <time :datetime="now.toLocaleDateString('sv-SE')">{{ dateLabel }}</time>
    </div>

    <section class="harvest-hero" aria-labelledby="home-hero-title">
      <div class="harvest-hero-copy">
        <p class="harvest-eyebrow"><HomeIcon name="sprout"/> 根植乡野 · 连接你我</p>
        <h1 id="home-hero-title">让每一份丰收，<br>都有<span>好去处。</span></h1>
        <p class="harvest-hero-description">连接田间收成与真实采购需求。</p>
        <div class="harvest-hero-actions">
          <button class="harvest-primary" @click="$emit('navigate', 'market')">逛逛供需大厅<HomeIcon name="arrow"/></button>
          <button class="harvest-secondary" @click="$emit('navigate', 'demands')">查看采购需求<HomeIcon name="northeast"/></button>
        </div>
      </div>
      <div class="harvest-hero-visual">
        <img src="/home/harvest.jpg" alt="枝叶间成熟的红色西红柿，农产品实物参考照片" fetchpriority="high" width="640" height="421">
        <span class="harvest-photo-tag"><HomeIcon name="leaf"/> 把田间好物，带到你身边</span>
        <div class="harvest-photo-caption"><span>源于土地的馈赠</span><strong>一份耕耘，<br>一份好收成。</strong><span class="harvest-photo-mark" aria-hidden="true">✳</span></div>
      </div>
    </section>

    <nav v-if="categories?.length" class="home-category-nav" aria-label="按农产品分类浏览">
      <span class="home-category-label">发现<br><strong>田间好物</strong></span>
      <button v-for="category in categories" :key="category.id" @click="$emit('category', category.id)">
        <span class="home-category-symbol"><HomeIcon :name="categoryIcons[category.id]"/></span>
        <span>{{ category.name }}</span><HomeIcon class="home-category-arrow" name="northeast"/>
      </button>
    </nav>

    <div class="home-overview">
      <div class="home-map-wrap">
        <FarmerMap/>
        <div class="home-map-legend"><span><i></i> 农户所在产地</span><span>点击绿点，查看当地种植作物 <HomeIcon name="pin"/></span></div>
      </div>
      <section class="workspace-panel workspace-inbox home-inbox" aria-labelledby="home-inbox-title">
        <div class="home-section-heading">
          <div><p class="home-kicker">保持联系</p><h2 id="home-inbox-title">你的收件箱<span v-if="unread" class="home-unread">{{ unread }}</span></h2></div>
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
          <h3>{{ user ? '好消息，值得等一等' : '你的下一次对接，从这里开始' }}</h3>
          <p>{{ user ? '新的审核结果、私聊与订单进度，会及时出现在这里。' : '登录后接收审核通知、私聊消息与订单进度。' }}</p>
          <button v-if="!user" class="home-login-button" @click="$emit('login')">登录 / 注册<HomeIcon name="arrow"/></button>
        </div>
        <button class="home-inbox-footer" @click="$emit('navigate', 'inbox')"><span>{{ unread ? '还有新的消息等你查看' : '前往消息中心' }}</span><HomeIcon name="arrow"/></button>
      </section>
    </div>

    <section class="home-recommendations" aria-labelledby="home-recommendations-title">
      <div class="home-section-heading">
        <div><p class="home-kicker">从土地，来到你身边</p><h2 id="home-recommendations-title">值得遇见的农产品<span class="home-heading-leaf" aria-hidden="true">✳</span></h2>
        </div>
        <button class="home-all-products" @click="$emit('navigate', 'market')">查看全部<HomeIcon name="arrow"/></button>
      </div>
      <div class="recommendation-tabs" role="group" aria-label="推荐类型">
        <button v-for="[mode,label] in [['recommended','为你推荐'],['popular','热门采购'],['seasonal','当季鲜品'],['presale','预售好物']]" :key="mode"
          :aria-pressed="recommendationMode === mode" :disabled="loading" @click="$emit('recommendation',mode)">{{ label }}</button>
      </div>
      <p class="muted recommendation-hint">{{ recommendationMode === 'recommended' ? '结合采购标签与收藏、购买偏好，发现合适货源。新用户优先展示热门与当季供应。' : recommendationMode === 'popular' ? '根据平台采购与收藏热度排序。' : recommendationMode === 'seasonal' ? '按当前月份筛选常见当季农产，具体成熟时间以产地说明为准。' : '提前发现供应开始日期在未来的农产品。' }}</p>
      <div v-if="loading" class="home-catalog-empty" role="status"><span class="home-empty-symbol"><HomeIcon name="sprout"/></span><h3>正在寻找田间好物…</h3><p>产地供应即将呈现。</p></div>
      <div v-else-if="!products.length" class="home-catalog-empty">
        <span class="home-empty-symbol"><HomeIcon name="basket"/></span>
        <h3>好收成，正在准备与你见面</h3>
        <p>{{ user?.role === 'ADMIN' ? '农户提交的商品审核通过后，会在这里公开展示。' : '暂时没有可公开展示的供应，新的农产品审核通过后将出现在这里。' }}</p>
        <button class="home-empty-action" @click="$emit('navigate', user?.role === 'ADMIN' ? 'review' : 'market')">{{ user?.role === 'ADMIN' ? '前往商品审核' : '去供需大厅看看' }}<HomeIcon name="arrow"/></button>
      </div>
      <div v-else class="home-product-grid">
        <ProductCard v-for="product in products" :key="product.id" :p="product" page="market"
          :status-name="statusName" :money="money" :crop="crop" :date-time="dateTime"
          @detail="$emit('detail', $event)" @farmer="$emit('farmer', $event)"/>
      </div>
    </section>
    <footer class="home-signoff"><HomeIcon name="sprout"/><span>乡遇 · 让丰收被看见，让助农有回响。</span><span>连接产地与需求</span></footer>
  </div>
</template>
