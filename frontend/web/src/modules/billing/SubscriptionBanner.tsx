import { Link as RouterLink } from 'react-router-dom';
import { Alert, Button } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { formatDate } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { useCan } from '@/permissions/Can';
import { billingApi, daysLeft } from './billingApi';

/** Shown to everyone in the organization when the trial ends soon, payment is overdue, or the subscription expired. */
export function SubscriptionBanner() {
  const { t, i18n } = useTranslation();
  const { organization } = useWorkspace();
  const canManage = useCan('SUBSCRIPTION_MANAGE');
  const q = useQuery({ queryKey: ['billing', 'status', organization?.id], queryFn: () => billingApi.status(organization!.id),
    enabled: !!organization, staleTime: 5 * 60_000 });
  const s = q.data;
  if (!s) return null;
  const action = canManage && <Button color="inherit" size="small" component={RouterLink} to="/settings/billing">{t('billing.manage')}</Button>;
  if (s.status === 'EXPIRED') return <Alert severity="error" action={action} sx={{ mb: 2 }}>{t('billing.bannerExpired')}</Alert>;
  if (s.status === 'PAST_DUE') return <Alert severity="warning" action={action} sx={{ mb: 2 }}>{t('billing.bannerPastDue', { date: formatDate(s.graceUntil, i18n.language) })}</Alert>;
  if (s.status === 'TRIALING' && daysLeft(s.trialEndsAt) <= 7) {
    return <Alert severity="info" action={action} sx={{ mb: 2 }}>{t('billing.bannerTrial', { days: daysLeft(s.trialEndsAt) })}</Alert>;
  }
  return null;
}
