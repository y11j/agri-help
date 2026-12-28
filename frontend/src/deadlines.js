export function localDay() {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth()+1).padStart(2,'0')}-${String(now.getDate()).padStart(2,'0')}`;
}
function dayNumber(value) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value || '')) return null;
  const [year,month,day] = value.split('-').map(Number);
  const stamp = Date.UTC(year,month-1,day);
  const date = new Date(stamp);
  return date.getUTCFullYear()===year && date.getUTCMonth()===month-1 && date.getUTCDate()===day ? stamp/86400000 : null;
}
export function expiryNotice(end,{start,status,kind='supply',today=localDay()}={}) {
  if (['SOLD','WITHDRAWN','CLOSED'].includes(status)) return null;
  const deadline=dayNumber(end),now=dayNumber(today),begin=dayNumber(start);
  if (deadline==null || now==null) return null;
  const days=deadline-now;
  const label=kind==='demand' ? '采购' : '供应';
  if (days<0) return {tone:'expired',text:label+'已截止'};
  if (days===0) return {tone:'urgent',text:'今日截止'};
  if (days<=3) return {tone:'urgent',text:'距截止还剩'+days+'天'};
  if (begin!=null && begin>now) return {tone:'upcoming',text:start+'开始供应'};
  return null;
}
