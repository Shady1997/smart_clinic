import type { TFunction } from 'i18next';
import type { ReportSummary } from '@/types/api';

const cell = (v: string | number) => {
  const s = String(v);
  return /[",\n\r]/.test(s) || /^[=+\-@]/.test(s) ? `"${(/^[=+\-@]/.test(s) ? `'${s}` : s).replace(/"/g, '""')}"` : s;
};

/** Report as CSV (opens in Excel with Arabic intact thanks to the BOM). Amounts in major units, e.g. 250.00. */
export function reportCsv(r: ReportSummary, t: TFunction, digits: number) {
  const m = (minor: number) => (minor / 10 ** digits).toFixed(digits);
  const rows: (string | number)[][] = [];
  rows.push([t('reports.title'), `${r.from} → ${r.to}`, r.currency ?? '']);
  rows.push([]);
  rows.push([t('reports.date'), t('reports.deskIncome'), t('reports.onlineIncome'), t('reports.refunds'), t('reports.expenses'), t('reports.net'),
    t('reports.appointments'), t('reports.completed'), t('reports.visits'), t('reports.newPatients')]);
  for (const d of r.days) {
    rows.push([d.date, m(d.deskIncomeMinor), m(d.onlineIncomeMinor), m(d.refundMinor), m(d.expenseMinor), m(d.netMinor),
      d.appointments, d.completed, d.visits, d.newPatients]);
  }
  const x = r.totals;
  rows.push([t('reports.total'), m(x.deskIncomeMinor), m(x.onlineIncomeMinor), m(x.refundMinor), m(x.expenseMinor), m(x.netMinor),
    x.appointments, x.completed, x.visits, x.newPatients]);
  rows.push([]);
  rows.push([t('reports.doctor'), t('reports.income'), t('reports.appointments'), t('reports.completed'), t('reports.visits')]);
  for (const d of r.doctors) rows.push([d.doctorName ?? '—', m(d.incomeMinor), d.appointments, d.completed, d.visits]);
  return '﻿' + rows.map((row) => row.map(cell).join(',')).join('\r\n');
}
