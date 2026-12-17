import { useEffect, useState } from 'react';
import { Box, Button, Card, CardContent, MenuItem, Snackbar, Stack, TextField, Typography } from '@mui/material';
import { useMutation } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { api } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useAuth } from '@/modules/auth/AuthContext';
import type { Me } from '@/types/api';

/** The signed-in person's own name, mobile number and language (staff and patients). */
export function AccountCard() {
  const { t, i18n } = useTranslation();
  const { user, reload } = useAuth();
  const [form, setForm] = useState({ displayName: '', phone: '', preferredLanguage: 'ar' });
  const [saved, setSaved] = useState(false);
  useEffect(() => {
    if (user) setForm({ displayName: user.displayName ?? '', phone: user.phone ?? '', preferredLanguage: user.preferredLanguage ?? i18n.language });
  }, [user, i18n.language]);
  const save = useMutation({
    mutationFn: () => api<Me>({ method: 'PUT', url: '/auth/me', data: { ...form, displayName: form.displayName.trim(), phone: form.phone.trim() || null } }),
    onSuccess: async () => {
      await reload();
      if (form.preferredLanguage !== i18n.language) void i18n.changeLanguage(form.preferredLanguage);
      setSaved(true);
    },
  });
  if (!user) return null;
  return (
    <Card sx={{ mb: 3 }}>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 0.5 }}>{t('account.title')}</Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>{user.email}</Typography>
        <ErrorAlert error={save.error} />
        <Stack component="form" spacing={2} onSubmit={(e) => { e.preventDefault(); save.mutate(); }}>
          <TextField label={t('auth.displayName')} required value={form.displayName} onChange={(e) => setForm({ ...form, displayName: e.target.value })} />
          <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '2fr 1fr' } }}>
            <TextField label={t('auth.phone')} type="tel" value={form.phone} helperText={t('auth.phoneHint')}
              slotProps={{ htmlInput: { dir: 'ltr' } }} onChange={(e) => setForm({ ...form, phone: e.target.value })} />
            <TextField select label={t('account.language')} value={form.preferredLanguage} onChange={(e) => setForm({ ...form, preferredLanguage: e.target.value })}>
              <MenuItem value="ar">العربية</MenuItem>
              <MenuItem value="en">English</MenuItem>
            </TextField>
          </Box>
          <Box><Button type="submit" variant="contained" loading={save.isPending} disabled={!form.displayName.trim()}>{t('common.save')}</Button></Box>
        </Stack>
      </CardContent>
      <Snackbar open={saved} autoHideDuration={3000} onClose={() => setSaved(false)} message={t('account.saved')} />
    </Card>
  );
}
