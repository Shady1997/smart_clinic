import { useState } from 'react';
import {
  Autocomplete, Box, Button, Dialog, DialogActions, DialogContent, DialogTitle, InputAdornment, MenuItem, Stack, TextField, ToggleButton,
  ToggleButtonGroup, Typography,
} from '@mui/material';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { currencyDigits, toMajor, toMinor } from '@/modules/payments/money';
import { patientApi } from '@/modules/patients/patientApi';
import type { CashEntry, CashMethod, CashType, PatientSummary } from '@/types/api';
import { EXPENSE_CATEGORIES, INCOME_CATEGORIES, METHODS, cashApi } from './cashApi';

export interface EntryPrefill {
  type?: CashType; amountMinor?: number; appointmentId?: string; patientName?: string; doctorName?: string; category?: string;
}

/** Receive a payment, record an expense or a refund. Linked to an appointment when opened from the appointments list. */
export function EntryDialog({ currency, prefill, onClose, onSaved }: {
  currency: string; prefill?: EntryPrefill; onClose: () => void; onSaved: (e: CashEntry) => void;
}) {
  const { t } = useTranslation();
  const [type, setType] = useState<CashType>(prefill?.type ?? 'INCOME');
  const [amount, setAmount] = useState(prefill?.amountMinor ? toMajor(prefill.amountMinor, currency) : '');
  const [method, setMethod] = useState<CashMethod>('CASH');
  const [category, setCategory] = useState(prefill?.category ?? (prefill?.appointmentId ? 'CONSULTATION' : ''));
  const [description, setDescription] = useState('');
  const [patient, setPatient] = useState<PatientSummary | null>(null);
  const [patientQuery, setPatientQuery] = useState('');
  const patients = useQuery({
    queryKey: ['cash-patient-search', patientQuery], queryFn: () => patientApi.search(patientQuery, 0),
    enabled: !prefill?.appointmentId && type !== 'EXPENSE' && patientQuery.trim().length >= 2,
  });
  const minor = toMinor(amount, currency);
  const amountBad = amount !== '' && (!Number.isFinite(minor) || minor <= 0);
  const categories = type === 'EXPENSE' ? EXPENSE_CATEGORIES : INCOME_CATEGORIES;
  const needsDescription = type === 'EXPENSE' && (category === 'OTHER' || category === '') && !description.trim();
  const save = useMutation({
    mutationFn: () => cashApi.record({
      type, amountMinor: minor, method, category: category || 'OTHER', description: description.trim() || undefined,
      appointmentId: prefill?.appointmentId, patientId: type === 'EXPENSE' ? undefined : patient?.id,
    }),
    onSuccess: onSaved,
  });
  const linked = !!prefill?.appointmentId;
  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t(`cash.dialog.${type}`)}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          {!linked && (
            <ToggleButtonGroup exclusive fullWidth size="small" value={type} onChange={(_, v: CashType | null) => { if (v) { setType(v); setCategory(''); } }}>
              <ToggleButton value="INCOME">{t('cash.type.INCOME')}</ToggleButton>
              <ToggleButton value="EXPENSE">{t('cash.type.EXPENSE')}</ToggleButton>
              <ToggleButton value="REFUND">{t('cash.type.REFUND')}</ToggleButton>
            </ToggleButtonGroup>
          )}
          {linked && (
            <Box sx={{ bgcolor: 'action.hover', borderRadius: 1, p: 1.5 }}>
              <Typography sx={{ fontWeight: 600 }}>{prefill?.patientName}</Typography>
              {prefill?.doctorName && <Typography variant="body2" color="text.secondary">{prefill.doctorName}</Typography>}
            </Box>
          )}
          <TextField label={t('cash.amount')} value={amount} onChange={(e) => setAmount(e.target.value)} autoFocus required error={amountBad}
            helperText={amountBad ? t('cash.amountBad') : undefined}
            slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr', step: 1 / 10 ** currencyDigits(currency) }, input: { endAdornment: <InputAdornment position="end">{currency}</InputAdornment> } }} />
          <TextField select label={t('cash.method')} value={method} onChange={(e) => setMethod(e.target.value as CashMethod)}>
            {METHODS.map((m) => <MenuItem key={m} value={m}>{t(`cash.methods.${m}`)}</MenuItem>)}
          </TextField>
          <TextField select label={t('cash.category')} value={category} onChange={(e) => setCategory(e.target.value)}>
            {categories.map((c) => <MenuItem key={c} value={c}>{t(`cash.categories.${c}`)}</MenuItem>)}
          </TextField>
          {!linked && type !== 'EXPENSE' && (
            <Autocomplete options={patients.data?.items ?? []} value={patient} onChange={(_, v) => setPatient(v)}
              onInputChange={(_, v) => setPatientQuery(v)} filterOptions={(x) => x} loading={patients.isFetching}
              getOptionLabel={(p) => `${p.fullName}${p.medicalRecordNumber ? ` · ${p.medicalRecordNumber}` : ''}`}
              isOptionEqualToValue={(a, b) => a.id === b.id} noOptionsText={t('cash.typeToSearch')}
              renderInput={(p) => <TextField {...p} label={`${t('cash.patient')} (${t('common.optional')})`} />} />
          )}
          <TextField label={type === 'EXPENSE' ? t('cash.descriptionExpense') : `${t('cash.description')} (${t('common.optional')})`}
            value={description} onChange={(e) => setDescription(e.target.value)} slotProps={{ htmlInput: { maxLength: 300 } }}
            required={type === 'EXPENSE' && (category === 'OTHER' || category === '')} />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => save.mutate()} disabled={!amount || amountBad || needsDescription || save.isPending}>
          {type === 'INCOME' ? t('cash.saveAndReceipt') : t('cash.save')}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
