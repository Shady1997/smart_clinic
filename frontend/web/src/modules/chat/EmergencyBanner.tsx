import { Alert } from '@mui/material';
import LocalHospitalOutlined from '@mui/icons-material/LocalHospitalOutlined';
import { useTranslation } from 'react-i18next';

/** Always visible in urgent chat (SC-121 acceptance: "Emergency warnings are always visible"). */
export function EmergencyBanner({ number }: { number?: string }) {
  const { t } = useTranslation();
  return (
    <Alert severity="error" icon={<LocalHospitalOutlined />} sx={{ py: 0.25 }}>
      {t('chat.emergency', { number: number ?? '' })}
    </Alert>
  );
}
