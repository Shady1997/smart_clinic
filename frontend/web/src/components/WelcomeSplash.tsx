import { useEffect, useState } from 'react';
import { Box, Button, Fade } from '@mui/material';
import { useTranslation } from 'react-i18next';
import { BrandLogo } from './BrandLogo';

const KEY = 'sc.welcomeShown';
/** Pages where a welcome screen would get in the way (public clinic pages, printing, payment returns). */
const SKIP = /^\/(c\/|pay\/|payments\/return|cash\/receipts\/|me\/prescriptions\/)|\/print$/;

function shouldShow() {
  try {
    if (SKIP.test(window.location.pathname)) return false;
    return sessionStorage.getItem(KEY) !== '1';
  } catch {
    return false;
  }
}

/** The Smart Clinic artwork, shown once each time the app is opened (per browser tab session). Click or wait to continue. */
export function WelcomeSplash() {
  const { t } = useTranslation();
  const [open, setOpen] = useState(shouldShow);
  useEffect(() => {
    if (!open) return;
    try { sessionStorage.setItem(KEY, '1'); } catch { /* private mode */ }
    const timer = window.setTimeout(() => setOpen(false), 3500);
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape' || e.key === 'Enter') setOpen(false); };
    window.addEventListener('keydown', onKey);
    return () => { window.clearTimeout(timer); window.removeEventListener('keydown', onKey); };
  }, [open]);
  return (
    <Fade in={open} timeout={{ enter: 0, exit: 450 }} unmountOnExit>
      <Box role="dialog" aria-label={t('welcome.label')} onClick={() => setOpen(false)}
        sx={{
          position: 'fixed', inset: 0, zIndex: 2000, cursor: 'pointer', display: 'flex', flexDirection: 'column',
          alignItems: 'center', justifyContent: 'center', gap: 2, p: { xs: 2, md: 4 },
          background: (th) => th.palette.mode === 'dark'
            ? 'radial-gradient(circle at 30% 20%, #16305A 0%, #0E2144 45%, #0A1528 100%)'
            : 'radial-gradient(circle at 30% 20%, #FFFFFF 0%, #EAF3FF 45%, #D6E8FF 100%)',
        }}>
        <BrandLogo size={44} tagline />
        <Box component="picture" sx={{ width: '100%', maxWidth: 1180, display: 'block' }}>
          <source media="(max-width: 700px)" srcSet="/brand/smart-clinic-overview-768.webp" />
          <Box component="img" src="/brand/smart-clinic-overview.webp" alt={t('welcome.imageAlt')}
            sx={{ width: '100%', maxHeight: '72vh', objectFit: 'contain', borderRadius: 4, boxShadow: '0 20px 60px rgba(13, 75, 176, 0.18)' }} />
        </Box>
        <Button variant="contained" size="large" onClick={(e) => { e.stopPropagation(); setOpen(false); }}>{t('welcome.start')}</Button>
      </Box>
    </Fade>
  );
}
