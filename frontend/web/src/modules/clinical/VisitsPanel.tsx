import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Paper, Stack, Table, TableBody,
  TableCell, TableContainer, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { Can } from '@/permissions/Can';
import type { VisitType } from '@/types/api';
import { clinicalApi } from './clinicalApi';
import { lt, templatesApi } from '@/modules/specialty/templatesApi';

const TYPES: VisitType[] = ['NEW_PROBLEM', 'FOLLOW_UP', 'ROUTINE_CHECKUP', 'EMERGENCY', 'PROCEDURE'];

export function VisitsPanel({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const [starting, setStarting] = useState(false);
  const q = useQuery({ queryKey: ['visits', clinicId, patientId], queryFn: () => clinicalApi.visits(patientId), enabled: !!clinicId });
  const open = (id: string) => navigate(`/patients/${patientId}/visits/${id}`);
  const rows = q.data?.items ?? [];

  return (
    <Stack spacing={2}>
      <Can perform="MEDICAL_HISTORY_CREATE">
        <Box><Button variant="contained" onClick={() => setStarting(true)}>{t('visits.start')}</Button></Box>
      </Can>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      <TableContainer component={Paper} variant="outlined" sx={{ borderRadius: 2.5 }}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>{t('visits.date')}</TableCell>
              <TableCell>{t('visits.complaint')}</TableCell>
              <TableCell sx={{ display: { xs: 'none', md: 'table-cell' } }}>{t('visits.diagnosis')}</TableCell>
              <TableCell sx={{ display: { xs: 'none', sm: 'table-cell' } }}>{t('visits.doctor')}</TableCell>
              <TableCell>{t('visits.status')}</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {rows.map((v) => (
              <TableRow key={v.id} hover tabIndex={0} sx={{ cursor: 'pointer' }} onClick={() => open(v.id)}
                onKeyDown={(e) => { if (e.key === 'Enter') open(v.id); }}>
                <TableCell sx={{ whiteSpace: 'nowrap' }}>
                  {formatDateTime(v.visitDate, i18n.language)}
                  <Typography variant="body2" color="text.secondary">{t(`visits.type.${v.visitType}`)}</Typography>
                </TableCell>
                <TableCell>{v.chiefComplaint ?? '—'}</TableCell>
                <TableCell sx={{ display: { xs: 'none', md: 'table-cell' } }}>{v.primaryDiagnosis ?? '—'}</TableCell>
                <TableCell sx={{ display: { xs: 'none', sm: 'table-cell' } }}>{v.doctorName ?? '—'}</TableCell>
                <TableCell>
                  <Stack direction="row" spacing={0.5}>
                    <Chip size="small" variant={v.status === 'DRAFT' ? 'outlined' : 'filled'}
                      color={v.status === 'DRAFT' ? 'warning' : 'success'} label={t(`visits.statusValue.${v.status}`)} />
                    {v.amendmentCount > 0 && <Chip size="small" variant="outlined" label={t('visits.amendedCount', { count: v.amendmentCount })} />}
                  </Stack>
                </TableCell>
              </TableRow>
            ))}
            {q.isSuccess && rows.length === 0 && (
              <TableRow><TableCell colSpan={5} sx={{ py: 5, color: 'text.secondary' }}>{t('visits.none')}</TableCell></TableRow>
            )}
          </TableBody>
        </Table>
      </TableContainer>
      {starting && <StartVisitDialog patientId={patientId} onClose={() => setStarting(false)} onStarted={open} />}
    </Stack>
  );
}

function StartVisitDialog({ patientId, onClose, onStarted }: { patientId: string; onClose: () => void; onStarted: (id: string) => void }) {
  const { t, i18n } = useTranslation();
  const [type, setType] = useState<VisitType>('NEW_PROBLEM');
  const [complaint, setComplaint] = useState('');
  const [template, setTemplate] = useState('');
  const templates = useQuery({ queryKey: ['templates-available'], queryFn: templatesApi.available });
  const m = useMutation({ mutationFn: () => clinicalApi.startVisit(patientId, type, complaint || undefined, template || undefined), onSuccess: (v) => onStarted(v.id) });
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{t('visits.start')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error} />
          <TextField select label={t('visits.typeLabel')} value={type} onChange={(e) => setType(e.target.value as VisitType)}>
            {TYPES.map((x) => <MenuItem key={x} value={x}>{t(`visits.type.${x}`)}</MenuItem>)}
          </TextField>
          <TextField label={t('visits.complaint')} value={complaint} onChange={(e) => setComplaint(e.target.value)} autoFocus />
          <TextField slotProps={{ inputLabel: { shrink: true }, select: { displayEmpty: true } }} select label={t('templates.choose')} value={template} onChange={(e) => setTemplate(e.target.value)}
           >
            <MenuItem value="">{t('templates.clinicDefault')}</MenuItem>
            {(templates.data ?? []).map((x) => <MenuItem key={x.id} value={x.code}>{lt(x.name, i18n.language)}{x.custom ? ` · ${t('templates.custom')}` : ''}</MenuItem>)}
          </TextField>
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => m.mutate()} disabled={m.isPending} loading={m.isPending}>{t('visits.startShort')}</Button>
      </DialogActions>
    </Dialog>
  );
}
