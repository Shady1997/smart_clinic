import { useNavigate } from 'react-router-dom';
import { Box, Chip, Paper, Stack, Typography } from '@mui/material';
import EventNoteOutlined from '@mui/icons-material/EventNoteOutlined';
import ScienceOutlined from '@mui/icons-material/ScienceOutlined';
import FactCheckOutlined from '@mui/icons-material/FactCheckOutlined';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { clinicalApi } from './clinicalApi';

const ICON = { VISIT: <EventNoteOutlined />, ORDER: <ScienceOutlined />, RESULT: <FactCheckOutlined /> };

export function TimelinePanel({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const q = useQuery({ queryKey: ['timeline', clinicId, patientId], queryFn: () => clinicalApi.timeline(patientId), enabled: !!clinicId });
  const items = q.data ?? [];

  return (
    <Stack spacing={0}>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      {q.isSuccess && items.length === 0 && <Typography color="text.secondary">{t('timeline.empty')}</Typography>}
      {items.map((it, i) => (
        <Box key={`${it.kind}-${it.id}-${i}`} sx={{ display: 'flex', gap: 2 }}>
          {/* Rail: icon and connecting line. Physical left/right flip automatically in RTL. */}
          <Box sx={{ display: 'flex', flexDirection: 'column', alignItems: 'center', color: it.status === 'ABNORMAL' ? 'warning.main' : 'primary.main' }}>
            <Box sx={{ pt: 1.5 }}>{ICON[it.kind]}</Box>
            {i < items.length - 1 && <Box sx={{ flex: 1, width: 2, bgcolor: 'divider', my: 0.5 }} />}
          </Box>
          <Paper variant="outlined" onClick={() => it.visitId && navigate(`/patients/${patientId}/visits/${it.visitId}`)}
            sx={{ flex: 1, p: 1.5, my: 0.75, borderRadius: 2, cursor: it.visitId ? 'pointer' : 'default', '&:hover': { bgcolor: it.visitId ? 'action.hover' : undefined } }}>
            <Box sx={{ display: 'flex', gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
              <Typography variant="body2" color="text.secondary" sx={{ flex: 1 }}>
                {t(`timeline.kind.${it.kind}`)} · {formatDateTime(it.at, i18n.language)}
              </Typography>
              <Chip size="small" variant="outlined" color={it.status === 'ABNORMAL' ? 'warning' : 'default'} label={t(`timeline.status.${it.status}`)} />
            </Box>
            <Typography sx={{ fontWeight: 500 }}>{it.title ?? '—'}</Typography>
            {it.subtitle && <Typography variant="body2" color="text.secondary">{it.subtitle}</Typography>}
          </Paper>
        </Box>
      ))}
    </Stack>
  );
}
