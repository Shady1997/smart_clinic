import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { Alert, Box, Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, Link, Stack, TextField, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { privacyApi } from './privacyApi';

/** Right of access and deletion (Egypt PDPL 151/2020, KSA PDPL). */
export function YourDataCard({ patient }: { patient: boolean }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState('');
  const requests = useQuery({ queryKey: ['data-requests'], queryFn: privacyApi.myRequests });
  const dl = useMutation({ mutationFn: privacyApi.downloadExport });
  const cancel = useMutation({ mutationFn: privacyApi.cancelDeletion, onSuccess: () => void qc.invalidateQueries({ queryKey: ['data-requests'] }) });
  const del = useMutation({ mutationFn: () => privacyApi.requestDeletion(reason), onSuccess: () => { setOpen(false); void qc.invalidateQueries({ queryKey: ['data-requests'] }); } });
  const pending = requests.data?.find((r) => r.status === 'PENDING');
  const last = requests.data?.[0];
  return (
    <Card>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('privacy.title')}</Typography>
        <Typography color="text.secondary" sx={{ mb: 2 }}>{t('privacy.intro')} <Link component={RouterLink} to="/privacy">{t('privacy.policyLink')}</Link></Typography>
        <ErrorAlert error={dl.error ?? del.error ?? cancel.error ?? requests.error} />
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5}>
          <Button variant="outlined" onClick={() => dl.mutate()} disabled={dl.isPending} loading={dl.isPending}>{t('privacy.download')}</Button>
          <Button color="error" onClick={() => setOpen(true)} disabled={!!pending}>{t('privacy.delete')}</Button>
        </Stack>
        {pending && (
          <Alert severity="info" sx={{ mt: 2 }}
            action={<Button color="inherit" size="small" onClick={() => cancel.mutate()} disabled={cancel.isPending} loading={cancel.isPending}>{t('privacy.cancelRequest')}</Button>}>
            {t('privacy.pending', { date: formatDate(pending.dueBy, i18n.language) })}
          </Alert>
        )}
        {!pending && cancel.isSuccess && <Alert severity="success" sx={{ mt: 2 }}>{t('privacy.cancelled')}</Alert>}
        {!pending && last?.status === 'REJECTED' && <Alert severity="warning" sx={{ mt: 2 }}>{t('privacy.rejected', { note: last.adminNote })}</Alert>}
      </CardContent>
      <Dialog open={open} onClose={() => setOpen(false)} maxWidth="sm" fullWidth>
        <DialogTitle>{t('privacy.deleteTitle')}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            <Typography>{patient ? t('privacy.deletePatient') : t('privacy.deleteStaff')}</Typography>
            <Box component="ul" sx={{ m: 0, pl: 2.5 }}>
              <li>{t('privacy.deleteWhat1')}</li>
              <li>{patient ? t('privacy.deleteWhat2Patient') : t('privacy.deleteWhat2Staff')}</li>
              <li>{t('privacy.deleteWhat3')}</li>
            </Box>
            <Alert severity="info">{t('privacy.downloadFirst')}</Alert>
            <TextField label={t('privacy.reason')} value={reason} onChange={(e) => setReason(e.target.value)} multiline minRows={2} />
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setOpen(false)}>{t('common.cancel')}</Button>
          <Button color="error" variant="contained" onClick={() => del.mutate()} disabled={del.isPending} loading={del.isPending}>{t('privacy.confirmDelete')}</Button>
        </DialogActions>
      </Dialog>
    </Card>
  );
}
