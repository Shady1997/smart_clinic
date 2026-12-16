import { useSearchParams } from 'react-router-dom';
import { ToggleButton, ToggleButtonGroup } from '@mui/material';
import { useTranslation } from 'react-i18next';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { DentalChartPanel } from './DentalChartPanel';
import { GrowthPanel } from './GrowthPanel';
import { VaccinationsPanel } from './VaccinationsPanel';
import { BodyDiagramPanel } from './BodyDiagramPanel';

const CHARTS = ['body', 'dental', 'growth', 'vaccines'] as const;
type Chart = typeof CHARTS[number];

/** Specialty charts on the patient record. Opens on the one that fits the clinic (teeth for dentists, growth for paediatrics). */
export function PatientChartsTab({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t } = useTranslation();
  const { clinic } = useWorkspace();
  const [params, setParams] = useSearchParams();
  const fallback: Chart = clinic?.specialtyCode === 'DENTISTRY' ? 'dental' : clinic?.specialtyCode === 'PEDIATRICS' ? 'growth' : 'body';
  const requested = params.get('chart') as Chart | null;
  const chart: Chart = requested && CHARTS.includes(requested) ? requested : fallback;
  return (
    <>
      <ToggleButtonGroup size="small" exclusive value={chart} sx={{ mb: 2, flexWrap: 'wrap' }}
        onChange={(_, v) => v && setParams({ tab: 'charts', chart: v }, { replace: true })}>
        {CHARTS.map((c) => <ToggleButton key={c} value={c}>{t(`charts.${c}`)}</ToggleButton>)}
      </ToggleButtonGroup>
      {chart === 'dental' && <DentalChartPanel patientId={patientId} clinicId={clinicId} />}
      {chart === 'growth' && <GrowthPanel patientId={patientId} clinicId={clinicId} />}
      {chart === 'vaccines' && <VaccinationsPanel patientId={patientId} clinicId={clinicId} />}
      {chart === 'body' && <BodyDiagramPanel patientId={patientId} clinicId={clinicId} />}
    </>
  );
}
