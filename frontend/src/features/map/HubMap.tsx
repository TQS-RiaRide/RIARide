import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { CARD_WIDTH, layoutHubs } from './layout';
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
  /** Ordered hub IDs to connect with a curved dashed orange route path on the map. */
  routeStopIds?: readonly string[];
}

function buildCurvedRoutePath(points: readonly { x: number; y: number }[]): string | null {
  if (points.length < 2) return null;
  const segments: string[] = [`M ${points[0].x} ${points[0].y}`];
  for (let i = 1; i < points.length; i += 1) {
    const a = points[i - 1];
    const b = points[i];
    const dx = b.x - a.x;
    const dy = b.y - a.y;
    const len = Math.hypot(dx, dy) || 1;
    // Slight perpendicular curve so outbound and return legs of a loop do not overlap.
    const offset = Math.min(24, len * 0.14);
    const cx = (a.x + b.x) / 2 - (dy / len) * offset;
    const cy = (a.y + b.y) / 2 + (dx / len) * offset;
    segments.push(`Q ${cx.toFixed(1)} ${cy.toFixed(1)} ${b.x.toFixed(1)} ${b.y.toFixed(1)}`);
  }
  return segments.join(' ');
}

// An illustrated cartographic map of the fictional Vila Ria, without any external tile service.
// Water frames the western Atlantic coast, the northern estuary cove, and the southeastern tidal
// inlet so the central landmass stays continuous dry land and routes never cross open water.
export default function HubMap({ items, label, onSelect, routeStopIds }: HubMapProps) {
  const { width, height, places } = layoutHubs(items);
  const placeById = new Map(places.map((place) => [place.id, place]));
  const percent = (value: number, total: number) => `${(value / total) * 100}%`;

  const routePoints = (routeStopIds ?? [])
    .map((id) => placeById.get(id)?.anchor)
    .filter((anchor): anchor is { x: number; y: number } => anchor !== undefined);
  const routePath = buildCurvedRoutePath(routePoints);

  return (
    <div
      className="hubmap"
      role="group"
      aria-label={label}
      style={{ aspectRatio: `${width} / ${height}` }}
    >
      <svg
        className="hubmap-lines"
        viewBox={`0 0 ${width} ${height}`}
        preserveAspectRatio="xMidYMid slice"
        aria-hidden="true"
      >
        <defs>
          <pattern id="hubmap-grid" width="32" height="32" patternUnits="userSpaceOnUse">
            <path d="M 32 0 L 0 0 0 32" fill="none" stroke="#e5dcc8" strokeWidth="0.6" />
          </pattern>
          <pattern id="hubmap-salt" width="10" height="10" patternUnits="userSpaceOnUse">
            <path d="M0 10 10 0" stroke="#d8ccb4" strokeWidth="0.8" />
          </pattern>
          <pattern id="hubmap-park" width="8" height="8" patternUnits="userSpaceOnUse">
            <circle cx="4" cy="4" r="0.9" fill="#c7d5bc" />
          </pattern>
        </defs>

        {/* Warm paper land base and subtle coordinate grid */}
        <rect width={width} height={height} fill="#f2ecdf" />
        <rect width={width} height={height} fill="url(#hubmap-grid)" opacity="0.55" />

        {/* Western Atlantic coast and sandy dune strip */}
        <path
          d={`M 0 0 L ${width * 0.065} 0 C ${width * 0.05} ${height * 0.28}, ${width * 0.09} ${height * 0.54}, ${width * 0.045} ${height * 0.8} L ${width * 0.075} ${height} L 0 ${height} Z`}
          fill="#c6deeb"
        />
        <path
          d={`M ${width * 0.065} 0 L ${width * 0.11} 0 C ${width * 0.095} ${height * 0.28}, ${width * 0.135} ${height * 0.54}, ${width * 0.09} ${height * 0.8} L ${width * 0.12} ${height} L ${width * 0.075} ${height} L ${width * 0.045} ${height * 0.8} C ${width * 0.09} ${height * 0.54}, ${width * 0.05} ${height * 0.28}, ${width * 0.065} 0 Z`}
          fill="#efe2c4"
        />

        {/* Northern Ria estuary cove (stays along the top edge, clear of routes) */}
        <path
          d={`M ${width * 0.2} -4 C ${width * 0.26} ${height * 0.16}, ${width * 0.36} ${height * 0.11}, ${width * 0.45} ${height * 0.18} C ${width * 0.54} ${height * 0.23}, ${width * 0.62} ${height * 0.12}, ${width * 0.7} -4 Z`}
          fill="#cfe4ef"
          stroke="#afd0e2"
          strokeWidth="1.4"
        />

        {/* Southeastern tidal inlet tucked along the bottom shoreline */}
        <path
          d={`M ${width * 0.56} ${height + 4} C ${width * 0.64} ${height * 0.86}, ${width * 0.78} ${height * 0.9}, ${width * 0.88} ${height * 0.83} C ${width * 0.94} ${height * 0.79}, ${width * 0.98} ${height * 0.81}, ${width + 4} ${height * 0.79} L ${width + 4} ${height + 4} Z`}
          fill="#cfe4ef"
          stroke="#afd0e2"
          strokeWidth="1.4"
        />

        {/* Gentle water ripples inside both coves */}
        <g fill="none" stroke="#9ec4d8" strokeWidth="1.2" strokeLinecap="round" opacity="0.8">
          <path d={`M ${width * 0.34} ${height * 0.075} q 14 -4 28 0 t 28 0`} />
          <path d={`M ${width * 0.68} ${height * 0.935} q 14 -4 28 0 t 28 0`} />
        </g>

        {/* Coastal pine/reed parks on the dry central landmass */}
        <path
          d={`M ${width * 0.22} ${height * 0.68} C ${width * 0.31} ${height * 0.62}, ${width * 0.41} ${height * 0.69}, ${width * 0.38} ${height * 0.83} C ${width * 0.32} ${height * 0.9}, ${width * 0.19} ${height * 0.82}, ${width * 0.22} ${height * 0.68} Z`}
          fill="#dfe7d6"
        />
        <path
          d={`M ${width * 0.22} ${height * 0.68} C ${width * 0.31} ${height * 0.62}, ${width * 0.41} ${height * 0.69}, ${width * 0.38} ${height * 0.83} C ${width * 0.32} ${height * 0.9}, ${width * 0.19} ${height * 0.82}, ${width * 0.22} ${height * 0.68} Z`}
          fill="url(#hubmap-park)"
          opacity="0.7"
        />
        <path
          d={`M ${width * 0.32} ${height * 0.27} C ${width * 0.39} ${height * 0.24}, ${width * 0.46} ${height * 0.3}, ${width * 0.43} ${height * 0.4} C ${width * 0.38} ${height * 0.45}, ${width * 0.3} ${height * 0.38}, ${width * 0.32} ${height * 0.27} Z`}
          fill="#dfe7d6"
        />
        <path
          d={`M ${width * 0.32} ${height * 0.27} C ${width * 0.39} ${height * 0.24}, ${width * 0.46} ${height * 0.3}, ${width * 0.43} ${height * 0.4} C ${width * 0.38} ${height * 0.45}, ${width * 0.3} ${height * 0.38}, ${width * 0.32} ${height * 0.27} Z`}
          fill="url(#hubmap-park)"
          opacity="0.65"
        />

        {/* Terraced salinas (salt pans) beside the southeastern inlet */}
        <g fill="url(#hubmap-salt)" stroke="#d6c8af" strokeWidth="0.9" opacity="0.9">
          <rect x={width * 0.52} y={height * 0.63} width={44} height={24} rx="3" />
          <rect x={width * 0.52 + 50} y={height * 0.63} width={42} height={24} rx="3" />
          <rect x={width * 0.52} y={height * 0.63 + 30} width={44} height={22} rx="3" />
          <rect x={width * 0.52 + 50} y={height * 0.63 + 30} width={42} height={22} rx="3" />
        </g>

        {/* Historic town blocks in the east */}
        <g fill="#e8dfd0" stroke="#dfd4c0" strokeWidth="0.7" opacity="0.95">
          <rect x={width * 0.74} y={height * 0.14} width={30} height={22} rx="3" />
          <rect x={width * 0.74 + 36} y={height * 0.12} width={24} height={28} rx="3" />
          <rect x={width * 0.74} y={height * 0.14 + 28} width={58} height={18} rx="3" />
          <rect x={width * 0.79} y={height * 0.33} width={36} height={20} rx="3" />
        </g>

        {/* Stylized coastal roads and cycleways across the dry landmass */}
        <g fill="none" strokeLinecap="round" strokeLinejoin="round">
          <path
            d={`M ${width * 0.15} ${height * 0.16} C ${width * 0.19} ${height * 0.38}, ${width * 0.21} ${height * 0.62}, ${width * 0.16} ${height * 0.88}`}
            stroke="#ded5c1"
            strokeWidth="4.5"
          />
          <path
            d={`M ${width * 0.18} ${height * 0.48} C ${width * 0.38} ${height * 0.44}, ${width * 0.58} ${height * 0.36}, ${width * 0.84} ${height * 0.26}`}
            stroke="#ded5c1"
            strokeWidth="4.5"
          />
          <path
            d={`M ${width * 0.52} ${height * 0.39} C ${width * 0.58} ${height * 0.52}, ${width * 0.68} ${height * 0.58}, ${width * 0.8} ${height * 0.68}`}
            stroke="#ded5c1"
            strokeWidth="4"
          />
          <path
            d={`M ${width * 0.15} ${height * 0.16} C ${width * 0.19} ${height * 0.38}, ${width * 0.21} ${height * 0.62}, ${width * 0.16} ${height * 0.88}`}
            stroke="#fffdf8"
            strokeWidth="2.4"
          />
          <path
            d={`M ${width * 0.18} ${height * 0.48} C ${width * 0.38} ${height * 0.44}, ${width * 0.58} ${height * 0.36}, ${width * 0.84} ${height * 0.26}`}
            stroke="#fffdf8"
            strokeWidth="2.4"
          />
          <path
            d={`M ${width * 0.52} ${height * 0.39} C ${width * 0.58} ${height * 0.52}, ${width * 0.68} ${height * 0.58}, ${width * 0.8} ${height * 0.68}`}
            stroke="#fffdf8"
            strokeWidth="2"
          />
        </g>

        {/* Faint fictional area watermarks */}
        <text
          className="hubmap-watermark"
          x={width * 0.028}
          y={height * 0.42}
          transform={`rotate(-90 ${width * 0.028} ${height * 0.42})`}
        >
          PRAIA
        </text>
        <text className="hubmap-watermark" x={width * 0.45} y={height * 0.085}>
          RIA DE VILA RIA
        </text>
        <text className="hubmap-watermark" x={width * 0.61} y={height * 0.83}>
          SALINAS
        </text>

        {/* Suggested route path with cartographic casing */}
        {routePath && (
          <>
            <path className="hubmap-route-casing" d={routePath} />
            <path className="hubmap-route-path" d={routePath} />
          </>
        )}

        {/* Dashed leader lines and anchor pins */}
        {items.map((item, index) => {
          const place = places[index];
          const tone = item.tone ?? 'ok';
          return (
            <g key={place.id} className={`hubmap-pin hubmap-pin-${tone}`}>
              <line x1={place.x} y1={place.y} x2={place.anchor.x} y2={place.anchor.y} />
              <circle className="hubmap-pin-halo" cx={place.anchor.x} cy={place.anchor.y} r={9} />
              <circle className="hubmap-pin-dot" cx={place.anchor.x} cy={place.anchor.y} r={5.5} />
            </g>
          );
        })}
      </svg>

      {items.map((item, index) => {
        const place = places[index];
        const props = {
          className: `hubmap-card hubmap-${item.tone ?? 'ok'}`,
          style: {
            left: percent(place.x, width),
            top: percent(place.y, height),
            maxWidth: percent(CARD_WIDTH - 6, width),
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
            <span className="hubmap-dot" aria-hidden="true" />
            <span className="hubmap-body">{item.content}</span>
          </a>
        ) : (
          <Link key={item.id} to={item.to} {...props}>
            <span className="hubmap-dot" aria-hidden="true" />
            <span className="hubmap-body">{item.content}</span>
          </Link>
        );
      })}

      {/* Subtle status color key */}
      <div className="hubmap-legend" aria-hidden="true">
        <span className="hubmap-legend-dot is-ok" />
        <span className="hubmap-legend-dot is-low" />
        <span className="hubmap-legend-dot is-full" />
      </div>
    </div>
  );
}
