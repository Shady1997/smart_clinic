import type { LabValue } from '@/types/api';

/**
 * Common tests with typical adult reference ranges, to fill the result form quickly. Ranges differ between labs,
 * ages and sexes, so they can be edited on every result; the lab report's own range should be used.
 */
export const LAB_PANELS: { key: string; values: LabValue[] }[] = [
  { key: 'cbc', values: [
    { name: 'Hemoglobin', value: '', unit: 'g/dL', refLow: 12, refHigh: 17 },
    { name: 'WBC', value: '', unit: '×10³/µL', refLow: 4, refHigh: 11 },
    { name: 'Platelets', value: '', unit: '×10³/µL', refLow: 150, refHigh: 450 },
    { name: 'Hematocrit', value: '', unit: '%', refLow: 36, refHigh: 50 },
  ] },
  { key: 'diabetes', values: [
    { name: 'Fasting glucose', value: '', unit: 'mg/dL', refLow: 70, refHigh: 99 },
    { name: 'HbA1c', value: '', unit: '%', refLow: 4, refHigh: 5.6 },
  ] },
  { key: 'lipids', values: [
    { name: 'Total cholesterol', value: '', unit: 'mg/dL', refHigh: 200 },
    { name: 'LDL', value: '', unit: 'mg/dL', refHigh: 100 },
    { name: 'HDL', value: '', unit: 'mg/dL', refLow: 40 },
    { name: 'Triglycerides', value: '', unit: 'mg/dL', refHigh: 150 },
  ] },
  { key: 'kidney', values: [
    { name: 'Creatinine', value: '', unit: 'mg/dL', refLow: 0.6, refHigh: 1.3 },
    { name: 'Urea', value: '', unit: 'mg/dL', refLow: 15, refHigh: 45 },
    { name: 'Uric acid', value: '', unit: 'mg/dL', refLow: 3.5, refHigh: 7.2 },
  ] },
  { key: 'liver', values: [
    { name: 'ALT', value: '', unit: 'U/L', refLow: 7, refHigh: 56 },
    { name: 'AST', value: '', unit: 'U/L', refLow: 10, refHigh: 40 },
    { name: 'Total bilirubin', value: '', unit: 'mg/dL', refLow: 0.1, refHigh: 1.2 },
  ] },
  { key: 'thyroid', values: [{ name: 'TSH', value: '', unit: 'mIU/L', refLow: 0.4, refHigh: 4 }] },
  { key: 'other', values: [
    { name: 'CRP', value: '', unit: 'mg/L', refHigh: 5 },
    { name: 'Vitamin D', value: '', unit: 'ng/mL', refLow: 30, refHigh: 100 },
    { name: 'Ferritin', value: '', unit: 'ng/mL', refLow: 30, refHigh: 400 },
  ] },
];

/** Same rule as the server: numbers in Arabic digits or with a decimal comma count. */
export function labFlag(v: LabValue): LabValue['flag'] {
  const n = Number(v.value.trim().replace(/[٠-٩]/g, (d) => String('٠١٢٣٤٥٦٧٨٩'.indexOf(d))).replace(/[٫,]/g, '.').replace(/^[<>≤≥=\s]+/, ''));
  if (!v.value.trim() || Number.isNaN(n) || (v.refLow == null && v.refHigh == null)) return undefined;
  if (v.refLow != null && n < v.refLow) return 'LOW';
  if (v.refHigh != null && n > v.refHigh) return 'HIGH';
  return 'NORMAL';
}
