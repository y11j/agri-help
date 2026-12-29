export function buildMarketQuery(filters = {}, keyword = '') {
  const result = {};
  const text = value => value == null ? '' : String(value).trim();
  for (const key of ['category_id', 'origin']) {
    const value = text(filters[key]);
    if (value) result[key] = value;
  }
  for (const key of ['min_price', 'max_price']) {
    const value = text(filters[key]);
    if (!value) continue;
    if (!Number.isFinite(Number(value)) || Number(value) < 0) throw Error('请输入大于或等于0的价格');
    result[key] = String(Number(value));
  }
  if (result.min_price != null && result.max_price != null && Number(result.min_price) > Number(result.max_price))
    throw Error('最低单价不能高于最高单价');
  if (filters.available === 'yes') result.available = 'yes';
  const sort = text(filters.sort);
  if (sort && sort !== 'recommended') result.sort = sort;
  if (filters.selection) result.selection = filters.selection;
  if (text(keyword)) result.name = text(keyword);
  return result;
}
