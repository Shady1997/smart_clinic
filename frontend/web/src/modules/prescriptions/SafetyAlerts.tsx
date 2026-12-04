import type { TFunction } from 'i18next';
import { Alert, AlertTitle, Box, Stack, Typography } from '@mui/material';
import { useTranslation } from 'react-i18next';
import type { RxAlert } from '@/types/api';

const SEVERITY = { BLOCKING: 'error', WARNING: 'warning', INFO: 'info' } as const;

export function alertText(a: RxAlert, t: TFunction) {
  return t(`safety.${a.type}`, { ...a.params, severityText: a.params.severity ? t(`safety.severity.${a.params.severity}`) : '' });
}

/** Safety check results: blocking alerts first. Deterministic checks — not AI. */
export function SafetyAlerts({ alerts, demo }: { alerts: RxAlert[]; demo?: boolean }) {
  const { t } = useTranslation();
  const shown = alerts.filter((a) => a.type !== 'DEMO_DATA');
  return (
    <Stack spacing={1}>
      {demo && <Alert severity="warning" variant="outlined">{t('safety.demoBanner')}</Alert>}
      {shown.length === 0 && <Alert severity="success" variant="outlined">{t('safety.noAlerts')}</Alert>}
      {shown.map((a) => (
        <Alert key={a.code} severity={SEVERITY[a.level]} variant={a.level === 'BLOCKING' ? 'filled' : 'standard'}>
          {a.level === 'BLOCKING' && <AlertTitle sx={{ mb: 0 }}>{t('safety.needsReason')}</AlertTitle>}
          <Box>{alertText(a, t)}</Box>
          {a.params.recommendation && <Typography variant="body2" sx={{ mt: 0.5, opacity: 0.9 }}>{t('safety.recommendation')}: {a.params.recommendation}</Typography>}
        </Alert>
      ))}
    </Stack>
  );
}
