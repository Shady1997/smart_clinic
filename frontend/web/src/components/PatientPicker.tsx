import { useEffect, useState } from 'react';
import { Autocomplete, TextField } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { patientApi } from '@/modules/patients/patientApi';
import type { PatientSummary } from '@/types/api';

/** Search-as-you-type patient chooser (name, phone or MRN) for dialogs. */
export function PatientPicker({ value, onChange, label, exclude }: {
  value: PatientSummary | null; onChange: (p: PatientSummary | null) => void; label?: string; exclude?: string;
}) {
  const { t } = useTranslation();
  const [input, setInput] = useState('');
  const [query, setQuery] = useState('');
  useEffect(() => { const h = setTimeout(() => setQuery(input.trim()), 250); return () => clearTimeout(h); }, [input]);
  const q = useQuery({ queryKey: ['patient-picker', query], queryFn: () => patientApi.search(query, 0), enabled: query.length >= 2 });
  const options = (q.data?.items ?? []).filter((p) => p.id !== exclude);
  return (
    <Autocomplete
      value={value}
      onChange={(_, v) => onChange(v)}
      inputValue={input}
      onInputChange={(_, v) => setInput(v)}
      options={options}
      filterOptions={(x) => x}
      loading={q.isFetching}
      getOptionLabel={(p) => `${p.fullName} · ${p.medicalRecordNumber}`}
      isOptionEqualToValue={(a, b) => a.id === b.id}
      noOptionsText={query.length < 2 ? t('picker.typeTwo') : t('picker.none')}
      renderInput={(params) => <TextField {...params} label={label ?? t('picker.patient')} />}
    />
  );
}
