import { describe, expect, it, vi } from 'vitest';
import { render, screen, fireEvent, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import i18n from '../../src/localization/i18n';
import { LegalPage } from '../../src/modules/privacy/LegalPage';
import { SpecialtyFields } from '../../src/modules/specialty/SpecialtyFields';
import { SafetyAlerts, alertText } from '../../src/modules/prescriptions/SafetyAlerts';
import { Cited } from '../../src/modules/ai/SuggestionCard';
import { Conversation } from '../../src/modules/followup/Conversation';
import { errorMessage } from '../../src/components/ErrorAlert';
import { ApiError } from '../../src/services/api';
import type { AiSuggestion, FollowUpView, RxAlert, SpecialtyTemplate } from '../../src/types/api';

const inRouter = (ui: React.ReactElement) => render(<MemoryRouter>{ui}</MemoryRouter>);

describe('legal pages', () => {
  it('render the draft notice, headings and lists in English', () => {
    inRouter(<LegalPage doc="privacy" />);
    expect(screen.getByRole('heading', { level: 1, name: 'Privacy policy' })).toBeInTheDocument();
    expect(screen.getByText(/DRAFT — version draft-2026-11/)).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 2, name: 'Who we are and our role' })).toBeInTheDocument();
    expect(screen.getAllByRole('listitem').length).toBeGreaterThan(8);
    // A paragraph followed by a list renders as two blocks, not one run-on line with dashes.
    expect(screen.queryByText(/practice and that patients use .* - For/)).toBeNull();
  });

  it('switch to Arabic text', async () => {
    await i18n.changeLanguage('ar');
    inRouter(<LegalPage doc="terms" />);
    expect(screen.getByRole('heading', { level: 1, name: 'شروط الاستخدام' })).toBeInTheDocument();
    expect(screen.getByText(/ليست خدمة طوارئ/)).toBeInTheDocument();
  });
});

const template: SpecialtyTemplate = {
  id: 't', ownerKey: 'PLATFORM', code: 'TEST', version: 1, status: 'PUBLISHED', name: { en: 'Test', ar: 'اختبار' },
  sections: [{ key: 's', title: { en: 'Assessment', ar: 'التقييم' }, fields: [
    { key: 'overall', type: 'SELECT', label: { en: 'Overall', ar: 'الحالة' }, required: true,
      options: [{ value: 'better', label: { en: 'Better', ar: 'أفضل' } }, { value: 'same', label: { en: 'The same', ar: 'كما هو' } }] },
    { key: 'temperature', type: 'NUMBER', label: { en: 'Temperature', ar: 'الحرارة' }, required: false, unit: '°C', min: 34, max: 43, options: [] },
    { key: 'smoker', type: 'BOOLEAN', label: { en: 'Smoker', ar: 'مدخن' }, required: false, options: [] },
  ] }],
} as unknown as SpecialtyTemplate;

describe('specialty form fields', () => {
  it('show option labels, units and yes/no in read mode', () => {
    render(<SpecialtyFields template={template} values={{ overall: 'same', temperature: 38.6, smoker: false }} editing={false} />);
    expect(screen.getByText('The same')).toBeInTheDocument();
    expect(screen.getByText(/38\.6/)).toBeInTheDocument();
    expect(screen.getByText(/°C/)).toBeInTheDocument();
  });

  it('report typed numbers as numbers and show the required hint', () => {
    const onChange = vi.fn();
    render(<SpecialtyFields template={template} values={{}} editing onChange={onChange} requiredHint="Please answer" />);
    expect(screen.getByText('Please answer')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Temperature/), { target: { value: '39.2' } });
    expect(onChange).toHaveBeenLastCalledWith(expect.objectContaining({ temperature: 39.2 }));
  });

  it('show server validation errors next to the field', () => {
    render(<SpecialtyFields template={template} values={{}} editing onChange={() => {}} errors={['temperature: must be at most 43']} />);
    expect(screen.getByText(/must be at most 43/)).toBeInTheDocument();
  });
});

describe('medication safety alerts', () => {
  const allergy: RxAlert = { type: 'ALLERGY', level: 'BLOCKING', code: 'A', itemIds: ['i1'], params: { drug: 'Amoxil 500', ingredient: 'amoxicillin', allergy: 'Penicillin' } };
  const info: RxAlert = { type: 'DEMO_DATA', level: 'INFO', code: 'D', itemIds: [], params: {} };

  it('word an allergy alert with the drug and the allergy', () => {
    const text = alertText(allergy, i18n.t.bind(i18n) as never);
    expect(text).toContain('Amoxil 500');
    expect(text).toContain('Penicillin');
  });

  it('show blocking alerts before information', () => {
    render(<SafetyAlerts alerts={[info, allergy]} />);
    const alerts = screen.getAllByRole('alert');
    expect(alerts[0]).toHaveTextContent('Amoxil 500');
  });
});

describe('AI citations', () => {
  const s = { sources: [{ ref: 'S1', type: 'ALLERGY', recordId: 'h', label: 'Allergy: Penicillin' }, { ref: 'C', type: 'CURRENT_VISIT', recordId: 'v', label: 'current visit' }] } as unknown as AiSuggestion;

  it('turn [S1] and [C] into chips and flag citations to records that do not exist', () => {
    render(<Cited text="Penicillin allergy [S1]. Fever today [C]. Invented [S9]." s={s} />);
    expect(screen.getByText('S1')).toBeInTheDocument();
    expect(screen.getByText('C')).toBeInTheDocument();
    expect(screen.getByText('?')).toBeInTheDocument();
    expect(screen.queryByText('[S1]')).toBeNull();
  });
});

describe('follow-up conversation', () => {
  const view = {
    plan: { id: 'f', patientId: 'p', patientName: 'Fatma Mahmoud', visitId: 'v', doctorId: 'd', doctorName: 'Dr. Mona', status: 'ACTIVE', instructions: '',
      instructionItems: ['Take Panadol if fever.', 'Drink water.', 'You can shower from tomorrow.'], questionKeys: [], checkIns: [], emergencyNumber: '123',
      startedAt: '', endsAt: '', openEscalations: 1, unreadForDoctor: 0, unreadForPatient: 0 },
    messages: [
      { id: '1', sender: 'PATIENT', kind: 'QUESTION', text: 'Can I shower today?', createdAt: '2026-11-27T12:00:00Z' },
      { id: '2', sender: 'BOT', kind: 'BOT_ANSWER', text: "Your doctor's instructions say: You can shower from tomorrow.", citations: ['I3'], createdAt: '2026-11-27T12:00:02Z' },
      { id: '3', sender: 'SYSTEM', kind: 'EMERGENCY', key: 'FOLLOWUP_EMERGENCY', params: { number: '123' }, createdAt: '2026-11-28T18:20:01Z' },
    ],
    escalations: [], form: template,
  } as unknown as FollowUpView;

  it('show the patient name to the doctor and mark what the patient was shown', () => {
    render(<Conversation view={view} as="doctor" />);
    expect(screen.getByText('Fatma Mahmoud')).toBeInTheDocument();
    expect(screen.getByText('Shown to the patient:')).toBeInTheDocument();
    expect(screen.getByText(/Call 123 now/)).toBeInTheDocument();
    expect(screen.getByText('Instruction 3')).toBeInTheDocument();
  });

  it('call the patient "You" in their own view', () => {
    render(<Conversation view={view} as="patient" />);
    expect(screen.getByText('You')).toBeInTheDocument();
    expect(screen.queryByText('Shown to the patient:')).toBeNull();
  });
});

describe('error messages', () => {
  it('translate known codes; in English show the server explanation', async () => {
    await i18n.changeLanguage('en');
    const t = i18n.t.bind(i18n) as (k: string) => string;
    expect(errorMessage(new ApiError('PATIENT_NOT_FOUND', 'x', 404), t)).toBe('Patient record not found.');
    expect(errorMessage(new ApiError('SCHEDULE_INVALID', 'A block must end after it starts.', 400), t)).toBe('A block must end after it starts.');
    expect(errorMessage(new Error('boom'), t)).toBe(i18n.t('common.unexpected'));
  });

  it('in Arabic never show English server text', async () => {
    await i18n.changeLanguage('ar');
    const t = i18n.t.bind(i18n) as (k: string) => string;
    expect(errorMessage(new ApiError('PATIENT_NOT_FOUND', 'x', 404), t)).toBe('سجل المريض غير موجود.');
    expect(errorMessage(new ApiError('SCHEDULE_INVALID', 'A block must end after it starts.', 400), t)).toMatch(/^يجب أن ينتهي وقت الفترة بعد بدايتها/);
    expect(errorMessage(new ApiError('SCHEDULE_INVALID', 'Working blocks on SUNDAY overlap.', 400), t)).toContain('يوم الأحد');
    // An explanation the app has no wording for yet → the general Arabic message for that code.
    expect(errorMessage(new ApiError('VALIDATION_FAILED', 'Brand new server sentence.', 400), t)).toBe(i18n.t('errors.VALIDATION_FAILED'));
    // An unknown code → general Arabic message, not the English text.
    expect(errorMessage(new ApiError('SOMETHING_NEW', 'English only', 400), t)).toBe(i18n.t('common.unexpected'));
    await i18n.changeLanguage('en');
  });
});

void within;
