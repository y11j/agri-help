import cityRows from './cities.json';

export const cities = cityRows.map(([code, name, province, center]) => ({ code, name, province, center }));
export const provinces = [...new Set(cities.map(city => city.province))].map(province => {
  const children = cities.filter(city => city.province === province);
  return { code: children[0].code.slice(0, 2) + '0000', name: province, province,
    center: [0, 1].map(axis => children.reduce((sum, city) => sum + city.center[axis], 0) / children.length) };
});
export const locations = [...provinces, ...cities];
export const cityName = code => cities.find(city => city.code === code)?.name || provinces.find(province => province.code === code)?.name || '';
