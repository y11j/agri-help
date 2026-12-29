// Store plain snapshots because Vue reactive objects cannot be passed to pushState.
const clone = value => JSON.parse(JSON.stringify(value));
const key = 'agriNavigation';
const url = route => '#/' + route.page + (route.page === 'farmer' ? '/' + route.context.farmerId : '');

export function createNavigation(browser, restore) {
  const read = state => state?.[key] || { page: 'home', context: null };
  const replace = route => browser.history.replaceState({ [key]: clone(route) }, '', url(route));
  const onPop = event => restore(read(event.state));
  browser.addEventListener('popstate', onPop);
  const initial = read(browser.history.state);
  replace(initial);
  return {
    initial,
    visit(current, next) {
      replace(current);
      if (JSON.stringify(current) !== JSON.stringify(next)) {
        browser.history.pushState({ [key]: clone(next) }, '', url(next));
      }
    },
    dispose() { browser.removeEventListener('popstate', onPop); }
  };
}
