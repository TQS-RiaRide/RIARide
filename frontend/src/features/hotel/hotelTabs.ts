import type { IconName } from '../../components/ui/ui';

export const HOTEL_TABS = ['stays', 'kpis', 'routes', 'settings'] as const;
export type HotelTab = (typeof HOTEL_TABS)[number];

export const HOTEL_TAB_ICONS: Record<HotelTab, IconName> = {
  stays: 'bed',
  kpis: 'chart',
  routes: 'route',
  settings: 'card',
};

export function asHotelTab(value: string | null): HotelTab {
  return HOTEL_TABS.find((tab) => tab === value) ?? 'stays';
}
