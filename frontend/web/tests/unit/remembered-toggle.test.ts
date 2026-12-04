import { describe, expect, it } from 'vitest';
import { act, renderHook } from '@testing-library/react';
import { useRememberedToggle } from '@/services/useRememberedToggle';

describe('"Show finished" and similar view switches', () => {
  it('are remembered after a reload', () => {
    localStorage.clear();
    const first = renderHook(() => useRememberedToggle('followups.showFinished'));
    expect(first.result.current[0]).toBe(false);
    act(() => first.result.current[1](true));
    first.unmount();
    const afterReload = renderHook(() => useRememberedToggle('followups.showFinished'));
    expect(afterReload.result.current[0]).toBe(true);
  });
});
