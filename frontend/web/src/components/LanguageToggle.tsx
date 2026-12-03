import { Button } from '@mui/material';
import TranslateIcon from '@mui/icons-material/Translate';
import { useTranslation } from 'react-i18next';
import { setLanguage } from '@/localization/i18n';

export function LanguageToggle({ color = 'inherit' }: { color?: 'inherit' | 'primary' }) {
  const { t, i18n } = useTranslation();
  return (
    <Button
      color={color}
      size="small"
      startIcon={<TranslateIcon fontSize="small" />}
      onClick={() => setLanguage(i18n.language === 'ar' ? 'en' : 'ar')}
      lang={i18n.language === 'ar' ? 'en' : 'ar'}
    >
      {t('common.language')}
    </Button>
  );
}
