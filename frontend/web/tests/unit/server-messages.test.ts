import { describe, expect, it } from 'vitest';
import { readFileSync, writeFileSync } from 'fs';
import { join } from 'path';
import { buildServerMessagesAr } from '@/localization/serverMessagesExport';
import { errorMessage } from '@/components/ErrorAlert';
import { ApiError } from '@/services/api';

const file = join(__dirname, '../../../../backend/smart-clinic-api/src/main/resources/i18n/server-messages-ar.json');

describe('Arabic error messages on the server', () => {
  it('match the app translations (regenerate with UPDATE_SERVER_MESSAGES=1)', () => {
    const expected = JSON.stringify(buildServerMessagesAr(), null, 1) + '\n';
    if (process.env.UPDATE_SERVER_MESSAGES) writeFileSync(file, expected);
    expect(readFileSync(file, 'utf8')).toBe(expected);
  });

  it('shows an Arabic message from the server as it is', () => {
    const t = ((k: string) => k) as never;
    const e = new ApiError('VALIDATION_FAILED', 'النقاط غير كافية.', 400);
    expect(errorMessage(e, t, 'ar')).toBe('النقاط غير كافية.');
  });
});
