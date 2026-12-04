import { useEffect, useRef, useState } from 'react';
import { Link as RouterLink, useSearchParams } from 'react-router-dom';
import { Alert, Box, Button, CircularProgress, Stack, Typography } from '@mui/material';
import CheckCircleOutline from '@mui/icons-material/CheckCircleOutlineOutlined';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import type { PaymentTransaction } from '@/types/api';
import { formatMoney } from './money';
import { paymentsApi } from './paymentsApi';

const FINAL = ['PAID', 'FAILED', 'EXPIRED', 'REFUNDED', 'PARTIALLY_REFUNDED'];

/**
 * Where providers send the patient back. The URL proves nothing: we ask our server, which asks the
 * provider or waits for the signed webhook, and poll until the status is final.
 */
export function PaymentReturnPage() {
  const { t, i18n } = useTranslation();
  const [params] = useSearchParams();
  const id = params.get('paymentId') ?? '';
  const [p, setP] = useState<PaymentTransaction | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [gaveUp, setGaveUp] = useState(false);
  const tries = useRef(0);

  useEffect(() => {
    let stop = false;
    let timer: number | undefined;
    const tick = async () => {
      try {
        const r = tries.current === 0 ? await paymentsApi.reconcile(id) : await paymentsApi.get(id);
        if (stop) return;
        setP(r);
        tries.current += 1;
        if (!FINAL.includes(r.status)) {
          if (tries.current > 40) setGaveUp(true);
          else timer = window.setTimeout(tick, tries.current % 5 === 0 ? 3000 : 1500);
          if (tries.current % 10 === 0) void paymentsApi.reconcile(id).catch(() => undefined);
        }
      } catch (e) {
        if (!stop) setError(e);
      }
    };
    if (id) void tick();
    return () => { stop = true; window.clearTimeout(timer); };
  }, [id]);

  return (
    <Box sx={{ maxWidth: 520, mx: 'auto', px: 2, py: 8, textAlign: 'center' }}>
      <ErrorAlert error={error} />
      {!p && !error && <CircularProgress />}
      {p && (
        <Stack sx={{ alignItems: "center" }} spacing={2}>
          {p.status === 'PAID' && <CheckCircleOutline color="success" sx={{ fontSize: 64 }} />}
          <Typography variant="h2" component="h1">
            {p.status === 'PAID' ? t('payments.paidTitle') : FINAL.includes(p.status) ? t('payments.notPaidTitle') : t('payments.checkingTitle')}
          </Typography>
          <Typography color="text.secondary">
            {formatMoney(p.amountMinor, p.currency, i18n.language, p.currencyDigits)} · {p.clinicName}
          </Typography>
          {p.status === 'PAID' && <Alert severity="success">{p.purpose === 'URGENT_CHAT' ? t('chat.paidBody') : p.purpose === 'SUBSCRIPTION' ? t('billing.paidBody') : t('payments.paidBody')}</Alert>}
          {(p.status === 'FAILED' || p.status === 'EXPIRED') && <Alert severity="warning">{t('payments.notPaidBody')}</Alert>}
          {!FINAL.includes(p.status) && !gaveUp && <CircularProgress size={28} />}
          {gaveUp && <Alert severity="info">{t('payments.stillPending')}</Alert>}
          {p.purpose === 'SUBSCRIPTION' ? (
            <Button component={RouterLink} to="/settings/billing" variant="contained">{t('billing.backToBilling')}</Button>
          ) : p.status === 'PAID' && p.purpose === 'URGENT_CHAT' && p.referenceId ? (
            <Button component={RouterLink} to={`/me/chat/${p.referenceId}`} variant="contained">{t('chat.openChat')}</Button>
          ) : (
            <Button component={RouterLink} to="/me" variant="contained">{t('payments.backToAccount')}</Button>
          )}
        </Stack>
      )}
    </Box>
  );
}
