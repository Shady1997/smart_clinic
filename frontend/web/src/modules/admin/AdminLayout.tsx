import { NavLink, Outlet, Navigate, Link as RouterLink } from 'react-router-dom';
import { AppBar, Box, Button, List, ListItemButton, ListItemText, Toolbar, Typography } from '@mui/material';
import { useTranslation } from 'react-i18next';
import { useAuth } from '@/modules/auth/AuthContext';
import { LanguageToggle } from '@/components/LanguageToggle';
import { ThemeModeToggle } from '@/theme/ThemeMode';

const ITEMS = ['overview', 'organizations', 'data-requests', 'support', 'features', 'ai-quality', 'jobs', 'drug-data', 'system', 'blocked-ips', 'integrity'] as const;

/** Platform administration. Separate chrome from clinic workspaces; never shows patient data. */
export function AdminLayout() {
  const { t } = useTranslation();
  const { user, logout } = useAuth();
  if (!user?.platformAdmin) return <Navigate to="/" replace />;
  return (
    <Box sx={{ minHeight: '100vh', bgcolor: 'background.default' }}>
      <AppBar position="static" elevation={0} sx={{ bgcolor: '#1f2a37' }}>
        <Toolbar sx={{ gap: 2 }}>
          <Typography sx={{ fontWeight: 700 }}>{t('admin.title')}</Typography>
          <Box sx={{ flex: 1 }} />
          <Button color="inherit" component={RouterLink} to="/">{t('admin.toApp')}</Button>
          <ThemeModeToggle />
          <LanguageToggle />
          <Button color="inherit" onClick={() => void logout()}>{t('admin.signOut')}</Button>
        </Toolbar>
      </AppBar>
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '220px 1fr' } }}>
        <List component="nav" sx={{ p: 1.5, position: { md: 'sticky' }, top: 64, alignSelf: 'start', maxHeight: { md: 'calc(100vh - 64px)' }, overflowY: 'auto', overscrollBehavior: 'contain' }}>
          {ITEMS.map((i) => (
            <ListItemButton key={i} component={NavLink} to={i === 'overview' ? '/admin' : `/admin/${i}`} end={i === 'overview'}
              sx={{ borderRadius: 1.5, '&.active': { bgcolor: 'action.selected', fontWeight: 600 } }}>
              <ListItemText primary={t(`admin.nav.${i}`)} />
            </ListItemButton>
          ))}
        </List>
        <Box sx={{ p: { xs: 2, md: 3 }, minWidth: 0 }}>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>{t('admin.noPhi')}</Typography>
          <Outlet />
        </Box>
      </Box>
    </Box>
  );
}
