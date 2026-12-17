import { useEffect, useRef, useState } from 'react';
import { useParams } from 'react-router-dom';
import { Box, Button, Typography } from '@mui/material';
import VolumeUpOutlined from '@mui/icons-material/VolumeUpOutlined';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { receptionApi } from './receptionApi';
import { announce, announcementText, speechAvailable, unlockSound, voiceFor } from './announce';

/** Full-screen waiting-room board for a TV: numbers and doctors only (no names). Announces every call. */
export function TvBoardPage() {
  const { token = '' } = useParams();
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['tv', token], queryFn: () => receptionApi.board(token), refetchInterval: 4000, retry: 1 });
  const [soundOn, setSoundOn] = useState(false);
  const [noVoice, setNoVoice] = useState(false);
  // Calls already seen (number + time of the call). The first load only fills this, so opening the screen is silent.
  const seen = useRef<Set<string> | null>(null);

  useEffect(() => {
    const serving = q.data?.nowServing;
    if (!serving) return;
    const keys = serving.map((e) => `${e.number}|${e.calledAt ?? ''}`);
    if (seen.current === null) {
      seen.current = new Set(keys);
      return;
    }
    // Oldest first, so two calls a few seconds apart are announced in order.
    const fresh = serving.filter((e) => !seen.current!.has(`${e.number}|${e.calledAt ?? ''}`)).reverse();
    keys.forEach((k) => seen.current!.add(k));
    if (soundOn) fresh.forEach((e) => void announce(announcementText(t, e), i18n.language));
  }, [q.data, soundOn, t, i18n.language]);

  const enableSound = () => {
    unlockSound();
    setSoundOn(true);
    // Voices load asynchronously in some browsers.
    setTimeout(() => setNoVoice(speechAvailable() && !voiceFor(i18n.language)), 1000);
    void announce(t('tv.soundTest'), i18n.language, 1);
  };

  return (
    <Box sx={{ minHeight: '100vh', bgcolor: '#0b2545', color: '#fff', p: { xs: 2, md: 5 }, display: 'flex', flexDirection: 'column' }}>
      {q.error && <ErrorAlert error={q.error} />}
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 2, mb: 3 }}>
        <Typography sx={{ fontSize: { xs: 28, md: 44 }, fontWeight: 700, flex: 1 }}>{q.data?.clinicName}</Typography>
        {!soundOn && (
          <Button variant="contained" color="warning" size="large" startIcon={<VolumeUpOutlined />} onClick={enableSound} sx={{ fontSize: 20 }}>
            {t('tv.enableSound')}
          </Button>
        )}
      </Box>
      {soundOn && noVoice && <Typography sx={{ color: '#ffd166', mb: 2 }}>{t('tv.noVoice')}</Typography>}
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
              <Typography sx={{ fontSize: 22, opacity: 0.85, alignSelf: 'center' }}>
                {e.doctorName} · {e.estimatedMinutes <= 0 ? t('tv.now') : t('tv.about', { count: e.estimatedMinutes })}
              </Typography>
            </Box>
          ))}
        </Box>
      </Box>
    </Box>
  );
}
