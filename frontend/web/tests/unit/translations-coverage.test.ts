import { describe, expect, it } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'fs';
import { join } from 'path';
import ar from '../../src/localization/ar.json';
import en from '../../src/localization/en.json';

type Tree = { [k: string]: string | Tree };
const get = (t: Tree, k: string): unknown => k.split('.').reduce<unknown>((n, p) => (n && typeof n === 'object' ? (n as Tree)[p] : undefined), t);
const files = (dir: string): string[] => readdirSync(dir).flatMap((f) => {
  const p = join(dir, f);
  return statSync(p).isDirectory() ? files(p) : /\.(tsx?)$/.test(f) ? [p] : [];
});

describe('every translation key used in the code exists', () => {
  const src = join(__dirname, '../../src');
  const used = new Map<string, string>();
  for (const f of files(src)) {
    const text = readFileSync(f, 'utf8');
    for (const m of text.matchAll(/\bt\(\s*'([a-zA-Z0-9_.-]+)'/g)) used.set(m[1], f.replace(src, 'src'));
  }

  it('finds the keys', () => { expect(used.size).toBeGreaterThan(300); });

  it('exists in English and Arabic as text', () => {
    const missing = [...used].filter(([k]) => typeof get(en as Tree, k) !== 'string' || typeof get(ar as Tree, k) !== 'string')
      .map(([k, f]) => `${k} (${f})`);
    expect(missing).toEqual([]);
  });
});

describe('every backend error code has a translated message', () => {
  it('covers ErrorCode.java in both languages', () => {
    const java = readFileSync(join(__dirname, '../../../../backend/smart-clinic-api/src/main/java/com/smartclinic/common/error/ErrorCode.java'), 'utf8');
    const codes = [...java.matchAll(/^\s{4}([A-Z][A-Z0-9_]+)\(HttpStatus/gm)].map((m) => m[1]);
    expect(codes.length).toBeGreaterThan(50);
    // These carry case-specific explanations from the server, which are shown as they are.
    const serverWorded = new Set(['VALIDATION_FAILED', 'SCHEDULE_INVALID', 'APPOINTMENT_STATE', 'PAYMENT_STATE']);
    const missing = codes.filter((c) => !serverWorded.has(c)).filter((c) => typeof get(en as Tree, `errors.${c}`) !== 'string' || typeof get(ar as Tree, `errors.${c}`) !== 'string');
    expect(missing).toEqual([]);
  });
});

describe('every medication safety alert type has wording', () => {
  it('covers SafetyEngine alert types', () => {
    const java = readFileSync(join(__dirname, '../../../../backend/smart-clinic-api/src/main/java/com/smartclinic/medications/SafetyEngine.java'), 'utf8');
    const types = java.match(/enum Type \{([^}]+)\}/)![1].split(',').map((s) => s.trim());
    const missing = types.filter((x) => typeof get(en as Tree, `safety.${x}`) !== 'string' || typeof get(ar as Tree, `safety.${x}`) !== 'string');
    expect(missing).toEqual([]);
  });
});
