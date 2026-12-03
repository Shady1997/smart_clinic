import type { ReactNode } from 'react';
import type { Permission } from '@/types/api';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';

/** UI convenience only. The API enforces every permission independently. */
export function useCan(...required: Permission[]) {
  const { permissions } = useWorkspace();
  return required.every((p) => permissions.has(p));
}

export function Can({ perform, children, fallback = null }: { perform: Permission | Permission[]; children: ReactNode; fallback?: ReactNode }) {
  const list = Array.isArray(perform) ? perform : [perform];
  return useCan(...list) ? <>{children}</> : <>{fallback}</>;
}
