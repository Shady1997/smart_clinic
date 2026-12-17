import { useEffect, useMemo, useState } from 'react';
import { Alert, Box, Button, Card, CardContent, Checkbox, Chip, FormControlLabel, MenuItem, Stack, Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography } from '@mui/material';
import CampaignOutlined from '@mui/icons-material/CampaignOutlined';
import TvOutlined from '@mui/icons-material/TvOutlined';
import QRCode from 'qrcode';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { receptionApi, type QueueEntry } from './receptionApi';
import { announce, announcementText, unlockSound } from './announce';

/** Waiting room: who is checked in with their number, "call next" to a room, the TV screen and the door QR code. */
export function ReceptionPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const canCall = useCan('APPOINTMENT_UPDATE');
  const canReplace = useCan('CLINIC_SETTINGS_UPDATE');
  const queue = useQuery({ queryKey: ['queue', clinic?.id], queryFn: receptionApi.queue, enabled: !!clinic, refetchInterval: 10_000 });
  const display = useQuery({ queryKey: ['display', clinic?.id], queryFn: receptionApi.display, enabled: !!clinic });
  const [room, setRoom] = useState(() => localStorage.getItem('sc.room') ?? '');
  const [doctor, setDoctor] = useState('');
  const [qr, setQr] = useState<string>('');
  const [speak, setSpeak] = useState(() => { try { return localStorage.getItem('sc.announce') !== '0'; } catch { return true; } });
  useEffect(() => { try { localStorage.setItem('sc.room', room); } catch { /* private mode */ } }, [room]);
  useEffect(() => { try { localStorage.setItem('sc.announce', speak ? '1' : '0'); } catch { /* private mode */ } }, [speak]);
  // Speaks the call at this desk too (useful when there is no TV screen, or as well as it).
  const onCalled = (e: QueueEntry) => {
    refresh();
    if (speak) void announce(announcementText(t, { number: e.number, room: e.room, doctorName: e.doctorName, estimatedMinutes: 0 }), i18n.language);
  };
  const checkInUrl = display.data ? `${window.location.origin}${display.data.checkInPath}` : '';
  useEffect(() => { if (checkInUrl) void QRCode.toDataURL(checkInUrl, { width: 240, margin: 1 }).then(setQr); }, [checkInUrl]);
  const refresh = () => void qc.invalidateQueries({ queryKey: ['queue'] });
  const next = useMutation({ mutationFn: () => receptionApi.callNext(doctor || undefined, room || undefined), onSuccess: onCalled });
  const call = useMutation({ mutationFn: (id: string) => receptionApi.call(id, room || undefined), onSuccess: onCalled });
  const replace = useMutation({ mutationFn: receptionApi.replace, onSuccess: (d) => qc.setQueryData(['display', clinic?.id], d) });
  const doctors = useMemo(() => Array.from(new Map((queue.data ?? []).map((e) => [e.doctorId, e.doctorName])).entries()), [queue.data]);
  const waiting = (queue.data ?? []).filter((e) => !e.calledAt);
  const called = (queue.data ?? []).filter((e) => e.calledAt).sort((a, b) => (b.calledAt ?? '').localeCompare(a.calledAt ?? ''));
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 2 }}>{t('reception.title')}</Typography>
      <ErrorAlert error={queue.error ?? next.error ?? call.error ?? display.error ?? replace.error} />
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', lg: '2fr 1fr' } }}>
        <Stack spacing={2}>
          {canCall && (
            <Card><CardContent>
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5} sx={{ alignItems: { sm: 'center' } }}>
                <TextField size="small" label={t('reception.room')} value={room} onChange={(e) => setRoom(e.target.value)} sx={{ maxWidth: 160 }} />
                <TextField size="small" select label={t('reception.doctor')} value={doctor} onChange={(e) => setDoctor(e.target.value)} sx={{ minWidth: 200 }}>
                  <MenuItem value="">{t('reception.anyDoctor')}</MenuItem>
                  {doctors.map(([id, name]) => <MenuItem key={id} value={id}>{name}</MenuItem>)}
                </TextField>
                <Button variant="contained" size="large" startIcon={<CampaignOutlined />} disabled={waiting.length === 0} loading={next.isPending} onClick={() => { if (speak) unlockSound(); next.mutate(); }}>
                  {t('reception.callNext')}
                </Button>
                <FormControlLabel control={<Checkbox checked={speak} onChange={(e) => { setSpeak(e.target.checked); if (e.target.checked) unlockSound(); }} />} label={t('reception.announceHere')} />
              </Stack>
              {next.data && <Alert severity="success" sx={{ mt: 1.5 }}>{t('reception.called', { number: next.data.number, name: next.data.patientName })}</Alert>}
            </CardContent></Card>
          )}
          <Card>
            <Typography variant="h4" component="h2" sx={{ p: 2, pb: 0 }}>{t('reception.waiting', { count: waiting.length })}</Typography>
            <Box sx={{ overflowX: 'auto' }}>
              <Table size="small">
                <TableHead><TableRow><TableCell>#</TableCell><TableCell>{t('reception.patient')}</TableCell><TableCell>{t('reception.doctor')}</TableCell><TableCell>{t('reception.since')}</TableCell><TableCell>{t('reception.estimate')}</TableCell><TableCell /></TableRow></TableHead>
                <TableBody>
                  {waiting.length === 0 && <TableRow><TableCell colSpan={6}><Typography color="text.secondary">{t('reception.nobody')}</Typography></TableCell></TableRow>}
                  {waiting.map((e) => (
                    <TableRow key={e.appointmentId}>
                      <TableCell><Typography sx={{ fontWeight: 700, fontSize: 20 }}>{e.number}</Typography></TableCell>
                      <TableCell>{e.patientName}</TableCell><TableCell>{e.doctorName}</TableCell>
                      <TableCell>{formatDateTime(e.checkedInAt, i18n.language)}</TableCell>
                      <TableCell>{t('reception.minutes', { count: e.estimatedMinutes })}</TableCell>
                      <TableCell align="right">{canCall && <Button size="small" onClick={() => { if (speak) unlockSound(); call.mutate(e.appointmentId); }}>{t('reception.call')}</Button>}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </Box>
          </Card>
          {called.length > 0 && (
            <Card><CardContent>
              <Typography variant="h6" component="h2" sx={{ mb: 1 }}>{t('reception.calledToday')}</Typography>
              <Stack direction="row" sx={{ gap: 1, flexWrap: 'wrap' }}>
                {called.map((e) => <Chip key={e.appointmentId} label={`${e.number} · ${e.patientName ?? ''}${e.room ? ` · ${e.room}` : ''}`}
                  onClick={canCall ? () => { if (speak) unlockSound(); call.mutate(e.appointmentId); } : undefined} />)}
              </Stack>
              <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>{t('reception.recallHelp')}</Typography>
            </CardContent></Card>
          )}
        </Stack>
        <Stack spacing={2}>
          <Card><CardContent>
            <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('reception.tvTitle')}</Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>{t('reception.tvHelp')}</Typography>
            <Button variant="outlined" startIcon={<TvOutlined />} disabled={!display.data} onClick={() => window.open(display.data!.tvPath, '_blank')}>{t('reception.openTv')}</Button>
          </CardContent></Card>
          <Card><CardContent>
            <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('reception.qrTitle')}</Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>{t('reception.qrHelp')}</Typography>
            {qr && <Box component="img" src={qr} alt={t('reception.qrAlt')} sx={{ width: 200, height: 200, display: 'block', mb: 1, bgcolor: '#fff', p: 1, borderRadius: 1 }} />}
            <Stack direction="row" spacing={1}>
              <Button size="small" disabled={!qr} onClick={() => { const w = window.open(''); w?.document.write(`<img src="${qr}" style="width:12cm"><p style="font:20px sans-serif">${t('reception.qrPrintText')}</p>`); w?.print(); }}>{t('reception.printQr')}</Button>
              {canReplace && <Button size="small" color="warning" loading={replace.isPending} onClick={() => replace.mutate()}>{t('reception.replaceLink')}</Button>}
            </Stack>
          </CardContent></Card>
        </Stack>
      </Box>
    </>
  );
}
