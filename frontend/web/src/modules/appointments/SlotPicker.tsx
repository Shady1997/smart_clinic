import { Box, Chip, IconButton, Stack, TextField, Typography } from '@mui/material';
import ChevronLeft from '@mui/icons-material/ChevronLeft';
import ChevronRight from '@mui/icons-material/ChevronRight';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import type { Slot } from '@/types/api';
import { addDays, dateIn, timeIn } from './appointmentsApi';

interface Props {
  queryKey: unknown[]; load: (from: string, to: string) => Promise<Slot[]>; zone: string;
  date: string; onDate: (d: string) => void; value?: string; onChange: (start: string) => void; minDate?: string;
}

/** One day at a time; slot times are shown in the clinic's time zone. */
export function SlotPicker({ queryKey, load, zone, date, onDate, value, onChange, minDate }: Props) {
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: [...queryKey, date], queryFn: () => load(date, date) });
  const flip = i18n.dir() === 'rtl' ? { transform: 'scaleX(-1)' } : undefined;
  return (
    <Stack spacing={1.5}>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
        <IconButton aria-label={t('appointments.prevDay')} onClick={() => onDate(addDays(date, -1))} disabled={!!minDate && date <= minDate}>
          <ChevronLeft sx={flip} />
        </IconButton>
        <TextField slotProps={{ htmlInput: { min: minDate } }} type="date" fullWidth={false} value={date} onChange={(e) => e.target.value && onDate(e.target.value)} sx={{ maxWidth: 200 }} />
        <IconButton aria-label={t('appointments.nextDay')} onClick={() => onDate(addDays(date, 1))}><ChevronRight sx={flip} /></IconButton>
        <Typography color="text.secondary">{dateIn(`${date}T12:00:00Z`, 'UTC', i18n.language)}</Typography>
      </Box>
      <ErrorAlert error={q.error} />
      {q.isSuccess && q.data.length === 0 && <Typography color="text.secondary">{t('appointments.noSlots')}</Typography>}
      <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 1 }} role="radiogroup" aria-label={t('appointments.time')}>
        {(q.data ?? []).map((s) => (
          <Chip key={s.start} role="radio" aria-checked={value === s.start} clickable
            color={value === s.start ? 'primary' : 'default'} variant={value === s.start ? 'filled' : 'outlined'}
            label={<bdi>{timeIn(s.start, zone, i18n.language)}</bdi>} onClick={() => onChange(s.start)} />
        ))}
      </Box>
    </Stack>
  );
}
