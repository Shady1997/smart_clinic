import { Fragment, useState } from 'react';
import { Alert, Box, Button, Chip, MenuItem, Stack, TextField, Tooltip, Typography } from '@mui/material';
import AutoAwesomeOutlined from '@mui/icons-material/AutoAwesomeOutlined';
import { useMutation } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { Can } from '@/permissions/Can';
import { alertText } from '@/modules/prescriptions/SafetyAlerts';
import { tokens } from '@/theme/tokens';
import type { AiItem, AiSuggestion } from '@/types/api';
import { aiApi } from './aiApi';

/** Text with [S1]/[C] citations turned into chips that show which record each statement came from. */
export function Cited({ text, s }: { text: string; s: AiSuggestion }) {
  const { t } = useTranslation();
  const parts = text.split(/(\[(?:C|S\d{1,3})])/g);
  return (
    <>
      {parts.map((p, i) => {
        const m = p.match(/^\[(C|S\d{1,3})]$/);
        if (!m) return <Fragment key={i}>{p}</Fragment>;
        const src = s.sources.find((x) => x.ref === m[1]);
        return src ? <SourceChip key={i} label={src.label} refId={m[1]} /> : (
          <Tooltip key={i} title={t('ai.unknownSource')}><Chip size="small" color="warning" label="?" sx={{ height: 18, mx: 0.25 }} /></Tooltip>
        );
      })}
    </>
  );
}

function SourceChip({ label, refId }: { label: string; refId: string }) {
  const { t } = useTranslation();
  return (
    <Tooltip title={refId === 'C' ? t('ai.currentVisit') : label}>
      <Chip size="small" variant="outlined" label={refId} sx={{ height: 18, mx: 0.25, fontSize: '0.7rem', borderColor: tokens.color.aiAccent, color: tokens.color.aiAccent }} />
    </Tooltip>
  );
}

const ROUTE_COLOR = { INTERNAL: 'default', EXTERNAL: 'info', DEMO: 'warning' } as const;

export function SuggestionCard({ s, onChanged }: { s: AiSuggestion; onChanged: (x: AiSuggestion) => void }) {
  const { t, i18n } = useTranslation();
  return (
    <Box sx={{ borderLeft: 3, borderColor: tokens.color.aiAccent, pl: 2, py: 0.5 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, flexWrap: 'wrap', mb: 1 }}>
        <AutoAwesomeOutlined sx={{ color: tokens.color.aiAccent }} fontSize="small" />
        <Typography sx={{ fontWeight: 600, flex: 1 }}>{t(`ai.task.${s.task}`)}</Typography>
        <Chip size="small" color={ROUTE_COLOR[s.routing]} variant="outlined" label={t(`ai.route.${s.routing}`)} />
        <Typography variant="caption" color="text.secondary">{formatDateTime(s.createdAt, i18n.language)} · <bdi dir="ltr">{s.model} · {s.promptVersion}</bdi></Typography>
      </Box>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>{t('ai.disclaimer')}</Typography>
      {s.summary && <Typography sx={{ mb: 1.5, lineHeight: 1.9 }} dir="auto"><Cited text={s.summary} s={s} /></Typography>}
      <Stack spacing={1.25}>
        {s.items.map((it) => <ItemRow key={it.id} s={s} it={it} onChanged={onChanged} />)}
      </Stack>
      {s.items.length === 0 && s.task !== 'HISTORY_SUMMARY' && <Typography color="text.secondary">{t('ai.nothingSuggested')}</Typography>}
      {s.gaps.length > 0 && (
        <Alert severity="info" variant="outlined" sx={{ mt: 1.5 }}>
          <b>{t('ai.gaps')}</b>
          <Box component="ul" sx={{ m: 0, pl: 2 }}>{s.gaps.map((g) => <li key={g} dir="auto">{g}</li>)}</Box>
        </Alert>
      )}
      {s.unknownRefs.length > 0 && <Typography variant="caption" color="warning.main" sx={{ display: 'block', mt: 1 }}>{t('ai.unknownRefs', { refs: s.unknownRefs.join(', ') })}</Typography>}
    </Box>
  );
}

function ItemRow({ s, it, onChanged }: { s: AiSuggestion; it: AiItem; onChanged: (x: AiSuggestion) => void }) {
  const { t } = useTranslation();
  const [priority, setPriority] = useState(it.priority ?? 'ROUTINE');
  const [med, setMed] = useState(it.options[0]?.medicationId ?? '');
  const [rejecting, setRejecting] = useState(false);
  const [reason, setReason] = useState('');
  const accept = useMutation({
    mutationFn: () => aiApi.accept(s.id, it.id, it.kind === 'EXAM' ? { priority } : it.kind === 'MEDICATION' ? { medicationId: med } : {}),
    onSuccess: onChanged,
  });
  const reject = useMutation({ mutationFn: () => aiApi.reject(s.id, it.id, reason), onSuccess: (x) => { setRejecting(false); onChanged(x); } });
  const blocking = it.safetyAlerts.filter((a) => a.level === 'BLOCKING');
  const done = it.decision !== 'PENDING';

  return (
    <Box sx={{ p: 1.25, borderRadius: 1.5, bgcolor: 'action.hover', opacity: it.decision === 'REJECTED' ? 0.6 : 1 }}>
      <Box sx={{ display: 'flex', gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
        <Typography sx={{ fontWeight: 600 }} dir="auto">{it.text}</Typography>
        {it.category && <Chip size="small" variant="outlined" label={t(`orders.category.${it.category}`, { defaultValue: it.category })} />}
        {it.priority === 'URGENT' && <Chip size="small" color="error" variant="outlined" label={t('orders.priority.URGENT')} />}
        {it.sources.map((r) => { const src = s.sources.find((x) => x.ref === r); return src ? <SourceChip key={r} refId={r} label={src.label} /> : null; })}
        {it.unsupported && <Chip size="small" color="warning" label={t('ai.unsupported')} />}
        {done && <Chip size="small" color={it.decision === 'ACCEPTED' ? 'success' : 'default'} label={t(`ai.decision.${it.decision}${it.kind === 'POINT' ? '_POINT' : ''}`)} />}
      </Box>
      {it.rationale && <Typography variant="body2" sx={{ mt: 0.5 }} dir="auto"><Cited text={it.rationale} s={s} /></Typography>}
      {it.kind === 'MEDICATION' && (
        <Stack spacing={0.75} sx={{ mt: 1 }}>
          {!it.inCatalog && <Alert severity="warning" variant="outlined">{t('ai.notInCatalogue')}</Alert>}
          {it.safetyAlerts.filter((a) => a.level !== 'INFO').map((a) => (
            <Alert key={a.code} severity={a.level === 'BLOCKING' ? 'error' : 'warning'} variant={a.level === 'BLOCKING' ? 'filled' : 'standard'}>{alertText(a, t)}</Alert>
          ))}
        </Stack>
      )}
      {it.decisionReason && <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>{t('ai.reason')}: {it.decisionReason}</Typography>}
      <ErrorAlert error={accept.error ?? reject.error} />
      {!done && (
        <Can perform="AI_RECOMMENDATION_APPROVE">
          <Box sx={{ display: 'flex', gap: 1, alignItems: 'center', flexWrap: 'wrap', mt: 1 }}>
            {it.kind === 'EXAM' && (
              <TextField select size="small" value={priority} onChange={(e) => setPriority(e.target.value)} sx={{ width: 140 }} fullWidth={false}>
                <MenuItem value="ROUTINE">{t('orders.priority.ROUTINE')}</MenuItem>
                <MenuItem value="URGENT">{t('orders.priority.URGENT')}</MenuItem>
              </TextField>
            )}
            {it.kind === 'MEDICATION' && it.options.length > 0 && (
              <TextField select size="small" value={med} onChange={(e) => setMed(e.target.value)} sx={{ minWidth: 200 }} fullWidth={false}>
                {it.options.map((o) => <MenuItem key={o.medicationId} value={o.medicationId}>{o.brandName}</MenuItem>)}
              </TextField>
            )}
            {(it.kind !== 'MEDICATION' || it.options.length > 0) && (
              <Button size="small" variant="contained" color={blocking.length ? 'warning' : 'primary'} disabled={accept.isPending} loading={accept.isPending} onClick={() => accept.mutate()}>
                {t(`ai.accept.${it.kind}`)}
              </Button>
            )}
            {!rejecting ? (
              <Button size="small" onClick={() => setRejecting(true)}>{it.kind === 'POINT' ? t('ai.notAccurate') : t('ai.reject')}</Button>
            ) : (
              <>
                <TextField size="small" placeholder={t('ai.rejectReason')} value={reason} onChange={(e) => setReason(e.target.value)} sx={{ minWidth: 220 }} fullWidth={false} />
                <Button size="small" color="error" onClick={() => reject.mutate()} disabled={reject.isPending} loading={reject.isPending}>{t('ai.confirmReject')}</Button>
              </>
            )}
          </Box>
        </Can>
      )}
    </Box>
  );
}
