import { Alert, Button } from '@mui/material';
import { useTranslation } from 'react-i18next';
import { ApiError } from '@/services/api';

export function errorMessage(err: unknown, t: (k: string) => string) {
  if (err instanceof ApiError) {
    const key = `errors.${err.code}`;
    const translated = t(key);
    return translated !== key ? translated : err.message;
  }
  return t('common.unexpected');
}

export function ErrorAlert({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const { t } = useTranslation();
  if (!error) return null;
  return (
    <Alert
      severity="error"
      action={onRetry ? <Button color="inherit" size="small" onClick={onRetry}>{t('common.retry')}</Button> : undefined}
    >
      {errorMessage(error, t)}
    </Alert>
  );
}
