import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Stack, TextField, Tooltip, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { Can } from '@/permissions/Can';
import { lt } from '@/modules/specialty/templatesApi';
import { followUpApi } from './followUpApi';

const DAY_OPTIONS = [1, 2, 3, 5, 7, 10, 14, 21, 30];
const DEFAULT_QUESTIONS = ['temperature', 'pain', 'tookMedicines', 'sideEffects'];

/** Follow-up section inside a visit: status of this visit's plan, or a button to start one. */
export function VisitFollowUp({ visitId, patientId, plan: visitPlan, clinicId }: { visitId: string; patientId: string; plan?: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const [open, setOpen] = useState(false);
  const q = useQuery({ queryKey: ['followup', 'patient', clinicId, patientId], queryFn: () => followUpApi.forPatient(patientId), enabled: !!clinicId });
  const plans = (q.data ?? []).filter((p) => p.visitId === visitId);
  const active = plans.find((p) => p.status === 'ACTIVE');
  return (
    <Stack spacing={1.5}>
      <ErrorAlert error={q.error} />
      {plans.map((p) => (
        <Box key={p.id} sx={{ display: 'flex', gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
          <Chip size="small" color={p.status === 'ACTIVE' ? 'success' : 'default'} label={t(`followup.status.${p.status}`)} />
          <Typography>{t('followup.checkInsSummary', { done: p.checkIns.filter((c) => c.status === 'ANSWERED').length, total: p.checkIns.length })}
            {' · '}{t('followup.until', { date: formatDate(p.endsAt, i18n.language) })}</Typography>
          {p.openEscalations > 0 && <Chip size="small" color="error" label={t('followup.needsAttention', { count: p.openEscalations })} />}
          <Button size="small" component={RouterLink} to={`/follow-ups?plan=${p.id}`}>{t('followup.open')}</Button>
        </Box>
      ))}
      {!active && (
        <Can perform="FOLLOWUP_MANAGE">
          <Box><Button variant="outlined" onClick={() => setOpen(true)}>{t('followup.start')}</Button></Box>
        </Can>
      )}
      {open && <StartDialog visitId={visitId} defaultInstructions={visitPlan} onClose={() => setOpen(false)} />}
    </Stack>
  );
}

function StartDialog({ visitId, defaultInstructions, onClose }: { visitId: string; defaultInstructions?: string; onClose: () => void }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const library = useQuery({ queryKey: ['followup-library'], queryFn: followUpApi.library });
  const [instructions, setInstructions] = useState(defaultInstructions ?? '');
  const [days, setDays] = useState<number[]>([1, 3, 7]);
  const [keys, setKeys] = useState<string[]>(DEFAULT_QUESTIONS);
  const m = useMutation({
    mutationFn: () => followUpApi.start(visitId, instructions, days, keys),
    onSuccess: () => { void qc.invalidateQueries({ queryKey: ['followup'] }); onClose(); },
  });
  const toggle = <T,>(list: T[], x: T) => (list.includes(x) ? list.filter((y) => y !== x) : [...list, x]);
  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t('followup.startTitle')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2.5} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error} />
          <TextField slotProps={{ htmlInput: { dir: 'auto', maxLength: 5000 } }} label={t('followup.instructions')} helperText={t('followup.instructionsHint')} value={instructions}
            onChange={(e) => setInstructions(e.target.value)} multiline minRows={5} />
          <Box>
            <Typography sx={{ fontWeight: 600, mb: 1 }}>{t('followup.checkInDays')}</Typography>
            <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap' }}>
              {DAY_OPTIONS.map((d) => (
                <Chip key={d} label={t('followup.dayN', { n: d })} color={days.includes(d) ? 'primary' : 'default'} variant={days.includes(d) ? 'filled' : 'outlined'}
                  onClick={() => setDays(toggle(days, d).sort((a, b) => a - b))} />
              ))}
            </Box>
          </Box>
          <Box>
            <Typography sx={{ fontWeight: 600, mb: 0.5 }}>{t('followup.questions')}</Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('followup.questionsHint')}</Typography>
            <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap' }}>
              {(library.data ?? []).filter((q) => q.key !== 'overall').map((q) => (
                <Tooltip key={q.key} title={q.redFlag ? t('followup.alertsWhen', { rule: t(`followup.signs.${q.redFlag}`) }) : ''}>
                  <Chip label={lt(q.field.label, i18n.language)} color={keys.includes(q.key) ? 'primary' : 'default'}
                    variant={keys.includes(q.key) ? 'filled' : 'outlined'} onClick={() => setKeys(toggle(keys, q.key))} />
                </Tooltip>
              ))}
            </Box>
          </Box>
          <Alert severity="info" variant="outlined">{t('followup.howItWorks')}</Alert>
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!instructions.trim() || days.length === 0 || m.isPending} loading={m.isPending} onClick={() => m.mutate()}>{t('followup.start')}</Button>
      </DialogActions>
    </Dialog>
  );
}
