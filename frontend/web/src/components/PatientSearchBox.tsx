import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Autocomplete, Box, InputAdornment, TextField, Typography, alpha } from '@mui/material';
import SearchOutlined from '@mui/icons-material/SearchOutlined';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { patientApi } from '@/modules/patients/patientApi';
import type { PatientSummary } from '@/types/api';

/** Patient search in the top bar, from any page. Ctrl+K (or /) jumps to it. */
export function PatientSearchBox() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [input, setInput] = useState('');
  const [query, setQuery] = useState('');
  const ref = useRef<HTMLInputElement>(null);
  useEffect(() => { const id = window.setTimeout(() => setQuery(input.trim()), 250); return () => window.clearTimeout(id); }, [input]);
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const typing = e.target instanceof HTMLElement && /^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName);
      if ((e.key.toLowerCase() === 'k' && (e.ctrlKey || e.metaKey)) || (e.key === '/' && !typing)) { e.preventDefault(); ref.current?.focus(); }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);
  const q = useQuery({ queryKey: ['patient-search-box', query], queryFn: () => patientApi.search(query, 0), enabled: query.length >= 2, meta: { silent: true } });
  return (
    <Autocomplete<PatientSummary>
      options={query.length >= 2 ? q.data?.items ?? [] : []}
      filterOptions={(x) => x}
      getOptionLabel={(p) => p.fullName}
      loading={q.isFetching}
      inputValue={input}
      onInputChange={(_, v, reason) => { if (reason !== 'reset') setInput(v); }}
      onChange={(_, p) => { if (p) { navigate(`/patients/${p.id}`); setInput(''); ref.current?.blur(); } }}
      value={null}
      noOptionsText={query.length < 2 ? t('search.typeMore') : t('search.none')}
      loadingText={t('common.loading')}
      sx={{ width: { md: 260, lg: 320 }, display: { xs: 'none', md: 'block' } }}
      renderOption={({ key, ...props }, p) => (
        <Box component="li" key={key} {...props} sx={{ display: 'block !important' }}>
          <Typography sx={{ fontWeight: 600 }}>{p.fullName}</Typography>
          <Typography variant="body2" color="text.secondary"><bdi>{[p.medicalRecordNumber, p.phone].filter(Boolean).join(' · ')}</bdi></Typography>
        </Box>
      )}
      renderInput={(params) => (
        <TextField {...params} inputRef={ref} placeholder={t('search.placeholder')} size="small"
          slotProps={{ ...params.slotProps, input: { ...params.slotProps.input, startAdornment: <InputAdornment position="start"><SearchOutlined sx={{ color: 'inherit', opacity: 0.8 }} /></InputAdornment>,
            endAdornment: <Box component="kbd" sx={{ fontSize: 11, opacity: 0.7, border: '1px solid currentColor', borderRadius: 1, px: 0.5, display: { md: 'none', lg: 'inline' } }}>Ctrl K</Box> } }}
          sx={{ '& .MuiOutlinedInput-root': { color: 'inherit', bgcolor: alpha('#FFFFFF', 0.12), borderRadius: 2,
            '& fieldset': { borderColor: alpha('#FFFFFF', 0.25) }, '&:hover fieldset': { borderColor: alpha('#FFFFFF', 0.5) },
            '&.Mui-focused': { bgcolor: alpha('#FFFFFF', 0.2) } } }} />
      )}
    />
  );
}
