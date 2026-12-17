import type { JSX } from 'react';
import { useState } from 'react';
import { Link as RouterLink, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  Box, Button, Divider, Drawer, IconButton, List, ListItemButton, ListItemIcon, ListItemText,
  ListSubheader, Menu, MenuItem, Typography, useMediaQuery, useTheme,
} from '@mui/material';
import MenuIcon from '@mui/icons-material/Menu';
import TodayOutlined from '@mui/icons-material/TodayOutlined';
import EventAvailableOutlined from '@mui/icons-material/EventAvailableOutlined';
import PaymentsOutlined from '@mui/icons-material/PaymentsOutlined';
import ForumOutlined from '@mui/icons-material/ForumOutlined';
import DynamicFormOutlined from '@mui/icons-material/DynamicFormOutlined';
import MonitorHeartOutlined from '@mui/icons-material/MonitorHeartOutlined';
import CreditCardOutlined from '@mui/icons-material/CreditCardOutlined';
import { SubscriptionBanner } from '@/modules/billing/SubscriptionBanner';
import PeopleAltOutlined from '@mui/icons-material/PeopleAltOutlined';
import BadgeOutlined from '@mui/icons-material/BadgeOutlined';
import HistoryOutlined from '@mui/icons-material/HistoryOutlined';
import SettingsOutlined from '@mui/icons-material/SettingsOutlined';
import StoreOutlined from '@mui/icons-material/StoreOutlined';
import ShieldOutlined from '@mui/icons-material/ShieldOutlined';
import PointOfSaleOutlined from '@mui/icons-material/PointOfSaleOutlined';
import InsightsOutlined from '@mui/icons-material/InsightsOutlined';
import AccountBoxOutlined from '@mui/icons-material/AccountBoxOutlined';
import WebOutlined from '@mui/icons-material/WebOutlined';
import MedicalServicesOutlined from '@mui/icons-material/MedicalServicesOutlined';
import ScienceOutlined from '@mui/icons-material/ScienceOutlined';
import Inventory2Outlined from '@mui/icons-material/Inventory2Outlined';
import HealthAndSafetyOutlined from '@mui/icons-material/HealthAndSafetyOutlined';
import LoyaltyOutlined from '@mui/icons-material/LoyaltyOutlined';
import RecordVoiceOverOutlined from '@mui/icons-material/RecordVoiceOverOutlined';
import ReceiptLongOutlined from '@mui/icons-material/ReceiptLongOutlined';
import SellOutlined from '@mui/icons-material/SellOutlined';
import HowToRegOutlined from '@mui/icons-material/HowToRegOutlined';
import AssignmentOutlined from '@mui/icons-material/AssignmentOutlined';
import UploadFileOutlined from '@mui/icons-material/UploadFileOutlined';
import RequestQuoteOutlined from '@mui/icons-material/RequestQuoteOutlined';
import PsychologyOutlined from '@mui/icons-material/PsychologyOutlined';
import VaccinesOutlined from '@mui/icons-material/VaccinesOutlined';
import AutoGraphOutlined from '@mui/icons-material/AutoGraphOutlined';
import MenuBookOutlined from '@mui/icons-material/MenuBookOutlined';
import EmergencyOutlined from '@mui/icons-material/EmergencyOutlined';
import HubOutlined from '@mui/icons-material/HubOutlined';
import KeyOutlined from '@mui/icons-material/KeyOutlined';
import SupportAgentOutlined from '@mui/icons-material/SupportAgentOutlined';
import { useFeature } from '@/modules/platform/platformApi';
import TaskAltOutlined from '@mui/icons-material/TaskAltOutlined';
import AutoModeOutlined from '@mui/icons-material/AutoModeOutlined';
import StarOutlineOutlined from '@mui/icons-material/StarOutlineOutlined';
import LanguageOutlined from '@mui/icons-material/LanguageOutlined';
import { Alert } from '@mui/material';
import { ApiError } from '@/services/api';
import { NotificationBell } from '@/modules/notifications/NotificationBell';
import UnfoldMore from '@mui/icons-material/UnfoldMore';
import Check from '@mui/icons-material/Check';
import { useTranslation } from 'react-i18next';
import { useAuth } from '@/modules/auth/AuthContext';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { LanguageToggle } from '@/components/LanguageToggle';
import { PatientSearchBox } from '@/components/PatientSearchBox';
import { ThemeModeToggle } from '@/theme/ThemeMode';
import { tokens } from '@/theme/tokens';
import { alpha } from '@mui/material/styles';
import { BrandLogo } from '@/components/BrandLogo';
import type { Permission } from '@/types/api';
import { isPageHidden, usePublicConfig } from '@/services/publicConfig';

const SIDEBAR = 248;

interface NavItem { to: string; label: string; icon: JSX.Element; perm?: Permission; show?: boolean }

export function AppLayout() {
  const { t } = useTranslation();
  const theme = useTheme();
  const desktop = useMediaQuery(theme.breakpoints.up('md'));
  const [open, setOpen] = useState(false);
  const { permissions, contextError, clinicRoles } = useWorkspace();
  const location = useLocation();
  const mfaBlocked = contextError instanceof ApiError && contextError.code === 'MFA_REQUIRED';
  const intelligenceOn = useFeature('clinic-intelligence');
  const knowledgeOn = useFeature('knowledge-base');
  const supportOn = useFeature('support-tickets');
  const fhirOn = useFeature('fhir-api');
  const hiddenPages = usePublicConfig().data?.hiddenPages;

  const items: NavItem[] = [
    { to: '/', label: t('nav.dashboard'), icon: <TodayOutlined /> },
    { to: '/appointments', label: t('nav.appointments'), icon: <EventAvailableOutlined />, perm: 'APPOINTMENT_VIEW' },
    { to: '/reception', label: t('nav.reception'), icon: <HowToRegOutlined />, perm: 'APPOINTMENT_VIEW' },
    { to: '/tasks', label: t('nav.tasks'), icon: <TaskAltOutlined />, perm: 'APPOINTMENT_VIEW' },
    { to: '/chat', label: t('nav.chat'), icon: <ForumOutlined />, perm: 'CHAT_VIEW' },
    { to: '/follow-ups', label: t('nav.followUps'), icon: <MonitorHeartOutlined />, perm: 'FOLLOWUP_VIEW' },
    { to: '/patients', label: t('nav.patients'), icon: <PeopleAltOutlined />, perm: 'PATIENT_VIEW' },
    { to: '/lab', label: t('nav.lab'), icon: <ScienceOutlined />, perm: 'MEDICAL_HISTORY_VIEW' },
    { to: '/inventory', label: t('nav.inventory'), icon: <Inventory2Outlined />, perm: 'INVENTORY_VIEW' },
    { to: '/insurance', label: t('nav.insurance'), icon: <HealthAndSafetyOutlined />, perm: 'INSURANCE_VIEW' },
    { to: '/doctors', label: t('nav.doctors'), icon: <MedicalServicesOutlined />, perm: 'ORG_MEMBER_MANAGE' },
    { to: '/staff', label: t('nav.staff'), icon: <BadgeOutlined /> },
    { to: '/cash', label: t('nav.cash'), icon: <PointOfSaleOutlined />, perm: 'CASH_VIEW' },
    { to: '/invoices', label: t('nav.invoices'), icon: <ReceiptLongOutlined />, perm: 'CASH_VIEW' },
    { to: '/services', label: t('nav.services'), icon: <SellOutlined />, perm: 'CASH_VIEW' },
    { to: '/payments', label: t('nav.payments'), icon: <PaymentsOutlined />, perm: 'PAYMENT_VIEW' },
    { to: '/reports', label: t('nav.reports'), icon: <InsightsOutlined />, perm: 'REPORTS_VIEW' },
    { to: '/ai/history', label: t('nav.aiHistory'), icon: <PsychologyOutlined />, perm: 'AI_ANALYSIS_VIEW' },
    { to: '/intelligence', label: t('nav.intelligence'), icon: <AutoGraphOutlined />, perm: 'REPORTS_VIEW', show: intelligenceOn },
    { to: '/knowledge', label: t('nav.knowledge'), icon: <MenuBookOutlined />, perm: 'APPOINTMENT_VIEW', show: knowledgeOn },
    { to: '/emergency-access', label: t('nav.emergency'), icon: <EmergencyOutlined /> },
    { to: '/profile/doctor', label: t('nav.doctorProfile'), icon: <AccountBoxOutlined />, show: clinicRoles.includes('DOCTOR') },
    { to: '/settings/clinic-page', label: t('nav.clinicPage'), icon: <WebOutlined />, perm: 'CLINIC_SETTINGS_UPDATE' },
    { to: '/settings/loyalty', label: t('nav.loyalty'), icon: <LoyaltyOutlined />, perm: 'CLINIC_SETTINGS_UPDATE' },
    { to: '/settings/intake', label: t('nav.intake'), icon: <AssignmentOutlined />, perm: 'CLINIC_SETTINGS_UPDATE' },
    { to: '/settings/vaccines', label: t('nav.vaccines'), icon: <VaccinesOutlined />, perm: 'CLINIC_SETTINGS_UPDATE' },
    { to: '/automations', label: t('nav.automations'), icon: <AutoModeOutlined />, perm: 'CLINIC_SETTINGS_UPDATE' },
    { to: '/reviews', label: t('nav.reviews'), icon: <StarOutlineOutlined />, perm: 'APPOINTMENT_VIEW' },
    { to: '/settings/website', label: t('nav.website'), icon: <LanguageOutlined />, perm: 'CLINIC_SETTINGS_UPDATE' },
    { to: '/settings/integrations', label: t('nav.integrations'), icon: <HubOutlined />, perm: 'CLINIC_SETTINGS_UPDATE', show: fhirOn },
    { to: '/settings/sso', label: t('nav.sso'), icon: <KeyOutlined />, perm: 'ORG_SETTINGS_UPDATE' },
    { to: '/settings/invoicing', label: t('nav.invoicing'), icon: <RequestQuoteOutlined />, perm: 'CLINIC_SETTINGS_UPDATE' },
    { to: '/import', label: t('nav.import'), icon: <UploadFileOutlined />, perm: 'PATIENT_CREATE' },
    { to: '/voice', label: t('nav.voice'), icon: <RecordVoiceOverOutlined />, show: clinicRoles.includes('DOCTOR') },
    { to: '/settings/clinics', label: t('nav.clinics'), icon: <StoreOutlined /> },
    { to: '/settings/templates', label: t('nav.templates'), icon: <DynamicFormOutlined />, perm: 'ORG_SETTINGS_UPDATE' },
    { to: '/settings/billing', label: t('nav.billing'), icon: <CreditCardOutlined />, perm: 'SUBSCRIPTION_MANAGE' },
    { to: '/audit', label: t('nav.audit'), icon: <HistoryOutlined />, perm: 'AUDIT_VIEW' },
    { to: '/settings', label: t('nav.settings'), icon: <SettingsOutlined />, perm: 'ORG_SETTINGS_UPDATE' },
    { to: '/security', label: t('nav.security'), icon: <ShieldOutlined /> },
    { to: '/support', label: t('nav.support'), icon: <SupportAgentOutlined />, show: supportOn },
  ];

  const menuPaths = items.map((i) => i.to);
  const pageHidden = isPageHidden(location.pathname, hiddenPages, menuPaths);

  const nav = (
    <List sx={{ px: 1.5, py: 2 }} component="nav" aria-label={t('app.name')}>
      {items.filter((i) => i.show !== false && (!i.perm || permissions.has(i.perm)) && !isPageHidden(i.to, hiddenPages, menuPaths)).map((i) => (
        <ListItemButton
          key={i.to}
          component={NavLink}
          to={i.to}
          end={i.to === '/' || i.to === '/settings'}
          onClick={() => setOpen(false)}
          sx={{
            borderRadius: 2.5, mb: 0.5,
            '&:hover': { bgcolor: (th) => alpha(th.palette.primary.main, 0.06) },
            '&.active': { bgcolor: (th) => alpha(th.palette.primary.main, 0.12), fontWeight: 600, color: 'primary.main', '& .MuiListItemIcon-root': { color: 'primary.main' } },
          }}
        >
          <ListItemIcon sx={{ minWidth: 38 }}>{i.icon}</ListItemIcon>
          <ListItemText slotProps={{ primary: { sx: { fontWeight: 500 } } }} primary={i.label} />
        </ListItemButton>
      ))}
    </List>
  );

  return (
    <Box sx={{ minHeight: '100vh', display: 'flex', flexDirection: 'column' }}>
      <ContextBand onMenu={() => setOpen(true)} showMenu={!desktop} />
      <Box sx={{ display: 'flex', flex: 1 }}>
        {desktop ? (
          <Box component="aside" sx={{
            width: SIDEBAR, flexShrink: 0, borderRight: 1, borderColor: 'divider', bgcolor: 'background.paper',
            // The menu scrolls on its own and stays in place while the page scrolls (and vice versa).
            position: 'sticky', top: 64, alignSelf: 'flex-start', height: 'calc(100vh - 64px)', overflowY: 'auto', overscrollBehavior: 'contain',
          }}>
            {nav}
          </Box>
        ) : (
          <Drawer open={open} onClose={() => setOpen(false)} slotProps={{ paper: { sx: { width: SIDEBAR } } }}>{nav}</Drawer>
        )}
        <Box component="main" sx={{ flex: 1, minWidth: 0, px: { xs: 2, md: 5 }, py: { xs: 3, md: 4 } }}>
          <Box sx={{ maxWidth: 1180 }}>
            {mfaBlocked && location.pathname !== '/security' ? (
              <Alert severity="warning" action={<Button component={RouterLink} to="/security" color="inherit">{t('mfa.turnOn')}</Button>}>
                {t('mfa.requiredByOrg')}
              </Alert>
            ) : pageHidden ? (
              <Alert severity="info" action={<Button component={RouterLink} to="/" color="inherit">{t('nav.dashboard')}</Button>}>
                {t('nav.pageHidden')}
              </Alert>
            ) : (
              <>
                <SubscriptionBanner />
                <Outlet />
              </>
            )}
          </Box>
        </Box>
      </Box>
    </Box>
  );
}

/**
 * The persistent context band: which organization and clinic every action applies to.
 * Blueprint 8.3 requires the clinic context to be visible at all times.
 */
function ContextBand({ onMenu, showMenu }: { onMenu: () => void; showMenu: boolean }) {
  const { t, i18n } = useTranslation();
  const { user, logout } = useAuth();
  const { workspaces, organization, clinic, clinicRoles, select, permissions } = useWorkspace();
  const canSearchPatients = permissions.has('PATIENT_VIEW');
  const navigate = useNavigate();
  const [anchor, setAnchor] = useState<HTMLElement | null>(null);
  const [userAnchor, setUserAnchor] = useState<HTMLElement | null>(null);

  return (
    <Box
      component="header"
      sx={{
        bgcolor: tokens.color.contextBand, color: tokens.color.contextInk,
        backgroundImage: `linear-gradient(90deg, ${tokens.color.contextBand}, ${tokens.color.contextBandEnd})`,
        display: 'flex', alignItems: 'center', gap: 2, px: { xs: 1.5, md: 3 }, minHeight: 64,
        position: 'sticky', top: 0, zIndex: (th) => th.zIndex.appBar,
      }}
    >
      {showMenu && (
        <IconButton color="inherit" onClick={onMenu} aria-label={t('common.menu')}><MenuIcon /></IconButton>
      )}
      <Box sx={{ display: { xs: 'none', sm: 'block' } }}><BrandLogo size={30} color="#FFFFFF" badge /></Box>
      <Divider orientation="vertical" flexItem sx={{ borderColor: 'rgba(255,255,255,0.18)', display: { xs: 'none', sm: 'block' } }} />

      <Button
        color="inherit"
        onClick={(e) => setAnchor(e.currentTarget)}
        endIcon={<UnfoldMore fontSize="small" />}
        aria-label={t('context.switch')}
        sx={{ textAlign: 'start', justifyContent: 'flex-start', minWidth: 0, py: 0.5 }}
      >
        <Box sx={{ minWidth: 0 }}>
          <Typography variant="body2" sx={{ opacity: 0.75, lineHeight: 1.3 }} noWrap>{organization?.name ?? '—'}</Typography>
          <Typography sx={{ fontWeight: 600, lineHeight: 1.35 }} noWrap>{clinic?.name ?? t('context.noClinic')}</Typography>
        </Box>
      </Button>
      {clinicRoles.length > 0 && (
        <Typography variant="body2" sx={{ display: { xs: 'none', md: 'block' }, opacity: 0.8 }}>
          {clinicRoles.filter((r) => !r.startsWith('custom:')).map((r) => t(`roles.${r}`)).join(i18n.language === 'ar' ? '، ' : ', ')}
        </Typography>
      )}

      <Menu anchorEl={anchor} open={!!anchor} onClose={() => setAnchor(null)} slotProps={{ paper: { sx: { minWidth: 260 } } }}>
        {workspaces.flatMap((w) => [
          <ListSubheader key={`h-${w.organization.id}`}>{w.organization.name}</ListSubheader>,
          ...w.clinics.map(({ clinic: c }) => (
            <MenuItem
              key={c.id}
              selected={c.id === clinic?.id}
              onClick={() => { select({ organizationId: w.organization.id, clinicId: c.id }); setAnchor(null); navigate('/'); }}
            >
              <ListItemText primary={c.name} secondary={c.address?.city} />
              {c.id === clinic?.id && <Check fontSize="small" color="primary" />}
            </MenuItem>
          )),
        ])}
      </Menu>

      <Box sx={{ flex: 1 }} />
      {canSearchPatients && <PatientSearchBox />}
      {user?.platformAdmin && <Button color="inherit" size="small" component={RouterLink} to="/admin">{t('admin.short')}</Button>}
      <NotificationBell />
      <ThemeModeToggle />
          <LanguageToggle />
      <Button color="inherit" onClick={(e) => setUserAnchor(e.currentTarget)} sx={{ maxWidth: 200 }}>
        <Typography noWrap>{user?.displayName}</Typography>
      </Button>
      <Menu anchorEl={userAnchor} open={!!userAnchor} onClose={() => setUserAnchor(null)}>
        <MenuItem disabled><Typography variant="body2">{user?.email}</Typography></MenuItem>
        <MenuItem onClick={() => { setUserAnchor(null); navigate('/security'); }}>{t('nav.security')}</MenuItem>
        <MenuItem onClick={() => { setUserAnchor(null); void logout(); }}>{t('common.signOut')}</MenuItem>
      </Menu>
    </Box>
  );
}
