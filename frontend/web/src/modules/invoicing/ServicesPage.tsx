import { useState } from 'react';
import {
  Box, Button, Card, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, MenuItem, Stack, Switch, FormControlLabel,
  Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import EditOutlined from '@mui/icons-material/EditOutlined';
import DeleteOutline from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { formatMoney, toMajor, toMinor } from '@/modules/payments/money';
import { CATEGORIES, catalogApi, type ServiceInput, type ServiceItem } from './invoicingApi';

/** The clinic's services and prices (with extra price lists, e.g. per insurance company) and VAT. */
export function ServicesPage() {
  const { t, i18n } = useTranslation();
  const { clinic } = useWorkspace();
  const currency = clinic?.currency ?? 'EGP';
  const canManage = useCan('CLINIC_SETTINGS_UPDATE');
  const q = useQuery({ queryKey: ['catalog', clinic?.id], queryFn: catalogApi.list, enabled: !!clinic });
  const [editing, setEditing] = useState<ServiceItem | 'new' | null>(null);
  return (
    <>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 1, gap: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('services.title')}</Typography>
        {canManage && <Button variant="contained" startIcon={<Add />} onClick={() => setEditing('new')}>{t('services.add')}</Button>}
      </Stack>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('services.intro')}</Typography>
      <ErrorAlert error={q.error} />
      <Card>
        <Box sx={{ overflowX: 'auto' }}>
          <Table>
            <TableHead><TableRow>
              <TableCell>{t('services.code')}</TableCell><TableCell>{t('services.name')}</TableCell><TableCell>{t('services.category')}</TableCell>
              <TableCell align="right">{t('services.price')}</TableCell><TableCell>{t('services.vat')}</TableCell><TableCell>{t('services.lists')}</TableCell><TableCell />
            </TableRow></TableHead>
            <TableBody>
              {q.isSuccess && q.data.length === 0 && (
                <TableRow><TableCell colSpan={7}><Typography color="text.secondary" sx={{ py: 2 }}>{t('services.empty')}</Typography></TableCell></TableRow>
              )}
              {q.data?.map((s) => (
                <TableRow key={s.id} sx={{ opacity: s.active ? 1 : 0.5 }}>
                  <TableCell><bdi dir="ltr">{s.code}</bdi></TableCell>
                  <TableCell>{i18n.language === 'ar' && s.nameAr ? s.nameAr : s.name}</TableCell>
                  <TableCell>{t(`cash.categories.${s.category}`)}</TableCell>
                  <TableCell align="right">{formatMoney(s.priceMinor, currency, i18n.language)}</TableCell>
                  <TableCell>{s.taxRatePercent}%</TableCell>
                  <TableCell>{s.prices.map((p) => <Chip key={p.list} size="small" sx={{ m: 0.25 }} label={`${p.list}: ${formatMoney(p.priceMinor, currency, i18n.language)}`} />)}</TableCell>
                  <TableCell align="right">{canManage && <IconButton aria-label={t('common.edit')} onClick={() => setEditing(s)}><EditOutlined /></IconButton>}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Box>
      </Card>
      {editing && <ServiceDialog item={editing === 'new' ? null : editing} currency={currency} onClose={() => setEditing(null)} />}
    </>
  );
}

function ServiceDialog({ item, currency, onClose }: { item: ServiceItem | null; currency: string; onClose: () => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const [f, setF] = useState(() => ({
    code: item?.code ?? '', name: item?.name ?? '', nameAr: item?.nameAr ?? '', category: item?.category ?? 'CONSULTATION',
    price: item ? toMajor(item.priceMinor, currency) : '', taxRatePercent: item?.taxRatePercent ?? 0, durationMinutes: item?.durationMinutes ? String(item.durationMinutes) : '',
    etaItemCode: item?.etaItemCode ?? '', active: item?.active ?? true,
    prices: (item?.prices ?? []).map((p) => ({ list: p.list, price: toMajor(p.priceMinor, currency) })),
  }));
  const save = useMutation({
    mutationFn: () => {
      const body: ServiceInput = {
        code: f.code, name: f.name, nameAr: f.nameAr || undefined, category: f.category, priceMinor: toMinor(f.price || '0', currency),
        taxRatePercent: f.taxRatePercent, durationMinutes: f.durationMinutes ? Number(f.durationMinutes) : undefined,
        etaItemCode: f.etaItemCode || undefined, active: f.active, prices: f.prices.map((p) => ({ list: p.list, priceMinor: toMinor(p.price || '0', currency) })),
      };
      return item ? catalogApi.update(item.id, body) : catalogApi.create(body);
    },
    onSuccess: () => { void qc.invalidateQueries({ queryKey: ['catalog'] }); onClose(); },
  });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{item ? t('services.edit') : t('services.add')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '140px 1fr' } }}>
            <TextField label={t('services.code')} value={f.code} onChange={(e) => setF({ ...f, code: e.target.value.toUpperCase() })} slotProps={{ htmlInput: { dir: 'ltr', maxLength: 20 } }} />
            <TextField label={t('services.name')} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />
          </Box>
          <TextField label={t('services.nameAr')} value={f.nameAr} onChange={(e) => setF({ ...f, nameAr: e.target.value })} slotProps={{ htmlInput: { dir: 'rtl' } }} />
          <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr 1fr' } }}>
            <TextField select label={t('services.category')} value={f.category} onChange={(e) => setF({ ...f, category: e.target.value })}>
              {CATEGORIES.map((c) => <MenuItem key={c} value={c}>{t(`cash.categories.${c}`)}</MenuItem>)}
            </TextField>
            <TextField label={`${t('services.price')} (${currency})`} value={f.price} onChange={(e) => setF({ ...f, price: e.target.value })} slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' } }} />
            <TextField select label={t('services.vat')} value={f.taxRatePercent} onChange={(e) => setF({ ...f, taxRatePercent: Number(e.target.value) })}>
              {[0, 5, 10, 14].map((r) => <MenuItem key={r} value={r}>{r === 0 ? t('services.vatExempt') : `${r}%`}</MenuItem>)}
            </TextField>
          </Box>
          <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' } }}>
            <TextField label={t('services.duration')} value={f.durationMinutes} onChange={(e) => setF({ ...f, durationMinutes: e.target.value.replace(/\D/g, '') })} slotProps={{ htmlInput: { inputMode: 'numeric' } }} />
            <TextField label={t('services.etaCode')} helperText={t('services.etaCodeHelp')} value={f.etaItemCode} onChange={(e) => setF({ ...f, etaItemCode: e.target.value })} slotProps={{ htmlInput: { dir: 'ltr' } }} />
          </Box>
          <Typography variant="subtitle2">{t('services.lists')}</Typography>
          <Typography variant="body2" color="text.secondary">{t('services.listsHelp')}</Typography>
          {f.prices.map((p, i) => (
            <Stack key={i} direction="row" spacing={1}>
              <TextField size="small" label={t('services.listName')} value={p.list} sx={{ flex: 2 }}
                onChange={(e) => setF({ ...f, prices: f.prices.map((x, j) => j === i ? { ...x, list: e.target.value } : x) })} />
              <TextField size="small" label={t('services.price')} value={p.price} sx={{ flex: 1 }} slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' } }}
                onChange={(e) => setF({ ...f, prices: f.prices.map((x, j) => j === i ? { ...x, price: e.target.value } : x) })} />
              <IconButton aria-label={t('services.remove')} onClick={() => setF({ ...f, prices: f.prices.filter((_, j) => j !== i) })}><DeleteOutline /></IconButton>
            </Stack>
          ))}
          <Box><Button size="small" startIcon={<Add />} onClick={() => setF({ ...f, prices: [...f.prices, { list: '', price: '' }] })}>{t('services.addList')}</Button></Box>
          <FormControlLabel control={<Switch checked={f.active} onChange={(e) => setF({ ...f, active: e.target.checked })} />} label={t('services.active')} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => save.mutate()} loading={save.isPending}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}
