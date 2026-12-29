import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { buildRegionTree, shortProvinceName } from '../src/region-options.js';

const cities = JSON.parse(readFileSync(new URL('../src/cities.json', import.meta.url), 'utf8'))
  .map(([code, name, province]) => ({ code, name, province }));

test('province filters match existing abbreviated product origins', () => {
  const tree = buildRegionTree(cities);
  const guangdong = tree.find(item => item.label === '广东省');
  assert.equal(guangdong.value, '广东');
  assert.ok('广东·广州市'.includes(guangdong.value));
  assert.equal(shortProvinceName('广西壮族自治区'), '广西');
  assert.equal(shortProvinceName('新疆维吾尔自治区'), '新疆');
  assert.equal(shortProvinceName('内蒙古自治区'), '内蒙古');
  assert.equal(shortProvinceName('香港特别行政区'), '香港');
});

test('address fields retain the province when selecting a city', () => {
  const tree = buildRegionTree(cities, 'path');
  const province = tree.find(item => item.label === '广东省');
  assert.equal(province.value, '广东省');
  assert.equal(province.children.find(item => item.label === '广州市').value, '广东·广州市');
});

test('profile choices preserve six digit city and province codes', () => {
  const tree = buildRegionTree(cities, 'code');
  const province = tree.find(item => item.label === '广东省');
  assert.equal(province.value, '440000');
  assert.equal(province.children.find(item => item.label === '广州市').value, '440100');
  for (const parent of tree) {
    assert.match(parent.value, /^\d{6}$/);
    for (const child of parent.children) assert.match(child.value, /^\d{6}$/);
  }
});
