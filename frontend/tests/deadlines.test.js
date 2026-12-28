import test from 'node:test';
import assert from 'node:assert/strict';
import { expiryNotice } from '../src/deadlines.js';

test('deadline counts calendar days across year and leap-day boundaries',()=>{
  assert.deepEqual(expiryNotice('2027-01-01',{today:'2026-12-30'}),{tone:'urgent',text:'距截止还剩2天'});
  assert.deepEqual(expiryNotice('2028-03-01',{today:'2028-02-28'}),{tone:'urgent',text:'距截止还剩2天'});
  assert.deepEqual(expiryNotice('2026-12-28',{today:'2026-12-28'}),{tone:'urgent',text:'今日截止'});
});
test('expired, future and terminal states have distinct reminders',()=>{
  assert.equal(expiryNotice('2026-12-27',{today:'2026-12-28',kind:'demand'}).text,'采购已截止');
  assert.equal(expiryNotice('2027-02-01',{today:'2026-12-28',start:'2027-01-01'}).tone,'upcoming');
  for(const status of ['CLOSED','SOLD','WITHDRAWN'])assert.equal(expiryNotice('2026-12-29',{today:'2026-12-28',status}),null);
  assert.equal(expiryNotice('2027-01-01',{today:'2026-12-28'}),null);
});
test('missing and invalid dates never create misleading deadline badges',()=>{
  for(const day of ['',undefined,'2026-02-30','not-a-date'])assert.equal(expiryNotice(day,{today:'2026-12-28'}),null);
});
