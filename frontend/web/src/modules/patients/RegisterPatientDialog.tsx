import { useState } from 'react';
import {
  Alert, AlertTitle, Box, Button, Checkbox, Dialog, FormControlLabel, DialogActions, DialogContent, DialogTitle, List, ListItemButton,
  ListItemText, MenuItem, Stack, TextField, useMediaQuery, useTheme,
} from '@mui/material';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useTranslation } from 'react-i18next';
import { ApiError } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import type { DuplicateCandidate, PatientView } from '@/types/api';
import { patientApi } from './patientApi';

const phone = z.string().regex(/^\+?[0-9\u0660-\u0669\u06F0-\u06F9 ]{7,16}$/).optional().or(z.literal(''));
const schema = z.object({
  fullName: z.string().trim().min(2).max(120),
  nationalId: z.string().max(32).optional(),
  phone,
  email: z.email().optional().or(z.literal('')),
  dateOfBirth: z.string().optional(),
  gender: z.enum(['MALE', 'FEMALE', 'UNSPECIFIED']).optional(),
  city: z.string().max(80).optional(),
  addressDetails: z.string().max(300).optional(),
  emergencyContactName: z.string().max(120).optional(),
  emergencyContactPhone: phone,
  whatsappOptIn: z.boolean().optional(),
});
type Form = z.infer<typeof schema>;

interface Props { open: boolean; onClose: () => void; onCreated: (p: PatientView) => void; onOpenExisting: (id: string) => void }

export function RegisterPatientDialog({ open, onClose, onCreated, onOpenExisting }: Props) {
  const { t, i18n } = useTranslation();
  const theme = useTheme();
  const fullScreen = useMediaQuery(theme.breakpoints.down('sm'));
  const [error, setError] = useState<unknown>(null);
  const [duplicates, setDuplicates] = useState<DuplicateCandidate[] | null>(null);
  const [existingId, setExistingId] = useState<string | null>(null);
  const { register, handleSubmit, formState, reset, getValues } = useForm<Form>({
    resolver: zodResolver(schema), defaultValues: { gender: 'UNSPECIFIED' },
  });

  const close = () => { reset(); setError(null); setDuplicates(null); setExistingId(null); onClose(); };

  const submit = async (f: Form, confirmNotDuplicate = false) => {
    setError(null);
    try {
      const p = await patientApi.create({ ...f, confirmNotDuplicate });
      reset();
      setDuplicates(null);
      onCreated(p);
    } catch (e) {
      if (e instanceof ApiError && e.code === 'POSSIBLE_DUPLICATE_PATIENT') return setDuplicates(e.details as DuplicateCandidate[]);
      if (e instanceof ApiError && e.code === 'PATIENT_ALREADY_LINKED') return setExistingId((e.details as { patientId: string }).patientId);
      setError(e);
    }
  };

  const err = formState.errors;
  return (
    <Dialog open={open} onClose={close} fullScreen={fullScreen} maxWidth="sm" fullWidth>
      <DialogTitle>{t('patients.register')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} component="form" id="register-patient" sx={{ pt: 1 }} noValidate
          onSubmit={handleSubmit((f) => submit(f))}>
          <ErrorAlert error={error} />
          {existingId && (
            <Alert severity="info" action={<Button color="inherit" onClick={() => onOpenExisting(existingId)}>{t('patients.openRecord')}</Button>}>
              {t('patients.alreadyLinked')}
            </Alert>
          )}
          {duplicates && (
            <Alert severity="warning">
              <AlertTitle>{t('patients.duplicateTitle')}</AlertTitle>
              {t('patients.duplicateBody')}
              <List dense>
                {duplicates.map((d) => (
                  <ListItemButton key={d.id} onClick={() => onOpenExisting(d.id)}>
                    <ListItemText primary={d.fullName} secondary={`${d.medicalRecordNumber} · ${formatDate(d.dateOfBirth, i18n.language)}`} />
                  </ListItemButton>
                ))}
              </List>
              <Button size="small" variant="outlined" color="inherit" onClick={() => submit(getValues(), true)}>
                {t('patients.registerAnyway')}
              </Button>
            </Alert>
          )}
          <TextField label={t('patients.fullName')} autoFocus error={!!err.fullName} {...register('fullName')} />
          <TextField slotProps={{ htmlInput: { dir: 'ltr', inputMode: 'numeric', autoComplete: 'off' } }} label={`${t('patients.nationalId')} (${t('common.optional')})`} helperText={t('patients.nationalIdHint')}
            {...register('nationalId')} />
          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2 }}>
            <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} label={t('patients.phone')} type="tel" error={!!err.phone}
              helperText={err.phone && t('auth.invalidPhone')} {...register('phone')} />
            <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} label={t('patients.email')} type="email" error={!!err.email} {...register('email')} />
            <TextField slotProps={{ inputLabel: { shrink: true } }} label={t('patients.dob')} type="date" {...register('dateOfBirth')} />
            <TextField select label={t('patients.gender')} defaultValue="UNSPECIFIED" {...register('gender')}>
              {(['UNSPECIFIED', 'FEMALE', 'MALE'] as const).map((g) => (
                <MenuItem key={g} value={g}>{t(`patients.genderValue.${g}`)}</MenuItem>
              ))}
            </TextField>
            <TextField label={t('patients.city')} {...register('city')} />
            <TextField label={t('patients.address')} {...register('addressDetails')} />
            <TextField label={t('patients.emergencyName')} {...register('emergencyContactName')} />
            <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} label={t('patients.emergencyPhone')} type="tel"
              error={!!err.emergencyContactPhone} {...register('emergencyContactPhone')} />
          </Box>
          <FormControlLabel control={<Checkbox {...register('whatsappOptIn')} />} label={t('patients.whatsappOptIn')} />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={close}>{t('common.cancel')}</Button>
        <Button type="submit" form="register-patient" variant="contained" disabled={formState.isSubmitting} loading={formState.isSubmitting}>
          {t('patients.register')}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
