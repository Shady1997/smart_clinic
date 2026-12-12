import { useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, FormControlLabel, IconButton, InputAdornment, MenuItem, Snackbar, Stack, Switch, TextField, Typography,
} from '@mui/material';
import ArrowBack from '@mui/icons-material/ArrowBack';
import DeleteOutline from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useAuth } from '@/modules/auth/AuthContext';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { useCan } from '@/permissions/Can';
import type { DoctorSchedule, Weekday } from '@/types/api';
import { appointmentsApi } from './appointmentsApi';
import { formatMoney, toMajor, toMinor } from '@/modules/payments/money';
import { onlinePrice } from './onlinePrice';
import { blockProblems } from './scheduleRules';

/** Saturday-first order, the common working week in much of MENA. */
const DAYS: Weekday[] = ['SATURDAY', 'SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'];

export function SchedulePage() {
  const { t, i18n } = useTranslation();
  const { user } = useAuth();
  const { clinic } = useWorkspace();
  const isManager = useCan('CLINIC_SETTINGS_UPDATE');
  const doctors = useQuery({ queryKey: ['doctors', clinic?.id], queryFn: () => appointmentsApi.doctors(clinic!.id), enabled: !!clinic });
  const [doctorId, setDoctorId] = useState('');
  useEffect(() => {
    if (doctorId || !doctors.data?.length) return;
    setDoctorId(doctors.data.find((d) => d.userId === user?.id)?.userId ?? doctors.data[0].userId);
  }, [doctors.data, doctorId, user?.id]);

  const q = useQuery({ queryKey: ['schedule', clinic?.id, doctorId], queryFn: () => appointmentsApi.schedule(clinic!.id, doctorId), enabled: !!clinic && !!doctorId });
  const [s, setS] = useState<DoctorSchedule | null>(null);
  const [toast, setToast] = useState(false);
  const currency = clinic?.currency ?? 'EGP';
  const [fee, setFee] = useState('');
  useEffect(() => {
    if (!q.data) return;
    setS({ ...q.data, weekly: q.data.weekly ?? [], timeOff: q.data.timeOff ?? [], refundCutoffHours: q.data.refundCutoffHours ?? 24, onlineDiscountPercent: q.data.onlineDiscountPercent ?? 0 });
    setFee(q.data.consultationFeeMinor ? toMajor(q.data.consultationFeeMinor, currency) : '');
  }, [q.data, currency]);
  const feeMinor = fee.trim() === '' ? 0 : toMinor(fee, currency);
  const discountInvalid = !!s && (!Number.isInteger(s.onlineDiscountPercent ?? 0) || (s.onlineDiscountPercent ?? 0) < 0 || (s.onlineDiscountPercent ?? 0) > 50);
  const save = useMutation({
    mutationFn: () => appointmentsApi.saveSchedule(clinic!.id, doctorId, { ...s!, consultationFeeMinor: feeMinor }),
    onSuccess: () => setToast(true),
  });
  const canEdit = isManager || doctorId === user?.id;
  const problems = s ? blockProblems(s.weekly) : new Map();

  const hhmm = (v: string) => v?.slice(0, 5);
  const setBlock = (i: number, patch: Partial<DoctorSchedule['weekly'][number]>) =>
    setS((x) => x && { ...x, weekly: x.weekly.map((b, j) => (j === i ? { ...b, ...patch } : b)) });

  return (
    <Box sx={{ maxWidth: 900 }}>
      <Button component={RouterLink} to="/appointments" startIcon={<ArrowBack sx={{ transform: i18n.dir() === 'rtl' ? 'scaleX(-1)' : undefined }} />} sx={{ mb: 2 }}>
        {t('appointments.title')}
      </Button>
      <Typography variant="h2" component="h1" sx={{ mb: 3 }}>{t('schedule.title')}</Typography>
      <ErrorAlert error={doctors.error ?? q.error ?? save.error} />
      {doctors.isSuccess && doctors.data.length === 0 && <Alert severity="info">{t('schedule.noDoctors')}</Alert>}
      {(doctors.data?.length ?? 0) > 1 && (
        <TextField select label={t('appointments.doctor')} value={doctorId} onChange={(e) => setDoctorId(e.target.value)} sx={{ maxWidth: 320, mb: 2 }}>
          {doctors.data!.map((d) => <MenuItem key={d.userId} value={d.userId}>{d.displayName}</MenuItem>)}
        </TextField>
      )}
      {!canEdit && s && <Alert severity="info" sx={{ mb: 2 }}>{t('schedule.readOnly')}</Alert>}
      {s && (
        <Stack spacing={2}>
          <Card>
            <CardContent>
              <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('schedule.weekly')}</Typography>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>{t('schedule.midnightHint')}</Typography>
              <Stack spacing={1.5}>
                {DAYS.map((day) => {
                  const blocks = s.weekly.map((b, i) => ({ b, i })).filter(({ b }) => b.day === day);
                  return (
                    <Box key={day} sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '140px 1fr' }, gap: 1, alignItems: 'start' }}>
                      <Typography sx={{ fontWeight: 600, pt: 1 }}>{t(`schedule.day.${day}`)}</Typography>
                      <Stack spacing={1}>
                        {blocks.length === 0 && <Typography color="text.secondary" sx={{ pt: 1 }}>{t('schedule.dayOff')}</Typography>}
                        {blocks.map(({ b, i }) => (
                          <Box key={i} sx={{ display: 'flex', flexWrap: 'wrap', gap: 1, alignItems: 'center' }}>
                            <TextField slotProps={{ htmlInput: { step: 300 } }} type="time" fullWidth={false} label={t('schedule.from')} value={hhmm(b.start)} disabled={!canEdit}
                              error={problems.has(i)} onChange={(e) => setBlock(i, { start: e.target.value })} sx={{ width: 140 }} />
                            <TextField slotProps={{ htmlInput: { step: 300 } }} type="time" fullWidth={false} label={t('schedule.to')} value={hhmm(b.end)} disabled={!canEdit}
                              error={problems.has(i)} onChange={(e) => setBlock(i, { end: e.target.value })} sx={{ width: 140 }} />
                            {canEdit && (
                              <IconButton aria-label={t('visits.remove')} onClick={() => setS({ ...s, weekly: s.weekly.filter((_, j) => j !== i) })}>
                                <DeleteOutline />
                              </IconButton>
                            )}
                            {problems.has(i) && <Typography variant="body2" color="error" sx={{ flexBasis: '100%' }}>{t(`schedule.problem.${problems.get(i)}`)}</Typography>}
                          </Box>
                        ))}
                        {canEdit && (
                          <Box>
                            <Button size="small" onClick={() => setS({ ...s, weekly: [...s.weekly, { day, start: blocks.length ? '17:00' : '09:00', end: blocks.length ? '21:00' : '13:00' }] })}>
                              {t('schedule.addHours')}
                            </Button>
                          </Box>
                        )}
                      </Stack>
                    </Box>
                  );
                })}
              </Stack>
            </CardContent>
          </Card>

          <Card>
            <CardContent>
              <Typography variant="h4" component="h2" sx={{ mb: 2 }}>{t('schedule.booking')}</Typography>
              <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr 1fr' } }}>
                <TextField select label={t('schedule.slotLength')} value={s.slotMinutes} disabled={!canEdit}
                  onChange={(e) => setS({ ...s, slotMinutes: Number(e.target.value) })}>
                  {[10, 15, 20, 30, 45, 60].map((m) => <MenuItem key={m} value={m}>{t('schedule.minutes', { n: m })}</MenuItem>)}
                </TextField>
                <TextField slotProps={{ htmlInput: { min: 1, max: 365 } }} type="number" label={t('schedule.window')} value={s.bookingWindowDays} disabled={!canEdit}
                  onChange={(e) => setS({ ...s, bookingWindowDays: Number(e.target.value) })} />
                <TextField slotProps={{ htmlInput: { min: 0, max: 10080, step: 15 } }} type="number" label={t('schedule.notice')} value={s.minNoticeMinutes} disabled={!canEdit}
                  onChange={(e) => setS({ ...s, minNoticeMinutes: Number(e.target.value) })} />
              </Box>
              <FormControlLabel sx={{ mt: 1 }} label={t('schedule.allowPatients')} disabled={!canEdit}
                control={<Switch checked={s.allowPatientBooking} onChange={(e) => setS({ ...s, allowPatientBooking: e.target.checked })} />} />
              <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, mt: 2 }}>
                <TextField slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' } }} label={t('schedule.fee', { currency })} value={fee} disabled={!canEdit} error={!Number.isFinite(feeMinor)}
                  onChange={(e) => setFee(e.target.value)} helperText={t('schedule.feeHint')} />
                <TextField slotProps={{ htmlInput: { min: 0, max: 720 } }} type="number" label={t('schedule.refundCutoff')} value={s.refundCutoffHours} disabled={!canEdit || !s.requirePrepayment}
                  onChange={(e) => setS({ ...s, refundCutoffHours: Number(e.target.value) })} />
              </Box>
              <FormControlLabel label={t('schedule.requirePrepayment')} disabled={!canEdit || !(feeMinor > 0)}
                control={<Switch checked={s.requirePrepayment && feeMinor > 0} onChange={(e) => setS({ ...s, requirePrepayment: e.target.checked })} />} />
              <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, mt: 2, alignItems: 'start' }}>
                <TextField type="number" label={t('schedule.onlineDiscount')} value={s.onlineDiscountPercent ?? 0}
                  disabled={!canEdit || !(feeMinor > 0)} error={discountInvalid}
                  slotProps={{ htmlInput: { min: 0, max: 50, step: 1, dir: 'ltr' }, input: { endAdornment: <InputAdornment position="end">%</InputAdornment> } }}
                  helperText={discountInvalid ? t('schedule.onlineDiscountRange') : t('schedule.onlineDiscountHint')}
                  onChange={(e) => setS({ ...s, onlineDiscountPercent: e.target.value === '' ? 0 : Math.round(Number(e.target.value)) })} />
                {feeMinor > 0 && (s.onlineDiscountPercent ?? 0) > 0 && !discountInvalid && (
                  <Alert severity="success" icon={false}>
                    {t('schedule.onlinePricePreview', {
                      price: formatMoney(onlinePrice(feeMinor, s.onlineDiscountPercent), currency, i18n.language),
                      fee: formatMoney(feeMinor, currency, i18n.language),
                    })}
                  </Alert>
                )}
              </Box>
            </CardContent>
          </Card>

          <Card>
            <CardContent>
              <Typography variant="h4" component="h2" sx={{ mb: 2 }}>{t('schedule.timeOff')}</Typography>
              <Stack spacing={1}>
                {s.timeOff.length === 0 && <Typography color="text.secondary">{t('schedule.noTimeOff')}</Typography>}
                {s.timeOff.map((o, i) => (
                  <Box key={i} sx={{ display: 'flex', gap: 1, flexWrap: 'wrap', alignItems: 'center' }}>
                    <TextField slotProps={{ inputLabel: { shrink: true } }} type="date" fullWidth={false} sx={{ width: 180 }} label={t('schedule.from')} value={o.from} disabled={!canEdit}
                      onChange={(e) => setS({ ...s, timeOff: s.timeOff.map((x, j) => (j === i ? { ...x, from: e.target.value } : x)) })} />
                    <TextField slotProps={{ inputLabel: { shrink: true } }} type="date" fullWidth={false} sx={{ width: 180 }} label={t('schedule.to')} value={o.to} disabled={!canEdit}
                      onChange={(e) => setS({ ...s, timeOff: s.timeOff.map((x, j) => (j === i ? { ...x, to: e.target.value } : x)) })} />
                    <TextField fullWidth={false} label={t('schedule.reason')} value={o.reason ?? ''} disabled={!canEdit} sx={{ flex: 1, minWidth: 160 }}
                      onChange={(e) => setS({ ...s, timeOff: s.timeOff.map((x, j) => (j === i ? { ...x, reason: e.target.value } : x)) })} />
                    {canEdit && <IconButton aria-label={t('visits.remove')} onClick={() => setS({ ...s, timeOff: s.timeOff.filter((_, j) => j !== i) })}><DeleteOutline /></IconButton>}
                  </Box>
                ))}
                {canEdit && (
                  <Box>
                    <Button size="small" onClick={() => {
                      const today = new Date().toISOString().slice(0, 10);
                      setS({ ...s, timeOff: [...s.timeOff, { from: today, to: today, reason: '' }] });
                    }}>{t('schedule.addTimeOff')}</Button>
                  </Box>
                )}
              </Stack>
            </CardContent>
          </Card>

          {canEdit && <Box><Button variant="contained" onClick={() => save.mutate()} disabled={save.isPending || !Number.isFinite(feeMinor) || problems.size > 0 || discountInvalid} loading={save.isPending}>{t('common.save')}</Button></Box>}
          <Typography variant="body2" color="text.secondary">{t('schedule.zoneNote', { zone: clinic?.timezone })}</Typography>
        </Stack>
      )}
      <Snackbar open={toast} autoHideDuration={3000} onClose={() => setToast(false)} message={t('schedule.saved')} />
    </Box>
  );
}
