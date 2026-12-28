import { reactive } from 'vue';
import { api } from './api.js';

export const chatState = reactive({ status: 'offline' });
let socket, userId, retry, heartbeat, generation = 0, attempts = 0, lastPong = 0;
const pending = new Map();
const emit = (name, detail) => window.dispatchEvent(new CustomEvent(name, { detail }));

export function disconnectChat() {
  generation++; userId = null;
  clearTimeout(retry); clearInterval(heartbeat);
  const old = socket; socket = null; old?.close();
  for (const request of pending.values()) { clearTimeout(request.timer); request.reject(Error('连接已断开，请核对聊天记录后再发送')); }
  pending.clear(); chatState.status = 'offline';
}

export function connectChat(user) {
  disconnectChat();
  if (!user || !['BUYER', 'FARMER'].includes(user.role)) return;
  userId = user.id;
  const token = generation;
  async function sync() {
    const key = 'agri-chat-cursor-' + user.id;
    let cursor = Number(localStorage.getItem(key) || 0);
    if (!Number.isSafeInteger(cursor) || cursor < 0) cursor = 0;
    for (;;) {
      const items = await api('/chats/sync?after=' + cursor);
      if (token !== generation) return;
      for (const message of items) emit('chat-message', message);
      if (items.length) { cursor = items.at(-1).id; localStorage.setItem(key, String(cursor)); }
      if (items.length < 200) break;
    }
    emit('chat-ready');
  }
  function open() {
    if (token !== generation) return;
    chatState.status = attempts ? 'reconnecting' : 'connecting';
    const current = new WebSocket(`${location.protocol === 'https:' ? 'wss:' : 'ws:'}//${location.host}/api/ws/chat`);
    socket = current;
    current.onopen = () => {
      if (token !== generation) return current.close();
      attempts = 0; lastPong = Date.now(); chatState.status = 'online';
      clearInterval(heartbeat);
      heartbeat = setInterval(() => {
        if (Date.now() - lastPong > 45000) return current.close();
        if (current.readyState === WebSocket.OPEN) current.send(JSON.stringify({ type: 'ping' }));
      }, 15000);
      sync().catch(() => { if (token === generation) current.close(); });
    };
    current.onmessage = event => {
      if (token !== generation) return;
      let data; try { data = JSON.parse(event.data); } catch { return; }
      if (data.type === 'pong') lastPong = Date.now();
      if (data.type === 'message') emit('chat-message', data.message);
      if (['ack', 'error'].includes(data.type)) {
        const request = pending.get(data.request_id);
        if (request) {
          clearTimeout(request.timer); pending.delete(data.request_id);
          if (data.type === 'ack') request.resolve(data.message);
          else request.reject(Error(data.message));
        }
      }
    };
    current.onerror = () => current.close();
    current.onclose = () => {
      if (token !== generation) return;
      clearInterval(heartbeat); chatState.status = 'reconnecting';
      for (const request of pending.values()) { clearTimeout(request.timer); request.reject(Error('连接中断，请核对聊天记录后再发送')); }
      pending.clear();
      retry = setTimeout(open, Math.min(30000, 1000 * 2 ** Math.min(attempts++, 5)) + Math.random() * 500);
    };
  }
  open();
}

export function sendChat(peer, body) {
  if (!userId || socket?.readyState !== WebSocket.OPEN) return Promise.reject(Error('正在重连，请连接恢复后发送'));
  const requestId = crypto.randomUUID();
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => { pending.delete(requestId); reject(Error('发送确认超时，请核对聊天记录后再发送')); }, 15000);
    pending.set(requestId, { resolve, reject, timer });
    try { socket.send(JSON.stringify({ type: 'message', request_id: requestId, peer_id: peer, ...body })); }
    catch (failure) { clearTimeout(timer); pending.delete(requestId); reject(failure); }
  });
}
