import { useState } from 'react';
import {
  Alert, AlertTitle, Button, Dialog, DialogActions, DialogContent, DialogTitle, List, ListItemButton, ListItemText,
  Stack, TextField, Typography,
} from '@mui/material';
import { useTranslation } from 'react-i18next';
import { ApiError } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import type { DuplicateCandidate, PatientView } from '@/types/api';
import { patientApi } from './patientApi';

const ALLOWED = /[^ABCDEFGHJKMNPQRSTUVWXYZ23456789]/g;
function formatCode(v: string) {
  const raw = v.toUpperCase().replace(ALLOWED, '').slice(0, 8);
  return raw.length > 4 ? `${raw.slice(0, 4)}-${raw.slice(4)}` : raw;
}

interface Props { open: boolean; onClose: () => void; onConnected: (p: PatientView) => void; onOpenExisting: (id: string) => void }

/** Reception enters the code a patient shows from their portal; the patient's own profile is copied in. */
export function ConnectPatientDialog({ open, onClose, onConnected, onOpenExisting }: Props) {
  const { t, i18n } = useTranslation();
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [duplicates, setDuplicates] = useState<DuplicateCandidate[] | null>(null);
  const [existingId, setExistingId] = useState<string | null>(null);

  const close = () => { setCode(''); setError(null); setDuplicates(null); setExistingId(null); onClose(); };

  const submit = async (confirm = false) => {
    setBusy(true);
    setError(null);
    try {
      const p = await patientApi.connect(code, confirm);
      setCode('');
      setDuplicates(null);
      onConnected(p);
    } catch (e) {
      if (e instanceof ApiError && e.code === 'POSSIBLE_DUPLICATE_PATIENT') setDuplicates(e.details as DuplicateCandidate[]);
      else if (e instanceof ApiError && e.code === 'PATIENT_ALREADY_LINKED') setExistingId((e.details as { patientId: string }).patientId);
      else setError(e);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog open={open} onClose={close} maxWidth="xs" fullWidth>
      <DialogTitle>{t('connect.title')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} component="form" id="connect-patient" onSubmit={(e) => { e.preventDefault(); void submit(); }}>
          <Typography color="text.secondary">{t('connect.body')}</Typography>
          <ErrorAlert error={error} />
          {existingId && (
            <Alert severity="info" action={<Button color="inherit" onClick={() => onOpenExisting(existingId)}>{t('patients.openRecord')}</Button>}>
              {t('patients.alreadyLinked')}
            </Alert>
          )}
          {duplicates && (
            <Alert severity="warning">
              <AlertTitle>{t('patients.duplicateTitle')}</AlertTitle>
              {t('connect.duplicateBody')}
              <List dense>
                {duplicates.map((d) => (
                  <ListItemButton key={d.id} onClick={() => onOpenExisting(d.id)}>
                    <ListItemText primary={d.fullName} secondary={`${d.medicalRecordNumber} · ${formatDate(d.dateOfBirth, i18n.language)}`} />
                  </ListItemButton>
                ))}
              </List>
              <Button size="small" variant="outlined" color="inherit" onClick={() => submit(true)}>{t('connect.connectAnyway')}</Button>
            </Alert>
          )}
          <TextField slotProps={{ htmlInput: { dir: 'ltr', autoComplete: 'off', autoCapitalize: 'characters', spellCheck: false,
              style: { letterSpacing: '0.25em', fontSize: '1.3rem', fontFamily: 'monospace' } } }}
            label={t('connect.code')} value={code} onChange={(e) => setCode(formatCode(e.target.value))} autoFocus
           
          />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={close}>{t('common.cancel')}</Button>
        <Button type="submit" form="connect-patient" variant="contained" disabled={code.length !== 9 || busy}>{t('connect.submit')}</Button>
      </DialogActions>
    </Dialog>
  );
}
