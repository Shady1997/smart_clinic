import { useEffect, useRef, useState, useSyncExternalStore } from 'react';
import { Alert, LinearProgress, Snackbar } from '@mui/material';
import { useIsFetching } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { onUnshownError, savingCount, subscribeSaving } from '@/services/activity';
import { ApiError } from '@/services/api';
import { errorMessage } from './ErrorAlert';

/**
 * 1) A loading bar at the top while something is being saved or a page is loading for the first time.
 * 2) An error message at the bottom for any failed request that the screen itself doesn't show.
 */
export function GlobalFeedback() {
  const { t, i18n } = useTranslation();
  const saving = useSyncExternalStore(subscribeSaving, savingCount);
  const firstLoads = useIsFetching({ predicate: (q) => q.state.data === undefined && q.meta?.silent !== true });
  const busy = saving > 0 || firstLoads > 0;
  const [showBar, setShowBar] = useState(false);
  useEffect(() => {
    if (!busy) { setShowBar(false); return; }
    const id = window.setTimeout(() => setShowBar(true), 200); // no flicker for quick requests
    return () => window.clearTimeout(id);
  }, [busy]);

  // Busy cursor while saving, so a slow action is visibly "working".
  useEffect(() => {
    document.body.style.cursor = saving > 0 ? 'progress' : '';
    return () => { document.body.style.cursor = ''; };
  }, [saving]);

  const [message, setMessage] = useState<string | null>(null);
  const last = useRef<{ text: string; at: number } | null>(null);
  useEffect(() => onUnshownError((err) => {
    if (err instanceof ApiError && err.code === 'UNAUTHENTICATED') return; // the sign-in page handles this
    const text = errorMessage(err, t as never, i18n.language);
    const now = Date.now();
    if (last.current && last.current.text === text && now - last.current.at < 8000) return;
    last.current = { text, at: now };
    setMessage(text);
  }), [t, i18n.language]);

  return (
    <>
      {showBar && (
        <LinearProgress aria-label={t('common.loading')} sx={{ position: 'fixed', top: 0, insetInlineStart: 0, insetInlineEnd: 0, zIndex: 2000, height: 3 }} />
      )}
      <Snackbar open={!!message} autoHideDuration={7000} onClose={(_, reason) => { if (reason !== 'clickaway') setMessage(null); }}
        anchorOrigin={{ vertical: 'bottom', horizontal: 'center' }}>
        <Alert severity="error" variant="filled" onClose={() => setMessage(null)} sx={{ width: '100%', maxWidth: 560 }}>{message}</Alert>
      </Snackbar>
    </>
  );
}
