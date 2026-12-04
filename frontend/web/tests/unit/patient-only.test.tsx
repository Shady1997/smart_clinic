import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import type { Me } from '@/types/api';

let currentUser: Partial<Me> | null = null;
vi.mock('@/modules/auth/AuthContext', () => ({ useAuth: () => ({ user: currentUser }) }));
const { PatientOnly } = await import('@/app/PatientOnly');

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/" element={<div>staff home</div>} />
        <Route element={<PatientOnly />}>
          <Route path="/me" element={<div>my health profile</div>} />
        </Route>
      </Routes>
    </MemoryRouter>,
  );
}

describe('PatientOnly (patient portal pages)', () => {
  it('a doctor landing on /me (e.g. after the previous patient signed out) is sent to the staff home', () => {
    currentUser = { userType: 'DOCTOR' } as Partial<Me>;
    renderAt('/me');
    expect(screen.getByText('staff home')).toBeTruthy();
    expect(screen.queryByText('my health profile')).toBeNull();
  });
  it('an organization owner is also sent away', () => {
    currentUser = { userType: 'ORGANIZATION_OWNER' } as Partial<Me>;
    renderAt('/me');
    expect(screen.getByText('staff home')).toBeTruthy();
  });
  it('a patient sees their portal', () => {
    currentUser = { userType: 'PATIENT' } as Partial<Me>;
    renderAt('/me');
    expect(screen.getByText('my health profile')).toBeTruthy();
  });
});
