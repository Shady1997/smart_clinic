import { useEffect, useRef } from 'react';
import { useParams } from 'react-router-dom';
import { Box, Typography } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { receptionApi } from './receptionApi';

/** Full-screen waiting-room board for a TV: numbers and doctors only (no names). Announces each new call. */
export function TvBoardPage() {
  const { token = '' } = useParams();
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['tv', token], queryFn: () => receptionApi.board(token), refetchInterval: 5000, retry: 1 });
  const last = useRef<string>('');
  const top = q.data?.nowServing[0];
  useEffect(() => {
    if (!top) return;
    const key = `${top.number}|${top.room ?? ''}`;
    if (last.current && last.current !== key && 'speechSynthesis' in window) {
      const u = new SpeechSynthesisUtterance(t('tv.announce', { number: top.number, room: top.room ?? '' }));
      u.lang = i18n.language === 'ar' ? 'ar-EG' : 'en-GB';
      window.speechSynthesis.speak(u);
    }
    last.current = key;
  }, [top, t, i18n.language]);
  return (
    <Box sx={{ minHeight: '100vh', bgcolor: '#0b2545', color: '#fff', p: { xs: 2, md: 5 }, display: 'flex', flexDirection: 'column' }}>
      {q.error && <ErrorAlert error={q.error} />}
      <Typography sx={{ fontSize: { xs: 28, md: 44 }, fontWeight: 700, mb: 3 }}>{q.data?.clinicName}</Typography>
      <Box sx={{ display: 'grid', gap: 4, gridTemplateColumns: { xs: '1fr', md: '3fr 2fr' }, flex: 1 }}>
        <Box>
          <Typography sx={{ fontSize: 28, opacity: 0.8 }}>{t('tv.nowServing')}</Typography>
          {(q.data?.nowServing ?? []).map((e, i) => (
            <Box key={`${e.number}-${i}`} sx={{ display: 'flex', alignItems: 'baseline', gap: 3, py: 2, borderBottom: '1px solid rgba(255,255,255,0.2)' }}>
              <Typography sx={{ fontSize: i === 0 ? 140 : 72, fontWeight: 800, lineHeight: 1, color: i === 0 ? '#ffd166' : '#fff' }}>{e.number}</Typography>
              <Box>
                {e.room && <Typography sx={{ fontSize: i === 0 ? 44 : 28, fontWeight: 700 }}>{e.room}</Typography>}
                <Typography sx={{ fontSize: i === 0 ? 28 : 20, opacity: 0.85 }}>{e.doctorName}</Typography>
              </Box>
            </Box>
          ))}
          {q.data && q.data.nowServing.length === 0 && <Typography sx={{ fontSize: 40, opacity: 0.6, mt: 4 }}>{t('tv.waitingToStart')}</Typography>}
        </Box>
        <Box sx={{ bgcolor: 'rgba(255,255,255,0.08)', borderRadius: 3, p: 3 }}>
          <Typography sx={{ fontSize: 28, opacity: 0.8, mb: 2 }}>{t('tv.next')}</Typography>
          {(q.data?.waiting ?? []).slice(0, 10).map((e) => (
            <Box key={e.number} sx={{ display: 'flex', justifyContent: 'space-between', py: 1, fontSize: 30 }}>
              <Typography sx={{ fontSize: 36, fontWeight: 700 }}>{e.number}</Typography>
              <Typography sx={{ fontSize: 22, opacity: 0.85, alignSelf: 'center' }}>{e.doctorName} · {t('tv.about', { count: e.estimatedMinutes })}</Typography>
            </Box>
          ))}
        </Box>
      </Box>
    </Box>
  );
}
