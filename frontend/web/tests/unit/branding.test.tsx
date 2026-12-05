import { describe, expect, it } from 'vitest';
import { existsSync, readFileSync } from 'fs';
import { join } from 'path';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import i18n from '../../src/localization/i18n';
import { WelcomeSplash } from '../../src/components/WelcomeSplash';

describe('welcome image and browser icon', () => {
  it('shows the Smart Clinic artwork once per session and closes on click', async () => {
    await i18n.changeLanguage('en');
    sessionStorage.clear();
    const { unmount } = render(<WelcomeSplash />);
    expect(screen.getByRole('dialog', { name: 'Welcome to Smart Clinic' })).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /Smart Clinic: manage patients/ })).toHaveAttribute('src', '/brand/smart-clinic-overview.webp');
    fireEvent.click(screen.getByRole('button', { name: 'Start' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    unmount();
    render(<WelcomeSplash />);                     // same session → not again
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('ships the tab icon, app icons and the artwork', () => {
    const pub = join(__dirname, '../../public');
    for (const f of ['favicon.ico', 'favicon.svg', 'favicon-32.png', 'apple-touch-icon.png', 'icon-192.png', 'icon-512.png', 'manifest.webmanifest', 'brand/smart-clinic-overview.webp'])
      expect(existsSync(join(pub, f)), f).toBe(true);
    const html = readFileSync(join(__dirname, '../../index.html'), 'utf8');
    expect(html).toContain('href="/favicon.svg"');
    expect(html).toContain('rel="manifest"');
  });
});
