<script setup>
defineProps({ name: String });
const paths = {
  home: 'm3 10 9-7 9 7v11h-6v-7H9v7H3V10Z',
  grid: 'M3 3h7v7H3V3Zm11 0h7v7h-7V3ZM3 14h7v7H3v-7Zm11 0h7v7h-7v-7Z',
  chat: 'M21 11a8 8 0 0 1-8 8H7l-5 3 2-6a8 8 0 1 1 17-5ZM7 10h10m-10 4h6',
  orders: 'M6 3h12v19H6V3Zm3 5h6m-6 4h6m-6 4h4M9 3V1m6 2V1',
  star: 'm12 2 3 6 7 1-5 5 1 7-6-3-6 3 1-7-5-5 7-1 3-6Z',
  check: 'm5 12 4 4L19 6',
  users: 'M16 21v-3a4 4 0 0 0-4-4H7a4 4 0 0 0-4 4v3M9 10a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm8 3c3 0 5 2 5 5v3M17 3a4 4 0 0 1 0 7',
  chart: 'M3 3v18h18M7 17v-5m5 5V7m5 10v-8',
  search: 'M10 18a8 8 0 1 0 0-16 8 8 0 0 0 0 16Zm6-2 6 6',
  send: 'm22 2-8 20-4-8-8-4L22 2ZM10 14 22 2',
  user: 'M20 21v-3a6 6 0 0 0-6-6h-4a6 6 0 0 0-6 6v3M12 9a4 4 0 1 0 0-8 4 4 0 0 0 0 8Z',

  arrow: 'M4 12h16m-6-6 6 6-6 6',
  refresh: 'M20 10a8 8 0 1 0-1.4 7M20 4v6h-6',
  northeast: 'M6 18 18 6M6 6h12v12',
  sprout: 'M12 21v-9M12 16C5 16 3 11 3 5c6 0 9 3 9 7M12 12c0-5 3-8 9-8 0 6-3 9-9 9',
  leaf: 'M20 3C10 3 3 6 3 13a7 7 0 0 0 7 7c7 0 10-7 10-17ZM4 20 15 9',
  mail: 'M3 5h18v14H3V5Zm0 1 9 7 9-7',
  pin: 'M20 10c0 6-8 12-8 12S4 16 4 10a8 8 0 1 1 16 0ZM12 7v6M9 10h6',
  basket: 'm4 10 2 11h12l2-11H4Zm4 0 4-8 4 8M9 14v3m6-3v3',
  grain: 'M12 22V3m0 4c-4 0-6-2-6-5 4 0 6 2 6 5Zm0 5c-4 0-7-2-7-5 5 0 7 2 7 5Zm0 5c-4 0-7-2-7-5 5 0 7 2 7 5Zm0-7c4 0 6-2 6-5-4 0-6 2-6 5Zm0 5c4 0 7-2 7-5-5 0-7 2-7 5Z',
  egg: 'M20 15a8 8 0 0 1-16 0C4 8 9 2 12 2s8 6 8 13Z',
  fruit: 'M12 8c-4-4-10-1-10 5 0 5 5 10 10 7 5 3 10-2 10-7 0-6-6-9-10-5Zm0 0c0-4 2-6 6-6-1 4-3 5-6 6Z'
};
</script>
<template><svg class="home-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path :d="paths[name] || paths.leaf"/></svg></template>
