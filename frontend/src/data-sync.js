const eventName='agri-data-changed';
let channel;
export function isDomainMutation(path,method) {
  return ['POST','PUT','PATCH','DELETE'].includes(method.toUpperCase()) &&
    (/^\/(products|applications|demands|profile|favorites)(\/|\?|$)/.test(path) || /^\/farmers\/posts(\?|$)/.test(path));
}
function getChannel() {
  try {
    if(!channel && typeof BroadcastChannel!=='undefined')channel=new BroadcastChannel(eventName);
  } catch { /* Storage events and periodic refresh remain available. */ }
  return channel;
}
export function notifyDataChange(path,method) {
  if(typeof window==='undefined' || !isDomainMutation(path,method))return;
  window.dispatchEvent(new Event(eventName));
  try {
    const target=getChannel();
    if(target)target.postMessage({type:eventName});
    else localStorage.setItem(eventName,String(Date.now())+Math.random());
  } catch { /* Visible pages also refresh periodically. */ }
}
export function subscribeDataChanges(callback) {
  window.addEventListener(eventName,callback);
  const target=getChannel();
  const receive=event=>{if(event.data?.type===eventName)callback();};
  const storage=event=>{if(event.key===eventName)callback();};
  target?.addEventListener('message',receive);
  window.addEventListener('storage',storage);
  return ()=>{window.removeEventListener(eventName,callback);target?.removeEventListener('message',receive);window.removeEventListener('storage',storage);};
}
