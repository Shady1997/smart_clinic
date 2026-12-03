import { Box, Typography } from '@mui/material';
import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { LanguageToggle } from '@/components/LanguageToggle';
import { tokens } from '@/theme/tokens';

/** Narrow, start-aligned form column beside a quiet brand band. No marketing chrome. */
export function AuthLayout({ title, children }: { title: string; children: ReactNode }) {
  const { t } = useTranslation();
  return (
    <Box sx={{ minHeight: '100vh', display: 'grid', gridTemplateColumns: { xs: '1fr', md: 'minmax(280px, 34%) 1fr' } }}>
      <Box
        sx={{
          display: { xs: 'none', md: 'flex' },
          flexDirection: 'column',
          justifyContent: 'space-between',
          bgcolor: tokens.color.contextBand,
          color: tokens.color.contextInk,
          p: 5,
        }}
      >
        <Typography component="p" sx={{ fontWeight: 700, fontSize: '1.2rem' }}>{t('app.name')}</Typography>
        <Box aria-hidden sx={{ display: 'grid', gap: 1.5, opacity: 0.85 }}>
          {/* A quiet motif: the organization → clinic → patient hierarchy the product is built on. */}
          {[100, 72, 48].map((w, i) => (
            <Box key={w} sx={{ height: 10, width: `${w}%`, borderRadius: 5, bgcolor: i === 0 ? '#2C7C76' : i === 1 ? '#3E9C94' : '#7FC7BE' }} />
          ))}
        </Box>
      </Box>
      <Box sx={{ display: 'flex', flexDirection: 'column', px: { xs: 3, sm: 6 }, py: 3 }}>
        <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <Typography sx={{ display: { md: 'none' }, fontWeight: 700 }}>{t('app.name')}</Typography>
          <Box sx={{ flex: 1 }} />
          <LanguageToggle color="primary" />
        </Box>
        <Box component="main" sx={{ my: 'auto', width: '100%', maxWidth: 440, py: 4 }}>
          <Typography variant="h2" component="h1" sx={{ mb: 3 }}>{title}</Typography>
          {children}
        </Box>
      </Box>
    </Box>
  );
}
