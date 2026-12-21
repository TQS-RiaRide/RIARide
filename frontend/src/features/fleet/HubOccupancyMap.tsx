import { useTranslation } from 'react-i18next';
import type { DashboardHub, Hub, OccupancyLevel } from '../../backend/types';
import HubMap from '../map/HubMap';

const TONE: Record<OccupancyLevel, 'full' | 'low' | 'ok'> = {
  FULL: 'full',
  ALMOST_EMPTY: 'low',
  NORMAL: 'ok',
};

interface HubOccupancyMapProps {
  /** The hubs with their occupancy (the dashboard). */
  hubs: readonly DashboardHub[];
  /** Where the hubs are; a hub without a position is not drawn. */
  positions: readonly Hub[];
  selectedHubId: string | null;
  onSelect: (hubId: string | null) => void;
}

// The hubs on a schematic map with how full each is (RIA-1150). Choosing one filters the bike
// table, like a row of the list does; choosing it again clears the filter.
export default function HubOccupancyMap({
  hubs,
  positions,
  selectedHubId,
  onSelect,
}: HubOccupancyMapProps) {
  const { t } = useTranslation('fleet');
  const items = hubs.flatMap((hub) => {
    const position = positions.find((p) => p.id === hub.id);
    if (!position) return [];
    return [
      {
        id: hub.id,
        latitude: position.latitude,
        longitude: position.longitude,
        to: `?hub=${encodeURIComponent(hub.id)}`,
        tone: TONE[hub.occupancy],
        current: hub.id === selectedHubId,
        label: t('hubs.map.item', {
          name: hub.name,
          docked: hub.dockedBikes,
          capacity: hub.capacity,
        }),
        content: (
          <>
            <span className="hubmap-text">{hub.name}</span>{' '}
            <span className="hubmap-meta">
              {hub.dockedBikes}/{hub.capacity}
            </span>
          </>
        ),
      },
    ];
  });

  if (items.length === 0) return null;
  return (
    <HubMap
      items={items}
      label={t('hubs.map.label')}
      onSelect={(id) => onSelect(id === selectedHubId ? null : id)}
    />
  );
}
