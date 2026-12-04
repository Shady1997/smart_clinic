import { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  Alert, Box, Button, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel,
  FormGroup, FormLabel, Paper, Snackbar, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow,
  TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { api } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { useAuth } from '@/modules/auth/AuthContext';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { useCan } from '@/permissions/Can';
import type { InvitationView, MemberView } from '@/types/api';

const CLINIC_ROLES = ['DOCTOR', 'MEDICAL_ASSISTANT', 'RECEPTIONIST', 'ACCOUNTANT', 'CLINIC_MANAGER'] as const;

export function StaffPage() {
  const { t, i18n } = useTranslation();
  const { user } = useAuth();
  const { clinic } = useWorkspace();
  const qc = useQueryClient();
  const [params, setParams] = useSearchParams();
  const [toast, setToast] = useState<string | null>(null);
  const canManageAssistants = useCan('ASSISTANT_MANAGE');
  const canManageMembers = useCan('CLINIC_MEMBER_MANAGE');
  const canInvite = canManageAssistants || canManageMembers;
  const cid = clinic?.id;

  const members = useQuery({ queryKey: ['members', cid], enabled: !!cid,
    queryFn: () => api<MemberView[]>({ url: `/clinics/${cid}/members` }) });
  const invites = useQuery({ queryKey: ['invitations', cid], enabled: !!cid && canInvite,
    queryFn: () => api<InvitationView[]>({ url: `/clinics/${cid}/invitations` }) });
  const revoke = useMutation({
    mutationFn: (id: string) => api({ method: 'DELETE', url: `/clinics/${cid}/invitations/${id}` }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['invitations', cid] }),
  });

  const roleLabel = (r: string) => (r.startsWith('custom:') ? r : t(`roles.${r}`));

  return (
    <>
      <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 2, alignItems: 'center', mb: 3 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('staff.title')}</Typography>
        {canInvite && <Button variant="contained" onClick={() => setParams({ invite: '1' })}>{t('staff.invite')}</Button>}
      </Box>
      {!canInvite && <Alert severity="info" sx={{ mb: 2 }}>{t('staff.noPermission')}</Alert>}
      <ErrorAlert error={members.error} onRetry={() => members.refetch()} />

      <TableContainer component={Paper} variant="outlined" sx={{ borderRadius: 2.5, mb: 4 }}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>{t('patients.name')}</TableCell>
              <TableCell sx={{ display: { xs: 'none', sm: 'table-cell' } }}>{t('staff.email')}</TableCell>
              <TableCell>{t('staff.roles')}</TableCell>
              <TableCell>{t('staff.status')}</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {(members.data ?? []).map((m) => (
              <TableRow key={m.membershipId}>
                <TableCell sx={{ fontWeight: 500 }}>
                  {m.displayName}{m.userId === user?.id && <Typography component="span" color="text.secondary"> ({t('staff.you')})</Typography>}
                </TableCell>
                <TableCell sx={{ display: { xs: 'none', sm: 'table-cell' } }}><bdi dir="ltr">{m.email}</bdi></TableCell>
                <TableCell>
                  <Stack sx={{ flexWrap: "wrap", gap: 0.5 }} direction="row">
                    {m.roles.map((r) => <Chip key={r} size="small" label={roleLabel(r)} variant="outlined" />)}
                  </Stack>
                </TableCell>
                <TableCell>{m.status === 'ACTIVE' ? t('staff.active') : t('staff.suspended')}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>

      {canInvite && (invites.data?.length ?? 0) > 0 && (
        <>
          <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('staff.pending')}</Typography>
          <Paper variant="outlined" sx={{ borderRadius: 2.5 }}>
            {invites.data!.map((i) => (
              <Box key={i.id} sx={{ display: 'flex', alignItems: 'center', gap: 2, px: 2, py: 1.5, '&+&': { borderTop: 1, borderColor: 'divider' } }}>
                <Box sx={{ flex: 1, minWidth: 0 }}>
                  <Typography noWrap><bdi dir="ltr">{i.email}</bdi></Typography>
                  <Typography variant="body2" color="text.secondary">
                    {i.roles.map(roleLabel).join(i18n.language === 'ar' ? '، ' : ', ')} · {t('staff.expires', { date: formatDate(i.expiresAt, i18n.language) })}
                  </Typography>
                </Box>
                <Button color="error" size="small" onClick={() => revoke.mutate(i.id)} disabled={revoke.isPending}>{t('staff.revoke')}</Button>
              </Box>
            ))}
          </Paper>
        </>
      )}

      <InviteDialog
        open={params.get('invite') === '1' && canInvite}
        clinicId={cid}
        onClose={() => setParams({})}
        onInvited={(email) => {
          setParams({});
          setToast(t('staff.invited', { email }));
          void qc.invalidateQueries({ queryKey: ['invitations', cid] });
        }}
      />
      <Snackbar open={!!toast} autoHideDuration={4000} onClose={() => setToast(null)} message={toast} />
    </>
  );
}

function InviteDialog({ open, clinicId, onClose, onInvited }: { open: boolean; clinicId?: string; onClose: () => void; onInvited: (email: string) => void }) {
  const { t } = useTranslation();
  const [email, setEmail] = useState('');
  const [roles, setRoles] = useState<string[]>(['MEDICAL_ASSISTANT']);
  const invite = useMutation({
    mutationFn: () => api({ method: 'POST', url: `/clinics/${clinicId}/members`, data: { email, roles } }),
    onSuccess: () => { onInvited(email); setEmail(''); setRoles(['MEDICAL_ASSISTANT']); },
  });
  const toggle = (r: string) => setRoles((cur) => (cur.includes(r) ? cur.filter((x) => x !== r) : [...cur, r]));

  return (
    <Dialog open={open} onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{t('staff.invite')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={invite.error} />
          <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} label={t('staff.email')} type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoFocus />
          <Box>
            <FormLabel>{t('staff.roles')}</FormLabel>
            <FormGroup>
              {CLINIC_ROLES.map((r) => (
                <FormControlLabel key={r} control={<Checkbox size="small" checked={roles.includes(r)} onChange={() => toggle(r)} />} label={t(`roles.${r}`)} />
              ))}
            </FormGroup>
          </Box>
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => invite.mutate()} disabled={!email || roles.length === 0 || invite.isPending}>
          {t('staff.invite')}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
