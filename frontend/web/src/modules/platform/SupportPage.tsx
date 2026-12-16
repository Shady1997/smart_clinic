import { useState } from 'react';
import {
  Alert, Box, Button, Card, CardActionArea, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField,
  ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { platformApi, type Ticket, type TicketStatus } from './platformApi';

const STATUS_COLOR: Record<TicketStatus, 'warning' | 'info' | 'success' | 'default'> = { OPEN: 'warning', WAITING_FOR_CLINIC: 'info', RESOLVED: 'success', CLOSED: 'default' };

function Conversation({ ticket }: { ticket: Ticket }) {
  const { i18n } = useTranslation();
  return (
    <Stack spacing={1.25}>
      {ticket.messages.map((m, i) => (
        <Box key={i} sx={{ alignSelf: m.fromSupport ? 'flex-start' : 'flex-end', maxWidth: '85%', p: 1.25, borderRadius: 2, bgcolor: m.fromSupport ? 'action.hover' : 'primary.main',
          color: m.fromSupport ? 'text.primary' : 'primary.contrastText' }}>
          <Typography variant="caption" sx={{ opacity: 0.8 }}>{m.authorName} · {formatDateTime(m.at, i18n.language)}</Typography>
          <Typography sx={{ whiteSpace: 'pre-wrap' }}>{m.text}</Typography>
        </Box>
      ))}
    </Stack>
  );
}

/** Help from the Smart Clinic team. */
export function SupportPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { organization } = useWorkspace();
  const list = useQuery({ queryKey: ['tickets', organization?.id], queryFn: platformApi.tickets, enabled: !!organization });
  const [creating, setCreating] = useState(false);
  const [open, setOpen] = useState<string | null>(null);
  return (
    <>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('support.title')}</Typography>
        <Button variant="contained" startIcon={<Add />} onClick={() => setCreating(true)}>{t('support.new')}</Button>
      </Stack>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('support.intro')}</Typography>
      <ErrorAlert error={list.error} />
      {list.isSuccess && list.data.length === 0 && <Typography color="text.secondary">{t('support.none')}</Typography>}
      <Stack spacing={1}>
        {(list.data ?? []).map((tk) => (
          <Card key={tk.id}><CardActionArea onClick={() => setOpen(tk.id)}><CardContent>
            <Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
              <Typography sx={{ fontWeight: 700, flex: 1 }}>{tk.subject}</Typography>
              {tk.unreadByClinic && <Chip size="small" color="primary" label={t('support.newReply')} />}
              <Chip size="small" color={STATUS_COLOR[tk.status]} label={t(`support.status.${tk.status}`)} />
            </Stack>
            <Typography variant="body2" color="text.secondary"><bdi dir="ltr">{tk.number}</bdi> · {t(`support.category.${tk.category}`)} · {formatDateTime(tk.lastActivityAt, i18n.language)}</Typography>
          </CardContent></CardActionArea></Card>
        ))}
      </Stack>
      {creating && <NewTicketDialog onClose={() => setCreating(false)} onCreated={() => { setCreating(false); void qc.invalidateQueries({ queryKey: ['tickets'] }); }} />}
      {open && <TicketDialog id={open} onClose={() => { setOpen(null); void qc.invalidateQueries({ queryKey: ['tickets'] }); }} />}
    </>
  );
}

function NewTicketDialog({ onClose, onCreated }: { onClose: () => void; onCreated: () => void }) {
  const { t } = useTranslation();
  const [f, setF] = useState({ subject: '', category: 'TECHNICAL' as Ticket['category'], urgent: false, text: '' });
  const m = useMutation({ mutationFn: () => platformApi.openTicket({ subject: f.subject, category: f.category, priority: f.urgent ? 'URGENT' : 'NORMAL', text: f.text }), onSuccess: onCreated });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{t('support.new')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error} />
          <Alert severity="warning">{t('support.noPatientData')}</Alert>
          <TextField label={t('support.subject')} value={f.subject} onChange={(e) => setF({ ...f, subject: e.target.value })} autoFocus />
          <TextField select label={t('support.categoryLabel')} value={f.category} onChange={(e) => setF({ ...f, category: e.target.value as Ticket['category'] })}>
            {(['TECHNICAL', 'BILLING', 'ACCOUNT', 'FEATURE_REQUEST', 'OTHER'] as const).map((c) => <MenuItem key={c} value={c}>{t(`support.category.${c}`)}</MenuItem>)}
          </TextField>
          <ToggleButtonGroup size="small" exclusive value={f.urgent ? 'u' : 'n'} onChange={(_, v) => v && setF({ ...f, urgent: v === 'u' })}>
            <ToggleButton value="n">{t('support.normal')}</ToggleButton>
            <ToggleButton value="u">{t('support.urgent')}</ToggleButton>
          </ToggleButtonGroup>
          <TextField label={t('support.message')} value={f.text} onChange={(e) => setF({ ...f, text: e.target.value })} multiline minRows={5} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!f.subject.trim() || !f.text.trim()} loading={m.isPending} onClick={() => m.mutate()}>{t('support.send')}</Button>
      </DialogActions>
    </Dialog>
  );
}

function TicketDialog({ id, onClose }: { id: string; onClose: () => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['ticket', id], queryFn: () => platformApi.ticket(id) });
  const [text, setText] = useState('');
  const reply = useMutation({ mutationFn: (resolved: boolean) => platformApi.replyTicket(id, text || t('support.thanksResolved'), resolved),
    onSuccess: (tk) => { setText(''); qc.setQueryData(['ticket', id], tk); } });
  const tk = q.data;
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{tk?.subject} <Typography component="span" color="text.secondary"><bdi dir="ltr">{tk?.number}</bdi></Typography></DialogTitle>
      <DialogContent>
        <ErrorAlert error={q.error ?? reply.error} />
        {tk && <Conversation ticket={tk} />}
        {tk && tk.status !== 'CLOSED' && <TextField sx={{ mt: 2 }} fullWidth multiline minRows={3} label={t('support.reply')} value={text} onChange={(e) => setText(e.target.value)} />}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.close')}</Button>
        {tk && tk.status !== 'CLOSED' && tk.status !== 'RESOLVED' && <Button onClick={() => reply.mutate(true)}>{t('support.markResolved')}</Button>}
        {tk && tk.status !== 'CLOSED' && <Button variant="contained" disabled={!text.trim()} loading={reply.isPending} onClick={() => reply.mutate(false)}>{t('support.send')}</Button>}
      </DialogActions>
    </Dialog>
  );
}

/** Platform team: every clinic's tickets. */
export function AdminSupportPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const [closed, setClosed] = useState(false);
  const [open, setOpen] = useState<string | null>(null);
  const list = useQuery({ queryKey: ['admin-tickets', closed], queryFn: () => platformApi.adminTickets(closed) });
  return (
    <>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 2 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('support.adminTitle')}</Typography>
        <ToggleButtonGroup size="small" exclusive value={closed ? 'c' : 'o'} onChange={(_, v) => v && setClosed(v === 'c')}>
          <ToggleButton value="o">{t('support.openTickets')}</ToggleButton>
          <ToggleButton value="c">{t('support.closedTickets')}</ToggleButton>
        </ToggleButtonGroup>
      </Stack>
      <ErrorAlert error={list.error} />
      <Stack spacing={1}>
        {(list.data ?? []).map((tk) => (
          <Card key={tk.id}><CardActionArea onClick={() => setOpen(tk.id)}><CardContent>
            <Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
              <Typography sx={{ fontWeight: 700, flex: 1 }}>{tk.subject}</Typography>
              {tk.priority === 'URGENT' && <Chip size="small" color="error" label={t('support.urgent')} />}
              {tk.unreadBySupport && <Chip size="small" color="primary" label={t('support.newReply')} />}
              <Chip size="small" color={STATUS_COLOR[tk.status]} label={t(`support.status.${tk.status}`)} />
            </Stack>
            <Typography variant="body2" color="text.secondary">{tk.organizationName} · {tk.createdByName} · <bdi dir="ltr">{tk.number}</bdi> · {formatDateTime(tk.lastActivityAt, i18n.language)}</Typography>
          </CardContent></CardActionArea></Card>
        ))}
      </Stack>
      {open && <AdminTicketDialog id={open} onClose={() => { setOpen(null); void qc.invalidateQueries({ queryKey: ['admin-tickets'] }); }} />}
    </>
  );
}

function AdminTicketDialog({ id, onClose }: { id: string; onClose: () => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['admin-ticket', id], queryFn: () => platformApi.adminTicket(id) });
  const [text, setText] = useState('');
  const [status, setStatus] = useState<TicketStatus>('WAITING_FOR_CLINIC');
  const reply = useMutation({ mutationFn: () => platformApi.adminReply(id, text, status), onSuccess: (tk) => { setText(''); qc.setQueryData(['admin-ticket', id], tk); } });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{q.data?.subject} <Typography component="span" color="text.secondary">· {q.data?.organizationName}</Typography></DialogTitle>
      <DialogContent>
        <ErrorAlert error={q.error ?? reply.error} />
        {q.data && <Conversation ticket={q.data} />}
        <TextField sx={{ mt: 2 }} fullWidth multiline minRows={3} label={t('support.reply')} value={text} onChange={(e) => setText(e.target.value)} />
        <TextField sx={{ mt: 2 }} select label={t('support.statusLabel')} value={status} onChange={(e) => setStatus(e.target.value as TicketStatus)}>
          {(['OPEN', 'WAITING_FOR_CLINIC', 'RESOLVED', 'CLOSED'] as const).map((s) => <MenuItem key={s} value={s}>{t(`support.status.${s}`)}</MenuItem>)}
        </TextField>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.close')}</Button>
        <Button variant="contained" loading={reply.isPending} onClick={() => reply.mutate()}>{t('support.send')}</Button>
      </DialogActions>
    </Dialog>
  );
}
