import { Box, Chip, Paper, Stack, Tooltip, Typography } from '@mui/material';
import { useTranslation } from 'react-i18next';
import { formatDateTime } from '@/components/format';
import { SpecialtyFields } from '@/modules/specialty/SpecialtyFields';
import { tokens } from '@/theme/tokens';
import type { FollowUpView } from '@/types/api';

/** Shared timeline for doctor and patient. Bot answers show the doctor instruction they're based on. */
export function Conversation({ view, as }: { view: FollowUpView; as: 'doctor' | 'patient' }) {
  const { t, i18n } = useTranslation();
  const p = view.plan;
  const mine = (sender: string) => (as === 'doctor' ? sender === 'DOCTOR' : sender === 'PATIENT');
  return (
    <Stack spacing={1.25}>
      {view.messages.map((m) => {
        const time = <Typography variant="caption" color="text.secondary">{formatDateTime(m.createdAt, i18n.language)}</Typography>;
        if (m.kind === 'EMERGENCY') {
          return (
            <Paper key={m.id} sx={{ p: 1.5, bgcolor: 'error.main', color: 'error.contrastText', borderRadius: 2 }}>
              {as === 'doctor' && <Typography variant="caption" sx={{ display: 'block', opacity: 0.9 }}>{t('followup.shownToPatient')}</Typography>}
              <Typography sx={{ fontWeight: 700 }}>{t('followup.emergencyTitle')}</Typography>
              <Typography>{t('followup.emergencyBody', { number: m.params?.number ?? p.emergencyNumber })}</Typography>
            </Paper>
          );
        }
        if (m.sender === 'SYSTEM') {
          return <Typography key={m.id} variant="body2" color="text.secondary" sx={{ textAlign: 'center' }}>{t(`followup.system.${m.key}`, m.params ?? {})}</Typography>;
        }
        const c = m.kind === 'CHECK_IN' ? p.checkIns.find((x) => x.id === m.checkInId) : undefined;
        return (
          <Box key={m.id} sx={{ alignSelf: mine(m.sender) ? 'flex-end' : 'flex-start', maxWidth: '85%' }}>
            <Paper elevation={0} sx={{
              p: 1.5, borderRadius: 2.5,
              bgcolor: mine(m.sender) ? 'primary.main' : 'action.hover', color: mine(m.sender) ? 'primary.contrastText' : 'text.primary',
              ...(m.sender === 'BOT' ? { border: 1, borderColor: 'divider', borderLeft: 3, borderLeftColor: tokens.color.aiAccent, bgcolor: 'background.paper' } : {}),
            }}>
              <Typography variant="caption" sx={{ fontWeight: 600, opacity: 0.85, display: 'block', mb: 0.25 }}>
                {as === 'doctor' && m.sender === 'PATIENT' ? p.patientName : t(`followup.sender.${m.sender}`, { name: m.sender === 'DOCTOR' ? m.params?.name : p.doctorName })}
                {m.kind === 'CHECK_IN' && ` · ${t('followup.checkInN', { n: m.params?.number })}`}
              </Typography>
              {c?.answers && (
                <Box sx={{ my: 0.5, color: 'text.primary', bgcolor: 'background.paper', borderRadius: 1.5, p: 1 }}>
                  <SpecialtyFields template={view.form} values={c.answers} editing={false} />
                  {c.redFlags.length > 0 && as === 'doctor' && (
                    <Box sx={{ mt: 1, display: 'flex', gap: 0.5, flexWrap: 'wrap' }}>
                      {c.redFlags.map((f) => <Chip key={f} size="small" color="error" label={t(`followup.signs.${f}`, { defaultValue: f })} />)}
                    </Box>
                  )}
                </Box>
              )}
              {m.text && <Typography sx={{ whiteSpace: 'pre-wrap' }} dir="auto">{m.text}</Typography>}
              {m.kind === 'BOT_ANSWER' && (
                <Box sx={{ mt: 0.75 }}>
                  {(m.citations ?? []).map((ref) => {
                    const i = Number(ref.slice(1)) - 1;
                    return (
                      <Tooltip key={ref} title={p.instructionItems[i] ?? ''}>
                        <Chip size="small" variant="outlined" label={t('followup.basedOn', { n: i + 1 })} sx={{ mr: 0.5 }} />
                      </Tooltip>
                    );
                  })}
                  <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 0.5 }}>{t('followup.botNote')}</Typography>
                </Box>
              )}
            </Paper>
            <Box sx={{ textAlign: mine(m.sender) ? 'end' : 'start' }}>{time}</Box>
          </Box>
        );
      })}
    </Stack>
  );
}
