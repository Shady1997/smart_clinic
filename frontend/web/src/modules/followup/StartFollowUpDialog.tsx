import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, List, ListItemButton, ListItemText, TextField, Typography,
} from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { patientApi } from '@/modules/patients/patientApi';
import { clinicalApi } from '@/modules/clinical/clinicalApi';
import type { PatientSummary } from '@/types/api';

/**
 * A follow-up plan belongs to a finished visit (its instructions and check-in days come from that visit).
 * This dialog finds the patient, then the visit, and opens the visit at its follow-up section.
 */
export function StartFollowUpDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [patient, setPatient] = useState<PatientSummary | null>(null);
  const patients = useQuery({ queryKey: ['followup-start', 'patients', query], queryFn: () => patientApi.search(query.trim(), 0), enabled: open && !patient });
  const visits = useQuery({ queryKey: ['followup-start', 'visits', patient?.id], queryFn: () => clinicalApi.visits(patient!.id), enabled: !!patient });
  const close = () => { setPatient(null); setQuery(''); onClose(); };
  return (
    <Dialog open={open} onClose={close} fullWidth maxWidth="sm">
      <DialogTitle>{patient ? t('followup.startFor', { name: patient.fullName }) : t('followup.startTitle')}</DialogTitle>
      <DialogContent>
        {!patient ? (
          <>
            <TextField autoFocus label={t('followup.searchPatient')} value={query} onChange={(e) => setQuery(e.target.value)} sx={{ mt: 1 }} />
            <ErrorAlert error={patients.error} />
            <List dense>
              {(patients.data?.items ?? []).map((p) => (
                <ListItemButton key={p.id} onClick={() => setPatient(p)}>
                  <ListItemText primary={p.fullName} secondary={[p.medicalRecordNumber, p.phone].filter(Boolean).join(' · ')} />
                </ListItemButton>
              ))}
            </List>
            {patients.isSuccess && patients.data.items.length === 0 && <Typography color="text.secondary">{t('followup.noPatients')}</Typography>}
          </>
        ) : (
          <>
            <Typography color="text.secondary" sx={{ mb: 1 }}>{t('followup.chooseVisit')}</Typography>
            <ErrorAlert error={visits.error} />
            <List dense>
              {(visits.data?.items ?? []).map((v) => {
                const done = v.status === 'FINALIZED';
                return (
                  <ListItemButton key={v.id} onClick={() => navigate(`/patients/${patient.id}/visits/${v.id}#followup`)}>
                    <ListItemText primary={`${formatDate(v.visitDate, i18n.language)} · ${t(`visits.type.${v.visitType}`)}`}
                      secondary={done ? v.primaryDiagnosis || v.chiefComplaint : t('followup.finishVisitFirst')} />
                    <Chip size="small" color={done ? 'success' : 'default'} label={t(`visits.statusValue.${v.status}`)} />
                  </ListItemButton>
                );
              })}
            </List>
            {visits.isSuccess && visits.data.items.length === 0 && (
              <Alert severity="info" action={<Button color="inherit" size="small" onClick={() => navigate(`/patients/${patient.id}`)}>{t('followup.openPatient')}</Button>}>
                {t('followup.noVisits')}
              </Alert>
            )}
          </>
        )}
      </DialogContent>
      <DialogActions>
        {patient && <Button onClick={() => setPatient(null)}>{t('common.back')}</Button>}
        <Box sx={{ flex: 1 }} />
        <Button onClick={close}>{t('common.close')}</Button>
      </DialogActions>
    </Dialog>
  );
}
