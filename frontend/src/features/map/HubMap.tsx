import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { CARD_HEIGHT, CARD_WIDTH, layoutHubs } from './layout';
import './map.css';

export interface HubMapItem {
  id: string;
  latitude: number;
  longitude: number;
  /** The accessible name of the link: everything the card shows, in words. */
  label: string;
  to: string;
  tone?: 'ok' | 'low' | 'full';
  current?: boolean;
  content: ReactNode;
}

interface HubMapProps {
  items: readonly HubMapItem[];
  label: string;
  /** When given, a click selects in place instead of following the link. */
  onSelect?: (id: string) => void;
}

const CARD_GAP = 12;

// A schematic map of hubs, without a tile service: cards on a grid, each tied by a line to the
// hub's real position. Every card is a link, so the map works with a keyboard and a screen reader.
export default function HubMap({ items, label, onSelect }: HubMapProps) {
  const { width, height, places } = layoutHubs(items);
  const percent = (value: number, total: number) => `${(value / total) * 100}%`;

  return (
    <div
      className="hubmap"
      role="group"
      aria-label={label}
      style={{ aspectRatio: `${width} / ${height}` }}
    >
      <svg className="hubmap-lines" viewBox={`0 0 ${width} ${height}`} aria-hidden="true">
        {places.map((place) => (
          <g key={place.id}>
            <line x1={place.x} y1={place.y} x2={place.anchor.x} y2={place.anchor.y} />
            <circle cx={place.anchor.x} cy={place.anchor.y} r={4} />
          </g>
        ))}
      </svg>
      {items.map((item, index) => {
        const place = places[index];
        const props = {
          className: `hubmap-card hubmap-${item.tone ?? 'ok'}`,
          style: {
            left: percent(place.x, width),
            top: percent(place.y, height),
            width: percent(CARD_WIDTH - CARD_GAP, width),
            height: percent(CARD_HEIGHT - CARD_GAP, height),
          },
          'aria-label': item.label,
          'aria-current': item.current ? ('true' as const) : undefined,
        };
        return onSelect ? (
          <a
            key={item.id}
            href={item.to}
            {...props}
            onClick={(event) => {
              event.preventDefault();
              onSelect(item.id);
            }}
          >
            {item.content}
          </a>
        ) : (
          <Link key={item.id} to={item.to} {...props}>
            {item.content}
          </Link>
        );
      })}
    </div>
  );
}
