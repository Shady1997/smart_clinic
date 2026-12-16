import { useState } from 'react';
import { useParams } from 'react-router-dom';
import { Alert, Box, Button, Card, CardContent, Stack, TextField, Typography } from '@mui/material';
import { useMutation } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { LanguageToggle } from '@/components/LanguageToggle';
import { receptionApi } from './receptionApi';

/** Opened from the QR code at the clinic door: the patient types their mobile number and gets a queue number. */
export function SelfCheckInPage() {
  const { token = '' } = useParams();
  const { t } = useTranslation();
  const [phone, setPhone] = useState('');
  const m = useMutation({ mutationFn: () => receptionApi.checkIn(token, phone) });
  return (
    <Box sx={{ maxWidth: 480, mx: 'auto', px: 2, py: 5 }}>
      <Box sx={{ display: 'flex', justifyContent: 'flex-end' }}><LanguageToggle color="primary" /></Box>
      <Card><CardContent>
        {m.data ? (
          <Stack spacing={2} sx={{ textAlign: 'center' }}>
            <Typography variant="h4" component="h1">{t('checkin.done')}</Typography>
            <Typography color="text.secondary">{t('checkin.yourNumber')}</Typography>
            <Typography sx={{ fontSize: 96, fontWeight: 800, color: 'primary.main', lineHeight: 1 }}>{m.data.number}</Typography>
            <Typography>{m.data.doctorName} · {m.data.time.slice(0, 5)}</Typography>
            <Alert severity="info">{m.data.ahead === 0 ? t('checkin.nextUp') : t('checkin.ahead', { count: m.data.ahead, minutes: m.data.estimatedMinutes })}</Alert>
            <Typography variant="body2" color="text.secondary">{t('checkin.watchScreen')}</Typography>
          </Stack>
        ) : (
          <Stack spacing={2} component="form" onSubmit={(e) => { e.preventDefault(); m.mutate(); }}>
            <Typography variant="h4" component="h1">{t('checkin.title')}</Typography>
            <Typography color="text.secondary">{t('checkin.intro')}</Typography>
            <TextField label={t('checkin.phone')} value={phone} onChange={(e) => setPhone(e.target.value)} type="tel" autoFocus slotProps={{ htmlInput: { dir: 'ltr', inputMode: 'tel' } }} />
            <ErrorAlert error={m.error} />
            <Button type="submit" variant="contained" size="large" disabled={phone.replace(/\D/g, '').length < 9} loading={m.isPending}>{t('checkin.submit')}</Button>
          </Stack>
        )}
      </CardContent></Card>
    </Box>
  );
}
