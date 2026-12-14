import cityRows from './cities.json';

export const cities = cityRows.map(([code, name, province, center]) => ({ code, name, province, center }));
export const cityName = code => cities.find(city => city.code === code)?.name || '';
