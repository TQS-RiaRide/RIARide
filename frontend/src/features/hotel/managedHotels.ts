import { HOTELS } from '../../backend/hotels';
import type { CurrentUser } from '../auth/api';
import { useAuth } from '../auth/useAuth';

type Hotel = (typeof HOTELS)[number];

/**
 * The hotels a user may act for (RIA-1132): every hotel for an admin, otherwise the one they
 * manage, or none when their token names no hotel. The platform refuses the others.
 */
export function managedHotels(user: CurrentUser | null): readonly Hotel[] {
  if (user?.roles.includes('ADMIN')) return HOTELS;
  return HOTELS.filter((hotel) => hotel.id === user?.hotelId);
}

/** The hotels the logged-in user may act for. */
export function useManagedHotels(): readonly Hotel[] {
  const { state } = useAuth();
  return managedHotels(state.status === 'authenticated' ? state.user : null);
}
