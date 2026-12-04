import type { JSX } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { Box, Card, CardActionArea, CardContent, Typography } from '@mui/material';
import PersonAddAltOutlined from '@mui/icons-material/PersonAddAltOutlined';
import GroupAddOutlined from '@mui/icons-material/GroupAddOutlined';
import SearchOutlined from '@mui/icons-material/SearchOutlined';
import EventAvailableOutlined from '@mui/icons-material/EventAvailableOutlined';
import { useTranslation } from 'react-i18next';
import { useAuth } from '@/modules/auth/AuthContext';
import { useCan } from '@/permissions/Can';

export function DashboardPage() {
  const { t } = useTranslation();
  const { user } = useAuth();
  const canCreatePatient = useCan('PATIENT_CREATE');
  const canSearch = useCan('PATIENT_VIEW');
  const canAppointments = useCan('APPOINTMENT_VIEW');
  const canManageAssistants = useCan('ASSISTANT_MANAGE');
  const canManageMembers = useCan('CLINIC_MEMBER_MANAGE');
  const canInvite = canManageAssistants || canManageMembers;

  const actions = [
    canAppointments && { to: '/appointments', icon: <EventAvailableOutlined />, title: t('dashboard.appointments'), body: t('dashboard.appointmentsBody') },
    canCreatePatient && { to: '/patients?new=1', icon: <PersonAddAltOutlined />, title: t('dashboard.registerPatient'), body: t('dashboard.registerPatientBody') },
    canSearch && { to: '/patients', icon: <SearchOutlined />, title: t('dashboard.findPatient'), body: t('dashboard.findPatientBody') },
    canInvite && { to: '/staff?invite=1', icon: <GroupAddOutlined />, title: t('dashboard.inviteStaff'), body: t('dashboard.inviteStaffBody') },
  ].filter(Boolean) as { to: string; icon: JSX.Element; title: string; body: string }[];

  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 4 }}>{t('dashboard.greeting', { name: user?.displayName })}</Typography>
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: 'repeat(3, 1fr)' } }}>
        {actions.map((a) => (
          <Card key={a.to}>
            <CardActionArea component={RouterLink} to={a.to} sx={{ height: '100%' }}>
              <CardContent sx={{ display: 'flex', gap: 2, alignItems: 'flex-start' }}>
                <Box sx={{ color: 'primary.main', mt: 0.25 }}>{a.icon}</Box>
                <Box>
                  <Typography sx={{ fontWeight: 600, mb: 0.5 }}>{a.title}</Typography>
                  <Typography variant="body2" color="text.secondary">{a.body}</Typography>
                </Box>
              </CardContent>
            </CardActionArea>
          </Card>
        ))}
      </Box>
    </>
  );
}
