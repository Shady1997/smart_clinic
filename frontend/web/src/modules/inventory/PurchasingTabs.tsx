import { useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, MenuItem, Paper, Stack, Table,
  TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import DeleteOutlineOutlined from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate, formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { formatMoney } from '@/modules/payments/money';
import { inventoryApi } from './inventoryApi';
import { purchasingApi, type PoStatus, type PurchaseOrder, type Supplier, type SupplierInput } from './purchasingApi';

const PO_COLOR: Record<PoStatus, 'default' | 'info' | 'warning' | 'success' | 'error'> = {
  DRAFT: 'default', ORDERED: 'info', PARTLY_RECEIVED: 'warning', RECEIVED: 'success', CANCELLED: 'error',
};
const toMinor = (s: string) => Math.round(Number(s.replace(',', '.') || '0') * 100);

export function SuppliersTab() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const canManage = useCan('INVENTORY_MANAGE');
  const q = useQuery({ queryKey: ['suppliers', clinic?.id], queryFn: purchasingApi.suppliers, enabled: !!clinic });
  const [edit, setEdit] = useState<Supplier | 'new' | null>(null);
  const archive = useMutation({ mutationFn: purchasingApi.archiveSupplier, onSuccess: () => void qc.invalidateQueries({ queryKey: ['suppliers'] }) });
  return (
    <>
      <Stack direction="row" sx={{ mb: 1.5, alignItems: 'center' }}>
        <Typography color="text.secondary" sx={{ flex: 1 }}>{t('purchasing.suppliersIntro')}</Typography>
        {canManage && <Button variant="contained" startIcon={<Add />} onClick={() => setEdit('new')}>{t('purchasing.addSupplier')}</Button>}
      </Stack>
      <ErrorAlert error={q.error ?? archive.error} />
      {q.isSuccess && q.data.length === 0 && <Paper variant="outlined" sx={{ p: 4, color: 'text.secondary' }}>{t('purchasing.noSuppliers')}</Paper>}
      <Box sx={{ display: 'grid', gap: 1.5, gridTemplateColumns: 'repeat(auto-fill, minmax(280px, 1fr))' }}>
        {(q.data ?? []).map((s) => (
          <Card key={s.id}><CardContent>
            <Typography sx={{ fontWeight: 700 }}>{s.name}</Typography>
            {s.contactName && <Typography variant="body2">{s.contactName}</Typography>}
            {s.phone && <Typography variant="body2"><bdi dir="ltr">{s.phone}</bdi></Typography>}
            {s.email && <Typography variant="body2"><bdi dir="ltr">{s.email}</bdi></Typography>}
            {canManage && <Stack direction="row" sx={{ mt: 1, gap: 1 }}>
              <Button size="small" onClick={() => setEdit(s)}>{t('common.edit')}</Button>
              <Button size="small" color="error" onClick={() => archive.mutate(s.id)}>{t('common.remove')}</Button>
            </Stack>}
          </CardContent></Card>
        ))}
      </Box>
      {edit && <SupplierDialog supplier={edit === 'new' ? undefined : edit} onClose={() => setEdit(null)} onSaved={() => { setEdit(null); void qc.invalidateQueries({ queryKey: ['suppliers'] }); }} />}
    </>
  );
}

function SupplierDialog({ supplier, onClose, onSaved }: { supplier?: Supplier; onClose: () => void; onSaved: () => void }) {
  const { t } = useTranslation();
  const [f, setF] = useState<SupplierInput>({ name: supplier?.name ?? '', contactName: supplier?.contactName ?? '', phone: supplier?.phone ?? '',
    email: supplier?.email ?? '', taxId: supplier?.taxId ?? '', address: supplier?.address ?? '', note: supplier?.note ?? '' });
  const save = useMutation({ mutationFn: () => (supplier ? purchasingApi.saveSupplier(supplier.id, f) : purchasingApi.addSupplier(f)), onSuccess: onSaved });
  const set = (k: keyof SupplierInput) => (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...f, [k]: e.target.value });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{supplier ? supplier.name : t('purchasing.addSupplier')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          <TextField label={t('purchasing.supplierName')} value={f.name} onChange={set('name')} autoFocus />
          <TextField label={t('purchasing.contactName')} value={f.contactName} onChange={set('contactName')} />
          <Stack direction="row" spacing={1.5}>
            <TextField label={t('patients.phone')} value={f.phone} onChange={set('phone')} fullWidth />
            <TextField label={t('patients.email')} value={f.email} onChange={set('email')} fullWidth />
          </Stack>
          <TextField label={t('purchasing.taxId')} value={f.taxId} onChange={set('taxId')} />
          <TextField label={t('purchasing.address')} value={f.address} onChange={set('address')} />
          <TextField label={t('purchasing.note')} value={f.note} onChange={set('note')} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!f.name.trim()} loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}

export function OrdersTab() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const canManage = useCan('INVENTORY_MANAGE');
  const currency = clinic?.currency ?? 'EGP';
  const q = useQuery({ queryKey: ['purchase-orders', clinic?.id], queryFn: () => purchasingApi.orders(false), enabled: !!clinic });
  const sug = useQuery({ queryKey: ['po-suggestions', clinic?.id], queryFn: purchasingApi.suggestions, enabled: !!clinic && canManage });
  const [edit, setEdit] = useState<PurchaseOrder | 'new' | 'suggested' | null>(null);
  const [receiving, setReceiving] = useState<PurchaseOrder | null>(null);
  const refresh = () => { void qc.invalidateQueries({ queryKey: ['purchase-orders'] }); void qc.invalidateQueries({ queryKey: ['inventory'] }); void qc.invalidateQueries({ queryKey: ['po-suggestions'] }); };
  const place = useMutation({ mutationFn: purchasingApi.place, onSuccess: refresh });
  const cancel = useMutation({ mutationFn: purchasingApi.cancel, onSuccess: refresh });
  return (
    <>
      <Stack direction="row" sx={{ mb: 1.5, alignItems: 'center', gap: 1 }}>
        <Typography color="text.secondary" sx={{ flex: 1 }}>{t('purchasing.ordersIntro')}</Typography>
        {canManage && <Button variant="contained" startIcon={<Add />} onClick={() => setEdit('new')}>{t('purchasing.newOrder')}</Button>}
      </Stack>
      {(sug.data?.length ?? 0) > 0 && (
        <Alert severity="info" sx={{ mb: 1.5 }} action={<Button color="inherit" size="small" onClick={() => setEdit('suggested')}>{t('purchasing.orderLow')}</Button>}>
          {t('purchasing.lowItems', { count: sug.data!.length })}
        </Alert>
      )}
      <ErrorAlert error={q.error ?? place.error ?? cancel.error} />
      {q.isSuccess && q.data.length === 0 && <Paper variant="outlined" sx={{ p: 4, color: 'text.secondary' }}>{t('purchasing.noOrders')}</Paper>}
      <Stack spacing={1.25}>
        {(q.data ?? []).map((o) => (
          <Card key={o.id}><CardContent>
            <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ gap: 1.5, alignItems: { sm: 'center' } }}>
              <Box sx={{ flex: 1 }}>
                <Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
                  <Typography sx={{ fontWeight: 700 }}>{o.supplierName}</Typography>
                  {o.number && <Typography color="text.secondary"><bdi dir="ltr">{o.number}</bdi></Typography>}
                  <Chip size="small" color={PO_COLOR[o.status]} label={t(`purchasing.status.${o.status}`)} />
                </Stack>
                <Typography variant="body2" color="text.secondary">
                  {o.lines.map((l) => `${l.itemName} × ${l.quantity}${l.received ? ` (${l.received} ✓)` : ''}`).join(' · ')}
                </Typography>
                <Typography variant="body2">{formatMoney(o.totalMinor, currency, i18n.language)}{o.expectedOn && ` · ${t('purchasing.expected')} ${formatDate(o.expectedOn, i18n.language)}`}</Typography>
              </Box>
              {canManage && o.status === 'DRAFT' && <>
                <Button onClick={() => setEdit(o)}>{t('common.edit')}</Button>
                <Button variant="contained" loading={place.isPending} onClick={() => place.mutate(o.id)}>{t('purchasing.place')}</Button>
              </>}
              {canManage && (o.status === 'ORDERED' || o.status === 'PARTLY_RECEIVED') && <Button variant="contained" onClick={() => setReceiving(o)}>{t('purchasing.receive')}</Button>}
              {canManage && (o.status === 'DRAFT' || o.status === 'ORDERED') && <Button color="error" onClick={() => cancel.mutate(o.id)}>{t('purchasing.cancel')}</Button>}
            </Stack>
          </CardContent></Card>
        ))}
      </Stack>
      {edit && <OrderDialog order={typeof edit === 'object' ? edit : undefined} suggested={edit === 'suggested'} onClose={() => setEdit(null)} onSaved={() => { setEdit(null); refresh(); }} />}
      {receiving && <ReceiveDialog order={receiving} onClose={() => setReceiving(null)} onSaved={() => { setReceiving(null); refresh(); }} />}
    </>
  );
}

function OrderDialog({ order, suggested, onClose, onSaved }: { order?: PurchaseOrder; suggested: boolean; onClose: () => void; onSaved: () => void }) {
  const { t } = useTranslation();
  const suppliers = useQuery({ queryKey: ['suppliers'], queryFn: purchasingApi.suppliers });
  const items = useQuery({ queryKey: ['inventory'], queryFn: inventoryApi.list });
  const sug = useQuery({ queryKey: ['po-suggestions'], queryFn: purchasingApi.suggestions, enabled: suggested });
  const [supplierId, setSupplierId] = useState(order?.supplierId ?? '');
  const [expectedOn, setExpectedOn] = useState(order?.expectedOn ?? '');
  const [lines, setLines] = useState<{ itemId: string; quantity: string; cost: string }[] | null>(
    order ? order.lines.map((l) => ({ itemId: l.itemId, quantity: String(l.quantity), cost: (l.unitCostMinor / 100).toString() })) : suggested ? null : [{ itemId: '', quantity: '1', cost: '' }]);
  const rows = lines ?? (sug.data ?? []).map((s) => ({ itemId: s.itemId, quantity: String(s.suggested), cost: s.lastCostMinor ? (s.lastCostMinor / 100).toString() : '' }));
  const body = () => ({ supplierId, expectedOn: expectedOn || undefined, lines: rows.filter((l) => l.itemId).map((l) => ({ itemId: l.itemId, quantity: Number(l.quantity), unitCostMinor: toMinor(l.cost) })) });
  const save = useMutation({ mutationFn: () => (order ? purchasingApi.update(order.id, body()) : purchasingApi.create(body())), onSuccess: onSaved });
  const upd = (i: number, k: 'itemId' | 'quantity' | 'cost', v: string) => setLines(rows.map((l, j) => (j === i ? { ...l, [k]: v } : l)));
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{order ? t('purchasing.editOrder') : t('purchasing.newOrder')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          {suppliers.isSuccess && suppliers.data.length === 0 && <Alert severity="info">{t('purchasing.addSupplierFirst')}</Alert>}
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5}>
            <TextField select label={t('purchasing.supplier')} value={supplierId} onChange={(e) => setSupplierId(e.target.value)} fullWidth>
              {(suppliers.data ?? []).map((s) => <MenuItem key={s.id} value={s.id}>{s.name}</MenuItem>)}
            </TextField>
            <TextField type="date" label={t('purchasing.expected')} value={expectedOn} onChange={(e) => setExpectedOn(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} fullWidth />
          </Stack>
          <Table size="small">
            <TableHead><TableRow><TableCell>{t('stock.item')}</TableCell><TableCell>{t('purchasing.qty')}</TableCell><TableCell>{t('purchasing.unitCost')}</TableCell><TableCell /></TableRow></TableHead>
            <TableBody>
              {rows.map((l, i) => (
                <TableRow key={i}>
                  <TableCell sx={{ minWidth: 220 }}>
                    <TextField select size="small" fullWidth value={l.itemId} onChange={(e) => upd(i, 'itemId', e.target.value)}>
                      {(items.data?.items ?? []).map((v) => <MenuItem key={v.item.id} value={v.item.id}>{v.item.name} ({v.available})</MenuItem>)}
                    </TextField>
                  </TableCell>
                  <TableCell><TextField size="small" value={l.quantity} onChange={(e) => upd(i, 'quantity', e.target.value)} sx={{ width: 90 }} /></TableCell>
                  <TableCell><TextField size="small" value={l.cost} onChange={(e) => upd(i, 'cost', e.target.value)} sx={{ width: 110 }} slotProps={{ htmlInput: { inputMode: 'decimal' } }} /></TableCell>
                  <TableCell><IconButton size="small" aria-label={t('common.remove')} onClick={() => setLines(rows.filter((_, j) => j !== i))}><DeleteOutlineOutlined fontSize="small" /></IconButton></TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
          <Button startIcon={<Add />} sx={{ alignSelf: 'flex-start' }} onClick={() => setLines([...rows, { itemId: '', quantity: '1', cost: '' }])}>{t('purchasing.addLine')}</Button>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!supplierId || !rows.some((l) => l.itemId)} loading={save.isPending} onClick={() => save.mutate()}>{t('purchasing.saveDraft')}</Button>
      </DialogActions>
    </Dialog>
  );
}

function ReceiveDialog({ order, onClose, onSaved }: { order: PurchaseOrder; onClose: () => void; onSaved: () => void }) {
  const { t } = useTranslation();
  const [rows, setRows] = useState(order.lines.map((l) => ({ quantity: String(l.quantity - l.received), batchNo: '', expiry: '' })));
  const save = useMutation({
    mutationFn: () => purchasingApi.receive(order.id, rows.map((r, i) => ({ line: i, quantity: Number(r.quantity || 0), batchNo: r.batchNo || undefined, expiry: r.expiry || undefined }))
      .filter((r) => r.quantity > 0)),
    onSuccess: onSaved,
  });
  const upd = (i: number, k: 'quantity' | 'batchNo' | 'expiry', v: string) => setRows(rows.map((r, j) => (j === i ? { ...r, [k]: v } : r)));
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{t('purchasing.receive')}: {order.supplierName} <bdi dir="ltr">{order.number}</bdi></DialogTitle>
      <DialogContent>
        <ErrorAlert error={save.error} />
        <Table size="small">
          <TableHead><TableRow><TableCell>{t('stock.item')}</TableCell><TableCell>{t('purchasing.stillExpected')}</TableCell><TableCell>{t('purchasing.arrived')}</TableCell><TableCell>{t('purchasing.batch')}</TableCell><TableCell>{t('stock.expiry')}</TableCell></TableRow></TableHead>
          <TableBody>
            {order.lines.map((l, i) => (
              <TableRow key={i}>
                <TableCell>{l.itemName}</TableCell>
                <TableCell>{l.quantity - l.received}</TableCell>
                <TableCell><TextField size="small" value={rows[i].quantity} onChange={(e) => upd(i, 'quantity', e.target.value)} sx={{ width: 80 }} /></TableCell>
                <TableCell><TextField size="small" value={rows[i].batchNo} onChange={(e) => upd(i, 'batchNo', e.target.value)} sx={{ width: 120 }} /></TableCell>
                <TableCell><TextField size="small" type="date" value={rows[i].expiry} onChange={(e) => upd(i, 'expiry', e.target.value)} /></TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" loading={save.isPending} onClick={() => save.mutate()}>{t('purchasing.addToStock')}</Button>
      </DialogActions>
    </Dialog>
  );
}

export function TransfersTab() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic, organization, workspaces } = useWorkspace();
  const canManage = useCan('INVENTORY_MANAGE');
  const q = useQuery({ queryKey: ['transfers', clinic?.id], queryFn: purchasingApi.transfers, enabled: !!clinic });
  const others = (workspaces.find((w) => w.organization.id === organization?.id)?.clinics ?? []).map((c) => c.clinic).filter((c) => c.id !== clinic?.id);
  const [sending, setSending] = useState(false);
  const refresh = () => { void qc.invalidateQueries({ queryKey: ['transfers'] }); void qc.invalidateQueries({ queryKey: ['inventory'] }); };
  const receive = useMutation({ mutationFn: purchasingApi.receiveTransfer, onSuccess: refresh });
  const cancel = useMutation({ mutationFn: purchasingApi.cancelTransfer, onSuccess: refresh });
  return (
    <>
      <Stack direction="row" sx={{ mb: 1.5, alignItems: 'center' }}>
        <Typography color="text.secondary" sx={{ flex: 1 }}>{t('purchasing.transfersIntro')}</Typography>
        {canManage && others.length > 0 && <Button variant="contained" startIcon={<Add />} onClick={() => setSending(true)}>{t('purchasing.send')}</Button>}
      </Stack>
      {others.length === 0 && <Alert severity="info" sx={{ mb: 1.5 }}>{t('purchasing.oneClinic')}</Alert>}
      <ErrorAlert error={q.error ?? receive.error ?? cancel.error} />
      <Stack spacing={1.25}>
        {(q.data ?? []).map((tr) => {
          const incoming = tr.toClinicId === clinic?.id;
          return (
            <Card key={tr.id}><CardContent>
              <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ gap: 1.5, alignItems: { sm: 'center' } }}>
                <Box sx={{ flex: 1 }}>
                  <Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
                    <Typography sx={{ fontWeight: 700 }}>{incoming ? t('purchasing.from', { name: tr.fromClinicName }) : t('purchasing.to', { name: tr.toClinicName })}</Typography>
                    <Typography color="text.secondary"><bdi dir="ltr">{tr.number}</bdi></Typography>
                    <Chip size="small" color={tr.status === 'RECEIVED' ? 'success' : tr.status === 'CANCELLED' ? 'default' : 'warning'} label={t(`purchasing.transferStatus.${tr.status}`)} />
                  </Stack>
                  <Typography variant="body2" color="text.secondary">{tr.lines.map((l) => `${l.itemName} × ${l.quantity}`).join(' · ')}</Typography>
                  <Typography variant="caption" color="text.secondary">{tr.sentByName} · {formatDateTime(tr.sentAt, i18n.language)}</Typography>
                </Box>
                {canManage && tr.status === 'SENT' && incoming && <Button variant="contained" loading={receive.isPending} onClick={() => receive.mutate(tr.id)}>{t('purchasing.confirmArrival')}</Button>}
                {canManage && tr.status === 'SENT' && !incoming && <Button color="error" onClick={() => cancel.mutate(tr.id)}>{t('purchasing.cancelTransfer')}</Button>}
              </Stack>
            </CardContent></Card>
          );
        })}
      </Stack>
      {sending && <SendDialog clinics={others} onClose={() => setSending(false)} onSaved={() => { setSending(false); refresh(); }} />}
    </>
  );
}

function SendDialog({ clinics, onClose, onSaved }: { clinics: { id: string; name: string }[]; onClose: () => void; onSaved: () => void }) {
  const { t } = useTranslation();
  const items = useQuery({ queryKey: ['inventory'], queryFn: inventoryApi.list });
  const [to, setTo] = useState(clinics[0]?.id ?? '');
  const [note, setNote] = useState('');
  const [lines, setLines] = useState([{ itemId: '', quantity: '1' }]);
  const save = useMutation({ mutationFn: () => purchasingApi.send(to, lines.filter((l) => l.itemId).map((l) => ({ itemId: l.itemId, quantity: Number(l.quantity) })), note || undefined), onSuccess: onSaved });
  const upd = (i: number, k: 'itemId' | 'quantity', v: string) => setLines(lines.map((l, j) => (j === i ? { ...l, [k]: v } : l)));
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{t('purchasing.send')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          <TextField select label={t('purchasing.toClinic')} value={to} onChange={(e) => setTo(e.target.value)}>
            {clinics.map((c) => <MenuItem key={c.id} value={c.id}>{c.name}</MenuItem>)}
          </TextField>
          {lines.map((l, i) => (
            <Stack key={i} direction="row" spacing={1}>
              <TextField select size="small" label={t('stock.item')} value={l.itemId} onChange={(e) => upd(i, 'itemId', e.target.value)} fullWidth>
                {(items.data?.items ?? []).filter((v) => v.available > 0).map((v) => <MenuItem key={v.item.id} value={v.item.id}>{v.item.name} ({v.available})</MenuItem>)}
              </TextField>
              <TextField size="small" label={t('purchasing.qty')} value={l.quantity} onChange={(e) => upd(i, 'quantity', e.target.value)} sx={{ width: 100 }} />
            </Stack>
          ))}
          <Button startIcon={<Add />} sx={{ alignSelf: 'flex-start' }} onClick={() => setLines([...lines, { itemId: '', quantity: '1' }])}>{t('purchasing.addLine')}</Button>
          <TextField label={t('purchasing.note')} value={note} onChange={(e) => setNote(e.target.value)} />
          <Typography variant="body2" color="text.secondary">{t('purchasing.sendHint')}</Typography>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!to || !lines.some((l) => l.itemId)} loading={save.isPending} onClick={() => save.mutate()}>{t('purchasing.sendNow')}</Button>
      </DialogActions>
    </Dialog>
  );
}
