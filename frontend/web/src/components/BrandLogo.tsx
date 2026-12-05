import { useId } from 'react';
import { Box, Typography } from '@mui/material';
import { useTranslation } from 'react-i18next';

/** Heart-and-pulse mark (same drawing as the browser tab icon). */
export function BrandMark({ size = 32 }: { size?: number }) {
  // Unique per copy: a gradient defined inside a hidden copy (display: none) wouldn't paint the visible one.
  const id = `sc-mark-${useId().replace(/[^a-zA-Z0-9_-]/g, '')}`;
  return (
    <Box component="svg" viewBox="0 0 64 64" sx={{ width: size, height: size, flex: 'none' }} aria-hidden>
      <defs>
        <linearGradient id={id} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#4FB2FF" />
          <stop offset="1" stopColor="#1360D6" />
        </linearGradient>
      </defs>
      <path fill={`url(#${id})`} d="M32 58 C30 56.5 6 41 6 22.5 C6 13.4 12.8 7 21 7 c4.6 0 8.6 2.2 11 5.8 C34.4 9.2 38.4 7 43 7 c8.2 0 15 6.4 15 15.5 C58 41 34 56.5 32 58z" />
      <path fill="none" stroke="#fff" strokeWidth="4.2" strokeLinecap="round" strokeLinejoin="round" d="M9 30 h11 l4-8 l6 17 l5-13 l3 4 h17" />
    </Box>
  );
}

/** Mark + "Smart Clinic" (+ optional tagline). color: text color (inherit on dark bands). */
export function BrandLogo({ size = 32, tagline = false, color, badge = false }: { size?: number; tagline?: boolean; color?: string; badge?: boolean }) {
  const { t } = useTranslation();
  return (
    <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, minWidth: 0 }}>
      {badge ? (
        <Box sx={{ bgcolor: '#FFFFFF', borderRadius: '30%', p: `${size * 0.14}px`, display: 'flex', boxShadow: '0 2px 8px rgba(0,0,0,.15)' }}>
          <BrandMark size={size * 0.72} />
        </Box>
      ) : <BrandMark size={size} />}
      <Box sx={{ minWidth: 0 }}>
        <Typography component="span" noWrap sx={{ display: 'block', fontWeight: 700, fontSize: size * 0.56, lineHeight: 1.15, color: color ?? 'primary.main' }}>
          {t('app.name')}
        </Typography>
        {tagline && <Typography component="span" variant="body2" noWrap sx={{ display: 'block', color: color ?? 'text.secondary', opacity: color ? 0.85 : 1 }}>{t('app.tagline')}</Typography>}
      </Box>
    </Box>
  );
}
