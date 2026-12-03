import { Box, Chip, Typography } from '@mui/material';
import WarningAmberRounded from '@mui/icons-material/WarningAmberRounded';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { useCan } from '@/permissions/Can';
import { clinicalApi } from './clinicalApi';

/** Always-visible allergy strip under the patient name. Silence is shown explicitly, never as "no allergies". */
export function AllergyBanner({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t } = useTranslation();
  const canView = useCan('MEDICAL_HISTORY_VIEW');
  const q = useQuery({
    queryKey: ['history', clinicId, patientId],
    queryFn: () => clinicalApi.history(patientId),
    enabled: canView && !!clinicId,
  });
  if (!canView || !q.data) return null;
  const allergies = q.data.filter((e) => e.category === 'ALLERGY' && e.status === 'ACTIVE');

  return (
    <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, flexWrap: 'wrap', mt: 1 }} role="note" aria-label={t('clinical.allergies')}>
      {allergies.length > 0 ? (
        <>
          <WarningAmberRounded fontSize="small" color="error" />
          <Typography variant="body2" sx={{ fontWeight: 600, color: 'error.main' }}>{t('clinical.allergies')}:</Typography>
          {allergies.map((a) => (
            <Chip key={a.id} size="small" color="error"
              variant={a.severity === 'SEVERE' || a.severity === 'LIFE_THREATENING' ? 'filled' : 'outlined'}
              label={a.reaction ? `${a.title} · ${a.reaction}` : a.title} />
          ))}
        </>
      ) : (
        <Typography variant="body2" color="text.secondary">{t('clinical.noAllergiesRecorded')}</Typography>
      )}
    </Box>
  );
}
