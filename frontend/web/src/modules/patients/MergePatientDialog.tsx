import { useState } from 'react';
import { Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, List, ListItem, ListItemText, Stack, TextField, Typography } from '@mui/material';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { PatientPicker } from '@/components/PatientPicker';
import type { PatientSummary } from '@/types/api';
import { patientApi } from './patientApi';

/** Join a duplicate into this record: preview what moves, give a reason, confirm. */
export function MergePatientDialog({ keep, onClose, onMerged }: { keep: { id: string; name: string }; onClose: () => void; onMerged: () => void }) {
  const { t } = useTranslation();
  const [dup, setDup] = useState<PatientSummary | null>(null);
  const [reason, setReason] = useState('');
  const preview = useQuery({ queryKey: ['merge-preview', keep.id, dup?.id], queryFn: () => patientApi.mergePreview(keep.id, dup!.id), enabled: !!dup });
  const merge = useMutation({ mutationFn: () => patientApi.merge(keep.id, dup!.id, reason), onSuccess: onMerged });
  const total = Object.values(preview.data?.counts ?? {}).reduce((a, b) => a + b, 0);
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{t('merge.title', { name: keep.name })}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <Typography color="text.secondary">{t('merge.intro')}</Typography>
          <ErrorAlert error={preview.error ?? merge.error} />
          <PatientPicker value={dup} onChange={setDup} exclude={keep.id} label={t('merge.duplicate')} />
          {preview.data && (
            <>
              {preview.data.warnings.map((w) => <Alert key={w} severity="warning">{t(`merge.warning.${w}`)}</Alert>)}
              <Typography>{t('merge.willMove', { count: total, from: preview.data.mergeName, to: preview.data.keepName })}</Typography>
              <List dense>
                {Object.entries(preview.data.counts).map(([k, v]) => <ListItem key={k}><ListItemText primary={`${t(`merge.collection.${k}`, { defaultValue: k })}: ${v}`} /></ListItem>)}
              </List>
              <TextField label={t('merge.reason')} value={reason} onChange={(e) => setReason(e.target.value)} />
              <Alert severity="info">{t('merge.safe')}</Alert>
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button color="warning" variant="contained" disabled={!dup || !reason.trim() || !preview.data} loading={merge.isPending} onClick={() => merge.mutate()}>{t('merge.confirm')}</Button>
      </DialogActions>
    </Dialog>
  );
}
