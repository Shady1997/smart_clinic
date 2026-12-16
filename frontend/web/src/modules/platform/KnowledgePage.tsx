import { useState } from 'react';
import {
  Accordion, AccordionDetails, AccordionSummary, Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, InputAdornment,
  MenuItem, Stack, Switch, TextField, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import ExpandMore from '@mui/icons-material/ExpandMore';
import SearchOutlined from '@mui/icons-material/SearchOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { platformApi, type Article } from './platformApi';

/** The clinic's own how-tos and policies for staff, and questions and answers for patients (shown on the website). */
export function KnowledgePage() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const canEdit = useCan('CLINIC_SETTINGS_UPDATE');
  const [q, setQ] = useState('');
  const [audience, setAudience] = useState<'' | 'STAFF' | 'PATIENTS'>('');
  const [edit, setEdit] = useState<Article | 'new' | null>(null);
  const list = useQuery({ queryKey: ['knowledge', clinic?.id, q, audience], queryFn: () => platformApi.articles(q, audience, canEdit), enabled: !!clinic });
  return (
    <>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('kb.title')}</Typography>
        {canEdit && <Button variant="contained" startIcon={<Add />} onClick={() => setEdit('new')}>{t('kb.add')}</Button>}
      </Stack>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('kb.intro')}</Typography>
      <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ gap: 1.5, mb: 2 }}>
        <TextField size="small" placeholder={t('kb.search')} value={q} onChange={(e) => setQ(e.target.value)} sx={{ maxWidth: 360 }}
          slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchOutlined /></InputAdornment> } }} />
        <ToggleButtonGroup size="small" exclusive value={audience} onChange={(_, v) => setAudience(v ?? '')}>
          <ToggleButton value="">{t('kb.all')}</ToggleButton>
          <ToggleButton value="STAFF">{t('kb.audience.STAFF')}</ToggleButton>
          <ToggleButton value="PATIENTS">{t('kb.audience.PATIENTS')}</ToggleButton>
        </ToggleButtonGroup>
      </Stack>
      <ErrorAlert error={list.error} />
      {list.isSuccess && list.data.length === 0 && <Typography color="text.secondary">{q ? t('kb.noMatch') : t('kb.empty')}</Typography>}
      {(list.data ?? []).map((a) => (
        <Accordion key={a.id} disableGutters>
          <AccordionSummary expandIcon={<ExpandMore />}>
            <Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
              <Typography sx={{ fontWeight: 600 }}>{a.title}</Typography>
              <Chip size="small" variant="outlined" label={t(`kb.audience.${a.audience}`)} />
              {!a.published && <Chip size="small" label={t('kb.draft')} />}
              {!a.clinicId && <Chip size="small" variant="outlined" label={t('kb.allClinics')} />}
            </Stack>
          </AccordionSummary>
          <AccordionDetails>
            <Typography sx={{ whiteSpace: 'pre-wrap' }}>{a.body}</Typography>
            <Stack direction="row" sx={{ gap: 0.5, mt: 1, flexWrap: 'wrap', alignItems: 'center' }}>
              {a.tags.map((tag) => <Chip key={tag} size="small" label={tag} />)}
              <Box sx={{ flex: 1 }} />
              {a.updatedByName && <Typography variant="caption" color="text.secondary">{a.updatedByName}</Typography>}
              {canEdit && <Button size="small" onClick={() => setEdit(a)}>{t('common.edit')}</Button>}
            </Stack>
          </AccordionDetails>
        </Accordion>
      ))}
      {edit && <ArticleDialog article={edit === 'new' ? undefined : edit} onClose={() => setEdit(null)} onSaved={() => { setEdit(null); void qc.invalidateQueries({ queryKey: ['knowledge'] }); }} />}
    </>
  );
}

function ArticleDialog({ article, onClose, onSaved }: { article?: Article; onClose: () => void; onSaved: () => void }) {
  const { t } = useTranslation();
  const [f, setF] = useState({ title: article?.title ?? '', body: article?.body ?? '', tags: (article?.tags ?? []).join(', '), audience: article?.audience ?? 'STAFF',
    allClinics: article ? !article.clinicId : false, published: article?.published ?? true });
  const save = useMutation({
    mutationFn: () => platformApi.saveArticle(article?.id, { ...f, tags: f.tags.split(',').map((s) => s.trim()).filter(Boolean) }),
    onSuccess: onSaved,
  });
  const remove = useMutation({ mutationFn: () => platformApi.deleteArticle(article!.id), onSuccess: onSaved });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{article ? t('kb.edit') : t('kb.add')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error ?? remove.error} />
          <TextField select label={t('kb.for')} value={f.audience} onChange={(e) => setF({ ...f, audience: e.target.value as 'STAFF' | 'PATIENTS' })}>
            <MenuItem value="STAFF">{t('kb.audience.STAFF')}</MenuItem>
            <MenuItem value="PATIENTS">{t('kb.audience.PATIENTS')}</MenuItem>
          </TextField>
          {f.audience === 'PATIENTS' && <Alert severity="info">{t('kb.patientsHint')}</Alert>}
          <TextField label={f.audience === 'PATIENTS' ? t('kb.question') : t('kb.titleLabel')} value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} autoFocus />
          <TextField label={f.audience === 'PATIENTS' ? t('kb.answer') : t('kb.body')} value={f.body} onChange={(e) => setF({ ...f, body: e.target.value })} multiline minRows={6} />
          <TextField label={t('kb.tags')} helperText={t('kb.tagsHelp')} value={f.tags} onChange={(e) => setF({ ...f, tags: e.target.value })} />
          <FormControlLabel control={<Switch checked={f.allClinics} onChange={(e) => setF({ ...f, allClinics: e.target.checked })} />} label={t('kb.allClinicsLabel')} />
          <FormControlLabel control={<Switch checked={f.published} onChange={(e) => setF({ ...f, published: e.target.checked })} />} label={t('kb.published')} />
        </Stack>
      </DialogContent>
      <DialogActions>
        {article && <Button color="error" sx={{ me: 'auto' }} onClick={() => remove.mutate()} loading={remove.isPending}>{t('common.remove')}</Button>}
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!f.title.trim() || !f.body.trim()} loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}

/** Patient questions and answers on the clinic website. */
export function SiteFaq({ slug }: { slug: string }) {
  const { t } = useTranslation();
  const q = useQuery({ queryKey: ['site-faq', slug], queryFn: () => platformApi.faq(slug), retry: false });
  if (!q.data || q.data.length === 0) return null;
  return (
    <Box sx={{ mt: 3 }}>
      <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('kb.faq')}</Typography>
      {q.data.map((f) => (
        <Accordion key={f.title} disableGutters>
          <AccordionSummary expandIcon={<ExpandMore />}><Typography sx={{ fontWeight: 600 }}>{f.title}</Typography></AccordionSummary>
          <AccordionDetails><Typography sx={{ whiteSpace: 'pre-wrap' }}>{f.body}</Typography></AccordionDetails>
        </Accordion>
      ))}
    </Box>
  );
}
