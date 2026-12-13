import { useEffect, useMemo, useState, type ReactNode } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router-dom';
import {
  Accordion, AccordionDetails, AccordionSummary, Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions,
  DialogContent, DialogContentText, DialogTitle, IconButton, InputAdornment, MenuItem, Snackbar, Stack, TextField, Typography,
} from '@mui/material';
import ArrowBack from '@mui/icons-material/ArrowBack';
import DeleteOutline from '@mui/icons-material/DeleteOutlineOutlined';
import ExpandMore from '@mui/icons-material/ExpandMore';
import LockOutlined from '@mui/icons-material/LockOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { FullPageSpinner } from '@/components/FullPageSpinner';
import { formatDate, formatDateTime } from '@/components/format';
import { useAuth } from '@/modules/auth/AuthContext';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { patientApi } from '@/modules/patients/patientApi';
import { useCan } from '@/permissions/Can';
import type { Diagnosis, Symptom, VisitContent, VisitType, VitalSigns } from '@/types/api';
import { AllergyBanner } from './AllergyBanner';
import { clinicalApi, emptyContent } from './clinicalApi';
import { OrdersPanel } from './OrdersPanel';
import { DocumentsPanel } from '@/modules/documents/DocumentsPanel';
import { VisitPrescriptions } from '@/modules/prescriptions/PrescriptionEditor';
import { VisitSpecialtySection } from '@/modules/specialty/VisitSpecialtySection';
import { VisitAiPanel } from '@/modules/ai/AiPanel';
import { VisitFollowUp } from '@/modules/followup/VisitFollowUp';
import { ScribePanel } from '@/modules/ai/ScribePanel';
import { useCan as useCanAi } from '@/permissions/Can';

type Mode = 'view' | 'edit' | 'amend';
const VISIT_TYPES: VisitType[] = ['NEW_PROBLEM', 'FOLLOW_UP', 'ROUTINE_CHECKUP', 'EMERGENCY', 'PROCEDURE'];

const VITALS: { key: keyof VitalSigns; unit: string; min: number; max: number; step?: number }[] = [
  { key: 'systolicMmHg', unit: 'mmHg', min: 40, max: 300 },
  { key: 'diastolicMmHg', unit: 'mmHg', min: 20, max: 200 },
  { key: 'heartRateBpm', unit: 'bpm', min: 20, max: 300 },
  { key: 'respiratoryRatePerMin', unit: '/min', min: 4, max: 80 },
  { key: 'temperatureC', unit: '°C', min: 30, max: 45, step: 0.1 },
  { key: 'oxygenSaturationPct', unit: '%', min: 50, max: 100 },
  { key: 'weightKg', unit: 'kg', min: 0.3, max: 500, step: 0.1 },
  { key: 'heightCm', unit: 'cm', min: 20, max: 260, step: 0.5 },
];

function bmi(v: VitalSigns) {
  if (!v.weightKg || !v.heightCm) return null;
  const m = v.heightCm / 100;
  return Math.round((v.weightKg / (m * m)) * 10) / 10;
}

export function VisitEditorPage() {
  const { patientId = '', visitId = '' } = useParams();
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const { user } = useAuth();
  const { clinic } = useWorkspace();
  const canUpdate = useCan('MEDICAL_HISTORY_UPDATE');
  const canFinalize = useCan('VISIT_FINALIZE');
  const canViewDocs = useCan('DOCUMENT_VIEW');

  const visitQ = useQuery({ queryKey: ['visit', clinic?.id, visitId], queryFn: () => clinicalApi.visit(visitId), enabled: !!clinic });
  const patientQ = useQuery({ queryKey: ['patient', clinic?.id, patientId], queryFn: () => patientApi.get(patientId), enabled: !!clinic });
  const ordersQ = useQuery({ queryKey: ['visit-orders', clinic?.id, visitId], queryFn: () => clinicalApi.visitOrders(visitId), enabled: !!clinic });
  const amendmentsQ = useQuery({
    queryKey: ['amendments', clinic?.id, visitId], queryFn: () => clinicalApi.amendments(visitId),
    enabled: !!clinic && (visitQ.data?.amendmentCount ?? 0) > 0,
  });

  const visit = visitQ.data;
  // Coming from "Start a follow-up": jump to the follow-up section once the visit is shown.
  useEffect(() => {
    if (visit && window.location.hash === '#followup') {
      window.setTimeout(() => document.getElementById('followup')?.scrollIntoView?.({ behavior: 'smooth', block: 'start' }), 300);
    }
  }, [visit?.id]);
  const isAuthor = visit?.doctorId === user?.id;
  const [mode, setMode] = useState<Mode>('view');
  const [content, setContent] = useState<VisitContent>(emptyContent());
  const [visitType, setVisitType] = useState<VisitType>('NEW_PROBLEM');
  const [reason, setReason] = useState('');
  const [confirmFinalize, setConfirmFinalize] = useState(false);
  const [confirmDiscard, setConfirmDiscard] = useState(false);
  const [toast, setToast] = useState<string | null>(null);

  // Load server state into the form; drafts by their author open straight into editing.
  useEffect(() => {
    if (!visit) return;
    setContent({ ...emptyContent(), ...visit.content, vitals: visit.content.vitals ?? {}, specialtyValues: visit.content.specialtyValues ?? {} });
    setVisitType(visit.visitType);
    setMode(visit.status === 'DRAFT' && isAuthor && canUpdate ? 'edit' : 'view');
  }, [visit, isAuthor, canUpdate]);

  const dirty = useMemo(() => !!visit && mode !== 'view' &&
    (JSON.stringify(content) !== JSON.stringify({ ...emptyContent(), ...visit.content, vitals: visit.content.vitals ?? {}, specialtyValues: visit.content.specialtyValues ?? {} })
      || visitType !== visit.visitType), [content, visitType, visit, mode]);

  useEffect(() => {
    if (!dirty) return;
    const warn = (e: BeforeUnloadEvent) => { e.preventDefault(); };
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [dirty]);

  const refresh = (v: unknown) => {
    qc.setQueryData(['visit', clinic?.id, visitId], v);
    void qc.invalidateQueries({ queryKey: ['visits', clinic?.id, patientId] });
    void qc.invalidateQueries({ queryKey: ['timeline', clinic?.id, patientId] });
    void qc.invalidateQueries({ queryKey: ['amendments', clinic?.id, visitId] });
  };

  const save = useMutation({
    mutationFn: () => clinicalApi.saveDraft(visitId, visitType, content, visit!.version),
    onSuccess: (v) => { refresh(v); setToast(t('visits.saved')); },
  });
  const finalize = useMutation({
    mutationFn: async () => {
      const v = dirty ? await clinicalApi.saveDraft(visitId, visitType, content, visit!.version) : visit!;
      return clinicalApi.finalize(visitId, v.version);
    },
    onSuccess: (v) => { setConfirmFinalize(false); refresh(v); setToast(t('visits.finalizedToast')); },
    onError: () => setConfirmFinalize(false),
  });
  const amend = useMutation({
    mutationFn: () => clinicalApi.amend(visitId, reason, content, visit!.version),
    onSuccess: (v) => { refresh(v); setReason(''); setMode('view'); setToast(t('visits.amendedToast')); },
  });
  const discard = useMutation({
    mutationFn: () => clinicalApi.discard(visitId),
    onSuccess: () => { void qc.invalidateQueries({ queryKey: ['visits', clinic?.id, patientId] }); navigate(`/patients/${patientId}?tab=visits`); },
  });

  if (visitQ.isLoading) return <FullPageSpinner />;
  if (visitQ.error || !visit) return <ErrorAlert error={visitQ.error} onRetry={() => visitQ.refetch()} />;

  const editing = mode !== 'view';
  const canAi = useCanAi('AI_ANALYSIS_VIEW');
  const canFollowUp = useCanAi('FOLLOWUP_VIEW');
  const set = <K extends keyof VisitContent>(k: K, v: VisitContent[K]) => setContent((c) => ({ ...c, [k]: v }));
  const error = save.error ?? finalize.error ?? amend.error ?? discard.error;

  return (
    <>
      <Button component={RouterLink} to={`/patients/${patientId}?tab=visits`}
        startIcon={<ArrowBack sx={{ transform: i18n.dir() === 'rtl' ? 'scaleX(-1)' : undefined }} />} sx={{ mb: 2 }}>
        {t('visits.backToPatient')}
      </Button>

      {/* Persistent patient identity + allergies: the doctor must always see whose record this is. */}
      <Box sx={{ borderLeft: 4, borderColor: 'primary.main', pl: 2, mb: 3 }}>
        <Typography variant="h3" component="h1">{patientQ.data?.demographics.fullName ?? '…'}</Typography>
        <Typography color="text.secondary">
          <bdi>{patientQ.data?.medicalRecordNumber}</bdi> · {t(`visits.type.${visit.visitType}`)} · {formatDateTime(visit.visitDate, i18n.language)} · {visit.doctorName}
        </Typography>
        <AllergyBanner patientId={patientId} clinicId={clinic?.id} />
      </Box>

      <Stack spacing={2} sx={{ mb: 2 }}>
        {visit.status === 'FINALIZED' && mode !== 'amend' && (
          <Alert icon={<LockOutlined />} severity="success"
            action={canFinalize && <Button color="inherit" onClick={() => setMode('amend')}>{t('visits.amend')}</Button>}>
            {t('visits.finalizedBanner', { date: formatDateTime(visit.finalizedAt, i18n.language) })}
            {visit.amendmentCount > 0 && ` ${t('visits.amendedCount', { count: visit.amendmentCount })}.`}
          </Alert>
        )}
        {visit.status === 'DRAFT' && !isAuthor && <Alert severity="info">{t('visits.draftOtherDoctor', { name: visit.doctorName })}</Alert>}
        {mode === 'amend' && <Alert severity="warning">{t('visits.amendBanner')}</Alert>}
        <ErrorAlert error={error} />
      </Stack>

      <Stack spacing={2}>
        {editing && canAi && visit.status === 'DRAFT' && (
          <ScribePanel visitId={visitId} onApply={(patch, dx) => setContent((c) => {
            const next = { ...c };
            for (const [k, v] of Object.entries(patch) as [keyof VisitContent, string][]) {
              if (!v) continue;
              const cur = (c[k] as string | undefined)?.trim();
              (next as Record<string, unknown>)[k] = cur && !cur.includes(v) ? `${cur}\n${v}` : v;
            }
            if (dx?.length) next.diagnoses = [...c.diagnoses, ...dx.filter((d) => !c.diagnoses.some((x) => x.description === d.description))]
              .map((d, i) => ({ ...d, kind: i === 0 && !c.diagnoses.some((x) => x.kind === 'PRIMARY') ? 'PRIMARY' : d.kind === 'PRIMARY' && i > 0 && c.diagnoses.some((x) => x.kind === 'PRIMARY') ? 'SECONDARY' : d.kind }));
            return next;
          })} />
        )}
        <Section title={t('visits.sectionComplaint')}>
          {editing && mode === 'edit' && (
            <TextField select label={t('visits.typeLabel')} value={visitType} onChange={(e) => setVisitType(e.target.value as VisitType)} sx={{ maxWidth: 260, mb: 2 }}>
              {VISIT_TYPES.map((x) => <MenuItem key={x} value={x}>{t(`visits.type.${x}`)}</MenuItem>)}
            </TextField>
          )}
          {editing
            ? <TextField label={t('visits.complaint')} value={content.chiefComplaint ?? ''} onChange={(e) => set('chiefComplaint', e.target.value)} />
            : <ReadText value={content.chiefComplaint} />}
        </Section>

        <Section title={t('visits.sectionSymptoms')}>
          <SymptomsEditor value={content.symptoms} editing={editing} onChange={(v) => set('symptoms', v)} />
        </Section>

        <Section title={t('visits.sectionVitals')}>
          <Box sx={{ display: 'grid', gap: 1.5, gridTemplateColumns: { xs: '1fr 1fr', sm: 'repeat(4, 1fr)' } }}>
            {VITALS.map((f) => editing ? (
              <TextField slotProps={{ htmlInput: { min: f.min, max: f.max, step: f.step ?? 1, dir: 'ltr' }, input: { endAdornment: <InputAdornment position="end"><bdi dir="ltr">{f.unit}</bdi></InputAdornment> } }} key={f.key} type="number" label={t(`visits.vital.${f.key}`)} value={content.vitals[f.key] ?? ''}
               
               
                onChange={(e) => set('vitals', { ...content.vitals, [f.key]: e.target.value === '' ? undefined : Number(e.target.value) })} />
            ) : (
              <Box key={f.key}>
                <Typography variant="body2" color="text.secondary">{t(`visits.vital.${f.key}`)}</Typography>
                <Typography dir="ltr" sx={{ textAlign: 'start' }}>{content.vitals[f.key] != null ? `${content.vitals[f.key]} ${f.unit}` : '—'}</Typography>
              </Box>
            ))}
          </Box>
          {bmi(content.vitals) && (
            <Typography variant="body2" color="text.secondary" sx={{ mt: 1.5 }}>{t('visits.bmi')}: <bdi>{bmi(content.vitals)}</bdi> kg/m²</Typography>
          )}
        </Section>

        {(visit.templateCode || (visit.status === 'DRAFT' && isAuthor)) && (
          <Section title={t('templates.sectionTitle')}>
            <VisitSpecialtySection visit={visit} values={content.specialtyValues ?? {}} editing={editing}
              canSwitch={visit.status === 'DRAFT' && isAuthor} error={error}
              onChange={(v) => set('specialtyValues', v)} />
          </Section>
        )}

        <Section title={t('visits.sectionExam')}>
          {editing
            ? <TextField multiline minRows={3} label={t('visits.examFindings')} value={content.examinationFindings ?? ''} onChange={(e) => set('examinationFindings', e.target.value)} />
            : <ReadText value={content.examinationFindings} />}
        </Section>

        <Section title={t('visits.sectionAssessment')}>
          {editing
            ? <TextField multiline minRows={3} label={t('visits.assessment')} value={content.assessment ?? ''} onChange={(e) => set('assessment', e.target.value)} />
            : <ReadText value={content.assessment} />}
          <Typography variant="h4" component="h3" sx={{ mt: 2.5, mb: 1 }}>{t('visits.diagnoses')}</Typography>
          <DiagnosesEditor value={content.diagnoses} editing={editing} onChange={(v) => set('diagnoses', v)} />
        </Section>

        <Section title={t('visits.sectionPlan')}>
          {editing ? (
            <Stack spacing={2}>
              <TextField multiline minRows={3} label={t('visits.plan')} value={content.plan ?? ''} onChange={(e) => set('plan', e.target.value)} />
              <TextField slotProps={{ inputLabel: { shrink: true } }} type="date" label={t('visits.followUp')} value={content.followUpDate ?? ''}
                onChange={(e) => set('followUpDate', e.target.value || undefined)} sx={{ maxWidth: 240 }} />
            </Stack>
          ) : (
            <>
              <ReadText value={content.plan} />
              {content.followUpDate && <Typography sx={{ mt: 1 }}><b>{t('visits.followUp')}:</b> {formatDate(content.followUpDate, i18n.language)}</Typography>}
            </>
          )}
        </Section>

        {canAi && (
          <Section title={t('ai.sectionTitle')}>
            <VisitAiPanel patientId={patientId} visitId={visitId} clinicId={clinic?.id} />
          </Section>
        )}

        {canFollowUp && visit.status === 'FINALIZED' && (
          <Box id="followup" sx={{ scrollMarginTop: 80 }}><Section title={t('followup.sectionTitle')}>
            <VisitFollowUp visitId={visitId} patientId={patientId} plan={visit.content.plan} clinicId={clinic?.id} />
          </Section></Box>
        )}

        <Section title={t('rx.title')}>
          <VisitPrescriptions visitId={visitId} />
        </Section>

        <Section title={t('orders.title')}>
          <OrdersPanel orders={ordersQ.data ?? []} visitId={visitId} patientId={patientId} clinicId={clinic?.id}
            onChanged={() => { void ordersQ.refetch(); void qc.invalidateQueries({ queryKey: ['timeline', clinic?.id, patientId] }); }} />
        </Section>

        {canViewDocs && (
          <Section title={t('documents.visitAttachments')}>
            <DocumentsPanel patientId={patientId} clinicId={clinic?.id} visitId={visitId} defaultType="CLINICAL_PHOTO" compact />
          </Section>
        )}

        {(amendmentsQ.data?.length ?? 0) > 0 && (
          <Section title={t('visits.amendmentHistory')}>
            {amendmentsQ.data!.map((a) => (
              <Accordion key={a.id} disableGutters variant="outlined" sx={{ '&:before': { display: 'none' } }}>
                <AccordionSummary expandIcon={<ExpandMore />}>
                  <Box>
                    <Typography sx={{ fontWeight: 500 }}>#{a.sequence} · {a.reason}</Typography>
                    <Typography variant="body2" color="text.secondary">{a.amendedByName} · {formatDateTime(a.amendedAt, i18n.language)}</Typography>
                  </Box>
                </AccordionSummary>
                <AccordionDetails>
                  <Stack spacing={1.5}>
                    {a.changedFields.map((f) => (
                      <Box key={f}>
                        <Chip size="small" label={t(`visits.field.${f}`)} sx={{ mb: 0.5 }} />
                        <Typography variant="body2" color="text.secondary" sx={{ textDecoration: 'line-through' }}>{describe(f, a.before, t)}</Typography>
                        <Typography variant="body2">{describe(f, a.after, t)}</Typography>
                      </Box>
                    ))}
                  </Stack>
                </AccordionDetails>
              </Accordion>
            ))}
          </Section>
        )}
      </Stack>

      {/* Sticky action bar while editing. */}
      {editing && (
        <Box sx={{ position: 'sticky', bottom: 0, mt: 3, py: 1.5, px: 2, bgcolor: 'background.paper', borderTop: 1, borderColor: 'divider',
          display: 'flex', gap: 1.5, flexWrap: 'wrap', alignItems: 'center', zIndex: 2 }}>
          {mode === 'edit' ? (
            <>
              <Typography variant="body2" color="text.secondary" sx={{ flex: 1 }}>{dirty ? t('visits.unsaved') : t('visits.draftSaved')}</Typography>
              <Button color="error" onClick={() => setConfirmDiscard(true)}>{t('visits.discard')}</Button>
              <Button variant="outlined" onClick={() => save.mutate()} disabled={!dirty || save.isPending} loading={save.isPending}>{t('visits.saveDraft')}</Button>
              {canFinalize && <Button variant="contained" onClick={() => setConfirmFinalize(true)} disabled={finalize.isPending} loading={finalize.isPending}>{t('visits.finalize')}</Button>}
            </>
          ) : (
            <>
              <TextField label={t('visits.amendReason')} value={reason} onChange={(e) => setReason(e.target.value)} sx={{ flex: 1, minWidth: 220 }} required />
              <Button onClick={() => { setMode('view'); setContent({ ...emptyContent(), ...visit.content }); setReason(''); }}>{t('common.cancel')}</Button>
              <Button variant="contained" onClick={() => amend.mutate()} disabled={!reason.trim() || !dirty || amend.isPending} loading={amend.isPending}>{t('visits.saveAmendment')}</Button>
            </>
          )}
        </Box>
      )}

      <Dialog open={confirmFinalize} onClose={() => setConfirmFinalize(false)}>
        <DialogTitle>{t('visits.finalizeTitle')}</DialogTitle>
        <DialogContent><DialogContentText>{t('visits.finalizeBody')}</DialogContentText></DialogContent>
        <DialogActions>
          <Button onClick={() => setConfirmFinalize(false)}>{t('common.cancel')}</Button>
          <Button variant="contained" onClick={() => finalize.mutate()} disabled={finalize.isPending} loading={finalize.isPending}>{t('visits.finalize')}</Button>
        </DialogActions>
      </Dialog>
      <Dialog open={confirmDiscard} onClose={() => setConfirmDiscard(false)}>
        <DialogTitle>{t('visits.discardTitle')}</DialogTitle>
        <DialogContent><DialogContentText>{t('visits.discardBody')}</DialogContentText></DialogContent>
        <DialogActions>
          <Button onClick={() => setConfirmDiscard(false)}>{t('common.cancel')}</Button>
          <Button color="error" variant="contained" onClick={() => discard.mutate()}>{t('visits.discard')}</Button>
        </DialogActions>
      </Dialog>
      <Snackbar open={!!toast} autoHideDuration={3000} onClose={() => setToast(null)} message={toast} />
    </>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Card>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{title}</Typography>
        {children}
      </CardContent>
    </Card>
  );
}

function ReadText({ value }: { value?: string }) {
  return <Typography sx={{ whiteSpace: 'pre-wrap', color: value ? 'text.primary' : 'text.secondary' }}>{value || '—'}</Typography>;
}

function SymptomsEditor({ value, editing, onChange }: { value: Symptom[]; editing: boolean; onChange: (v: Symptom[]) => void }) {
  const { t } = useTranslation();
  const upd = (i: number, patch: Partial<Symptom>) => onChange(value.map((s, j) => (j === i ? { ...s, ...patch } : s)));
  if (!editing) {
    return value.length === 0 ? <ReadText /> : (
      <Stack spacing={0.75}>
        {value.map((s, i) => (
          <Typography key={i}>
            • {s.description}{s.duration && ` — ${s.duration}`}{s.severity && ` (${t(`visits.severity.${s.severity}`)})`}
            <Typography component="span" variant="body2" color="text.secondary"> · {t(`visits.source.${s.source}`)}</Typography>
          </Typography>
        ))}
      </Stack>
    );
  }
  return (
    <Stack spacing={1.5}>
      {value.map((s, i) => (
        <Box key={i} sx={{ display: 'grid', gap: 1, gridTemplateColumns: { xs: '1fr', md: '2fr 1fr 1fr 1.2fr auto' }, alignItems: 'center' }}>
          <TextField label={t('visits.symptom')} value={s.description} onChange={(e) => upd(i, { description: e.target.value })} />
          <TextField label={t('visits.duration')} value={s.duration ?? ''} onChange={(e) => upd(i, { duration: e.target.value })} />
          <TextField select label={t('visits.severityLabel')} value={s.severity ?? ''} onChange={(e) => upd(i, { severity: (e.target.value || undefined) as Symptom['severity'] })}>
            <MenuItem value="">—</MenuItem>
            {(['MILD', 'MODERATE', 'SEVERE'] as const).map((x) => <MenuItem key={x} value={x}>{t(`visits.severity.${x}`)}</MenuItem>)}
          </TextField>
          <TextField select label={t('visits.sourceLabel')} value={s.source} onChange={(e) => upd(i, { source: e.target.value as Symptom['source'] })}>
            {(['PATIENT_REPORTED', 'CLINICIAN_OBSERVED'] as const).map((x) => <MenuItem key={x} value={x}>{t(`visits.source.${x}`)}</MenuItem>)}
          </TextField>
          <IconButton aria-label={t('visits.remove')} onClick={() => onChange(value.filter((_, j) => j !== i))}><DeleteOutline /></IconButton>
        </Box>
      ))}
      <Box><Button size="small" onClick={() => onChange([...value, { description: '', source: 'PATIENT_REPORTED' }])}>{t('visits.addSymptom')}</Button></Box>
    </Stack>
  );
}

function DiagnosesEditor({ value, editing, onChange }: { value: Diagnosis[]; editing: boolean; onChange: (v: Diagnosis[]) => void }) {
  const { t } = useTranslation();
  const upd = (i: number, patch: Partial<Diagnosis>) => onChange(value.map((d, j) => (j === i ? { ...d, ...patch } : d)));
  if (!editing) {
    return value.length === 0 ? <ReadText /> : (
      <Stack spacing={1}>
        {value.map((d, i) => (
          <Box key={i} sx={{ display: 'flex', gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
            {d.code && <Chip size="small" label={<bdi>{d.code}</bdi>} />}
            <Typography sx={{ fontWeight: d.kind === 'PRIMARY' ? 600 : 400 }}>{d.description}</Typography>
            <Chip size="small" variant="outlined" label={t(`visits.certainty.${d.certainty}`)} />
            {d.kind === 'PRIMARY' && <Chip size="small" color="primary" variant="outlined" label={t('visits.kind.PRIMARY')} />}
          </Box>
        ))}
      </Stack>
    );
  }
  return (
    <Stack spacing={1.5}>
      {value.map((d, i) => (
        <Box key={i} sx={{ display: 'grid', gap: 1, gridTemplateColumns: { xs: '1fr', md: '0.8fr 2.4fr 1fr 1.2fr auto' }, alignItems: 'center' }}>
          <TextField slotProps={{ htmlInput: { dir: 'ltr', style: { textTransform: 'uppercase' } } }} label={t('visits.icd')} value={d.code ?? ''}
            onChange={(e) => upd(i, { code: e.target.value.toUpperCase() })} placeholder="J06.9" />
          <TextField label={t('visits.diagnosisDescription')} value={d.description} onChange={(e) => upd(i, { description: e.target.value })} />
          <TextField select label={t('visits.kindLabel')} value={d.kind} onChange={(e) => upd(i, { kind: e.target.value as Diagnosis['kind'] })}>
            {(['PRIMARY', 'SECONDARY'] as const).map((x) => <MenuItem key={x} value={x}>{t(`visits.kind.${x}`)}</MenuItem>)}
          </TextField>
          <TextField select label={t('visits.certaintyLabel')} value={d.certainty} onChange={(e) => upd(i, { certainty: e.target.value as Diagnosis['certainty'] })}>
            {(['CONFIRMED', 'PROVISIONAL', 'DIFFERENTIAL'] as const).map((x) => <MenuItem key={x} value={x}>{t(`visits.certainty.${x}`)}</MenuItem>)}
          </TextField>
          <IconButton aria-label={t('visits.remove')} onClick={() => onChange(value.filter((_, j) => j !== i))}><DeleteOutline /></IconButton>
        </Box>
      ))}
      <Box>
        <Button size="small" onClick={() => onChange([...value, { description: '', kind: value.length === 0 ? 'PRIMARY' : 'SECONDARY', certainty: 'PROVISIONAL' }])}>
          {t('visits.addDiagnosis')}
        </Button>
      </Box>
    </Stack>
  );
}

/** Plain-text rendering of one content field, for the amendment before/after view. */
function describe(field: string, c: VisitContent, t: (k: string) => string): string {
  switch (field) {
    case 'symptoms': return c.symptoms?.map((s) => s.description).join(', ') || '—';
    case 'diagnoses': return c.diagnoses?.map((d) => (d.code ? `${d.code} ${d.description}` : d.description)).join(', ') || '—';
    case 'vitals': return Object.entries(c.vitals ?? {}).filter(([, v]) => v != null)
      .map(([k, v]) => `${t(`visits.vital.${k}`)}: ${v}`).join(' · ') || '—';
    default: return String((c as unknown as Record<string, unknown>)[field] ?? '—');
  }
}
