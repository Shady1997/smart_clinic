import { useState } from 'react';
import { Box, Stack, Typography, useTheme } from '@mui/material';

/**
 * Small dependency-free SVG charts (bar, donut) that follow the theme in light and dark mode
 * and right-to-left order. Each chart has a text summary for screen readers.
 */
export interface Series { key: string; label: string; color: string; values: number[] }

export function BarChart({ labels, series, height = 200, format = (v: number) => String(v), stacked = true, ariaLabel }:
  { labels: string[]; series: Series[]; height?: number; format?: (v: number) => string; stacked?: boolean; ariaLabel: string }) {
  const theme = useTheme();
  const rtl = theme.direction === 'rtl';
  const [hover, setHover] = useState<number | null>(null);
  const n = labels.length;
  const totals = labels.map((_, i) => series.reduce((s, x) => s + Math.max(0, x.values[i] ?? 0), 0));
  const max = Math.max(1, ...(stacked ? totals : series.flatMap((s) => s.values)));
  const nice = niceMax(max);
  const W = 600, H = height, padL = 36, padB = 22, padT = 8;
  const plotW = W - padL - 6, plotH = H - padB - padT;
  const slot = plotW / Math.max(1, n);
  const barW = Math.min(28, slot * (stacked ? 0.6 : 0.8 / Math.max(1, series.length)));
  const x0 = (i: number) => padL + (rtl ? n - 1 - i : i) * slot + slot / 2;
  const y = (v: number) => padT + plotH - (v / nice) * plotH;
  const grid = [0, 0.25, 0.5, 0.75, 1].map((f) => f * nice);
  const every = Math.ceil(n / 8);
  return (
    <Box sx={{ position: 'relative' }}>
      <svg viewBox={`0 0 ${W} ${H}`} width="100%" role="img" aria-label={ariaLabel} style={{ display: 'block', overflow: 'visible' }}>
        {grid.map((g) => (
          <g key={g}>
            <line x1={padL} x2={W - 6} y1={y(g)} y2={y(g)} stroke={theme.palette.divider} strokeDasharray={g ? '3 4' : undefined} />
            <text x={padL - 6} y={y(g) + 4} textAnchor="end" fontSize="11" fill={theme.palette.text.secondary} direction="ltr">{compact(g)}</text>
          </g>
        ))}
        {labels.map((l, i) => {
          let acc = 0;
          return (
            <g key={l + i} onMouseEnter={() => setHover(i)} onMouseLeave={() => setHover(null)}>
              <rect x={x0(i) - slot / 2} y={padT} width={slot} height={plotH} fill={hover === i ? theme.palette.action.hover : 'transparent'} />
              {series.map((s, si) => {
                const v = Math.max(0, s.values[i] ?? 0);
                if (!v) return null;
                const bx = stacked ? x0(i) - barW / 2 : x0(i) - (series.length * barW) / 2 + si * barW;
                const top = stacked ? y(acc + v) : y(v);
                const h = stacked ? y(acc) - y(acc + v) : y(0) - y(v);
                if (stacked) acc += v;
                return <rect key={s.key} x={bx} y={top} width={barW - (stacked ? 0 : 2)} height={Math.max(1, h)} rx={3} fill={s.color} />;
              })}
              {i % every === 0 && <text x={x0(i)} y={H - 6} textAnchor="middle" fontSize="11" fill={theme.palette.text.secondary}>{l}</text>}
            </g>
          );
        })}
      </svg>
      {hover !== null && (
        <Box sx={{ position: 'absolute', top: 0, insetInlineStart: 40, bgcolor: 'background.paper', border: 1, borderColor: 'divider', borderRadius: 1.5,
          px: 1.25, py: 0.75, boxShadow: 2, pointerEvents: 'none', fontSize: 13 }}>
          <Typography variant="body2" sx={{ fontWeight: 600 }}>{labels[hover]}</Typography>
          {series.map((s) => (
            <Stack key={s.key} direction="row" spacing={1} sx={{ alignItems: 'center' }}>
              <Box sx={{ width: 10, height: 10, borderRadius: 0.5, bgcolor: s.color }} />
              <Typography variant="body2">{s.label}: <b>{format(s.values[hover] ?? 0)}</b></Typography>
            </Stack>
          ))}
        </Box>
      )}
      {series.length > 1 && <Legend items={series} />}
    </Box>
  );
}

export function Donut({ items, center, sub, size = 168, ariaLabel }:
  { items: { key: string; label: string; value: number; color: string }[]; center: string; sub?: string; size?: number; ariaLabel: string }) {
  const theme = useTheme();
  const total = items.reduce((s, i) => s + i.value, 0);
  const r = 62, c = 2 * Math.PI * r;
  let offset = 0;
  return (
    <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2.5} sx={{ alignItems: 'center' }}>
      <Box sx={{ position: 'relative', width: size, height: size, flexShrink: 0 }}>
        <svg viewBox="0 0 160 160" width={size} height={size} role="img" aria-label={ariaLabel}>
          <circle cx="80" cy="80" r={r} fill="none" stroke={theme.palette.divider} strokeWidth="18" />
          {total > 0 && items.filter((i) => i.value > 0).map((i) => {
            const len = (i.value / total) * c;
            const el = <circle key={i.key} cx="80" cy="80" r={r} fill="none" stroke={i.color} strokeWidth="18"
              strokeDasharray={`${Math.max(0, len - 2)} ${c}`} strokeDashoffset={-offset} transform="rotate(-90 80 80)" />;
            offset += len;
            return el;
          })}
        </svg>
        <Box sx={{ position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center' }}>
          <Typography sx={{ fontSize: 30, fontWeight: 700, lineHeight: 1 }}>{center}</Typography>
          {sub && <Typography variant="body2" color="text.secondary">{sub}</Typography>}
        </Box>
      </Box>
      <Stack spacing={0.75} sx={{ minWidth: 0 }}>
        {items.map((i) => (
          <Stack key={i.key} direction="row" spacing={1} sx={{ alignItems: 'center' }}>
            <Box sx={{ width: 10, height: 10, borderRadius: '50%', bgcolor: i.color, flexShrink: 0 }} />
            <Typography variant="body2" sx={{ flex: 1 }}>{i.label}</Typography>
            <Typography variant="body2" sx={{ fontWeight: 700, minWidth: 24, textAlign: 'end' }}>{i.value}</Typography>
          </Stack>
        ))}
      </Stack>
    </Stack>
  );
}

function Legend({ items }: { items: { key: string; label: string; color: string }[] }) {
  return (
    <Stack direction="row" spacing={2} sx={{ justifyContent: 'center', mt: 1, flexWrap: 'wrap' }}>
      {items.map((s) => (
        <Stack key={s.key} direction="row" spacing={0.75} sx={{ alignItems: 'center' }}>
          <Box sx={{ width: 10, height: 10, borderRadius: 0.5, bgcolor: s.color }} />
          <Typography variant="body2" color="text.secondary">{s.label}</Typography>
        </Stack>
      ))}
    </Stack>
  );
}

function niceMax(v: number) {
  const p = Math.pow(10, Math.floor(Math.log10(v)));
  const m = v / p;
  return (m <= 1 ? 1 : m <= 2 ? 2 : m <= 2.5 ? 2.5 : m <= 5 ? 5 : 10) * p;
}

function compact(v: number) {
  if (v >= 1_000_000) return `${+(v / 1_000_000).toFixed(1)}M`;
  if (v >= 1000) return `${+(v / 1000).toFixed(1)}k`;
  return String(+v.toFixed(1));
}

/** A tiny trend line for number cards (e.g. the last 7 days). Decorative: the number next to it says the value. */
export function Sparkline({ values, color, width = 96, height = 32 }: { values: number[]; color: string; width?: number; height?: number }) {
  if (values.length < 2) return null;
  const max = Math.max(...values, 1);
  const min = Math.min(...values, 0);
  const span = max - min || 1;
  const pts = values.map((v, i) => [(i / (values.length - 1)) * (width - 4) + 2, height - 2 - ((v - min) / span) * (height - 4)]);
  const d = pts.map(([x, y], i) => `${i ? 'L' : 'M'}${x.toFixed(1)},${y.toFixed(1)}`).join(' ');
  const area = `${d} L${pts[pts.length - 1][0].toFixed(1)},${height} L${pts[0][0].toFixed(1)},${height} Z`;
  return (
    <svg width={width} height={height} viewBox={`0 0 ${width} ${height}`} aria-hidden="true" style={{ display: 'block', direction: 'ltr' }}>
      <path d={area} fill={color} opacity={0.12} />
      <path d={d} fill="none" stroke={color} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />
      <circle cx={pts[pts.length - 1][0]} cy={pts[pts.length - 1][1]} r={2.5} fill={color} />
    </svg>
  );
}

/** Downloads rows as a CSV file Excel opens correctly in Arabic (UTF-8 with BOM). */
export function downloadCsv(filename: string, header: string[], rows: (string | number)[][]) {
  const esc = (v: string | number) => { const s = String(v); return /[",\n;]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s; };
  const text = '\uFEFF' + [header, ...rows].map((r) => r.map(esc).join(',')).join('\r\n');
  const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
