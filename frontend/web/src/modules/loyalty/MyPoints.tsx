import { Card, CardContent, Stack, Typography } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { formatDate } from '@/components/format';
import { formatMoney } from '@/modules/payments/money';
import { loyaltyApi } from './loyaltyApi';
import { PointsHistory } from './PointsHistory';

/** Patient portal: my points at each clinic, how to earn more and how to use them. */
export function MyPoints() {
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['my-loyalty'], queryFn: loyaltyApi.mine, retry: false });
  if (!q.data?.length) return null;
  return (
    <Stack spacing={2}>
      {q.data.map((s) => {
        const money = (m: number) => formatMoney(m, s.currency ?? 'EGP', i18n.language);
        const p = s.program;
        return (
          <Card key={s.clinicId}>
            <CardContent>
              <Typography variant="h4" component="h2">{t('loyalty.myTitle', { clinic: s.clinicName })}</Typography>
              <Typography sx={{ fontWeight: 700, fontSize: '1.5rem', my: 1 }}>{t('loyalty.balance', { points: s.points, value: money(s.valueMinor) })}</Typography>
              {p.enabled && (
                <Typography variant="body2" color="text.secondary">
                  {[p.pointsPerVisit > 0 && t('loyalty.howVisit', { points: p.pointsPerVisit }),
                    p.amountPerPointMinor > 0 && t('loyalty.howPaid', { amount: money(p.amountPerPointMinor) }),
                    t('loyalty.howUse', { value: money(p.pointValueMinor), min: p.minRedeemPoints, percent: p.maxDiscountPercent }),
                  ].filter(Boolean).join(' · ')}
                </Typography>
              )}
              {s.expiringPoints > 0 && s.nextExpiry && (
                <Typography variant="body2" color="warning.main">{t('loyalty.expiringSoon', { points: s.expiringPoints, date: formatDate(s.nextExpiry, i18n.language) })}</Typography>
              )}
              <PointsHistory items={s.history} />
            </CardContent>
          </Card>
        );
      })}
    </Stack>
  );
}
