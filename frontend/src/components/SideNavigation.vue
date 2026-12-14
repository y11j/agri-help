<script setup>
import { ref } from 'vue';
const props = defineProps({ user: Object, page: String, unread: Number, roles: Object, keyword: String });
const emit = defineEmits(['navigate', 'farmer', 'login', 'logout', 'search', 'update:keyword']);
const menu = ref(null);
function choose(page) {
  if (menu.value) menu.value.open = false;
  emit('navigate', page);
}
</script>

<template>
  <aside class="workspace-sidebar">
    <a class="workspace-brand" href="#" @click.prevent="choose('market')"><span aria-hidden="true">🌾</span>禾助农</a>
    <nav aria-label="主导航">
      <button :class="{ active: page === 'market' }" @click="choose('market')"><span>⌂</span>供需大厅</button>
      <button :class="{ active: page === 'demands' }" @click="choose('demands')"><span>🛒</span>采购需求</button>
      <button :class="{ active: page === 'chats' }" @click="choose('chats')"><span>☏</span>私聊</button>
      <button :class="{ active: page === 'inbox' }" @click="choose('inbox')"><span>✉</span>收件箱 <b v-if="unread" class="nav-unread">{{ unread }}</b></button>
      <p class="workspace-nav-label">工作台</p>
      <button v-if="!user || user.role === 'FARMER'" :class="{ active: page === 'mine' }" @click="choose('mine')"><span>▱</span>我的发布</button>
      <button v-if="!user || user.role === 'BUYER'" :class="{ active: page === 'ownDemands' }" @click="choose('ownDemands')"><span>▤</span>我的需求</button>
      <button :class="{ active: page === 'applications' }" @click="choose('applications')"><span>▣</span>交易订单</button>
      <button :class="{ active: page === 'favorites' }" @click="choose('favorites')"><span>☆</span>收藏关注</button>
      <template v-if="user?.role === 'ADMIN'">
        <button :class="{ active: page === 'review' }" @click="choose('review')"><span>✓</span>商品审核</button>
        <button :class="{ active: page === 'demandReview' }" @click="choose('demandReview')"><span>✓</span>需求审核</button>
        <button :class="{ active: page === 'users' }" @click="choose('users')"><span>♙</span>用户管理</button>
        <button :class="{ active: page === 'stats' }" @click="choose('stats')"><span>▦</span>数据统计</button>
      </template>
    </nav>
  </aside>
  <header class="workspace-topbar">
    <form class="workspace-search" role="search" @submit.prevent="emit('search')">
      <span class="search-icon" aria-hidden="true"></span>
      <input :value="props.keyword" @input="emit('update:keyword', $event.target.value)"
        aria-label="搜索供应和需求" placeholder="搜索农产品、产地或需求，如：脐橙、白菜、稻谷" maxlength="100">
      <button class="primary" type="submit"><span class="search-icon" aria-hidden="true"></span>搜索</button>
    </form>
    <div class="workspace-account">
      <button class="notification-button" type="button" aria-label="收件箱" @click="choose('inbox')"><span class="bell-icon" aria-hidden="true"></span><i v-if="unread"></i></button>
      <details v-if="user" ref="menu" class="account-menu">
        <summary><span class="account-initial" aria-hidden="true">♙</span><span>{{ user.name }}</span></summary>
        <div class="account-options">
          <small>{{ roles[user.role] }}</small>
          <button @click="choose('profile')">个人资料</button>
          <button v-if="user.role === 'FARMER'" @click="menu.open = false; emit('farmer', user.id)">我的农户主页</button>
          <button @click="choose('notices')">公告资讯</button>
          <button @click="menu.open = false; emit('logout')">退出</button>
        </div>
      </details>
      <button v-else class="outline" type="button" @click="emit('login')">登录 / 注册</button>
    </div>
  </header>
</template>
