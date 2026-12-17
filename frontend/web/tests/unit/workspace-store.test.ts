import { describe, expect, it } from 'vitest';
import { workspaceStore } from '@/services/workspaceStore';

describe('workspace selection is remembered per account', () => {
  it("never hands one account's clinic to another account", () => {
    workspaceStore.setUser('patient-or-old-doctor');
    workspaceStore.set({ organizationId: 'org-old', clinicId: 'clinic-old' });
    expect(workspaceStore.get()).toEqual({ organizationId: 'org-old', clinicId: 'clinic-old' });

    // Someone else registers / signs in in the same browser.
    workspaceStore.setUser('new-doctor');
    expect(workspaceStore.get()).toBeNull();
    expect(localStorage.getItem('sc.workspace')).toBeNull();

    workspaceStore.set({ organizationId: 'org-new', clinicId: 'clinic-new' });
    workspaceStore.setUser(null);
    workspaceStore.setUser('new-doctor');
    expect(workspaceStore.get()).toEqual({ organizationId: 'org-new', clinicId: 'clinic-new' });
  });

  it('ignores a selection saved without an account', () => {
    localStorage.setItem('sc.workspace', JSON.stringify({ organizationId: 'org-x' }));
    workspaceStore.setUser('someone-else');
    workspaceStore.setUser('someone');
    expect(workspaceStore.get()).toBeNull();
  });
});
