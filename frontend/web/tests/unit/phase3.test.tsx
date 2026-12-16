import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

const answer = vi.fn().mockResolvedValue(undefined);
vi.mock('@/modules/surveys/surveysApi', () => ({
  surveysApi: {
    open: vi.fn().mockResolvedValue({ clinicName: 'Nile Clinic', doctorName: 'Dr Sara', patientFirstName: 'Omar', answered: false }),
    answer: (...a: unknown[]) => answer(...a),
  },
}));
const { PublicSurveyPage } = await import('@/modules/surveys/PublicSurveyPage');

describe('after-visit survey', () => {
  it('needs stars before sending, then thanks the patient', async () => {
    render(
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter initialEntries={['/survey/abc']}>
          <Routes><Route path="/survey/:token" element={<PublicSurveyPage />} /></Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    );
    expect(await screen.findByText('Nile Clinic')).toBeTruthy();
    const send = screen.getByRole('button', { name: /send|إرسال/i });
    expect((send as HTMLButtonElement).disabled).toBe(true);
    fireEvent.click(screen.getAllByRole('radio')[3]); // 4 stars
    fireEvent.click(screen.getByRole('button', { name: '9' }));
    fireEvent.click(send);
    await waitFor(() => expect(answer).toHaveBeenCalledWith('abc', expect.objectContaining({ rating: 4, recommend: 9, allowPublish: false })));
  });
});
