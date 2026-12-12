import { describe, expect, it } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MutationCache, QueryClient, QueryClientProvider, useMutation } from '@tanstack/react-query';
import { Button } from '@mui/material';
import { GlobalFeedback } from '@/components/GlobalFeedback';
import { ErrorAlert } from '@/components/ErrorAlert';
import { ApiError } from '@/services/api';
import { beginSave, endSave, reportError } from '@/services/activity';
import '@/localization/i18n';

function client() {
  return new QueryClient({ mutationCache: new MutationCache({ onError: (e) => reportError(e) }) });
}

function Action({ inline }: { inline: boolean }) {
  const m = useMutation({ mutationFn: async () => { throw new ApiError('VALIDATION_FAILED', 'Not enough points.', 400); } });
  return (<>
    <Button onClick={() => m.mutate()} loading={m.isPending}>go</Button>
    {inline && <ErrorAlert error={m.error} />}
  </>);
}

describe('global feedback', () => {
  it('shows a failed action that the screen does not show', async () => {
    render(<QueryClientProvider client={client()}><GlobalFeedback /><Action inline={false} /></QueryClientProvider>);
    await userEvent.click(screen.getByRole('button', { name: 'go' }));
    expect(await screen.findByText(/Not enough points|النقاط غير كافية/)).toBeTruthy();
  });

  it('does not repeat an error the screen already shows', async () => {
    render(<QueryClientProvider client={client()}><GlobalFeedback /><Action inline /></QueryClientProvider>);
    await userEvent.click(screen.getByRole('button', { name: 'go' }));
    await waitFor(() => expect(screen.getAllByText(/Not enough points|النقاط غير كافية/)).toHaveLength(1));
    await new Promise((r) => setTimeout(r, 600));
    expect(screen.getAllByText(/Not enough points|النقاط غير كافية/)).toHaveLength(1);
  });

  it('shows the loading bar while something is being saved', async () => {
    render(<QueryClientProvider client={client()}><GlobalFeedback /></QueryClientProvider>);
    beginSave();
    expect(await screen.findByRole('progressbar')).toBeTruthy();
    endSave();
    await waitFor(() => expect(screen.queryByRole('progressbar')).toBeNull());
  });
});
