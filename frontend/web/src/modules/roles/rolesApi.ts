import { api } from '@/services/api';
import type { CustomRole, Permission, RoleCatalog } from '@/types/api';

export interface RoleInput { name: string; description?: string; permissions: Permission[]; clinicOnly: boolean }

export const rolesApi = {
  catalog: () => api<RoleCatalog>({ url: '/roles/catalog' }),
  list: () => api<CustomRole[]>({ url: '/roles' }),
  create: (r: RoleInput) => api<CustomRole>({ method: 'POST', url: '/roles', data: r }),
  update: (id: string, r: RoleInput) => api<CustomRole>({ method: 'PUT', url: `/roles/${id}`, data: r }),
  remove: (id: string) => api<void>({ method: 'DELETE', url: `/roles/${id}` }),
  setMemberRoles: (clinicId: string, membershipId: string, roles: string[]) =>
    api<void>({ method: 'PUT', url: `/clinics/${clinicId}/members/${membershipId}/roles`, data: { roles } }),
  setMemberStatus: (clinicId: string, membershipId: string, status: 'ACTIVE' | 'SUSPENDED') =>
    api<void>({ method: 'PUT', url: `/clinics/${clinicId}/members/${membershipId}/status`, data: { status } }),
};

/** Built-in clinic roles that can be given to staff. */
export const CLINIC_ROLES = ['DOCTOR', 'MEDICAL_ASSISTANT', 'RECEPTIONIST', 'ACCOUNTANT', 'CLINIC_MANAGER'] as const;

/** Permissions grouped the way a clinic thinks about them. Anything new falls into "other". */
export const PERMISSION_GROUPS: { key: string; permissions: Permission[] }[] = [
  { key: 'patients', permissions: ['PATIENT_VIEW', 'PATIENT_CREATE', 'PATIENT_UPDATE', 'PATIENT_EXPORT'] },
  { key: 'appointments', permissions: ['APPOINTMENT_VIEW', 'APPOINTMENT_CREATE', 'APPOINTMENT_UPDATE'] },
  { key: 'clinical', permissions: ['MEDICAL_HISTORY_VIEW', 'MEDICAL_HISTORY_CREATE', 'MEDICAL_HISTORY_UPDATE', 'DOCUMENT_UPLOAD',
    'DOCUMENT_VIEW', 'DOCUMENT_DOWNLOAD', 'PRESCRIPTION_CREATE', 'PRESCRIPTION_EDIT', 'AI_ANALYSIS_REQUEST', 'AI_ANALYSIS_VIEW'] },
  { key: 'communication', permissions: ['CHAT_VIEW', 'CHAT_REPLY', 'CHAT_MUTE', 'CHAT_BLOCK', 'FOLLOWUP_VIEW', 'FOLLOWUP_MANAGE'] },
  { key: 'payments', permissions: ['PAYMENT_VIEW', 'PAYMENT_REFUND', 'CASH_VIEW', 'CASH_MANAGE', 'REPORTS_VIEW'] },
  { key: 'stock', permissions: ['INVENTORY_VIEW', 'INVENTORY_MANAGE', 'INSURANCE_VIEW', 'INSURANCE_MANAGE'] },
  { key: 'admin', permissions: ['CLINIC_SETTINGS_UPDATE', 'CLINIC_MEMBER_MANAGE', 'ASSISTANT_MANAGE', 'ROLE_MANAGE'] },
];

export function groupPermissions(available: Permission[]) {
  const known = new Set(PERMISSION_GROUPS.flatMap((g) => g.permissions));
  const groups = PERMISSION_GROUPS.map((g) => ({ key: g.key, permissions: g.permissions.filter((p) => available.includes(p)) }))
    .filter((g) => g.permissions.length > 0);
  const other = available.filter((p) => !known.has(p));
  return other.length ? [...groups, { key: 'other', permissions: other }] : groups;
}

/** Display name for a role code ("RECEPTIONIST" or "custom:<id>"). */
export function roleName(code: string, custom: CustomRole[] | undefined, t: (k: string) => string) {
  if (code.startsWith('custom:')) return custom?.find((r) => `custom:${r.id}` === code)?.name ?? t('rolesPage.removedRole');
  return t(`roles.${code}`);
}
