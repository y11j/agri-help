export function shortProvinceName(name) {
  return name.replace(/(?:壮族|回族|维吾尔)?自治区$|特别行政区$|省$|市$/g, '');
}

export function buildRegionTree(cities, mode = 'filter') {
  return [...new Set(cities.map(city => city.province))].map(province => {
    const children = cities.filter(city => city.province === province);
    const code = children[0].code.slice(0, 2) + '0000';
    return {
      label: province, value: mode === 'code' ? code : mode === 'path' ? province : shortProvinceName(province),
      key: province, level: 1,
      children: children.map(city => ({
        label: city.name, value: mode === 'code' ? city.code : mode === 'path' ? shortProvinceName(province) + '·' + city.name : city.name,
        key: city.code, province, level: 2
      }))
    };
  });
}
