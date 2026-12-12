import { useState } from 'react';
import {
  Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack,
  TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { Can } from '@/permissions/Can';
import type { ConsentMethod, ConsentType } from '@/types/api';
import { patientApi } from './patientApi';

const STAFF_TYPES: ConsentType[] = ['COMMUNICATIONS', 'AI_PROCESSING', 'EXTERNAL_AI_PROCESSING', 'CROSS_CLINIC_SHARING'];
const STAFF_METHODS: ConsentMethod[] = ['IN_CLINIC_WRITTEN', 'IN_CLINIC_VERBAL'];

/** Consent history for this clinic (SC-048). Records are never deleted; withdrawals are recorded. */
export function ConsentsCard({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const key = ['consents', clinicId, patientId];
  const q = useQuery({ queryKey: key, queryFn: () => patientApi.consents(patientId), enabled: !!clinicId });
  const [open, setOpen] = useState(false);
  const [type, setType] = useState<ConsentType>('COMMUNICATIONS');
  const [method, setMethod] = useState<ConsentMethod>('IN_CLINIC_WRITTEN');

  const record = useMutation({
    mutationFn: () => patientApi.recordConsent(patientId, type, method, i18n.language),
    onSuccess: () => { setOpen(false); void qc.invalidateQueries({ queryKey: key }); },
  });
  const withdraw = useMutation({
    mutationFn: (consentId: string) => patientApi.withdrawConsent(patientId, consentId, 'IN_CLINIC_VERBAL'),
    onSuccess: () => qc.invalidateQueries({ queryKey: key }),
  });

  const rows = q.data ?? [];
  return (
    <Card>
      <CardContent>
        <Box sx={{ display: 'flex', alignItems: 'center', mb: 1 }}>
          <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('consent.title')}</Typography>
          <Can perform="PATIENT_UPDATE"><Button size="small" onClick={() => setOpen(true)}>{t('consent.record')}</Button></Can>
        </Box>
        <ErrorAlert error={q.error ?? withdraw.error} />
        {q.isSuccess && rows.length === 0 && <Typography color="text.secondary">{t('consent.none')}</Typography>}
        <Stack divider={<Box sx={{ borderTop: 1, borderColor: 'divider' }} />}>
          {rows.map((c) => (
            <Box key={c.id} sx={{ display: 'flex', gap: 2, alignItems: 'center', py: 1.25, flexWrap: 'wrap' }}>
              <Box sx={{ flex: 1, minWidth: 200 }}>
                <Typography sx={{ fontWeight: 500 }}>{t(`consent.type.${c.type}`)}</Typography>
                <Typography variant="body2" color="text.secondary">
                  {t(`consent.method.${c.method}`)} · {formatDate(c.grantedAt, i18n.language)}
                  {c.withdrawnAt && <> · {t('consent.withdrawnOn', { date: formatDate(c.withdrawnAt, i18n.language) })}</>}
                </Typography>
              </Box>
              <Chip size="small" variant="outlined" color={c.status === 'GRANTED' ? 'success' : 'default'}
                label={t(`consent.status.${c.status}`)} />
              {c.status === 'GRANTED' && c.type !== 'CLINIC_CONNECTION' && (
                <Can perform="PATIENT_UPDATE">
                  <Button size="small" color="error" onClick={() => withdraw.mutate(c.id)} disabled={withdraw.isPending} loading={withdraw.isPending}>
                    {t('consent.withdraw')}
                  </Button>
                </Can>
              )}
            </Box>
          ))}
        </Stack>
      </CardContent>

      <Dialog open={open} onClose={() => setOpen(false)} maxWidth="xs" fullWidth>
        <DialogTitle>{t('consent.record')}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            <Typography variant="body2" color="text.secondary">{t('consent.recordHint')}</Typography>
            <ErrorAlert error={record.error} />
            <TextField select label={t('consent.what')} value={type} onChange={(e) => setType(e.target.value as ConsentType)}>
              {STAFF_TYPES.map((x) => <MenuItem key={x} value={x}>{t(`consent.type.${x}`)}</MenuItem>)}
            </TextField>
            <TextField select label={t('consent.how')} value={method} onChange={(e) => setMethod(e.target.value as ConsentMethod)}>
              {STAFF_METHODS.map((x) => <MenuItem key={x} value={x}>{t(`consent.method.${x}`)}</MenuItem>)}
            </TextField>
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setOpen(false)}>{t('common.cancel')}</Button>
          <Button variant="contained" onClick={() => record.mutate()} disabled={record.isPending} loading={record.isPending}>{t('consent.save')}</Button>
        </DialogActions>
      </Dialog>
    </Card>
  );
}
