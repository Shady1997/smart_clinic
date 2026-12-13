import { Navigate, Outlet, createBrowserRouter, useLocation } from 'react-router-dom';
import { Box } from '@mui/material';
import { useAuth } from '@/modules/auth/AuthContext';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { FullPageSpinner } from '@/components/FullPageSpinner';
import { AppLayout } from '@/layouts/AppLayout';
import { LoginPage } from '@/modules/auth/LoginPage';
import { RegisterPage } from '@/modules/auth/RegisterPage';
import { VerifyEmailPage } from '@/modules/auth/VerifyEmailPage';
import { OnboardingPage } from '@/modules/organization/OnboardingPage';
import { AuditPage } from '@/modules/organization/AuditPage';
import { DashboardPage } from '@/modules/dashboard/DashboardPage';
import { PatientsPage } from '@/modules/patients/PatientsPage';
import { PatientDetailPage } from '@/modules/patients/PatientDetailPage';
import { VisitEditorPage } from '@/modules/clinical/VisitEditorPage';
import { AppointmentsPage } from '@/modules/appointments/AppointmentsPage';
import { SchedulePage } from '@/modules/appointments/SchedulePage';
import { StaffPage } from '@/modules/clinic/StaffPage';
import { AcceptInvitationPage } from '@/modules/invitations/AcceptInvitationPage';
import { PatientProfilePage } from '@/modules/patient-portal/PatientProfilePage';
import { SecurityPage } from '@/modules/security/SecurityPage';
import { SettingsPage } from '@/modules/organization/SettingsPage';
import { NotificationsPage } from '@/modules/notifications/NotificationsPage';
import { PaymentsPage } from '@/modules/payments/PaymentsPage';
import { ChatInboxPage } from '@/modules/chat/ChatInboxPage';
import { PrescriptionPrintPage } from '@/modules/prescriptions/PrescriptionPrint';
import { TemplatesPage } from '@/modules/specialty/TemplatesPage';
import { FollowUpBoardPage } from '@/modules/followup/FollowUpBoardPage';
import { BillingPage } from '@/modules/billing/BillingPage';
import { InvoicePage } from '@/modules/billing/InvoicePage';
import { AdminLayout } from '@/modules/admin/AdminLayout';
import { AdminBlockedIpsPage } from '@/modules/admin/AdminBlockedIpsPage';
import { LegalPage } from '@/modules/privacy/LegalPage';
import { AdminDataRequestsPage } from '@/modules/privacy/AdminDataRequestsPage';
import { AdminAiQualityPage, AdminDrugDataPage, AdminJobsPage, AdminOrganizationPage, AdminOrganizationsPage, AdminOverviewPage, AdminSystemPage } from '@/modules/admin/AdminPages';
import { PatientFollowUpPage } from '@/modules/followup/PatientFollowUp';
import { TemplateEditorPage } from '@/modules/specialty/TemplateEditorPage';
import { PatientChatPage } from '@/modules/chat/PatientChat';
import { PaymentReturnPage } from '@/modules/payments/PaymentReturnPage';
import { SandboxCheckoutPage } from '@/modules/payments/SandboxCheckoutPage';
import { PatientOnly } from './PatientOnly';
import { RolesPage } from '@/modules/roles/RolesPage';
import { FindClinicPage } from '@/modules/directory/FindClinicPage';
import { ClinicsPage } from '@/modules/organization/ClinicsPage';
import { ClinicPublicPage } from '@/modules/profiles/ClinicPublicPage';
import { DoctorProfilePage } from '@/modules/profiles/DoctorProfilePage';
import { ClinicPageEditor } from '@/modules/profiles/ClinicPageEditor';
import { CashDeskPage } from '@/modules/cashdesk/CashDeskPage';
import { ReceiptPrintPage } from '@/modules/cashdesk/ReceiptPrintPage';
import { ReportsPage } from '@/modules/reports/ReportsPage';
import { DoctorsPage } from '@/modules/doctors/DoctorsPage';
import { LoyaltySettingsPage } from '@/modules/loyalty/LoyaltySettingsPage';
import { VoiceAssistantPage } from '@/modules/voice/VoiceAssistantPage';
import { LabPage } from '@/modules/lab/LabPage';
import { InventoryPage } from '@/modules/inventory/InventoryPage';
import { InsurancePage } from '@/modules/insurance/InsurancePage';

function RequireAuth() {
  const { status, signedOut } = useAuth();
  const location = useLocation();
  if (status === 'loading') return <FullPageSpinner />;
  // Remember the page only when the session expired or a link was opened — not after a deliberate sign-out.
  if (status === 'anonymous') return <Navigate to="/login" replace state={signedOut ? undefined : { from: location.pathname + location.search }} />;
  return <Outlet />;
}

function GuestOnly() {
  const { status } = useAuth();
  if (status === 'loading') return <FullPageSpinner />;
  return status === 'authenticated' ? <Navigate to="/" replace /> : <Outlet />;
}

/** Staff need a workspace; patients go to their own portal; staff with none go to onboarding. */
function StaffWorkspace() {
  const { user } = useAuth();
  const { workspaces, isLoading } = useWorkspace();
  if (user?.userType === 'PATIENT') return <Navigate to="/me" replace />;
  if (isLoading) return <FullPageSpinner />;
  if (workspaces.length === 0) return <Navigate to={user?.platformAdmin ? '/admin' : '/onboarding'} replace />;
  return <AppLayout />;
}

/** Patients have no workspace chrome; give the security page a plain frame. */
function PatientSecurity() {
  return <Box sx={{ maxWidth: 680, mx: 'auto', px: 2, py: 4 }}><SecurityPage /></Box>;
}

export const router = createBrowserRouter([
  {
    element: <GuestOnly />,
    children: [
      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
    ],
  },
  { path: '/verify-email', element: <VerifyEmailPage /> },
  { path: '/privacy', element: <LegalPage doc="privacy" /> },
  { path: '/terms', element: <LegalPage doc="terms" /> },
  { path: '/invitations/accept', element: <AcceptInvitationPage /> },
  { path: '/c/:slug', element: <ClinicPublicPage /> },
  {
    element: <RequireAuth />,
    children: [
      { path: '/onboarding', element: <OnboardingPage /> },
      {
        path: '/admin', element: <AdminLayout />,
        children: [
          { index: true, element: <AdminOverviewPage /> },
          { path: 'organizations', element: <AdminOrganizationsPage /> },
          { path: 'organizations/:id', element: <AdminOrganizationPage /> },
          { path: 'ai-quality', element: <AdminAiQualityPage /> },
          { path: 'jobs', element: <AdminJobsPage /> },
          { path: 'drug-data', element: <AdminDrugDataPage /> },
          { path: 'system', element: <AdminSystemPage /> },
          { path: 'blocked-ips', element: <AdminBlockedIpsPage /> },
          { path: 'data-requests', element: <AdminDataRequestsPage /> },
        ],
      },
      {
        element: <PatientOnly />,
        children: [
          { path: '/me', element: <PatientProfilePage /> },
          { path: '/me/find-clinic', element: <FindClinicPage /> },
          { path: '/me/security', element: <PatientSecurity /> },
          { path: '/me/chat/:sessionId', element: <PatientChatPage /> },
          { path: '/me/prescriptions/:id', element: <PrescriptionPrintPage patient /> },
          { path: '/me/follow-ups/:id', element: <PatientFollowUpPage /> },
          { path: '/me/notifications', element: <Box sx={{ maxWidth: 860, mx: 'auto', px: 2, py: 4 }}><NotificationsPage patient /></Box> },
        ],
      },
      { path: '/payments/return', element: <PaymentReturnPage /> },
      { path: '/prescriptions/:id/print', element: <PrescriptionPrintPage /> },
      { path: '/cash/receipts/:id', element: <ReceiptPrintPage /> },
      { path: '/pay/sandbox/:paymentId', element: <SandboxCheckoutPage /> },
      {
        element: <StaffWorkspace />,
        children: [
          { index: true, element: <DashboardPage /> },
          { path: '/patients', element: <PatientsPage /> },
          { path: '/patients/:id', element: <PatientDetailPage /> },
          { path: '/patients/:patientId/visits/:visitId', element: <VisitEditorPage /> },
          { path: '/appointments', element: <AppointmentsPage /> },
          { path: '/schedule', element: <SchedulePage /> },
          { path: '/staff', element: <StaffPage /> },
          { path: '/staff/roles', element: <RolesPage /> },
          { path: '/audit', element: <AuditPage /> },
          { path: '/settings', element: <SettingsPage /> },
          { path: '/settings/clinics', element: <ClinicsPage /> },
          { path: '/settings/clinic-page', element: <ClinicPageEditor /> },
          { path: '/profile/doctor', element: <DoctorProfilePage /> },
          { path: '/cash', element: <CashDeskPage /> },
          { path: '/reports', element: <ReportsPage /> },
          { path: '/doctors', element: <DoctorsPage /> },
          { path: '/settings/loyalty', element: <LoyaltySettingsPage /> },
          { path: '/voice', element: <VoiceAssistantPage /> },
          { path: '/lab', element: <LabPage /> },
          { path: '/inventory', element: <InventoryPage /> },
          { path: '/insurance', element: <InsurancePage /> },
          { path: '/security', element: <SecurityPage /> },
          { path: '/notifications', element: <NotificationsPage /> },
          { path: '/payments', element: <PaymentsPage /> },
          { path: '/chat', element: <ChatInboxPage /> },
          { path: '/follow-ups', element: <FollowUpBoardPage /> },
          { path: '/settings/billing', element: <BillingPage /> },
          { path: '/settings/billing/invoices/:id', element: <InvoicePage /> },
          { path: '/settings/templates', element: <TemplatesPage /> },
          { path: '/settings/templates/:id', element: <TemplateEditorPage /> },
        ],
      },
    ],
  },
  { path: '*', element: <Navigate to="/" replace /> },
]);
