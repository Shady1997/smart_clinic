import { useState } from 'react';
import { Button, Card, CardContent, Collapse, Stack, TextField, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { formatMoney } from '@/modules/payments/money';
import { useCan } from '@/permissions/Can';
import { loyaltyApi } from './loyaltyApi';
import { PointsHistory } from './PointsHistory';

/** On the patient's page: points balance, history, and (for the cash desk) a manual correction. */
export function PatientPointsCard({ patientId }: { patientId: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canAdjust = useCan('CASH_MANAGE');
  const q = useQuery({ queryKey: ['patient-points', patientId], queryFn: () => loyaltyApi.patient(patientId), retry: false });
  const [open, setOpen] = useState(false);
  const [points, setPoints] = useState('');
  const [note, setNote] = useState('');
  const adjust = useMutation({
    mutationFn: () => loyaltyApi.adjust(patientId, Number(points), note.trim()),
    onSuccess: () => { setPoints(''); setNote(''); setOpen(false); void qc.invalidateQueries({ queryKey: ['patient-points', patientId] }); },
  });
  const s = q.data;
  if (!s || (!s.program.enabled && s.history.length === 0)) return null;
  return (
    <Card>
      <CardContent>
        <Stack direction="row" sx={{ justifyContent: 'space-between', alignItems: 'baseline', flexWrap: 'wrap', gap: 1 }}>
          <Typography variant="h4" component="h2">{t('loyalty.patientTitle')}</Typography>
          <Typography sx={{ fontWeight: 700, fontSize: '1.25rem' }}>
            {t('loyalty.balance', { points: s.points, value: formatMoney(s.valueMinor, s.currency ?? 'EGP', i18n.language) })}
          </Typography>
        </Stack>
        {s.expiringPoints > 0 && s.nextExpiry && (
          <Typography variant="body2" color="warning.main">{t('loyalty.expiringSoon', { points: s.expiringPoints, date: formatDate(s.nextExpiry, i18n.language) })}</Typography>
        )}
        <ErrorAlert error={adjust.error} />
        <PointsHistory items={s.history} />
        {canAdjust && <Button size="small" sx={{ mt: 1 }} onClick={() => setOpen((x) => !x)}>{t('loyalty.adjust')}</Button>}
        <Collapse in={open}>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} sx={{ mt: 1 }}>
            <TextField size="small" label={t('loyalty.adjustPoints')} value={points} onChange={(e) => setPoints(e.target.value)}
              helperText={t('loyalty.adjustHint')} slotProps={{ htmlInput: { inputMode: 'numeric', dir: 'ltr' } }} />
            <TextField size="small" label={t('loyalty.reason')} value={note} onChange={(e) => setNote(e.target.value)} sx={{ flex: 1 }} />
            <Button variant="outlined" disabled={!points || !Number.isInteger(Number(points)) || Number(points) === 0 || !note.trim() || adjust.isPending} loading={adjust.isPending}
              onClick={() => adjust.mutate()}>{t('common.save')}</Button>
          </Stack>
        </Collapse>
      </CardContent>
    </Card>
  );
}
