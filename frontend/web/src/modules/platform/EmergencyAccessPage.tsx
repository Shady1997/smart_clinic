import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Stack, Switch,
  TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { platformApi, type BreakGlassGrant } from './platformApi';

/** True while the signed-in person has an open emergency access to this patient at this clinic. */
export function useEmergencyAccess(patientId: string): boolean {
  const { clinic } = useWorkspace();
  const q = useQuery({ queryKey: ['break-glass-mine', clinic?.id], queryFn: platformApi.myGlass, enabled: !!clinic, staleTime: 30_000 });
  return (q.data ?? []).some((g) => g.patientId === patientId && new Date(g.expiresAt) > new Date());
}

/** Break-glass: read a patient's record in an emergency, with a reason the administrators review. */
export function EmergencyAccessPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const [f, setF] = useState({ mrn: '', reason: '', minutes: 60 });
  const mine = useQuery({ queryKey: ['break-glass-mine', clinic?.id], queryFn: platformApi.myGlass, enabled: !!clinic });
  const open = useMutation({
    mutationFn: () => platformApi.openGlass({ medicalRecordNumber: f.mrn.trim(), reason: f.reason.trim(), minutes: f.minutes }),
    onSuccess: () => { setF({ mrn: '', reason: '', minutes: 60 }); void qc.invalidateQueries({ queryKey: ['break-glass-mine'] }); },
  });
  const close = useMutation({ mutationFn: platformApi.closeGlass, onSuccess: () => void qc.invalidateQueries({ queryKey: ['break-glass-mine'] }) });
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('breakGlass.title')}</Typography>
      <Alert severity="warning" sx={{ mb: 2 }}>{t('breakGlass.warning')}</Alert>
      <Card sx={{ mb: 2 }}>
        <CardContent>
          <Stack spacing={2} sx={{ maxWidth: 560 }}>
            <ErrorAlert error={open.error} />
            <TextField label={t('breakGlass.mrn')} value={f.mrn} onChange={(e) => setF({ ...f, mrn: e.target.value })} slotProps={{ htmlInput: { dir: 'ltr' } }} />
            <TextField label={t('breakGlass.reason')} helperText={t('breakGlass.reasonHelp')} value={f.reason} onChange={(e) => setF({ ...f, reason: e.target.value })} multiline minRows={2} />
            <TextField select label={t('breakGlass.duration')} value={f.minutes} onChange={(e) => setF({ ...f, minutes: Number(e.target.value) })}>
              {[15, 30, 60, 120, 240].map((m) => <MenuItem key={m} value={m}>{t('breakGlass.minutes', { n: m })}</MenuItem>)}
            </TextField>
            <Button variant="contained" color="error" disabled={!f.mrn.trim() || f.reason.trim().length < 15} loading={open.isPending} onClick={() => open.mutate()}>
              {t('breakGlass.open')}
            </Button>
          </Stack>
        </CardContent>
      </Card>
      <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('breakGlass.active')}</Typography>
      {(mine.data ?? []).length === 0 && <Typography color="text.secondary">{t('breakGlass.none')}</Typography>}
      <Stack spacing={1}>
        {(mine.data ?? []).map((g) => (
          <Card key={g.id}><CardContent sx={{ display: 'flex', gap: 1.5, alignItems: 'center', flexWrap: 'wrap' }}>
            <Box sx={{ flex: 1 }}>
              <Typography sx={{ fontWeight: 700 }}>{g.patientName}</Typography>
              <Typography variant="body2" color="text.secondary">{t('breakGlass.until', { time: formatDateTime(g.expiresAt, i18n.language) })}</Typography>
            </Box>
            <Button variant="contained" component={RouterLink} to={`/patients/${g.patientId}?tab=p360`}>{t('breakGlass.openRecord')}</Button>
            <Button onClick={() => close.mutate(g.id)}>{t('breakGlass.close')}</Button>
          </CardContent></Card>
        ))}
      </Stack>
      <BreakGlassReview />
    </>
  );
}

/** For administrators: every emergency access in the organization, to confirm it was appropriate. */
function BreakGlassReview() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canReview = useCan('AUDIT_VIEW');
  const [all, setAll] = useState(false);
  const [reviewing, setReviewing] = useState<BreakGlassGrant | null>(null);
  const q = useQuery({ queryKey: ['break-glass-review', all], queryFn: () => platformApi.glassReview(all), enabled: canReview });
  if (!canReview) return null;
  return (
    <Box sx={{ mt: 4 }}>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 1 }}>
        <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('breakGlass.reviewTitle')}</Typography>
        <FormControlLabel control={<Switch checked={all} onChange={(e) => setAll(e.target.checked)} />} label={t('breakGlass.showReviewed')} />
      </Stack>
      <ErrorAlert error={q.error} />
      {q.isSuccess && q.data.length === 0 && <Typography color="text.secondary">{t('breakGlass.nothingToReview')}</Typography>}
      <Stack spacing={1}>
        {(q.data ?? []).map((g) => (
          <Card key={g.id}><CardContent>
            <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ gap: 1, alignItems: { sm: 'center' } }}>
              <Box sx={{ flex: 1 }}>
                <Typography sx={{ fontWeight: 700 }}>{g.userName} → {g.patientName}</Typography>
                <Typography variant="body2">{g.reason}</Typography>
                <Typography variant="caption" color="text.secondary">
                  {formatDateTime(g.grantedAt, i18n.language)} · {t('breakGlass.requests', { n: g.requests })}
                  {g.reviewedAt && ` · ${g.reviewedByName}: ${g.appropriate ? t('breakGlass.ok') : t('breakGlass.notOk')}${g.reviewNote ? ` — ${g.reviewNote}` : ''}`}
                </Typography>
              </Box>
              {g.reviewedAt ? <Chip color={g.appropriate ? 'success' : 'error'} label={g.appropriate ? t('breakGlass.ok') : t('breakGlass.notOk')} />
                : <Button variant="outlined" onClick={() => setReviewing(g)}>{t('breakGlass.review')}</Button>}
            </Stack>
          </CardContent></Card>
        ))}
      </Stack>
      {reviewing && <ReviewDialog grant={reviewing} onClose={() => setReviewing(null)} onDone={() => { setReviewing(null); void qc.invalidateQueries({ queryKey: ['break-glass-review'] }); }} />}
    </Box>
  );
}

function ReviewDialog({ grant, onClose, onDone }: { grant: BreakGlassGrant; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation();
  const [note, setNote] = useState('');
  const m = useMutation({ mutationFn: (ok: boolean) => platformApi.reviewGlass(grant.id, ok, note || undefined), onSuccess: onDone });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{t('breakGlass.review')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error} />
          <Typography><b>{grant.userName}</b> → {grant.patientName}</Typography>
          <Typography variant="body2">{grant.reason}</Typography>
          <TextField label={t('breakGlass.note')} value={note} onChange={(e) => setNote(e.target.value)} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button color="error" onClick={() => m.mutate(false)} loading={m.isPending}>{t('breakGlass.notOk')}</Button>
        <Button variant="contained" onClick={() => m.mutate(true)} loading={m.isPending}>{t('breakGlass.ok')}</Button>
      </DialogActions>
    </Dialog>
  );
}
