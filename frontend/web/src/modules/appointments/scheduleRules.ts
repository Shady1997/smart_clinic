import type { DoctorSchedule } from '@/types/api';

type Block = DoctorSchedule['weekly'][number];
export type BlockProblem = 'incomplete' | 'endBeforeStart' | 'overlap';

const minutes = (v: string | undefined) => {
  const m = /^(\d{2}):(\d{2})/.exec(v ?? '');
  return m ? Number(m[1]) * 60 + Number(m[2]) : null;
};
/** An end of 00:00 means "until midnight" (same rule as the server). */
const endMinutes = (v: string | undefined) => { const m = minutes(v); return m === 0 ? 24 * 60 : m; };

/** Problems per block index, mirroring the server's checks so the doctor sees exactly which row to fix. */
export function blockProblems(weekly: Block[]): Map<number, BlockProblem> {
  const out = new Map<number, BlockProblem>();
  weekly.forEach((b, i) => {
    const s = minutes(b.start); const e = endMinutes(b.end);
    if (s === null || e === null) out.set(i, 'incomplete');
    else if (e <= s) out.set(i, 'endBeforeStart');
  });
  const byDay = new Map<string, { i: number; s: number; e: number }[]>();
  weekly.forEach((b, i) => {
    if (out.has(i)) return;
    const list = byDay.get(b.day) ?? [];
    list.push({ i, s: minutes(b.start)!, e: endMinutes(b.end)! });
    byDay.set(b.day, list);
  });
  for (const list of byDay.values()) {
    list.sort((a, b) => a.s - b.s);
    for (let k = 1; k < list.length; k++) {
      if (list[k].s < list[k - 1].e) { out.set(list[k].i, 'overlap'); out.set(list[k - 1].i, 'overlap'); }
    }
  }
  return out;
}
