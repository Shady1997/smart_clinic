import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { DemandHeatmap } from '@/modules/platform/IntelligencePage';
import { SecretOnce } from '@/modules/platform/IntegrationsPage';
import { arabicServerMessage } from '@/localization/serverMessages';

describe('clinic insights', () => {
  it('draws a week × hour heatmap with the busiest hour labelled', () => {
    const grid = Array.from({ length: 7 }, () => Array.from({ length: 24 }, () => 0));
    grid[0][10] = 12;
    grid[5][18] = 3;
    render(<DemandHeatmap grid={grid} ariaLabel="When patients come" />);
    expect(screen.getByRole('img', { name: 'When patients come' })).toBeTruthy();
    expect(screen.getByText('10')).toBeTruthy();
  });
});

describe('integrations', () => {
  it('shows a new key once, ready to copy', () => {
    render(<SecretOnce value="sck_abc123" onClose={() => undefined} />);
    expect(screen.getByDisplayValue('sck_abc123')).toBeTruthy();
    expect(screen.getByText(/only time/i)).toBeTruthy();
  });
});

describe('server messages', () => {
  it('translates messages with two values', () => {
    expect(arabicServerMessage('Not enough Paracetamol in stock. Usable now: 3.')).toBe('الكمية غير كافية من Paracetamol. المتاح الآن: 3.');
    expect(arabicServerMessage('This API key may not do that (missing scope fhir.read).')).toContain('fhir.read');
  });
});
