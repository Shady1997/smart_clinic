import { useState } from 'react';
import { Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Paper, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { privacyApi, type DataRequest } from './privacyApi';

export function AdminDataRequestsPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['admin', 'data-requests'], queryFn: privacyApi.pending });
  const [acting, setActing] = useState<{ r: DataRequest; complete: boolean } | null>(null);
  const [note, setNote] = useState('');
  const m = useMutation({
    mutationFn: () => (acting!.complete ? privacyApi.complete(acting!.r.id, note) : privacyApi.reject(acting!.r.id, note)),
    onSuccess: () => { setActing(null); setNote(''); void qc.invalidateQueries({ queryKey: ['admin', 'data-requests'] }); },
  });
  const overdue = (r: DataRequest) => new Date(r.dueBy).getTime() < Date.now();
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('admin.nav.data-requests')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('privacy.adminHelp')}</Typography>
      <ErrorAlert error={q.error} />
      <TableContainer component={Paper} variant="outlined">
        <Table size="small">
          <TableHead><TableRow><TableCell>{t('privacy.received')}</TableCell><TableCell>{t('privacy.due')}</TableCell>
            <TableCell>{t('privacy.accountType')}</TableCell><TableCell>{t('privacy.reason')}</TableCell><TableCell /></TableRow></TableHead>
          <TableBody>
            {q.isSuccess && q.data.length === 0 && <TableRow><TableCell colSpan={5} sx={{ color: 'text.secondary' }}>{t('privacy.noneOpen')}</TableCell></TableRow>}
            {(q.data ?? []).map((r) => (
              <TableRow key={r.id}>
                <TableCell>{formatDate(r.createdAt, i18n.language)}</TableCell>
                <TableCell>{formatDate(r.dueBy, i18n.language)} {overdue(r) && <Chip size="small" color="error" label={t('privacy.overdue')} />}</TableCell>
                <TableCell>{r.userType}</TableCell>
                <TableCell dir="auto">{r.reason ?? '—'}</TableCell>
                <TableCell align="right">
                  <Button size="small" color="error" onClick={() => setActing({ r, complete: true })}>{t('privacy.deleteAccount')}</Button>
                  <Button size="small" onClick={() => setActing({ r, complete: false })}>{t('privacy.rejectRequest')}</Button>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      <Dialog open={!!acting} onClose={() => setActing(null)} maxWidth="sm" fullWidth>
        <DialogTitle>{acting?.complete ? t('privacy.completeTitle') : t('privacy.rejectTitle')}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            <Typography color="text.secondary">{acting?.complete ? t('privacy.completeHelp') : t('privacy.rejectHelp')}</Typography>
            <ErrorAlert error={m.error} />
            <TextField label={t('privacy.note')} value={note} onChange={(e) => setNote(e.target.value)} multiline minRows={2} />
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setActing(null)}>{t('common.cancel')}</Button>
          <Button variant="contained" color={acting?.complete ? 'error' : 'primary'} disabled={note.trim().length < 5 || m.isPending} loading={m.isPending} onClick={() => m.mutate()}>{t('admin.confirm')}</Button>
        </DialogActions>
      </Dialog>
    </>
  );
}
