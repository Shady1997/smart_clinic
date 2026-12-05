import { forwardRef, useEffect, useImperativeHandle, useRef, useState } from 'react';
import { Box, Typography } from '@mui/material';
import { useTranslation } from 'react-i18next';

interface Grecaptcha {
  render: (el: HTMLElement, opts: Record<string, unknown>) => number;
  reset: (id?: number) => void;
}
declare global {
  interface Window { grecaptcha?: Grecaptcha; __scRecaptchaReady?: () => void }
}

let loading: Promise<Grecaptcha> | null = null;
function loadScript(lang: string): Promise<Grecaptcha> {
  if (window.grecaptcha?.render) return Promise.resolve(window.grecaptcha);
  if (!loading) {
    loading = new Promise((resolve, reject) => {
      window.__scRecaptchaReady = () => resolve(window.grecaptcha!);
      const s = document.createElement('script');
      s.src = `https://www.google.com/recaptcha/api.js?onload=__scRecaptchaReady&render=explicit&hl=${lang === 'ar' ? 'ar' : 'en'}`;
      s.async = true;
      s.defer = true;
      s.onerror = () => { loading = null; reject(new Error('recaptcha')); };
      document.head.appendChild(s);
    });
  }
  return loading;
}

export interface RecaptchaHandle { reset: () => void }

/** Google reCAPTCHA v2 ("I'm not a robot"). Calls onToken with the token, or null when it expires or is reset. */
export const Recaptcha = forwardRef<RecaptchaHandle, { siteKey: string; onToken: (token: string | null) => void }>(
  function Recaptcha({ siteKey, onToken }, ref) {
    const { t, i18n } = useTranslation();
    const box = useRef<HTMLDivElement>(null);
    const widget = useRef<number | null>(null);
    const [failed, setFailed] = useState(false);
    const callback = useRef(onToken);
    callback.current = onToken;

    useImperativeHandle(ref, () => ({
      reset: () => {
        if (widget.current != null) window.grecaptcha?.reset(widget.current);
        callback.current(null);
      },
    }), []);

    useEffect(() => {
      let cancelled = false;
      loadScript(i18n.language).then((g) => {
        if (cancelled || !box.current || widget.current != null) return;
        widget.current = g.render(box.current, {
          sitekey: siteKey,
          callback: (token: string) => callback.current(token),
          'expired-callback': () => callback.current(null),
          'error-callback': () => callback.current(null),
        });
      }).catch(() => { if (!cancelled) setFailed(true); });
      return () => { cancelled = true; };
    }, [siteKey, i18n.language]);

    return (
      <Box>
        <Box ref={box} sx={{ minHeight: 78, display: 'flex', justifyContent: 'center', transform: { xs: 'scale(0.92)', sm: 'none' }, transformOrigin: 'center' }} />
        {failed && <Typography variant="body2" color="error">{t('auth.captchaLoadFailed')}</Typography>}
      </Box>
    );
  },
);
