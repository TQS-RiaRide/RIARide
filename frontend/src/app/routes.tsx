import type { RouteObject } from 'react-router';
import AdminPage from '../features/admin/AdminPage';
import FleetPage from '../features/fleet/FleetPage';
import GuestHome from '../features/guest/GuestHome';
import HubMapPage from '../features/guest/HubMapPage';
import TripPage from '../features/guest/TripPage';
import TripsPage from '../features/guest/TripsPage';
import RoutePage from '../features/guest/RoutePage';
import RoutesPage from '../features/guest/RoutesPage';
import BackofficePage from '../features/hotel/BackofficePage';
import TicketsPage from '../features/maintenance/TicketsPage';
import HomeRedirect from '../features/public/HomeRedirect';
import NotFound from '../features/public/NotFound';
import SignInPage from '../features/public/SignInPage';
import SignUpPage from '../features/public/SignUpPage';
import GuestShell from '../features/shell/GuestShell';
import RequireWorkspace from '../features/shell/RequireWorkspace';
import RootLayout from '../features/shell/RootLayout';
import RouteError from '../features/shell/RouteError';
import StaffShell from '../features/shell/StaffShell';
import { title } from '../features/shell/pageTitle';

export const routes: RouteObject[] = [
  {
    element: <RootLayout />,
    errorElement: <RouteError />,
    children: [
      { index: true, element: <HomeRedirect /> },
      { path: 'sign-in', element: <SignInPage />, handle: title('auth:logIn') },
      { path: 'sign-up', element: <SignUpPage />, handle: title('landing:signUpForm.title') },
      {
        element: (
          <RequireWorkspace workspace="GUEST_DASHBOARD">
            <GuestShell />
          </RequireWorkspace>
        ),
        children: [
          { path: 'guest', element: <GuestHome />, handle: title('shell:tabs.bikes') },
          { path: 'guest/trips', element: <TripsPage />, handle: title('guest:trips.title') },
          { path: 'guest/trips/:tripId', element: <TripPage />, handle: title('shell:tabs.trips') },
          { path: 'guest/map', element: <HubMapPage />, handle: title('guest:map.title') },
          { path: 'guest/routes', element: <RoutesPage />, handle: title('guest:routes.title') },
          {
            path: 'guest/routes/:routeId',
            element: <RoutePage />,
            handle: title('shell:tabs.routes'),
          },
        ],
      },
      {
        element: <StaffShell />,
        children: [
          {
            path: 'fleet',
            handle: title('workspaces:OPERATOR_DASHBOARD.title'),
            element: (
              <RequireWorkspace workspace="OPERATOR_DASHBOARD">
                <FleetPage />
              </RequireWorkspace>
            ),
          },
          {
            path: 'maintenance',
            handle: title('workspaces:MAINTENANCE_TICKETS.title'),
            element: (
              <RequireWorkspace workspace="MAINTENANCE_TICKETS">
                <TicketsPage />
              </RequireWorkspace>
            ),
          },
          {
            path: 'hotel',
            handle: title('workspaces:HOTEL_BACKOFFICE.title'),
            element: (
              <RequireWorkspace workspace="HOTEL_BACKOFFICE">
                <BackofficePage />
              </RequireWorkspace>
            ),
          },
          {
            path: 'admin',
            handle: title('workspaces:ACCOUNT_ADMINISTRATION.title'),
            element: (
              <RequireWorkspace workspace="ACCOUNT_ADMINISTRATION">
                <AdminPage />
              </RequireWorkspace>
            ),
          },
        ],
      },
      { path: '*', element: <NotFound />, handle: title('shell:notFound.title') },
    ],
  },
];
