import { useParams, useNavigate } from 'react-router-dom';
import { Alert, Box, Button, Card, CardContent, Stack, Typography } from '@mui/material';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatMoney } from './money';
import { paymentsApi } from './paymentsApi';

/** Test-only checkout that stands in for Paymob/Stripe. Only works when the backend sandbox is enabled. */
export function SandboxCheckoutPage() {
  const { paymentId = '' } = useParams();
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const q = useQuery({ queryKey: ['payment', paymentId], queryFn: () => paymentsApi.get(paymentId) });
  const m = useMutation({
    mutationFn: (success: boolean) => paymentsApi.sandboxComplete(paymentId, success),
    onSuccess: () => navigate(`/payments/return?paymentId=${paymentId}`, { replace: true }),
  });
  const p = q.data;
  return (
    <Box sx={{ maxWidth: 480, mx: 'auto', px: 2, py: 8 }}>
      <Card>
        <CardContent>
          <Stack spacing={2}>
            <Alert severity="warning">{t('payments.sandboxNotice')}</Alert>
            <ErrorAlert error={q.error ?? m.error} />
            {p && (
              <>
                <Typography variant="h3" component="h1">{formatMoney(p.amountMinor, p.currency, i18n.language, p.currencyDigits)}</Typography>
                <Typography color="text.secondary">{p.description}</Typography>
                <Button variant="contained" size="large" disabled={m.isPending || p.status !== 'PENDING'} loading={m.isPending} onClick={() => m.mutate(true)}>
                  {t('payments.sandboxPay')}
                </Button>
                <Button color="error" disabled={m.isPending || p.status !== 'PENDING'} loading={m.isPending} onClick={() => m.mutate(false)}>
                  {t('payments.sandboxFail')}
                </Button>
              </>
            )}
          </Stack>
        </CardContent>
      </Card>
    </Box>
  );
}
