import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '@/services/api';
import { workspaceStore, type WorkspaceSelection } from '@/services/workspaceStore';
import type { Clinic, Organization, Permission, TenantContextView, Workspace } from '@/types/api';
import { useAuth } from '@/modules/auth/AuthContext';

interface WorkspaceValue {
  workspaces: Workspace[];
  isLoading: boolean;
  organization: Organization | null;
  clinic: Clinic | null;
  permissions: Set<Permission>;
  clinicRoles: string[];
  organizationRoles: string[];
  /** Error from resolving the active workspace, e.g. MFA_REQUIRED or TENANT_ACCESS_DENIED. */
  contextError: unknown;
  select: (sel: WorkspaceSelection) => void;
  refresh: () => Promise<unknown>;
}

const WorkspaceContext = createContext<WorkspaceValue | null>(null);

export function WorkspaceProvider({ children }: { children: ReactNode }) {
  const { status } = useAuth();
  const qc = useQueryClient();
  const [selection, setSelection] = useState<WorkspaceSelection | null>(workspaceStore.get());
  // Follow the store when the account changes (sign-out, or a different person signing in).
  useEffect(() => workspaceStore.subscribe(() => {
    const next = workspaceStore.get();
    setSelection((cur) => (cur?.organizationId === next?.organizationId && cur?.clinicId === next?.clinicId ? cur : next));
  }), []);

  const workspacesQuery = useQuery({
    queryKey: ['workspaces'],
    queryFn: () => api<Workspace[]>({ url: '/tenancy/workspaces' }),
    enabled: status === 'authenticated',
  });
  const workspaces = useMemo(() => workspacesQuery.data ?? [], [workspacesQuery.data]);

  const select = useCallback((sel: WorkspaceSelection) => {
    workspaceStore.set(sel);
    setSelection(sel);
    // Everything cached belongs to the previous clinic; drop it.
    qc.removeQueries({ predicate: (q) => q.queryKey[0] !== 'workspaces' });
  }, [qc]);

  // Keep the selection valid: fall back to the first clinic the user can open.
  useEffect(() => {
    if (!workspacesQuery.isSuccess) return;
    const ws = workspaces.find((w) => w.organization.id === selection?.organizationId);
    const clinicOk = ws?.clinics.some((c) => c.clinic.id === selection?.clinicId);
    if (ws && clinicOk) return;
    const first = workspaces[0];
    if (!first) {
      if (selection) { workspaceStore.set(null); setSelection(null); }
      return;
    }
    const clinicId = (ws ?? first).clinics.find((c) => c.roles.length > 0)?.clinic.id ?? (ws ?? first).clinics[0]?.clinic.id;
    select({ organizationId: (ws ?? first).organization.id, clinicId });
  }, [workspacesQuery.isSuccess, workspaces, selection, select]);

  const contextQuery = useQuery({
    queryKey: ['tenant-context', selection?.organizationId, selection?.clinicId],
    queryFn: () => api<TenantContextView>({ url: '/tenancy/context' }),
    // Only once the selection is confirmed to be one of this account's workspaces.
    enabled: status === 'authenticated' && !!selection?.organizationId && workspacesQuery.isSuccess
      && workspaces.some((w) => w.organization.id === selection.organizationId),
  });

  const active = workspaces.find((w) => w.organization.id === selection?.organizationId) ?? null;
  const clinic = active?.clinics.find((c) => c.clinic.id === selection?.clinicId)?.clinic ?? null;

  const value = useMemo<WorkspaceValue>(() => ({
    workspaces,
    isLoading: workspacesQuery.isLoading || (!!selection && contextQuery.isLoading),
    organization: active?.organization ?? null,
    clinic,
    permissions: new Set(contextQuery.data?.permissions ?? []),
    clinicRoles: contextQuery.data?.clinicRoles ?? [],
    organizationRoles: contextQuery.data?.organizationRoles ?? [],
    contextError: contextQuery.error,
    select,
    refresh: () => workspacesQuery.refetch(),
  }), [workspaces, workspacesQuery, selection, contextQuery.isLoading, contextQuery.data, contextQuery.error, active, clinic, select]);

  return <WorkspaceContext.Provider value={value}>{children}</WorkspaceContext.Provider>;
}

export function useWorkspace() {
  const ctx = useContext(WorkspaceContext);
  if (!ctx) throw new Error('useWorkspace must be used inside WorkspaceProvider');
  return ctx;
}
