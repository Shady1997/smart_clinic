import { Box, Card, CardContent, Rating, Stack, Typography } from '@mui/material';
import { useTranslation } from 'react-i18next';
import { formatDate } from '@/components/format';
import { formatMoney } from '@/modules/payments/money';
import type { PublicSite } from './websiteApi';

/** The clinic website's extra sections: services (with prices if the clinic chose to show them) and reviews. */
export function SiteExtras({ site }: { site: PublicSite }) {
  const { t, i18n } = useTranslation();
  const ar = i18n.language === 'ar';
  return (
    <Stack spacing={3} sx={{ mt: 3 }}>
      {site.services.length > 0 && (
        <Card><CardContent>
          <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('site.services')}</Typography>
          <Box sx={{ display: 'grid', gap: 1, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' } }}>
            {site.services.map((s) => (
              <Stack key={s.code} direction="row" sx={{ justifyContent: 'space-between', borderBottom: 1, borderColor: 'divider', py: 0.75, gap: 2 }}>
                <Typography>{ar && s.nameAr ? s.nameAr : s.name}</Typography>
                {s.priceMinor != null && site.currency && <Typography sx={{ fontWeight: 600, whiteSpace: 'nowrap' }}>{formatMoney(s.priceMinor, site.currency, i18n.language)}</Typography>}
              </Stack>
            ))}
          </Box>
        </CardContent></Card>
      )}
      {site.reviews && site.reviews.count > 0 && (
        <Card><CardContent>
          <Stack direction="row" sx={{ alignItems: 'center', gap: 1.5, mb: 1.5, flexWrap: 'wrap' }}>
            <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('site.reviews')}</Typography>
            <Rating value={site.reviews.average} precision={0.1} readOnly />
            <Typography sx={{ fontWeight: 700 }}>{site.reviews.average.toFixed(1)}</Typography>
            <Typography color="text.secondary">{t('site.reviewCount', { count: site.reviews.count })}</Typography>
          </Stack>
          <Stack spacing={1.5}>
            {site.reviews.items.map((r, i) => (
              <Box key={i} sx={{ borderTop: 1, borderColor: 'divider', pt: 1.5 }}>
                <Stack direction="row" sx={{ alignItems: 'center', gap: 1 }}>
                  <Rating size="small" value={r.rating} readOnly />
                  <Typography sx={{ fontWeight: 600 }}>{r.name}</Typography>
                  <Typography variant="body2" color="text.secondary">{formatDate(r.at, i18n.language)}</Typography>
                </Stack>
                {r.comment && <Typography sx={{ mt: 0.5 }} dir="auto">{r.comment}</Typography>}
                {r.clinicReply && <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5, borderInlineStart: 3, borderColor: 'primary.main', ps: 1 }} dir="auto">{r.clinicReply}</Typography>}
              </Box>
            ))}
          </Stack>
        </CardContent></Card>
      )}
    </Stack>
  );
}
