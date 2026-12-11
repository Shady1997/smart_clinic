import { Box, Typography } from '@mui/material';
import { useTranslation } from 'react-i18next';
import { formatDateTime } from '@/components/format';
import type { LoyaltyTransaction } from '@/types/api';

export function PointsHistory({ items }: { items: LoyaltyTransaction[] }) {
  const { t, i18n } = useTranslation();
  if (items.length === 0) return <Typography variant="body2" color="text.secondary">{t('loyalty.noHistory')}</Typography>;
  return (
    <Box component="ul" sx={{ listStyle: 'none', m: 0, p: 0 }}>
      {items.slice(0, 20).map((x) => (
        <Box component="li" key={x.id} sx={{ display: 'flex', justifyContent: 'space-between', gap: 2, py: 0.75, borderBottom: 1, borderColor: 'divider' }}>
          <Box>
            <Typography variant="body2">{t(`loyalty.type.${x.type}`)}{x.note ? ` — ${x.note}` : ''}</Typography>
            <Typography variant="caption" color="text.secondary">{formatDateTime(x.createdAt, i18n.language)}</Typography>
          </Box>
          <Typography sx={{ fontWeight: 700, color: x.points >= 0 ? 'success.main' : 'error.main' }}><bdi dir="ltr">{x.points > 0 ? `+${x.points}` : x.points}</bdi></Typography>
        </Box>
      ))}
    </Box>
  );
}
