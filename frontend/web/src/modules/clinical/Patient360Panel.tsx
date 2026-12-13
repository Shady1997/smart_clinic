import { useMemo, useState, type JSX, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { Box, Card, CardContent, Chip, Skeleton, Stack, ToggleButton, ToggleButtonGroup, Typography, alpha, useTheme } from '@mui/material';
import EventNoteOutlined from '@mui/icons-material/EventNoteOutlined';
import ScienceOutlined from '@mui/icons-material/ScienceOutlined';
import MedicationOutlined from '@mui/icons-material/MedicationOutlined';
import DescriptionOutlined from '@mui/icons-material/DescriptionOutlined';
import EventAvailableOutlined from '@mui/icons-material/EventAvailableOutlined';
import WarningAmberOutlined from '@mui/icons-material/WarningAmberOutlined';
import MonitorHeartOutlined from '@mui/icons-material/MonitorHeartOutlined';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { formatDate, formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { appointmentsApi } from '@/modules/appointments/appointmentsApi';
import { documentsApi } from '@/modules/documents/documentsApi';
import { rxApi } from '@/modules/prescriptions/prescriptionsApi';
import { clinicalApi } from './clinicalApi';

type Kind = 'VISIT' | 'LAB' | 'MEDICATION' | 'DOCUMENT' | 'APPOINTMENT';
interface Event { kind: Kind; id: string; at: string; title: string; subtitle?: string; flag?: 'abnormal' | 'pending'; to?: string }
const FILTERS: (Kind | 'ALL')[] = ['ALL', 'VISIT', 'LAB', 'MEDICATION', 'DOCUMENT', 'APPOINTMENT'];

/**
 * Patient 360: everything about the patient in one place — allergies, conditions, current medicines and last
 * vital signs at the side, and one dated stream of visits, tests, prescriptions, documents and appointments.
 */
export function Patient360Panel({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const theme = useTheme();
  const navigate = useNavigate();
  const lang = i18n.language;
  const canDocs = useCan('DOCUMENT_VIEW');
  const canAppts = useCan('APPOINTMENT_VIEW');
  const [filter, setFilter] = useState<Kind | 'ALL'>('ALL');
  const on = !!clinicId;
  const history = useQuery({ queryKey: ['history', clinicId, patientId], queryFn: () => clinicalApi.history(patientId), enabled: on });
  const timeline = useQuery({ queryKey: ['timeline', clinicId, patientId], queryFn: () => clinicalApi.timeline(patientId), enabled: on });
  const rx = useQuery({ queryKey: ['patient-rx', clinicId, patientId], queryFn: () => rxApi.forPatient(patientId), enabled: on });
  const docs = useQuery({ queryKey: ['documents', clinicId, patientId, false], queryFn: () => documentsApi.list(patientId, false), enabled: on && canDocs });
  const appts = useQuery({ queryKey: ['patient-appointments', clinicId, patientId], queryFn: () => appointmentsApi.forPatient(patientId), enabled: on && canAppts });
  const visits = useQuery({ queryKey: ['visits', clinicId, patientId, 0], queryFn: () => clinicalApi.visits(patientId), enabled: on });
  const lastVisitId = visits.data?.items.find((v) => v.status === 'FINALIZED')?.id ?? visits.data?.items[0]?.id;
  const lastVisit = useQuery({ queryKey: ['visit', clinicId, lastVisitId], queryFn: () => clinicalApi.visit(lastVisitId!), enabled: !!lastVisitId });

  const active = (history.data ?? []).filter((h) => h.status === 'ACTIVE');
  const allergies = active.filter((h) => h.category === 'ALLERGY');
  const conditions = active.filter((h) => h.category === 'CHRONIC_CONDITION');
  const recentCutoff = Date.now() - 90 * 86400_000;
  const medicines = useMemo(() => {
    const seen = new Map<string, { name: string; detail: string; at: string }>();
    for (const p of (rx.data ?? []).filter((x) => x.status === 'FINALIZED' && new Date(x.finalizedAt ?? x.createdAt).getTime() > recentCutoff)) {
      for (const it of p.items) if (!seen.has(it.displayName)) seen.set(it.displayName, { name: it.displayName, detail: [it.dose, it.frequency, it.duration].filter(Boolean).join(' · '), at: p.finalizedAt ?? p.createdAt });
    }
    active.filter((h) => h.category === 'CURRENT_MEDICATION').forEach((h) => { if (!seen.has(h.title)) seen.set(h.title, { name: h.title, detail: h.details ?? '', at: h.createdAt }); });
    return [...seen.values()];
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [rx.data, history.data]);

  const events: Event[] = useMemo(() => {
    const out: Event[] = [];
    for (const it of timeline.data ?? []) {
      out.push({ kind: it.kind === 'VISIT' ? 'VISIT' : 'LAB', id: `${it.kind}-${it.id}`, at: it.at, title: it.title ?? t(`timeline.kind.${it.kind}`),
        subtitle: [t(`timeline.kind.${it.kind}`), it.subtitle].filter(Boolean).join(' · '),
        flag: it.status === 'ABNORMAL' ? 'abnormal' : it.kind === 'ORDER' && it.status === 'ORDERED' ? 'pending' : undefined,
        to: it.visitId ? `/patients/${patientId}/visits/${it.visitId}` : undefined });
    }
    for (const p of rx.data ?? []) {
      if (p.status === 'CANCELLED') continue;
      out.push({ kind: 'MEDICATION', id: `rx-${p.id}`, at: p.finalizedAt ?? p.createdAt, title: p.items.map((i) => i.displayName).join('، ') || t('p360.prescription'),
        subtitle: `${t('p360.prescription')} ${p.prescriptionNumber}${p.status === 'DRAFT' ? ` · ${t('p360.draft')}` : ''}`, to: `/patients/${patientId}/visits/${p.visitId}` });
    }
    for (const d of docs.data ?? []) {
      out.push({ kind: 'DOCUMENT', id: `doc-${d.id}`, at: d.takenOn ?? d.createdAt, title: d.title, subtitle: t(`documents.type.${d.documentType}`), to: `?tab=documents` });
    }
    for (const a of appts.data ?? []) {
      if (a.status === 'CANCELLED' || a.status === 'PENDING_PAYMENT') continue;
      out.push({ kind: 'APPOINTMENT', id: `ap-${a.id}`, at: a.startAt, title: `${t(`appointments.status.${a.status}`)} · ${a.doctorName ?? ''}`, subtitle: a.reason });
    }
    return out.filter((e) => e.at).sort((a, b) => b.at.localeCompare(a.at));
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [timeline.data, rx.data, docs.data, appts.data, lang]);

  const shown = events.filter((e) => filter === 'ALL' || e.kind === filter);
  const groups = useMemo(() => {
    const g = new Map<string, Event[]>();
    for (const e of shown) {
      const k = new Intl.DateTimeFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { month: 'long', year: 'numeric' }).format(new Date(e.at));
      g.set(k, [...(g.get(k) ?? []), e]);
    }
    return [...g.entries()];
  }, [shown, lang]);

  const pal = theme.palette;
  const style: Record<Kind, { icon: JSX.Element; color: string }> = {
    VISIT: { icon: <EventNoteOutlined />, color: pal.primary.main },
    LAB: { icon: <ScienceOutlined />, color: pal.info.main },
    MEDICATION: { icon: <MedicationOutlined />, color: pal.success.main },
    DOCUMENT: { icon: <DescriptionOutlined />, color: pal.secondary?.main ?? pal.primary.dark },
    APPOINTMENT: { icon: <EventAvailableOutlined />, color: pal.warning.main },
  };
  const v = lastVisit.data?.content.vitals;
  const vitals = v ? [
    v.systolicMmHg && v.diastolicMmHg ? [t('p360.bp'), `${v.systolicMmHg}/${v.diastolicMmHg}`, 'mmHg'] : null,
    v.heartRateBpm ? [t('p360.hr'), String(v.heartRateBpm), 'bpm'] : null,
    v.temperatureC ? [t('p360.temp'), String(v.temperatureC), '°C'] : null,
    v.oxygenSaturationPct ? [t('p360.spo2'), String(v.oxygenSaturationPct), '%'] : null,
    v.weightKg ? [t('p360.weight'), String(v.weightKg), 'kg'] : null,
  ].filter(Boolean) as string[][] : [];
  const loading = timeline.isPending || rx.isPending;

  return (
    <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '320px 1fr' }, alignItems: 'start' }}>
      <Stack spacing={2} sx={{ position: { md: 'sticky' }, top: { md: 80 } }}>
        <Side title={t('p360.allergies')} icon={<WarningAmberOutlined />} color={allergies.length ? pal.error.main : pal.success.main} loading={history.isPending}>
          {allergies.length === 0 ? <Typography variant="body2" color="text.secondary">{t('p360.noAllergies')}</Typography> : (
            <Stack direction="row" sx={{ flexWrap: 'wrap', gap: 0.75 }}>
              {allergies.map((a) => <Chip key={a.id} size="small" color="error" variant={a.severity === 'SEVERE' || a.severity === 'LIFE_THREATENING' ? 'filled' : 'outlined'}
                label={a.reaction ? `${a.title} · ${a.reaction}` : a.title} />)}
            </Stack>
          )}
        </Side>
        <Side title={t('p360.conditions')} icon={<MonitorHeartOutlined />} color={pal.warning.main} loading={history.isPending}>
          {conditions.length === 0 ? <Typography variant="body2" color="text.secondary">{t('p360.none')}</Typography> : (
            <Stack direction="row" sx={{ flexWrap: 'wrap', gap: 0.75 }}>{conditions.map((c) => <Chip key={c.id} size="small" variant="outlined" label={c.title} />)}</Stack>
          )}
        </Side>
        <Side title={t('p360.medicines')} icon={<MedicationOutlined />} color={pal.success.main} loading={rx.isPending}>
          {medicines.length === 0 ? <Typography variant="body2" color="text.secondary">{t('p360.noMedicines')}</Typography> : (
            <Stack spacing={1}>
              {medicines.slice(0, 8).map((m) => (
                <Box key={m.name}>
                  <Typography variant="body2" sx={{ fontWeight: 600 }}><bdi>{m.name}</bdi></Typography>
                  {m.detail && <Typography variant="caption" color="text.secondary"><bdi>{m.detail}</bdi></Typography>}
                </Box>
              ))}
            </Stack>
          )}
        </Side>
        <Side title={t('p360.vitals')} subtitle={lastVisit.data ? formatDate(lastVisit.data.visitDate, lang) : undefined} icon={<MonitorHeartOutlined />} color={pal.primary.main} loading={visits.isPending}>
          {vitals.length === 0 ? <Typography variant="body2" color="text.secondary">{t('p360.noVitals')}</Typography> : (
            <Box sx={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 1 }}>
              {vitals.map(([label, value, unit]) => (
                <Box key={label} sx={{ p: 1, borderRadius: 2, bgcolor: alpha(pal.primary.main, 0.06) }}>
                  <Typography variant="caption" color="text.secondary">{label}</Typography>
                  <Typography sx={{ fontWeight: 700 }}><bdi>{value}</bdi> <Typography component="span" variant="caption" color="text.secondary">{unit}</Typography></Typography>
                </Box>
              ))}
            </Box>
          )}
        </Side>
      </Stack>

      <Card>
        <CardContent>
          <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ justifyContent: 'space-between', alignItems: { sm: 'center' }, gap: 1.5, mb: 2 }}>
            <Typography variant="h4" component="h2">{t('p360.title')}</Typography>
            <ToggleButtonGroup size="small" exclusive value={filter} onChange={(_, f) => f && setFilter(f)} sx={{ flexWrap: 'wrap' }}>
              {FILTERS.map((f) => (
                <ToggleButton key={f} value={f} sx={{ px: 1.25 }}>
                  {t(`p360.filter.${f}`)}
                  <Box component="span" sx={{ ms: 0.75, fontSize: 11, opacity: 0.7 }}>{f === 'ALL' ? events.length : events.filter((e) => e.kind === f).length}</Box>
                </ToggleButton>
              ))}
            </ToggleButtonGroup>
          </Stack>
          {loading && <Stack spacing={1}>{[0, 1, 2, 3].map((i) => <Skeleton key={i} variant="rounded" height={56} />)}</Stack>}
          {!loading && shown.length === 0 && <Typography color="text.secondary" sx={{ py: 3 }}>{t('p360.empty')}</Typography>}
          {groups.map(([month, list]) => (
            <Box key={month} sx={{ mb: 2 }}>
              <Typography variant="overline" color="text.secondary" sx={{ fontWeight: 700 }}>{month}</Typography>
              {list.map((e, i) => {
                const s = style[e.kind];
                return (
                  <Box key={e.id} sx={{ display: 'flex', gap: 1.5 }}>
                    <Box sx={{ display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
                      <Box sx={{ width: 34, height: 34, borderRadius: '50%', display: 'grid', placeItems: 'center', bgcolor: alpha(s.color, 0.14), color: s.color, mt: 1, '& svg': { fontSize: 19 } }}>{s.icon}</Box>
                      {i < list.length - 1 && <Box sx={{ flex: 1, width: 2, bgcolor: 'divider', my: 0.5 }} />}
                    </Box>
                    <Box onClick={() => e.to && navigate(e.to.startsWith('?') ? `/patients/${patientId}${e.to}` : e.to)}
                      sx={{ flex: 1, p: 1.25, my: 0.5, borderRadius: 2, cursor: e.to ? 'pointer' : 'default', border: 1, borderColor: e.flag === 'abnormal' ? 'warning.main' : 'divider',
                        '&:hover': { bgcolor: e.to ? 'action.hover' : undefined } }}>
                      <Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
                        <Typography sx={{ fontWeight: 600, flex: 1, minWidth: 0 }}><bdi>{e.title}</bdi></Typography>
                        {e.flag && <Chip size="small" color={e.flag === 'abnormal' ? 'warning' : 'default'} label={t(`p360.flag.${e.flag}`)} />}
                        <Typography variant="caption" color="text.secondary">{formatDateTime(e.at, lang)}</Typography>
                      </Stack>
                      {e.subtitle && <Typography variant="body2" color="text.secondary"><bdi>{e.subtitle}</bdi></Typography>}
                    </Box>
                  </Box>
                );
              })}
            </Box>
          ))}
        </CardContent>
      </Card>
    </Box>
  );
}

function Side({ title, subtitle, icon, color, loading, children }: { title: string; subtitle?: string; icon: JSX.Element; color: string; loading?: boolean; children: ReactNode }) {
  return (
    <Card sx={{ borderTop: 3, borderTopColor: color }}>
      <CardContent sx={{ pb: '16px !important' }}>
        <Stack direction="row" spacing={1} sx={{ alignItems: 'center', mb: 1.25 }}>
          <Box sx={{ color, display: 'flex' }}>{icon}</Box>
          <Typography sx={{ fontWeight: 700, flex: 1 }}>{title}</Typography>
          {subtitle && <Typography variant="caption" color="text.secondary">{subtitle}</Typography>}
        </Stack>
        {loading ? <Skeleton variant="rounded" height={36} /> : children}
      </CardContent>
    </Card>
  );
}
