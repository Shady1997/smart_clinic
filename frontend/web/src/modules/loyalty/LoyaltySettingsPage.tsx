import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, FormControlLabel, InputAdornment, Snackbar, Stack, Switch, TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatMoney, toMajor, toMinor } from '@/modules/payments/money';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import type { LoyaltyProgram } from '@/types/api';
import { loyaltyApi, pointsQuote } from './loyaltyApi';

interface Form {
  enabled: boolean; pointsPerVisit: string; amountPerPoint: string; pointValue: string; minRedeemPoints: string;
  maxDiscountPercent: string; expiryMonths: string; onlineRedemption: boolean;
}

/** The doctor sets up the clinic's points program: how patients earn points and what they are worth. */
export function LoyaltySettingsPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const currency = clinic?.currency ?? 'EGP';
  const q = useQuery({ queryKey: ['loyalty-program', clinic?.id], queryFn: loyaltyApi.program, enabled: !!clinic });
  const [f, setF] = useState<Form | null>(null);
  const [saved, setSaved] = useState(false);
  useEffect(() => { setF(null); }, [clinic?.id]);
  useEffect(() => {
    if (q.data && !f) {
      const p = q.data;
      setF({
        enabled: p.enabled, pointsPerVisit: String(p.pointsPerVisit), amountPerPoint: p.amountPerPointMinor ? toMajor(p.amountPerPointMinor, currency) : '',
        pointValue: toMajor(p.pointValueMinor, currency), minRedeemPoints: String(p.minRedeemPoints), maxDiscountPercent: String(p.maxDiscountPercent),
        expiryMonths: String(p.expiryMonths), onlineRedemption: p.onlineRedemption,
      });
    }
  }, [q.data, f, currency]);

  const program = (x: Form): LoyaltyProgram => ({
    enabled: x.enabled, pointsPerVisit: Number(x.pointsPerVisit || 0), amountPerPointMinor: x.amountPerPoint ? toMinor(x.amountPerPoint, currency) : 0,
    pointValueMinor: toMinor(x.pointValue || '0', currency), minRedeemPoints: Number(x.minRedeemPoints || 0),
    maxDiscountPercent: Number(x.maxDiscountPercent || 0), expiryMonths: Number(x.expiryMonths || 0), onlineRedemption: x.onlineRedemption,
  });
  const save = useMutation({
    mutationFn: () => loyaltyApi.saveProgram(program(f!)),
    onSuccess: (p) => { qc.setQueryData(['loyalty-program', clinic?.id], p); setSaved(true); },
  });
  if (!f) return <ErrorAlert error={q.error} onRetry={() => q.refetch()} />;
  const set = (patch: Partial<Form>) => setF((x) => x && { ...x, ...patch });
  const p = program(f);
  const money = (minor: number) => formatMoney(minor, currency, i18n.language);
  const example = pointsQuote(p, 1000, 1000, 30000);
  const num = (label: string, key: keyof Form, helper?: string, end?: string) => (
    <TextField label={label} value={f[key] as string} onChange={(e) => set({ [key]: e.target.value } as Partial<Form>)} helperText={helper}
      slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' }, input: end ? { endAdornment: <InputAdornment position="end">{end}</InputAdornment> } : undefined }} />
  );

  return (
    <Box sx={{ maxWidth: 760 }}>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('loyalty.settingsTitle')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('loyalty.settingsIntro')}</Typography>
      <ErrorAlert error={save.error} />
      <Card>
        <CardContent>
          <Stack spacing={2.5}>
            <FormControlLabel label={t('loyalty.enabled')} control={<Switch checked={f.enabled} onChange={(e) => set({ enabled: e.target.checked })} />} />
            <Typography variant="h4" component="h2">{t('loyalty.earning')}</Typography>
            {num(t('loyalty.pointsPerVisit'), 'pointsPerVisit', t('loyalty.pointsPerVisitHint'), t('loyalty.points'))}
            {num(t('loyalty.amountPerPoint'), 'amountPerPoint', t('loyalty.amountPerPointHint'), currency)}
            <Typography variant="h4" component="h2">{t('loyalty.using')}</Typography>
            {num(t('loyalty.pointValue'), 'pointValue', t('loyalty.pointValueHint'), currency)}
            {num(t('loyalty.minRedeem'), 'minRedeemPoints', undefined, t('loyalty.points'))}
            {num(t('loyalty.maxDiscount'), 'maxDiscountPercent', t('loyalty.maxDiscountHint'), '%')}
            {num(t('loyalty.expiry'), 'expiryMonths', t('loyalty.expiryHint'), t('loyalty.months'))}
            <FormControlLabel label={t('loyalty.onlineRedemption')} control={<Switch checked={f.onlineRedemption} onChange={(e) => set({ onlineRedemption: e.target.checked })} />} />
            {p.pointValueMinor > 0 && (
              <Alert severity="info">{t('loyalty.example', {
                visit: p.pointsPerVisit, paid: money(30000), earned: p.amountPerPointMinor > 0 ? Math.floor(30000 / p.amountPerPointMinor) : 0,
                points: example.points, discount: money(example.discountMinor), percent: p.maxDiscountPercent,
              })}</Alert>
            )}
            <Box sx={{ display: 'flex', justifyContent: 'flex-end' }}>
              <Button variant="contained" disabled={save.isPending} loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
            </Box>
          </Stack>
        </CardContent>
      </Card>
      <Snackbar open={saved} autoHideDuration={3000} onClose={() => setSaved(false)} message={t('settings.saved')} />
    </Box>
  );
}
