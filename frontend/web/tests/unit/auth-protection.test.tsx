import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import i18n from '../../src/localization/i18n';
import { errorMessage } from '../../src/components/ErrorAlert';
import { ApiError } from '../../src/services/api';

const login = vi.fn().mockResolvedValue(null);
vi.mock('@/modules/auth/AuthContext', () => ({ useAuth: () => ({ login, verifyMfa: vi.fn(), status: 'unauthenticated' }) }));
vi.mock('@/services/api', async (orig) => ({
  ...(await orig<typeof import('../../src/services/api')>()),
  api: vi.fn().mockResolvedValue({ captcha: { enabled: true, provider: 'recaptcha', siteKey: 'site-key-123' } }),
}));
const { LoginPage } = await import('../../src/modules/auth/LoginPage');

describe('sign-in protection', () => {
  beforeEach(() => {
    let cb: ((t: string) => void) | undefined;
    window.grecaptcha = {
      render: vi.fn((_el: HTMLElement, opts: Record<string, unknown>) => { cb = opts.callback as (t: string) => void; return 1; }),
      reset: vi.fn(),
    };
    (window as unknown as { solve: () => void }).solve = () => cb?.('robot-check-token');
  });

  it('waits for "I\'m not a robot" and sends the answer with the sign-in', async () => {
    await i18n.changeLanguage('en');
    render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><LoginPage /></MemoryRouter></QueryClientProvider>);
    await waitFor(() => expect(window.grecaptcha!.render).toHaveBeenCalledWith(expect.any(HTMLElement), expect.objectContaining({ sitekey: 'site-key-123' })));
    fireEvent.change(screen.getByLabelText(/Email/i), { target: { value: 'doc@example.com' } });
    fireEvent.change(screen.getByLabelText(/Password/i), { target: { value: 'correct-horse-battery' } });
    const submit = screen.getByRole('button', { name: /Sign in/i });
    expect(submit).toBeDisabled();
    (window as unknown as { solve: () => void }).solve();
    await waitFor(() => expect(submit).toBeEnabled());
    fireEvent.click(submit);
    await waitFor(() => expect(login).toHaveBeenCalledWith('doc@example.com', 'correct-horse-battery', 'robot-check-token'));
  });

  it('explains a blocked network in Arabic with the minutes left', async () => {
    await i18n.changeLanguage('ar');
    const msg = errorMessage(new ApiError('IP_BLOCKED', 'Too many…', 429, { minutes: 42 }), ((k: string, v?: Record<string, unknown>) => i18n.t(k, v ?? {})) , 'ar');
    expect(msg).toContain('42');
    expect(msg).toContain('محاولات فاشلة');
  });
});
