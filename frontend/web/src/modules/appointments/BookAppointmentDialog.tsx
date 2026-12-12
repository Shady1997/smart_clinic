import { useEffect, useState } from 'react';
import {
  Autocomplete, Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField,
} from '@mui/material';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { patientApi } from '@/modules/patients/patientApi';
import type { Appointment, PatientSummary } from '@/types/api';
import { appointmentsApi, todayIn } from './appointmentsApi';
import { SlotPicker } from './SlotPicker';

interface Props {
  onClose: () => void; onBooked: (a: Appointment) => void;
  patient?: { id: string; name: string }; doctorId?: string; initialDate?: string;
  /** When set, reschedules this appointment instead of booking a new one. */
  reschedule?: Appointment;
}

export function BookAppointmentDialog({ onClose, onBooked, patient, doctorId, initialDate, reschedule }: Props) {
  const { t } = useTranslation();
  const { clinic } = useWorkspace();
  const zone = clinic?.timezone ?? 'UTC';
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<PatientSummary | null>(null);
  const [doctor, setDoctor] = useState(reschedule?.doctorId ?? doctorId ?? '');
  const [date, setDate] = useState(initialDate ?? todayIn(zone));
  const [slot, setSlot] = useState<string | undefined>();
  const [reason, setReason] = useState('');

  const doctors = useQuery({ queryKey: ['doctors', clinic?.id], queryFn: () => appointmentsApi.doctors(clinic!.id), enabled: !!clinic });
  const scheduled = (doctors.data ?? []).filter((d) => d.hasSchedule);
  useEffect(() => { if (!doctor && scheduled.length === 1) setDoctor(scheduled[0].userId); }, [doctor, scheduled]);
  useEffect(() => setSlot(undefined), [doctor, date]);

  const search = useQuery({
    queryKey: ['patient-picker', clinic?.id, query], queryFn: () => patientApi.search(query, 0),
    enabled: !patient && !reschedule && query.trim().length >= 2,
  });

  const patientId = reschedule?.patientId ?? patient?.id ?? selected?.id;
  const m = useMutation({
    mutationFn: () => reschedule ? appointmentsApi.reschedule(reschedule.id, slot!) : appointmentsApi.book(patientId!, doctor, slot!, reason),
    onSuccess: onBooked,
  });

  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{reschedule ? t('appointments.reschedule') : t('appointments.book')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error ?? doctors.error} />
          {reschedule || patient ? (
            <TextField label={t('appointments.patient')} value={reschedule?.patientName ?? patient?.name ?? ''} disabled />
          ) : (
            <Autocomplete
              options={search.data?.items ?? []} value={selected} onChange={(_, v) => setSelected(v)}
              inputValue={query} onInputChange={(_, v) => setQuery(v)} filterOptions={(x) => x}
              getOptionLabel={(o) => `${o.fullName} · ${o.medicalRecordNumber}`} isOptionEqualToValue={(a, b) => a.id === b.id}
              loading={search.isFetching} noOptionsText={query.length < 2 ? t('appointments.typeToSearch') : t('patients.noResults', { q: query })}
              renderInput={(p) => <TextField {...p} label={t('appointments.patient')} autoFocus />}
            />
          )}
          <TextField select label={t('appointments.doctor')} value={doctor} onChange={(e) => setDoctor(e.target.value)} disabled={!!reschedule}
            helperText={doctors.isSuccess && scheduled.length === 0 ? t('appointments.noSchedules') : undefined}>
            {scheduled.map((d) => <MenuItem key={d.userId} value={d.userId}>{d.displayName}</MenuItem>)}
          </TextField>
          {doctor && clinic && (
            <SlotPicker queryKey={['availability', clinic.id, doctor]} zone={zone} date={date} onDate={setDate} value={slot} onChange={setSlot}
              minDate={todayIn(zone)} load={(f, to) => appointmentsApi.availability(clinic.id, doctor, f, to)} />
          )}
          {!reschedule && <TextField label={t('appointments.reason')} value={reason} onChange={(e) => setReason(e.target.value)} />}
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => m.mutate()} disabled={!patientId || !doctor || !slot || m.isPending} loading={m.isPending}>
          {reschedule ? t('appointments.confirmReschedule') : t('appointments.confirmBook')}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
