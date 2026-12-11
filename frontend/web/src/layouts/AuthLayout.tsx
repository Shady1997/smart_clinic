import { Box, Typography } from '@mui/material';
import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { LanguageToggle } from '@/components/LanguageToggle';
import { ThemeModeToggle } from '@/theme/ThemeMode';
import { BrandLogo } from '@/components/BrandLogo';

/** Sign-in / sign-up frame: the Smart Clinic artwork beside the form (above it on phones). */
export function AuthLayout({ title, children }: { title: string; children: ReactNode }) {
  const { t } = useTranslation();
  return (
    <Box sx={{ minHeight: '100vh', display: 'grid', gridTemplateColumns: { xs: '1fr', md: 'minmax(0, 1.25fr) minmax(380px, 1fr)' }, bgcolor: 'background.default' }}>
      <Box
        sx={{
          display: { xs: 'none', md: 'flex' }, flexDirection: 'column', justifyContent: 'center', gap: 3, p: 5,
          background: (th) => th.palette.mode === 'dark'
            ? 'radial-gradient(circle at 25% 15%, #16305A 0%, #0E2144 45%, #0A1528 100%)'
            : 'radial-gradient(circle at 25% 15%, #FFFFFF 0%, #EAF3FF 45%, #CFE3FF 100%)',
        }}
      >
        <BrandLogo size={48} tagline />
        <Box component="img" src="/brand/smart-clinic-overview.webp" alt={t('welcome.imageAlt')}
          sx={{ width: '100%', borderRadius: 4, boxShadow: '0 18px 50px rgba(13, 75, 176, 0.16)' }} />
      </Box>
      <Box sx={{ display: 'flex', flexDirection: 'column', px: { xs: 3, sm: 6 }, py: 3, bgcolor: 'background.paper' }}>
        <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 1 }}>
          <Box sx={{ display: { md: 'none' } }}><BrandLogo size={34} /></Box>
          <Box sx={{ flex: 1 }} />
          <ThemeModeToggle color="primary" />
          <LanguageToggle color="primary" />
        </Box>
        <Box component="img" src="/brand/smart-clinic-overview-768.webp" alt={t('welcome.imageAlt')}
          sx={{ display: { xs: 'block', md: 'none' }, width: '100%', maxWidth: 560, mx: 'auto', mt: 2, borderRadius: 3, boxShadow: '0 10px 30px rgba(13, 75, 176, 0.14)' }} />
        <Box component="main" sx={{ my: 'auto', width: '100%', maxWidth: 440, py: 4, mx: { md: 'auto' } }}>
          <Typography variant="h2" component="h1" sx={{ mb: 3 }}>{title}</Typography>
          {children}
        </Box>
      </Box>
    </Box>
  );
}
