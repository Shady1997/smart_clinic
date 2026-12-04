import { Navigate, Outlet } from 'react-router-dom';
import { useAuth } from '@/modules/auth/AuthContext';

/**
 * Patient-portal pages (/me…) are only for patient accounts. Anyone else — e.g. a doctor who signs in right after a
 * patient signed out, when the login page still remembers "/me" as the page to return to — goes to the staff home,
 * which then routes them to onboarding, their workspace, or the admin console.
 */
export function PatientOnly() {
  const { user } = useAuth();
  if (user && user.userType !== 'PATIENT') return <Navigate to="/" replace />;
  return <Outlet />;
}
