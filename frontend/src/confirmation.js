import { shallowRef } from 'vue';

export const confirmation = shallowRef(null);
let resolvePending;

export function requestConfirmation(message) {
  if (resolvePending) return Promise.resolve(false);
  return new Promise(resolve => {
    resolvePending = resolve;
    confirmation.value = { message };
  });
}

export function finishConfirmation(accepted = false) {
  const resolve = resolvePending;
  resolvePending = undefined;
  confirmation.value = null;
  resolve?.(accepted);
}
