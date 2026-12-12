import { useEffect, useState } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Chip, Divider, FormControlLabel, IconButton, MenuItem, Snackbar, Stack, Tab, Tabs,
  TextField, Tooltip, Typography,
} from '@mui/material';
import ArrowBack from '@mui/icons-material/ArrowBack';
import ArrowUpward from '@mui/icons-material/ArrowUpward';
import ArrowDownward from '@mui/icons-material/ArrowDownward';
import DeleteOutline from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ApiError } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { FullPageSpinner } from '@/components/FullPageSpinner';
import type { SpecialtyTemplate, TemplateField, TemplateSection } from '@/types/api';
import { SpecialtyFields } from './SpecialtyFields';
import { FIELD_TYPES } from './TemplatesPage';
import { lt, templatesApi } from './templatesApi';

/** "PLATFORM:CARDIOLOGY:v1" → "built-in CARDIOLOGY v1"; "<org>:HEART:v2" → "HEART v2". */
const describeSource = (ref: string, t: (k: string) => string) => {
  const [owner, code, v] = ref.split(':');
  return `${owner === 'PLATFORM' ? `${t('templates.builtIn')} ` : ''}${code} ${v ?? ''}`.trim();
};
const camel = (s: string) => s.toLowerCase().replace(/[^a-z0-9]+(.)?/g, (_, c: string) => (c ? c.toUpperCase() : '')).replace(/^[^a-z]+/, '').slice(0, 40);
const move = <T,>(list: T[], i: number, d: number) => { const n = [...list]; const j = i + d; if (j < 0 || j >= n.length) return n; [n[i], n[j]] = [n[j], n[i]]; return n; };

export function TemplateEditorPage() {
  const { id = '' } = useParams();
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['template', id], queryFn: () => templatesApi.get(id) });
  const [tpl, setTpl] = useState<SpecialtyTemplate | null>(null);
  const [tab, setTab] = useState<'edit' | 'preview'>('edit');
  const [preview, setPreview] = useState<Record<string, unknown>>({});
  const [toast, setToast] = useState<string | null>(null);
  useEffect(() => { if (q.data) setTpl(q.data); }, [q.data]);
  const refresh = () => { void qc.invalidateQueries({ queryKey: ['template'] }); void qc.invalidateQueries({ queryKey: ['templates-manage'] }); };

  const save = useMutation({ mutationFn: () => templatesApi.update(tpl!), onSuccess: (x) => { setTpl(x); setToast(t('templates.saved')); refresh(); } });
  const publish = useMutation({
    mutationFn: async () => { await templatesApi.update(tpl!); return templatesApi.publish(id); },
    onSuccess: () => { setToast(t('templates.published')); refresh(); },
  });
  const newVersion = useMutation({ mutationFn: () => templatesApi.newVersion(id), onSuccess: (x) => navigate(`/settings/templates/${x.id}`) });
  const retire = useMutation({ mutationFn: () => templatesApi.retire(id), onSuccess: () => { setToast(t('templates.retiredToast')); refresh(); } });
  const discard = useMutation({ mutationFn: () => templatesApi.discard(id), onSuccess: () => navigate('/settings/templates') });

  if (q.isLoading || !tpl) return q.error ? <ErrorAlert error={q.error} /> : <FullPageSpinner />;
  const platform = tpl.ownerKey === 'PLATFORM';
  const editable = !platform && tpl.status === 'DRAFT';
  const problems = [save.error, publish.error].map((e) => e instanceof ApiError ? ((e.details as { problems?: string[] })?.problems ?? []) : []).flat();
  const setSection = (i: number, s: TemplateSection) => setTpl({ ...tpl, sections: tpl.sections.map((x, j) => (j === i ? s : x)) });

  return (
    <Box sx={{ maxWidth: 1000 }}>
      <Button component={RouterLink} to="/settings/templates" startIcon={<ArrowBack sx={{ transform: i18n.dir() === 'rtl' ? 'scaleX(-1)' : undefined }} />} sx={{ mb: 2 }}>
        {t('templates.title')}
      </Button>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5, flexWrap: 'wrap', mb: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{lt(tpl.name, i18n.language) || tpl.code}</Typography>
        <Chip label={`v${tpl.version}`} variant="outlined" />
        <Chip color={tpl.status === 'PUBLISHED' ? 'success' : tpl.status === 'DRAFT' ? 'warning' : 'default'} label={t(`templates.statusValue.${tpl.status}`)} />
      </Box>
      <Typography color="text.secondary" sx={{ mb: 2 }}><bdi dir="ltr">{tpl.code}</bdi>{tpl.basedOn && ` · ${t('templates.basedOn', { src: describeSource(tpl.basedOn, t) })}`}</Typography>

      {platform && <Alert severity="info" sx={{ mb: 2 }}>{t('templates.platformReadOnly')}</Alert>}
      {!platform && tpl.status !== 'DRAFT' && <Alert severity="info" sx={{ mb: 2 }}>{t('templates.publishedReadOnly')}</Alert>}
      <ErrorAlert error={save.error ?? publish.error ?? newVersion.error ?? retire.error ?? discard.error} />
      {problems.length > 1 && <Alert severity="error" sx={{ mt: 1 }}><Box component="ul" sx={{ m: 0, pl: 2 }}>{problems.map((p) => <li key={p}>{p}</li>)}</Box></Alert>}

      <Box sx={{ display: 'flex', gap: 1.5, flexWrap: 'wrap', my: 2 }}>
        {editable && <Button variant="outlined" onClick={() => save.mutate()} disabled={save.isPending} loading={save.isPending}>{t('templates.saveDraft')}</Button>}
        {editable && <Button variant="contained" onClick={() => publish.mutate()} disabled={publish.isPending} loading={publish.isPending}>{t('templates.publish')}</Button>}
        {editable && <Button color="error" onClick={() => discard.mutate()}>{t('templates.discard')}</Button>}
        {!platform && tpl.status === 'PUBLISHED' && <Button variant="contained" onClick={() => newVersion.mutate()}>{t('templates.newVersion')}</Button>}
        {!platform && tpl.status === 'PUBLISHED' && <Button color="error" onClick={() => retire.mutate()}>{t('templates.retire')}</Button>}
      </Box>

      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2 }}>
        <Tab value="edit" label={editable ? t('templates.tabEdit') : t('templates.tabFields')} />
        <Tab value="preview" label={t('templates.tabPreview')} />
      </Tabs>

      {tab === 'preview' ? (
        <Card><CardContent><SpecialtyFields template={tpl} values={preview} editing onChange={setPreview} /></CardContent></Card>
      ) : (
        <Stack spacing={2}>
          <Card>
            <CardContent>
              <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' } }}>
                <TextField label={t('templates.nameEn')} value={tpl.name.en ?? ''} disabled={!editable} onChange={(e) => setTpl({ ...tpl, name: { ...tpl.name, en: e.target.value } })} />
                <TextField slotProps={{ htmlInput: { dir: 'rtl' } }} label={t('templates.nameAr')} value={tpl.name.ar ?? ''} disabled={!editable} onChange={(e) => setTpl({ ...tpl, name: { ...tpl.name, ar: e.target.value } })} />
                <TextField label={t('templates.aiGuidance')} helperText={t('templates.aiGuidanceHint')} value={tpl.aiGuidance ?? ''} disabled={!editable}
                  multiline minRows={2} sx={{ gridColumn: { md: 'span 2' } }} onChange={(e) => setTpl({ ...tpl, aiGuidance: e.target.value })} />
              </Box>
            </CardContent>
          </Card>
          {tpl.sections.map((s, si) => (
            <Card key={si}>
              <CardContent>
                <Box sx={{ display: 'flex', gap: 1, alignItems: 'center', mb: 2, flexWrap: 'wrap', '& > .MuiTextField-root': { flex: '1 1 220px' } }}>
                  <TextField size="small" fullWidth={false} label={t('templates.sectionEn')} value={s.title.en ?? ''} disabled={!editable}
                    onChange={(e) => setSection(si, { ...s, title: { ...s.title, en: e.target.value }, key: s.key || camel(e.target.value) })} />
                  <TextField slotProps={{ htmlInput: { dir: 'rtl' } }} size="small" fullWidth={false} label={t('templates.sectionAr')} value={s.title.ar ?? ''} disabled={!editable}
                    onChange={(e) => setSection(si, { ...s, title: { ...s.title, ar: e.target.value } })} />
                  {editable && <>
                    <IconButton aria-label={t('templates.moveUp')} onClick={() => setTpl({ ...tpl, sections: move(tpl.sections, si, -1) })}><ArrowUpward /></IconButton>
                    <IconButton aria-label={t('templates.moveDown')} onClick={() => setTpl({ ...tpl, sections: move(tpl.sections, si, 1) })}><ArrowDownward /></IconButton>
                    <IconButton aria-label={t('visits.remove')} onClick={() => setTpl({ ...tpl, sections: tpl.sections.filter((_, j) => j !== si) })}><DeleteOutline /></IconButton>
                  </>}
                </Box>
                <Stack spacing={1.5} divider={<Divider flexItem />}>
                  {s.fields.map((f, fi) => (
                    <FieldEditor key={fi} f={f} editable={editable}
                      onChange={(nf) => setSection(si, { ...s, fields: s.fields.map((x, j) => (j === fi ? nf : x)) })}
                      onMove={(d) => setSection(si, { ...s, fields: move(s.fields, fi, d) })}
                      onRemove={() => setSection(si, { ...s, fields: s.fields.filter((_, j) => j !== fi) })} />
                  ))}
                </Stack>
                {editable && <Button size="small" sx={{ mt: 1.5 }} onClick={() => setSection(si, { ...s, fields: [...s.fields,
                  { key: '', type: 'TEXT', label: { en: '', ar: '' }, required: false, options: [] }] })}>{t('templates.addField')}</Button>}
              </CardContent>
            </Card>
          ))}
          {editable && <Box><Button variant="outlined" onClick={() => setTpl({ ...tpl, sections: [...tpl.sections, { key: '', title: { en: '', ar: '' }, fields: [] }] })}>{t('templates.addSection')}</Button></Box>}
        </Stack>
      )}
      <Snackbar open={!!toast} autoHideDuration={2500} onClose={() => setToast(null)} message={toast} />
    </Box>
  );
}

function FieldEditor({ f, editable, onChange, onMove, onRemove }: {
  f: TemplateField; editable: boolean; onChange: (f: TemplateField) => void; onMove: (d: number) => void; onRemove: () => void;
}) {
  const { t } = useTranslation();
  const choice = f.type === 'SELECT' || f.type === 'MULTISELECT';
  const numeric = f.type === 'NUMBER' || f.type === 'SCALE';
  const num = (v: string) => (v === '' ? undefined : Number(v));
  return (
    <Box>
      <Box sx={{ display: 'grid', gap: 1, gridTemplateColumns: { xs: '1fr 1fr', md: '1.3fr 1.3fr 1fr 0.9fr auto' }, alignItems: 'center' }}>
        <TextField size="small" label={t('templates.labelEn')} value={f.label.en ?? ''} disabled={!editable}
          onChange={(e) => onChange({ ...f, label: { ...f.label, en: e.target.value }, key: f.key || '' })}
          onBlur={() => { if (!f.key && f.label.en) onChange({ ...f, key: camel(f.label.en) }); }} />
        <TextField slotProps={{ htmlInput: { dir: 'rtl' } }} size="small" label={t('templates.labelAr')} value={f.label.ar ?? ''} disabled={!editable}
          onChange={(e) => onChange({ ...f, label: { ...f.label, ar: e.target.value } })} />
        <TextField size="small" select label={t('templates.type')} value={f.type} disabled={!editable}
          onChange={(e) => onChange({ ...f, type: e.target.value as TemplateField['type'], ...(e.target.value === 'SCALE' && f.min == null ? { min: 0, max: 10 } : {}) })}>
          {FIELD_TYPES.map((x) => <MenuItem key={x} value={x}>{t(`templates.types.${x}`)}</MenuItem>)}
        </TextField>
        <Tooltip title={t('templates.keyHint')}>
          <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} size="small" label={t('templates.key')} value={f.key} disabled={!editable}
            onChange={(e) => onChange({ ...f, key: e.target.value.replace(/[^a-zA-Z0-9_]/g, '') })} />
        </Tooltip>
        <Box sx={{ display: 'flex', alignItems: 'center' }}>
          <FormControlLabel label={t('templates.required')} disabled={!editable}
            control={<Checkbox size="small" checked={f.required} onChange={(e) => onChange({ ...f, required: e.target.checked })} />} />
          {editable && <>
            <IconButton size="small" aria-label={t('templates.moveUp')} onClick={() => onMove(-1)}><ArrowUpward fontSize="small" /></IconButton>
            <IconButton size="small" aria-label={t('templates.moveDown')} onClick={() => onMove(1)}><ArrowDownward fontSize="small" /></IconButton>
            <IconButton size="small" aria-label={t('visits.remove')} onClick={onRemove}><DeleteOutline fontSize="small" /></IconButton>
          </>}
        </Box>
      </Box>
      {numeric && (
        <Box sx={{ display: 'flex', gap: 1, mt: 1 }}>
          <TextField size="small" type="number" label={t('templates.min')} value={f.min ?? ''} disabled={!editable} onChange={(e) => onChange({ ...f, min: num(e.target.value) })} sx={{ width: 110 }} />
          <TextField size="small" type="number" label={t('templates.max')} value={f.max ?? ''} disabled={!editable} onChange={(e) => onChange({ ...f, max: num(e.target.value) })} sx={{ width: 110 }} />
          {f.type === 'NUMBER' && <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} size="small" label={t('templates.unit')} value={f.unit ?? ''} disabled={!editable}
            onChange={(e) => onChange({ ...f, unit: e.target.value || undefined })} sx={{ width: 110 }} />}
        </Box>
      )}
      {choice && (
        <Stack spacing={0.75} sx={{ mt: 1, pl: 1 }}>
          {f.options.map((o, oi) => (
            <Box key={oi} sx={{ display: 'flex', gap: 1 }}>
              <TextField size="small" label={t('templates.optionEn')} value={o.label.en ?? ''} disabled={!editable}
                onChange={(e) => onChange({ ...f, options: f.options.map((x, j) => (j === oi ? { value: x.value || camel(e.target.value), label: { ...x.label, en: e.target.value } } : x)) })} />
              <TextField slotProps={{ htmlInput: { dir: 'rtl' } }} size="small" label={t('templates.optionAr')} value={o.label.ar ?? ''} disabled={!editable}
                onChange={(e) => onChange({ ...f, options: f.options.map((x, j) => (j === oi ? { ...x, label: { ...x.label, ar: e.target.value } } : x)) })} />
              <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} size="small" label={t('templates.optionValue')} value={o.value} disabled={!editable} sx={{ width: 140 }}
                onChange={(e) => onChange({ ...f, options: f.options.map((x, j) => (j === oi ? { ...x, value: e.target.value } : x)) })} />
              {editable && <IconButton size="small" aria-label={t('visits.remove')} onClick={() => onChange({ ...f, options: f.options.filter((_, j) => j !== oi) })}><DeleteOutline fontSize="small" /></IconButton>}
            </Box>
          ))}
          {editable && <Box><Button size="small" onClick={() => onChange({ ...f, options: [...f.options, { value: '', label: { en: '', ar: '' } }] })}>{t('templates.addOption')}</Button></Box>}
        </Stack>
      )}
    </Box>
  );
}
