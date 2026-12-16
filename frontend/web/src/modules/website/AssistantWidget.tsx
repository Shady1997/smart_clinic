import { useEffect, useRef, useState } from 'react';
import { Box, Button, Chip, Fab, IconButton, Paper, Stack, TextField, Typography } from '@mui/material';
import ChatBubbleOutline from '@mui/icons-material/ChatBubbleOutlineOutlined';
import Close from '@mui/icons-material/Close';
import SendRounded from '@mui/icons-material/SendRounded';
import { useMutation } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { websiteApi, type AssistantReply } from './websiteApi';

interface Line { from: 'me' | 'bot'; text: string; reply?: AssistantReply }

/**
 * The website assistant: answers hours, prices, doctors, address and booking from the clinic's own published facts.
 * Medical questions get a call-back offer, never advice.
 */
export function AssistantWidget({ slug, color, onBook }: { slug: string; color?: string; onBook: () => void }) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const [text, setText] = useState('');
  const [lines, setLines] = useState<Line[]>([]);
  const [callback, setCallback] = useState<{ name: string; phone: string } | null>(null);
  const end = useRef<HTMLDivElement>(null);
  useEffect(() => { end.current?.scrollIntoView({ block: 'end' }); }, [lines.length, callback]);
  const ask = useMutation({
    mutationFn: (m: string) => websiteApi.ask(slug, m),
    onSuccess: (r) => { setLines((l) => [...l, { from: 'bot', text: r.text, reply: r }]); if (r.action === 'ASK_CALLBACK') setCallback({ name: '', phone: '' }); },
  });
  const sendCallback = useMutation({
    mutationFn: () => websiteApi.ask(slug, lines.filter((l) => l.from === 'me').map((l) => l.text).slice(-3).join(' / '), callback!.name, callback!.phone),
    onSuccess: (r) => { setLines((l) => [...l, { from: 'bot', text: r.text }]); setCallback(null); },
  });
  const say = (m: string) => {
    if (!m.trim()) return;
    setLines((l) => [...l, { from: 'me', text: m.trim() }]);
    setText('');
    ask.mutate(m.trim());
  };
  const last = [...lines].reverse().find((l) => l.reply)?.reply;
  return (
    <>
      {!open && (
        <Fab variant="extended" onClick={() => { setOpen(true); if (lines.length === 0) setLines([{ from: 'bot', text: t('assistant.hello') }]); }}
          sx={{ position: 'fixed', bottom: 24, insetInlineEnd: 24, bgcolor: color, color: '#fff', '&:hover': { bgcolor: color, opacity: 0.9 } }} color="primary">
          <ChatBubbleOutline sx={{ me: 1 }} />{t('assistant.open')}
        </Fab>
      )}
      {open && (
        <Paper elevation={8} sx={{ position: 'fixed', bottom: 16, insetInlineEnd: 16, width: { xs: 'calc(100% - 32px)', sm: 360 }, height: 480, display: 'flex', flexDirection: 'column', borderRadius: 3, overflow: 'hidden', zIndex: 1300 }}>
          <Stack direction="row" sx={{ alignItems: 'center', px: 2, py: 1, bgcolor: color ?? 'primary.main', color: '#fff' }}>
            <Typography sx={{ flex: 1, fontWeight: 600 }}>{t('assistant.title')}</Typography>
            <IconButton size="small" sx={{ color: '#fff' }} aria-label={t('common.close')} onClick={() => setOpen(false)}><Close /></IconButton>
          </Stack>
          <Box sx={{ flex: 1, overflowY: 'auto', p: 1.5, display: 'flex', flexDirection: 'column', gap: 1 }} aria-live="polite">
            {lines.map((l, i) => (
              <Box key={i} sx={{ alignSelf: l.from === 'me' ? 'flex-end' : 'flex-start', maxWidth: '85%', px: 1.5, py: 1, borderRadius: 2,
                bgcolor: l.from === 'me' ? (color ?? 'primary.main') : 'action.hover', color: l.from === 'me' ? '#fff' : 'text.primary' }}>
                <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }} dir="auto">{l.text}</Typography>
                {l.reply?.action === 'BOOK' && <Button size="small" variant="contained" sx={{ mt: 1 }} onClick={onBook}>{t('assistant.book')}</Button>}
              </Box>
            ))}
            {callback && (
              <Stack spacing={1} component="form" onSubmit={(e) => { e.preventDefault(); sendCallback.mutate(); }} sx={{ p: 1, borderRadius: 2, border: 1, borderColor: 'divider' }}>
                <Typography variant="body2">{t('assistant.leaveNumber')}</Typography>
                <TextField size="small" label={t('assistant.name')} value={callback.name} onChange={(e) => setCallback({ ...callback, name: e.target.value })} />
                <TextField size="small" label={t('assistant.phone')} type="tel" value={callback.phone} onChange={(e) => setCallback({ ...callback, phone: e.target.value })} slotProps={{ htmlInput: { dir: 'ltr' } }} />
                <Button type="submit" size="small" variant="contained" disabled={callback.phone.replace(/\D/g, '').length < 9} loading={sendCallback.isPending}>{t('assistant.callMe')}</Button>
              </Stack>
            )}
            <div ref={end} />
          </Box>
          {(last?.suggestions?.length ?? 0) > 0 && (
            <Stack direction="row" sx={{ gap: 0.5, px: 1.5, pb: 1, flexWrap: 'wrap' }}>
              {last!.suggestions.map((s) => <Chip key={s} size="small" label={s} onClick={() => say(s)} />)}
            </Stack>
          )}
          <Box component="form" onSubmit={(e) => { e.preventDefault(); say(text); }} sx={{ display: 'flex', gap: 1, p: 1.5, borderTop: 1, borderColor: 'divider' }}>
            <TextField size="small" fullWidth placeholder={t('assistant.placeholder')} value={text} onChange={(e) => setText(e.target.value)} />
            <IconButton type="submit" color="primary" aria-label={t('assistant.send')} disabled={ask.isPending}><SendRounded /></IconButton>
          </Box>
          <Typography variant="caption" color="text.secondary" sx={{ px: 1.5, pb: 1 }}>{t('assistant.disclaimer')}</Typography>
        </Paper>
      )}
    </>
  );
}
