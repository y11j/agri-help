<script setup>
import { ref } from 'vue';
import UserAvatar from './UserAvatar.vue';
import HomeIcon from './HomeIcon.vue';
defineProps({ user: Object, page: String, unread: Number, chatUnread:Number, roles: Object });
const emit = defineEmits(['navigate', 'farmer', 'login', 'logout']);
const menu = ref(null);
function choose(page) {
  if (menu.value) menu.value.open = false;
  emit('navigate', page);
}
</script>

<template>
  <aside class="workspace-sidebar">
    <a class="workspace-brand" href="#" @click.prevent="choose('home')"><HomeIcon name="sprout"/>乡遇</a>
    <nav aria-label="主导航">
      <button :class="{ active: page === 'home' }" @click="choose('home')"><HomeIcon name="home"/>首页</button>
      <button :class="{ active: page === 'market' }" @click="choose('market')"><HomeIcon name="grid"/>供需大厅</button>
      <button v-if="user?.role !== 'ADMIN'" :class="{ active: page === 'chats' }" @click="choose('chats')"><HomeIcon name="chat"/>私聊<span v-if="chatUnread" class="chat-unread-dot" aria-label="有未读私聊"></span></button>
      <button :class="{ active: page === 'inbox' }" @click="choose('inbox')"><HomeIcon name="mail"/>收件箱 <b v-if="unread" class="nav-unread">{{ unread }}</b></button>
      <p class="workspace-nav-label">工作台</p>
      <button v-if="!user || user.role === 'FARMER'" :class="{ active: page === 'mine' }" @click="choose('mine')"><HomeIcon name="leaf"/>我的发布</button>
      <button v-if="!user || user.role === 'BUYER'" :class="{ active: page === 'ownDemands' }" @click="choose('ownDemands')"><HomeIcon name="orders"/>我的需求</button>
      <button :class="{ active: page === 'applications' }" @click="choose('applications')"><HomeIcon name="orders"/>交易订单</button>
      <button v-if="user?.role === 'BUYER'" :class="{ active: page === 'favorites' }" @click="choose('favorites')"><HomeIcon name="star"/>收藏关注</button>
      <template v-if="user?.role === 'ADMIN'">
        <button :class="{ active: page === 'review' }" @click="choose('review')"><HomeIcon name="check"/>商品审核</button>
        <button :class="{ active: page === 'demandReview' }" @click="choose('demandReview')"><HomeIcon name="check"/>需求审核</button>
        <button :class="{ active: page === 'users' }" @click="choose('users')"><HomeIcon name="users"/>用户管理</button>
        <button :class="{ active: page === 'stats' }" @click="choose('stats')"><HomeIcon name="grid"/>数据统计</button>
      </template>
    </nav>
  </aside>
  <header class="workspace-topbar">
    <div class="workspace-breadcrumb"><span>乡遇</span><span aria-hidden="true">/</span><strong>{{ {home:'首页',market:'供需大厅',demands:'采购需求',ownDemands:'我的需求',chats:'私聊',inbox:'收件箱',mine:'我的发布',applications:'交易订单',favorites:'收藏关注',review:'商品审核',demandReview:'需求审核',users:'用户管理',stats:'数据统计',profile:'个人资料',notices:'公告资讯',farmer:'农户主页'}[page] || '工作台' }}</strong></div>
    <div class="workspace-account">
      <button class="notification-button" type="button" aria-label="收件箱" @click="choose('inbox')"><span class="bell-icon" aria-hidden="true"></span><i v-if="unread"></i></button>
      <details v-if="user" ref="menu" class="account-menu">
        <summary><UserAvatar class="account-initial" :src="user.avatar"/><span>{{ user.name }}</span></summary>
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

<style scoped>
.chat-unread-dot { width:8px; height:8px; border-radius:50%; background:#e65345; flex-shrink:0; margin-left:auto; }
</style>
