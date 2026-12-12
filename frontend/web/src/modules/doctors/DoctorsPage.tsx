import { useState } from 'react';
import {
  Alert, Avatar, Box, Button, Card, CardContent, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel,
  FormGroup, FormLabel, MenuItem, Snackbar, Stack, TextField, Typography,
} from '@mui/material';
import PersonAddAlt1Outlined from '@mui/icons-material/PersonAddAlt1Outlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { api } from '@/services/api';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import type { OrgDoctor, OrgDoctors } from '@/types/api';
import { POSITIONS } from './positions';

/**
 * The organization's doctors in one place: add a doctor to one or more clinics with a position (Consultant,
 * Specialist…), change positions. Patients see each doctor's position and choose the doctor when booking.
 */
export function DoctorsPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { organization, workspaces } = useWorkspace();
  const orgId = organization?.id;
  const clinics = workspaces.find((w) => w.organization.id === orgId)?.clinics.map((c) => c.clinic) ?? [];
  const q = useQuery({ queryKey: ['org-doctors', orgId], queryFn: () => api<OrgDoctors>({ url: `/organizations/${orgId}/doctors` }), enabled: !!orgId });
  const [adding, setAdding] = useState(false);
  const [toast, setToast] = useState<string | null>(null);
  const position = useMutation({
    mutationFn: (v: { userId: string; position: string }) =>
      api({ method: 'PUT', url: `/organizations/${orgId}/doctors/${v.userId}/position`, data: { position: v.position || null } }),
    onSuccess: () => { void qc.invalidateQueries({ queryKey: ['org-doctors'] }); setToast(t('doctors.positionSaved')); },
  });

  return (
    <Box>
      <Box sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap', mb: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('doctors.title', { org: organization?.name ?? '' })}</Typography>
        <Button variant="contained" startIcon={<PersonAddAlt1Outlined />} onClick={() => setAdding(true)}>{t('doctors.add')}</Button>
      </Box>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('doctors.intro')}</Typography>
      <ErrorAlert error={q.error ?? position.error} onRetry={q.error ? () => q.refetch() : undefined} />

      <Stack spacing={1.5}>
        {q.data?.doctors.map((d) => <DoctorRow key={d.userId} d={d} busy={position.isPending}
          onPosition={(p) => position.mutate({ userId: d.userId, position: p })} />)}
      </Stack>

      {!!q.data?.invited.length && (
        <Card sx={{ mt: 3 }}>
          <CardContent>
            <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('doctors.invited')}</Typography>
            {q.data.invited.map((i) => (
              <Typography key={i.invitationId} variant="body2" sx={{ py: 0.5 }}>
                <bdi dir="ltr">{i.email}</bdi> · {i.clinicName} {i.position && <>· {t(`positions.${i.position}`)}</>} · {t('staff.expires', { date: formatDate(i.expiresAt, i18n.language) })}
              </Typography>
            ))}
          </CardContent>
        </Card>
      )}

      {adding && orgId && (
        <AddDoctorDialog orgId={orgId} clinics={clinics} onClose={() => setAdding(false)}
          onAdded={(email) => { setAdding(false); setToast(t('staff.invited', { email })); void qc.invalidateQueries({ queryKey: ['org-doctors'] }); }} />
      )}
      <Snackbar open={!!toast} autoHideDuration={4000} onClose={() => setToast(null)} message={toast} />
    </Box>
  );
}

function DoctorRow({ d, busy, onPosition }: { d: OrgDoctor; busy: boolean; onPosition: (p: string) => void }) {
  const { t } = useTranslation();
  return (
    <Card>
      <CardContent sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap' }}>
        <Avatar src={d.photoUrl} sx={{ width: 52, height: 52 }}>{(d.name ?? '?').charAt(0)}</Avatar>
        <Box sx={{ flex: 1, minWidth: 200 }}>
          <Typography sx={{ fontWeight: 600 }}>{d.name ?? d.email}</Typography>
          <Typography variant="body2" color="text.secondary">
            {[d.specialtyCode && t(`specialties.${d.specialtyCode}`, { defaultValue: d.specialtyCode }), d.email].filter(Boolean).join(' · ')}
          </Typography>
          <Stack direction="row" sx={{ gap: 0.75, flexWrap: 'wrap', mt: 0.75 }}>
            {d.clinics.map((c) => (
              <Chip key={c.membershipId} size="small" variant="outlined" label={c.clinicName}
                color={c.status === 'ACTIVE' ? 'default' : 'warning'} />
            ))}
          </Stack>
        </Box>
        <TextField select size="small" label={t('doctors.position')} value={d.position ?? ''} disabled={busy} sx={{ minWidth: 200 }}
          onChange={(e) => onPosition(e.target.value)}>
          <MenuItem value=""><em>{t('doctors.noPosition')}</em></MenuItem>
          {POSITIONS.map((p) => <MenuItem key={p} value={p}>{t(`positions.${p}`)}</MenuItem>)}
        </TextField>
      </CardContent>
    </Card>
  );
}

function AddDoctorDialog({ orgId, clinics, onClose, onAdded }: {
  orgId: string; clinics: { id: string; name: string }[]; onClose: () => void; onAdded: (email: string) => void;
}) {
  const { t } = useTranslation();
  const [email, setEmail] = useState('');
  const [position, setPosition] = useState('SPECIALIST');
  const [chosen, setChosen] = useState<string[]>(clinics.length === 1 ? [clinics[0].id] : []);
  const add = useMutation({
    mutationFn: () => api({ method: 'POST', url: `/organizations/${orgId}/doctors`, data: { email: email.trim(), clinicIds: chosen, position } }),
    onSuccess: () => onAdded(email.trim()),
  });
  const emailOk = /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email.trim());
  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t('doctors.add')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={add.error} />
          <TextField label={t('auth.email')} type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoFocus required
            helperText={t('doctors.emailHint')} slotProps={{ htmlInput: { dir: 'ltr' } }} />
          <TextField select label={t('doctors.position')} value={position} onChange={(e) => setPosition(e.target.value)}>
            {POSITIONS.map((p) => <MenuItem key={p} value={p}>{t(`positions.${p}`)}</MenuItem>)}
          </TextField>
          <Box>
            <FormLabel>{t('doctors.clinics')}</FormLabel>
            <FormGroup>
              {clinics.map((c) => (
                <FormControlLabel key={c.id} label={c.name} control={
                  <Checkbox checked={chosen.includes(c.id)} onChange={(e) => setChosen((x) => e.target.checked ? [...x, c.id] : x.filter((y) => y !== c.id))} />} />
              ))}
            </FormGroup>
          </Box>
          <Alert severity="info">{t('doctors.howItWorks')}</Alert>
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!emailOk || chosen.length === 0 || add.isPending} loading={add.isPending} onClick={() => add.mutate()}>{t('doctors.send')}</Button>
      </DialogActions>
    </Dialog>
  );
}
