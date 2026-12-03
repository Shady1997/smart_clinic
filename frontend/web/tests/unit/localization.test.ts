import { describe, expect, it } from 'vitest';
import ar from '../../src/localization/ar.json';
import en from '../../src/localization/en.json';

type Tree = { [k: string]: string | Tree };
const keys = (t: Tree, p = ''): string[] =>
  Object.entries(t).flatMap(([k, v]) => (typeof v === 'string' ? [p + k] : keys(v, `${p}${k}.`)));
const placeholders = (s: string) => (s.match(/\{\{\s*\w+\s*\}\}/g) ?? []).sort();

describe('translations', () => {
  it('Arabic and English define the same keys', () => {
    expect(keys(ar as Tree).sort()).toEqual(keys(en as Tree).sort());
  });

  it('interpolation placeholders match in both languages', () => {
    const get = (t: Tree, k: string) => k.split('.').reduce<Tree | string>((n, part) => (n as Tree)[part], t) as string;
    for (const k of keys(en as Tree)) {
      expect(placeholders(get(ar as Tree, k)), k).toEqual(placeholders(get(en as Tree, k)));
    }
  });
});
