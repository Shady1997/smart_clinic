import { useMemo, useState } from 'react';
import {
  Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, InputAdornment, Menu, MenuItem,
  Skeleton, Stack, Table, TableBody, TableCell, TableHead, TableRow, TextField, ToggleButton, ToggleButtonGroup, Typography, alpha, useTheme,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import MoreVert from '@mui/icons-material/MoreVert';
import SearchOutlined from '@mui/icons-material/SearchOutlined';
import Inventory2Outlined from '@mui/icons-material/Inventory2Outlined';
import WarningAmberOutlined from '@mui/icons-material/WarningAmberOutlined';
import EventBusyOutlined from '@mui/icons-material/EventBusyOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate, formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { inventoryApi, type ItemInput, type StockItemView, type StockKind } from './inventoryApi';
import { OrdersTab, SuppliersTab, TransfersTab } from './PurchasingTabs';
import { Tab, Tabs } from '@mui/material';

type Action = 'receive' | 'dispense' | 'adjust' | 'edit' | 'history';

/** Clinic stock: medicines and supplies in batches with expiry, low-stock and expiry warnings, earliest-expiry-first use. */
export function InventoryPage() {
  const { t, i18n } = useTranslation();
  const theme = useTheme();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const canManage = useCan('INVENTORY_MANAGE');
  const q = useQuery({ queryKey: ['inventory', clinic?.id], queryFn: inventoryApi.list, enabled: !!clinic });
  const [filter, setFilter] = useState<'all' | 'low' | 'expiring' | 'expired'>('all');
  const [search, setSearch] = useState('');
  const [adding, setAdding] = useState(false);
  const [act, setAct] = useState<{ kind: Action; v: StockItemView } | null>(null);
  const [menu, setMenu] = useState<{ el: HTMLElement; v: StockItemView } | null>(null);
  const refresh = () => void qc.invalidateQueries({ queryKey: ['inventory'] });
  const removeExpired = useMutation({ mutationFn: (id: string) => inventoryApi.removeExpired(id), onSuccess: refresh });
  const archive = useMutation({ mutationFn: (id: string) => inventoryApi.archive(id), onSuccess: refresh });
  const d = q.data;
  const items = useMemo(() => (d?.items ?? []).filter((v) => (filter === 'all' || (filter === 'low' && v.low) || (filter === 'expiring' && v.expiringSoon > 0) || (filter === 'expired' && v.expired > 0))
    && (!search.trim() || v.item.name.toLowerCase().includes(search.trim().toLowerCase()))), [d, filter, search]);
  const pal = theme.palette;
  const [section, setSection] = useState<'stock' | 'orders' | 'suppliers' | 'transfers'>('stock');

  return (
    <>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 2, gap: 1, flexWrap: 'wrap' }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('stock.title')}</Typography>
        {canManage && section === 'stock' && <Button variant="contained" startIcon={<Add />} onClick={() => setAdding(true)}>{t('stock.add')}</Button>}
      </Stack>
      <Tabs value={section} onChange={(_, v) => setSection(v)} variant="scrollable" allowScrollButtonsMobile sx={{ mb: 2, borderBottom: 1, borderColor: 'divider' }}>
        {(['stock', 'orders', 'suppliers', 'transfers'] as const).map((k) => <Tab key={k} value={k} label={t(`purchasing.tab.${k}`)} />)}
      </Tabs>
      {section === 'orders' && <OrdersTab />}
      {section === 'suppliers' && <SuppliersTab />}
      {section === 'transfers' && <TransfersTab />}
      {section === 'stock' && <>
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))', mb: 2 }}>
        {[
          { k: 'all', icon: <Inventory2Outlined />, color: pal.primary.main, n: d?.items.length },
          { k: 'low', icon: <WarningAmberOutlined />, color: pal.warning.main, n: d?.lowCount },
          { k: 'expiring', icon: <EventBusyOutlined />, color: pal.info.main, n: d?.expiringCount },
          { k: 'expired', icon: <EventBusyOutlined />, color: pal.error.main, n: d?.expiredCount },
        ].map((c) => (
          <Card key={c.k} onClick={() => setFilter(c.k as typeof filter)} sx={{ cursor: 'pointer', borderTop: 3, borderTopColor: c.color, outline: filter === c.k ? 2 : 0, outlineColor: c.color }}>
            <CardContent sx={{ display: 'flex', gap: 1.5, alignItems: 'center' }}>
              <Box sx={{ width: 44, height: 44, borderRadius: 2.5, display: 'grid', placeItems: 'center', bgcolor: alpha(c.color, 0.14), color: c.color }}>{c.icon}</Box>
              <Box>
                <Typography variant="body2" color="text.secondary">{t(`stock.card.${c.k}`)}</Typography>
                {q.isPending ? <Skeleton width={40} /> : <Typography sx={{ fontSize: 24, fontWeight: 700 }}>{c.n ?? 0}</Typography>}
              </Box>
            </CardContent>
          </Card>
        ))}
      </Box>
      <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ gap: 1.5, mb: 1.5 }}>
        <TextField size="small" placeholder={t('stock.search')} value={search} onChange={(e) => setSearch(e.target.value)} sx={{ maxWidth: 320 }}
          slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchOutlined /></InputAdornment> } }} />
        <ToggleButtonGroup size="small" exclusive value={filter} onChange={(_, v) => v && setFilter(v)}>
          {(['all', 'low', 'expiring', 'expired'] as const).map((f) => <ToggleButton key={f} value={f}>{t(`stock.card.${f}`)}</ToggleButton>)}
        </ToggleButtonGroup>
      </Stack>
      <ErrorAlert error={q.error ?? removeExpired.error ?? archive.error} />
      <Card>
        <Box sx={{ overflowX: 'auto' }}>
          <Table>
            <TableHead>
              <TableRow>
                <TableCell>{t('stock.item')}</TableCell><TableCell>{t('stock.available')}</TableCell><TableCell>{t('stock.nextExpiry')}</TableCell>
                <TableCell>{t('stock.status')}</TableCell><TableCell align="right" />
              </TableRow>
            </TableHead>
            <TableBody>
              {q.isPending && [0, 1, 2].map((i) => <TableRow key={i}><TableCell colSpan={5}><Skeleton /></TableCell></TableRow>)}
              {q.isSuccess && items.length === 0 && <TableRow><TableCell colSpan={5} sx={{ color: 'text.secondary', py: 4, textAlign: 'center' }}>{d!.items.length ? t('stock.noMatch') : t('stock.empty')}</TableCell></TableRow>}
              {items.map((v) => (
                <TableRow key={v.item.id} hover>
                  <TableCell>
                    <Typography sx={{ fontWeight: 600 }}><bdi>{v.item.name}</bdi></Typography>
                    <Typography variant="caption" color="text.secondary">{t(`stock.kind.${v.item.kind}`)}{v.item.unit ? ` · ${v.item.unit}` : ''} · {t('stock.reorderAt', { n: v.item.reorderLevel })}</Typography>
                  </TableCell>
                  <TableCell><Typography sx={{ fontWeight: 700, color: v.low ? 'warning.main' : undefined }}>{v.available}</Typography></TableCell>
                  <TableCell>{v.nextExpiry ? formatDate(v.nextExpiry, i18n.language) : '—'}</TableCell>
                  <TableCell>
                    <Stack direction="row" sx={{ gap: 0.5, flexWrap: 'wrap' }}>
                      {v.low && <Chip size="small" color="warning" label={v.available === 0 ? t('stock.out') : t('stock.low')} />}
                      {v.expiringSoon > 0 && <Chip size="small" color="info" variant="outlined" label={t('stock.expiringN', { n: v.expiringSoon })} />}
                      {v.expired > 0 && <Chip size="small" color="error" label={t('stock.expiredN', { n: v.expired })} />}
                      {!v.low && !v.expiringSoon && !v.expired && <Chip size="small" color="success" variant="outlined" label={t('stock.ok')} />}
                    </Stack>
                  </TableCell>
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                    {canManage && <Button size="small" onClick={() => setAct({ kind: 'receive', v })}>{t('stock.receive')}</Button>}
                    {canManage && <Button size="small" disabled={v.available === 0} onClick={() => setAct({ kind: 'dispense', v })}>{t('stock.dispense')}</Button>}
                    <IconButton size="small" aria-label={t('clinical.actions')} onClick={(e) => setMenu({ el: e.currentTarget, v })}><MoreVert fontSize="small" /></IconButton>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Box>
      </Card>
      <Menu anchorEl={menu?.el} open={!!menu} onClose={() => setMenu(null)}>
        {menu && <MenuItem onClick={() => { setAct({ kind: 'history', v: menu.v }); setMenu(null); }}>{t('stock.history')}</MenuItem>}
        {menu && canManage && <MenuItem onClick={() => { setAct({ kind: 'adjust', v: menu.v }); setMenu(null); }}>{t('stock.adjust')}</MenuItem>}
        {menu && canManage && <MenuItem onClick={() => { setAct({ kind: 'edit', v: menu.v }); setMenu(null); }}>{t('stock.edit')}</MenuItem>}
        {menu && canManage && menu.v.expired > 0 && <MenuItem onClick={() => { removeExpired.mutate(menu.v.item.id); setMenu(null); }}>{t('stock.removeExpired')}</MenuItem>}
        {menu && canManage && <MenuItem sx={{ color: 'error.main' }} onClick={() => { archive.mutate(menu.v.item.id); setMenu(null); }}>{t('stock.archive')}</MenuItem>}
      </Menu>
      {adding && <ItemDialog onClose={() => setAdding(false)} onDone={() => { setAdding(false); refresh(); }} />}
      {act?.kind === 'edit' && <ItemDialog v={act.v} onClose={() => setAct(null)} onDone={() => { setAct(null); refresh(); }} />}
      {act && (act.kind === 'receive' || act.kind === 'dispense' || act.kind === 'adjust') && <MoveDialog kind={act.kind} v={act.v} onClose={() => setAct(null)} onDone={() => { setAct(null); refresh(); }} />}
      {act?.kind === 'history' && <HistoryDialog v={act.v} onClose={() => setAct(null)} />}
      </>}
    </>
  );
}

function ItemDialog({ v, onClose, onDone }: { v?: StockItemView; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation();
  const [f, setF] = useState<ItemInput>({ name: v?.item.name ?? '', kind: v?.item.kind ?? 'MEDICINE', unit: v?.item.unit ?? '', reorderLevel: v?.item.reorderLevel ?? 5 });
  const m = useMutation({ mutationFn: () => (v ? inventoryApi.update(v.item.id, f) : inventoryApi.create(f)), onSuccess: onDone });
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{v ? t('stock.edit') : t('stock.add')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <TextField autoFocus label={t('stock.name')} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} slotProps={{ htmlInput: { dir: 'auto' } }} />
          <TextField select label={t('stock.kindLabel')} value={f.kind} onChange={(e) => setF({ ...f, kind: e.target.value as StockKind })}>
            {(['MEDICINE', 'SUPPLY', 'EQUIPMENT'] as const).map((k) => <MenuItem key={k} value={k}>{t(`stock.kind.${k}`)}</MenuItem>)}
          </TextField>
          <TextField label={t('stock.unit')} placeholder={t('stock.unitPh')} value={f.unit} onChange={(e) => setF({ ...f, unit: e.target.value })} />
          <TextField label={t('stock.reorderLevel')} helperText={t('stock.reorderHint')} value={f.reorderLevel ?? ''} onChange={(e) => setF({ ...f, reorderLevel: Number(e.target.value.replace(/\D/g, '')) || 0 })}
            slotProps={{ htmlInput: { inputMode: 'numeric', dir: 'ltr' } }} />
          <ErrorAlert error={m.error} />
        </Stack>
      </DialogContent>
      <DialogActions><Button onClick={onClose}>{t('common.cancel')}</Button><Button variant="contained" disabled={!f.name.trim()} loading={m.isPending} onClick={() => m.mutate()}>{t('common.save')}</Button></DialogActions>
    </Dialog>
  );
}

function MoveDialog({ kind, v, onClose, onDone }: { kind: 'receive' | 'dispense' | 'adjust'; v: StockItemView; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation();
  const [qty, setQty] = useState('');
  const [batch, setBatch] = useState('');
  const [expiry, setExpiry] = useState('');
  const [reason, setReason] = useState('');
  const n = Number(qty.replace(/[٠-٩]/g, (d) => String('٠١٢٣٤٥٦٧٨٩'.indexOf(d))).replace('−', '-'));
  const ok = Number.isInteger(n) && n !== 0 && (kind === 'adjust' ? reason.trim().length > 0 : n > 0);
  const m = useMutation({
    mutationFn: () => kind === 'receive' ? inventoryApi.receive(v.item.id, n, batch.trim(), expiry) : kind === 'dispense' ? inventoryApi.dispense(v.item.id, n, reason.trim() || undefined) : inventoryApi.adjust(v.item.id, n, reason.trim()),
    onSuccess: onDone,
  });
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{t(`stock.${kind}`)}: <bdi>{v.item.name}</bdi></DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <Typography variant="body2" color="text.secondary">{t('stock.nowAvailable', { n: v.available })}</Typography>
          <TextField autoFocus label={kind === 'adjust' ? t('stock.adjustQty') : t('stock.quantity')} value={qty} onChange={(e) => setQty(e.target.value)}
            helperText={kind === 'adjust' ? t('stock.adjustHint') : kind === 'dispense' ? t('stock.dispenseHint') : undefined}
            slotProps={{ htmlInput: { inputMode: 'numeric', dir: 'ltr' } }} />
          {kind === 'receive' && <TextField label={t('stock.batchNo')} value={batch} onChange={(e) => setBatch(e.target.value)} slotProps={{ htmlInput: { dir: 'ltr' } }} />}
          {kind === 'receive' && <TextField type="date" label={t('stock.expiry')} value={expiry} onChange={(e) => setExpiry(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />}
          {kind !== 'receive' && <TextField label={kind === 'adjust' ? t('loyalty.reason') : t('stock.dispenseReason')} value={reason} onChange={(e) => setReason(e.target.value)} required={kind === 'adjust'} />}
          <ErrorAlert error={m.error} />
        </Stack>
      </DialogContent>
      <DialogActions><Button onClick={onClose}>{t('common.cancel')}</Button><Button variant="contained" disabled={!ok} loading={m.isPending} onClick={() => m.mutate()}>{t('common.save')}</Button></DialogActions>
    </Dialog>
  );
}

function HistoryDialog({ v, onClose }: { v: StockItemView; onClose: () => void }) {
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['stock-moves', v.item.id], queryFn: () => inventoryApi.movements(v.item.id) });
  return (
    <Dialog open onClose={onClose} maxWidth="md" fullWidth>
      <DialogTitle>{t('stock.history')}: <bdi>{v.item.name}</bdi></DialogTitle>
      <DialogContent>
        <Typography variant="body2" sx={{ fontWeight: 600, mb: 1 }}>{t('stock.batches')}</Typography>
        <Stack direction="row" sx={{ gap: 1, flexWrap: 'wrap', mb: 2 }}>
          {v.item.batches.length === 0 && <Typography variant="body2" color="text.secondary">—</Typography>}
          {v.item.batches.map((b, i) => <Chip key={i} variant="outlined" label={`${b.batchNo ?? t('stock.noBatch')} · ${b.quantity} · ${b.expiry ? formatDate(b.expiry, i18n.language) : t('stock.noExpiry')}`} />)}
        </Stack>
        <ErrorAlert error={q.error} />
        <Table size="small">
          <TableHead><TableRow><TableCell>{t('stock.when')}</TableCell><TableCell>{t('stock.what')}</TableCell><TableCell>{t('stock.quantity')}</TableCell><TableCell>{t('stock.balance')}</TableCell><TableCell>{t('stock.by')}</TableCell></TableRow></TableHead>
          <TableBody>
            {(q.data ?? []).map((m) => (
              <TableRow key={m.id}>
                <TableCell>{formatDateTime(m.at, i18n.language)}</TableCell>
                <TableCell>{t(`stock.move.${m.type}`)}{m.reason ? ` — ${m.reason}` : ''}{m.batchNo ? ` (${m.batchNo})` : ''}</TableCell>
                <TableCell sx={{ color: m.quantity > 0 ? 'success.main' : 'error.main', fontWeight: 700 }}><bdi dir="ltr">{m.quantity > 0 ? `+${m.quantity}` : m.quantity}</bdi></TableCell>
                <TableCell>{m.balanceAfter}</TableCell>
                <TableCell>{m.byName}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </DialogContent>
      <DialogActions><Button onClick={onClose}>{t('common.close')}</Button></DialogActions>
    </Dialog>
  );
}
