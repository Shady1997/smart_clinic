import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { chartingApi, type ReferralInput, type ReferralLetter, type Urgency } from '@/modules/charting/chartingApi';

const URGENCY_COLOR: Record<Urgency, 'default' | 'warning' | 'error'> = { ROUTINE: 'default', SOON: 'warning', URGENT: 'error' };

export function ReferralsPanel({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canWrite = useCan('MEDICAL_HISTORY_CREATE');
  const q = useQuery({ queryKey: ['referrals', clinicId, patientId], queryFn: () => chartingApi.referrals(patientId), enabled: !!clinicId });
  const [editing, setEditing] = useState<ReferralLetter | 'new' | null>(null);
  return (
    <Stack spacing={2}>
      <Stack direction="row" sx={{ alignItems: 'center' }}>
        <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('referrals.title')}</Typography>
        {canWrite && <Button variant="contained" startIcon={<Add />} onClick={() => setEditing('new')}>{t('referrals.new')}</Button>}
      </Stack>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      {q.isSuccess && q.data.length === 0 && <Typography color="text.secondary">{t('referrals.none')}</Typography>}
      {(q.data ?? []).map((r) => (
        <Card key={r.id} sx={{ opacity: r.status === 'CANCELLED' ? 0.6 : 1 }}>
          <CardContent sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap' }}>
            <Box sx={{ flex: 1, minWidth: 220 }}>
              <Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
                <Typography sx={{ fontWeight: 700 }}>{[r.toSpecialty, r.toName, r.toFacility].filter(Boolean).join(' · ')}</Typography>
                <Chip size="small" color={URGENCY_COLOR[r.urgency ?? 'ROUTINE']} label={t(`referrals.urgency.${r.urgency ?? 'ROUTINE'}`)} />
                <Chip size="small" variant="outlined" label={t(`referrals.status.${r.status ?? 'DRAFT'}`)} />
              </Stack>
              <Typography variant="body2" color="text.secondary">
                {r.number && <><bdi dir="ltr">{r.number}</bdi> · </>}{formatDate(r.issuedAt ?? r.createdAt, i18n.language)}{r.doctorName && ` · ${r.doctorName}`}
              </Typography>
              {r.reason && <Typography variant="body2" sx={{ mt: 0.5 }}>{r.reason}</Typography>}
            </Box>
            {r.status === 'DRAFT' && canWrite && <Button onClick={() => setEditing(r)}>{t('common.edit')}</Button>}
            {r.status === 'ISSUED' && <Button component={RouterLink} to={`/referrals/${r.id}/print`} target="_blank">{t('referrals.print')}</Button>}
          </CardContent>
        </Card>
      ))}
      {editing && <ReferralEditor patientId={patientId} letter={editing === 'new' ? undefined : editing} onClose={() => setEditing(null)}
        onChanged={() => void qc.invalidateQueries({ queryKey: ['referrals'] })} />}
    </Stack>
  );
}

const FIELDS: (keyof ReferralInput)[] = ['reason', 'question', 'history', 'findings', 'diagnoses', 'medications', 'allergies', 'investigations'];

function ReferralEditor({ patientId, letter, onClose, onChanged }: { patientId: string; letter?: ReferralLetter; onClose: () => void; onChanged: () => void }) {
  const { t } = useTranslation();
  const canIssue = useCan('VISIT_FINALIZE');
  const prefill = useQuery({ queryKey: ['referral-prefill', patientId], queryFn: () => chartingApi.prefill(patientId), enabled: !letter });
  const base = letter ?? prefill.data;
  const [f, setF] = useState<ReferralInput | null>(null);
  const form: ReferralInput = f ?? {
    visitId: base?.visitId, urgency: base?.urgency ?? 'ROUTINE', toSpecialty: base?.toSpecialty ?? '', toName: base?.toName ?? '', toFacility: base?.toFacility ?? '',
    toContact: base?.toContact ?? '', reason: base?.reason ?? '', question: base?.question ?? '', history: base?.history ?? '', findings: base?.findings ?? '',
    diagnoses: base?.diagnoses ?? '', medications: base?.medications ?? '', allergies: base?.allergies ?? '', investigations: base?.investigations ?? '',
  };
  const set = (k: keyof ReferralInput) => (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...form, [k]: e.target.value });
  const save = useMutation({
    mutationFn: () => (letter?.id ? chartingApi.updateReferral(letter.id, form) : chartingApi.createReferral(patientId, form)),
    onSuccess: () => { onChanged(); onClose(); },
  });
  const issue = useMutation({
    mutationFn: async () => {
      const saved = letter?.id ? await chartingApi.updateReferral(letter.id, form) : await chartingApi.createReferral(patientId, form);
      return chartingApi.issueReferral(saved.id!);
    },
    onSuccess: (r) => { onChanged(); onClose(); window.open(`/referrals/${r.id}/print`, '_blank'); },
  });
  const cancel = useMutation({ mutationFn: () => chartingApi.cancelReferral(letter!.id!), onSuccess: () => { onChanged(); onClose(); } });
  const ready = !!(form.toSpecialty || form.toName || form.toFacility);
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{letter ? t('referrals.edit') : t('referrals.new')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={prefill.error ?? save.error ?? issue.error ?? cancel.error} />
          {!letter && <Typography variant="body2" color="text.secondary">{t('referrals.prefilled')}</Typography>}
          <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' } }}>
            <TextField label={t('referrals.toSpecialty')} value={form.toSpecialty} onChange={set('toSpecialty')} />
            <TextField label={t('referrals.toName')} value={form.toName} onChange={set('toName')} />
            <TextField label={t('referrals.toFacility')} value={form.toFacility} onChange={set('toFacility')} />
            <TextField label={t('referrals.toContact')} value={form.toContact} onChange={set('toContact')} />
            <TextField select label={t('referrals.urgencyLabel')} value={form.urgency} onChange={set('urgency')}>
              {(['ROUTINE', 'SOON', 'URGENT'] as const).map((u) => <MenuItem key={u} value={u}>{t(`referrals.urgency.${u}`)}</MenuItem>)}
            </TextField>
          </Box>
          {FIELDS.map((k) => (
            <TextField key={k} label={t(`referrals.field.${k}`)} value={form[k] ?? ''} onChange={set(k)} multiline minRows={k === 'reason' || k === 'question' ? 2 : 1} />
          ))}
        </Stack>
      </DialogContent>
      <DialogActions sx={{ flexWrap: 'wrap', gap: 1 }}>
        {letter?.id && <Button color="error" onClick={() => cancel.mutate()} loading={cancel.isPending} sx={{ me: 'auto' }}>{t('referrals.cancel')}</Button>}
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="outlined" disabled={!ready} loading={save.isPending} onClick={() => save.mutate()}>{t('referrals.saveDraft')}</Button>
        {canIssue && <Button variant="contained" disabled={!ready || !form.reason?.trim()} loading={issue.isPending} onClick={() => issue.mutate()}>{t('referrals.issue')}</Button>}
      </DialogActions>
    </Dialog>
  );
}
