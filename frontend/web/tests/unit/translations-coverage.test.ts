import { describe, expect, it } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'fs';
import { join } from 'path';
import ar from '../../src/localization/ar.json';
import en from '../../src/localization/en.json';
import { arServerMessages, arabicServerMessage } from '../../src/localization/serverMessages';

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
    const missing = codes.filter((c) => typeof get(en as Tree, `errors.${c}`) !== 'string' || typeof get(ar as Tree, `errors.${c}`) !== 'string');
    expect(missing).toEqual([]);
  });
});

/** Every English explanation the server can attach to these codes, with `{n}` where it inserts a value. */
function serverMessages(): string[] {
  const javaRoot = join(__dirname, '../../../../backend/smart-clinic-api/src/main/java');
  const javaFiles = (dir: string): string[] => readdirSync(dir).flatMap((f) => {
    const p = join(dir, f);
    return statSync(p).isDirectory() ? javaFiles(p) : f.endsWith('.java') ? [p] : [];
  });
  const CODES = 'VALIDATION_FAILED|SCHEDULE_INVALID|APPOINTMENT_STATE|PAYMENT_STATE';
  const exprAt = (s: string, i: number) => { // the argument expression starting at i (up to the next top-level , or ))
    let depth = 0; let j = i;
    while (j < s.length) {
      const c = s[j];
      if (c === '"') { j++; while (s[j] !== '"') j += s[j] === '\\' ? 2 : 1; j++; continue; }
      if ('([{'.includes(c)) depth++;
      else if (')]}'.includes(c)) { if (depth === 0) break; depth--; }
      else if (c === ',' && depth === 0) break;
      j++;
    }
    return s.slice(i, j);
  };
  const sample = (e: string) => { let n = 0; // "a" + x + "b" → "a{0}b"
    return (e.trim().match(/"(?:[^"\\]|\\.)*"|[^+]+/g) ?? []).map((p) => p.trim()).filter(Boolean)
      .map((p) => (p.startsWith('"') ? p.slice(1, -1).replace(/\\"/g, '"') : `{${n++}}`)).join('');
  };
  const out = new Set<string>();
  for (const f of javaFiles(javaRoot)) {
    const s = readFileSync(f, 'utf8');
    const starts = [new RegExp(`ErrorCode\\.(?:${CODES})(?:\\.name\\(\\))?\\s*,\\s*`, 'g')];
    if (new RegExp(`void bad\\(String m\\) \\{ throw new BusinessException\\(ErrorCode\\.(?:${CODES})`).test(s)) starts.push(/\bbad\(\s*(?=")/g);
    if (/BusinessException state\(String m\)/.test(s)) starts.push(/\bstate\(\s*(?=")/g);
    if (new RegExp(`BusinessException invalid\\(String message\\) \\{ return new BusinessException\\(ErrorCode\\.(?:${CODES})`).test(s)) starts.push(/\binvalid\(\s*(?=")/g);
    for (const re of starts) for (const m of s.matchAll(re)) {
      const e = exprAt(s, m.index! + m[0].length);
      if (e.includes('"')) out.add(sample(e));
    }
  }
  return [...out];
}

describe('every case-specific server explanation has Arabic wording', () => {
  const messages = serverMessages();
  it('finds the messages in the backend', () => { expect(messages.length).toBeGreaterThan(80); });
  it('has an Arabic translation for each', () => {
    expect(messages.filter((m) => !arServerMessages[m])).toEqual([]);
  });
  it('fills in values, translating weekdays', () => {
    expect(arabicServerMessage('Working blocks on MONDAY overlap.', (v) => (v === 'MONDAY' ? 'الاثنين' : v)))
      .toBe('فترات العمل يوم الاثنين متداخلة. عدّل الأوقات بحيث لا تتقاطع.');
    expect(arabicServerMessage('A prescription can have up to 20 items.')).toBe('يمكن أن تحتوي الروشتة على 20 دواء كحد أقصى.');
    expect(arabicServerMessage('Something new the app has never seen.')).toBeNull();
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
