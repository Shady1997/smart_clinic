import { useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, FormGroup, IconButton,
  Stack, Switch, Table, TableBody, TableCell, TableHead, TableRow, TextField, Tooltip, Typography,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import ContentCopyOutlined from '@mui/icons-material/ContentCopyOutlined';
import DeleteOutlineOutlined from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { platformApi, SCOPES, type Scope, type WebhookEndpoint } from './platformApi';

/** Shown once: the full key or signing secret, with a copy button. */
export function SecretOnce({ value, onClose }: { value: string; onClose: () => void }) {
  const { t } = useTranslation();
  const [copied, setCopied] = useState(false);
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{t('integrations.copyNow')}</DialogTitle>
      <DialogContent>
        <Alert severity="warning" sx={{ mb: 2 }}>{t('integrations.onlyOnce')}</Alert>
        <Stack direction="row" spacing={1} sx={{ alignItems: 'center' }}>
          <TextField value={value} fullWidth slotProps={{ htmlInput: { readOnly: true, dir: 'ltr', style: { fontFamily: 'monospace' } } }} />
          <Tooltip title={t('integrations.copy')}><IconButton aria-label={t('integrations.copy')} onClick={() => { void navigator.clipboard?.writeText(value); setCopied(true); }}><ContentCopyOutlined /></IconButton></Tooltip>
        </Stack>
        {copied && <Typography variant="body2" color="success.main" sx={{ mt: 1 }}>{t('integrations.copied')}</Typography>}
      </DialogContent>
      <DialogActions><Button variant="contained" onClick={onClose}>{t('integrations.saved')}</Button></DialogActions>
    </Dialog>
  );
}

export function IntegrationsPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const keys = useQuery({ queryKey: ['api-keys', clinic?.id], queryFn: platformApi.keys, enabled: !!clinic });
  const hooks = useQuery({ queryKey: ['webhooks', clinic?.id], queryFn: platformApi.hooks, enabled: !!clinic });
  const [newKey, setNewKey] = useState(false);
  const [newHook, setNewHook] = useState(false);
  const [secret, setSecret] = useState<string | null>(null);
  const [deliveries, setDeliveries] = useState<WebhookEndpoint | null>(null);
  const refresh = () => { void qc.invalidateQueries({ queryKey: ['api-keys'] }); void qc.invalidateQueries({ queryKey: ['webhooks'] }); };
  const revoke = useMutation({ mutationFn: platformApi.revokeKey, onSuccess: refresh });
  const toggle = useMutation({ mutationFn: (h: WebhookEndpoint) => platformApi.updateHook(h.id, { name: h.name, url: h.url, events: h.events, active: !h.active }), onSuccess: refresh });
  const remove = useMutation({ mutationFn: platformApi.deleteHook, onSuccess: refresh });
  const test = useMutation({ mutationFn: platformApi.testHook });
  const origin = typeof window === 'undefined' ? '' : window.location.origin;
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('integrations.title')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('integrations.intro')}</Typography>
      <ErrorAlert error={keys.error ?? hooks.error ?? revoke.error ?? toggle.error ?? remove.error ?? test.error} />
      <Card sx={{ mb: 2 }}>
        <CardContent>
          <Stack direction="row" sx={{ alignItems: 'center', mb: 1 }}>
            <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('integrations.keys')}</Typography>
            <Button variant="contained" startIcon={<Add />} onClick={() => setNewKey(true)}>{t('integrations.newKey')}</Button>
          </Stack>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            {t('integrations.endpoints')} <bdi dir="ltr">{origin}/api/integration/v1</bdi> · FHIR R4: <bdi dir="ltr">{origin}/fhir/r4</bdi>
          </Typography>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead><TableRow><TableCell>{t('integrations.name')}</TableCell><TableCell>{t('integrations.scopes')}</TableCell><TableCell>{t('integrations.lastUsed')}</TableCell><TableCell /></TableRow></TableHead>
              <TableBody>
                {(keys.data ?? []).length === 0 && <TableRow><TableCell colSpan={4} sx={{ color: 'text.secondary' }}>{t('integrations.noKeys')}</TableCell></TableRow>}
                {(keys.data ?? []).map((k) => (
                  <TableRow key={k.id} sx={{ opacity: k.revokedAt ? 0.5 : 1 }}>
                    <TableCell><b>{k.name}</b><br /><Typography variant="caption" color="text.secondary"><bdi dir="ltr">{k.prefix}…</bdi></Typography></TableCell>
                    <TableCell>{k.scopes.map((s) => <Chip key={s} size="small" variant="outlined" label={t(`integrations.scope.${s.replace('.', '_')}`)} sx={{ me: 0.5, mb: 0.5 }} />)}</TableCell>
                    <TableCell>{k.lastUsedAt ? formatDateTime(k.lastUsedAt, i18n.language) : '—'}</TableCell>
                    <TableCell align="right">{k.revokedAt ? <Chip size="small" label={t('integrations.revoked')} /> : <Button color="error" size="small" onClick={() => revoke.mutate(k.id)}>{t('integrations.revoke')}</Button>}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </CardContent>
      </Card>
      <Card>
        <CardContent>
          <Stack direction="row" sx={{ alignItems: 'center', mb: 1 }}>
            <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('integrations.webhooks')}</Typography>
            <Button variant="contained" startIcon={<Add />} onClick={() => setNewHook(true)}>{t('integrations.newHook')}</Button>
          </Stack>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('integrations.hooksIntro')}</Typography>
          <Stack spacing={1}>
            {(hooks.data ?? []).length === 0 && <Typography color="text.secondary">{t('integrations.noHooks')}</Typography>}
            {(hooks.data ?? []).map((h) => (
              <Stack key={h.id} direction={{ xs: 'column', sm: 'row' }} sx={{ gap: 1, alignItems: { sm: 'center' }, py: 1, borderTop: 1, borderColor: 'divider' }}>
                <Box sx={{ flex: 1, minWidth: 0 }}>
                  <Typography sx={{ fontWeight: 700 }}>{h.name}</Typography>
                  <Typography variant="body2" noWrap><bdi dir="ltr">{h.url}</bdi></Typography>
                  <Typography variant="caption" color="text.secondary">{h.events.join(', ')}{h.lastStatus ? ` · HTTP ${h.lastStatus}` : ''}</Typography>
                  {h.disabledReason && <Typography variant="body2" color="error.main">{t('integrations.autoOff')}</Typography>}
                </Box>
                <FormControlLabel control={<Switch checked={h.active} onChange={() => toggle.mutate(h)} />} label={t('integrations.active')} />
                <Button size="small" onClick={() => test.mutate(h.id)}>{t('integrations.test')}</Button>
                <Button size="small" onClick={() => setDeliveries(h)}>{t('integrations.deliveries')}</Button>
                <IconButton size="small" aria-label={t('common.remove')} onClick={() => remove.mutate(h.id)}><DeleteOutlineOutlined fontSize="small" /></IconButton>
              </Stack>
            ))}
          </Stack>
          {test.isSuccess && <Alert severity="success" sx={{ mt: 1 }}>{t('integrations.testSent')}</Alert>}
        </CardContent>
      </Card>
      {newKey && <KeyDialog onClose={() => setNewKey(false)} onCreated={(s) => { setNewKey(false); setSecret(s); refresh(); }} />}
      {newHook && <HookDialog onClose={() => setNewHook(false)} onCreated={(s) => { setNewHook(false); setSecret(s); refresh(); }} />}
      {secret && <SecretOnce value={secret} onClose={() => setSecret(null)} />}
      {deliveries && <DeliveriesDialog hook={deliveries} onClose={() => setDeliveries(null)} />}
    </>
  );
}

function KeyDialog({ onClose, onCreated }: { onClose: () => void; onCreated: (secret: string) => void }) {
  const { t } = useTranslation();
  const [name, setName] = useState('');
  const [scopes, setScopes] = useState<Scope[]>(['fhir.read']);
  const [ips, setIps] = useState('');
  const [days, setDays] = useState('365');
  const save = useMutation({
    mutationFn: () => platformApi.createKey({ name, scopes, allowedIps: ips.split(/[\s,]+/).filter(Boolean), expiresInDays: days ? Number(days) : undefined }),
    onSuccess: (r) => onCreated(r.secret),
  });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{t('integrations.newKey')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          <TextField label={t('integrations.name')} placeholder={t('integrations.nameExample')} value={name} onChange={(e) => setName(e.target.value)} autoFocus />
          <FormGroup>
            {SCOPES.map((s) => (
              <FormControlLabel key={s} control={<Checkbox checked={scopes.includes(s)} onChange={(e) => setScopes(e.target.checked ? [...scopes, s] : scopes.filter((x) => x !== s))} />}
                label={<><b>{t(`integrations.scope.${s.replace('.', '_')}`)}</b> <Typography component="span" variant="body2" color="text.secondary">— {t(`integrations.scopeHelp.${s.replace('.', '_')}`)}</Typography></>} />
            ))}
          </FormGroup>
          <TextField label={t('integrations.ips')} helperText={t('integrations.ipsHelp')} value={ips} onChange={(e) => setIps(e.target.value)} slotProps={{ htmlInput: { dir: 'ltr' } }} />
          <TextField label={t('integrations.expires')} value={days} onChange={(e) => setDays(e.target.value)} slotProps={{ htmlInput: { inputMode: 'numeric' } }} />
          <Alert severity="info">{t('integrations.dataWarning')}</Alert>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!name.trim() || scopes.length === 0} loading={save.isPending} onClick={() => save.mutate()}>{t('integrations.create')}</Button>
      </DialogActions>
    </Dialog>
  );
}

function HookDialog({ onClose, onCreated }: { onClose: () => void; onCreated: (secret: string) => void }) {
  const { t } = useTranslation();
  const events = useQuery({ queryKey: ['webhook-events'], queryFn: platformApi.hookEvents });
  const [name, setName] = useState('');
  const [url, setUrl] = useState('https://');
  const [chosen, setChosen] = useState<string[]>([]);
  const save = useMutation({ mutationFn: () => platformApi.createHook({ name, url, events: chosen }), onSuccess: (r) => onCreated(r.secret) });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{t('integrations.newHook')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          <TextField label={t('integrations.name')} value={name} onChange={(e) => setName(e.target.value)} autoFocus />
          <TextField label={t('integrations.url')} value={url} onChange={(e) => setUrl(e.target.value)} slotProps={{ htmlInput: { dir: 'ltr' } }} />
          <FormGroup>
            {(events.data ?? []).map((ev) => (
              <FormControlLabel key={ev} control={<Checkbox checked={chosen.includes(ev)} onChange={(e) => setChosen(e.target.checked ? [...chosen, ev] : chosen.filter((x) => x !== ev))} />}
                label={<><bdi dir="ltr">{ev}</bdi> <Typography component="span" variant="body2" color="text.secondary">— {t(`integrations.event.${ev.replace('.', '_')}`)}</Typography></>} />
            ))}
          </FormGroup>
          <Typography variant="body2" color="text.secondary">{t('integrations.signatureHelp')}</Typography>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!name.trim() || chosen.length === 0} loading={save.isPending} onClick={() => save.mutate()}>{t('integrations.create')}</Button>
      </DialogActions>
    </Dialog>
  );
}

function DeliveriesDialog({ hook, onClose }: { hook: WebhookEndpoint; onClose: () => void }) {
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['deliveries', hook.id], queryFn: () => platformApi.deliveries(hook.id), refetchInterval: 5000 });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{t('integrations.deliveries')}: {hook.name}</DialogTitle>
      <DialogContent>
        <Table size="small">
          <TableHead><TableRow><TableCell>{t('integrations.when')}</TableCell><TableCell>{t('integrations.eventColumn')}</TableCell><TableCell>{t('integrations.result')}</TableCell></TableRow></TableHead>
          <TableBody>
            {(q.data ?? []).map((d) => (
              <TableRow key={d.id}>
                <TableCell>{formatDateTime(d.createdAt, i18n.language)}</TableCell>
                <TableCell><bdi dir="ltr">{d.event}</bdi></TableCell>
                <TableCell>
                  <Chip size="small" color={d.status === 'DELIVERED' ? 'success' : d.status === 'FAILED' ? 'error' : 'default'} label={t(`integrations.delivery.${d.status}`)} />
                  {' '}{d.responseCode ? `HTTP ${d.responseCode}` : d.error ?? ''}{d.attempts > 1 ? ` · ${t('integrations.attempts', { n: d.attempts })}` : ''}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </DialogContent>
      <DialogActions><Button onClick={onClose}>{t('common.close')}</Button></DialogActions>
    </Dialog>
  );
}
