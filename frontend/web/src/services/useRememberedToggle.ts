import { useCallback, useState } from 'react';

/**
 * An on/off view preference (e.g. "Show finished") that survives page reloads on this device.
 * Storage can be unavailable (private mode, blocked site data) — then it simply behaves like normal state.
 */
export function useRememberedToggle(key: string, initial = false): [boolean, (v: boolean) => void] {
  const storageKey = `sc.view.${key}`;
  const [value, setValue] = useState<boolean>(() => {
    try {
      const saved = localStorage.getItem(storageKey);
      return saved === null ? initial : saved === '1';
    } catch {
      return initial;
    }
  });
  const update = useCallback((v: boolean) => {
    setValue(v);
    try { localStorage.setItem(storageKey, v ? '1' : '0'); } catch { /* not remembered on this device */ }
  }, [storageKey]);
  return [value, update];
}
