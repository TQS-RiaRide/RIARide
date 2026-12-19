import * as Menu from '@radix-ui/react-dropdown-menu';
import { useTranslation } from 'react-i18next';
import { SETTABLE_STATUSES, type FleetVehicle, type VehicleStatus } from '../../backend/types';
import { Icon } from '../../components/ui/ui';

interface VehicleActionsProps {
  vehicle: FleetVehicle;
  onChangeStatus: (vehicle: FleetVehicle, status: VehicleStatus) => void;
  onMoveBike: (vehicle: FleetVehicle) => void;
  onOpenTicket: (vehicle: FleetVehicle) => void;
}

/** Which manual changes the lifecycle allows from a status (RIA-91); the backend has the last word. */
export function allowedChanges(status: VehicleStatus): VehicleStatus[] {
  // A bike on a trip changes only when the trip ends.
  if (status === 'RETIRED' || status === 'IN_USE') return [];
  return SETTABLE_STATUSES.filter((next) => next !== status);
}

/** Only an available bike or one in maintenance can be relocated to another hub (RIA-91, #329). */
export function canMoveVehicle(vehicle: FleetVehicle): boolean {
  return (
    vehicle.id !== null && (vehicle.status === 'AVAILABLE' || vehicle.status === 'MAINTENANCE')
  );
}

// The row menu. Its "Change status" submenu keeps a safe triangle: moving the pointer diagonally
// from the item to the submenu does not close it on the way (Radix pointer grace area).
export default function VehicleActions({
  vehicle,
  onChangeStatus,
  onMoveBike,
  onOpenTicket,
}: VehicleActionsProps) {
  const { t } = useTranslation('fleet');
  const { t: tui } = useTranslation('ui');
  const changes = allowedChanges(vehicle.status);
  const canChange = vehicle.id !== null && changes.length > 0;
  const canMove = canMoveVehicle(vehicle);

  // Not modal (RIA-1094): a modal menu sets aria-hidden on the rest of the page, which stays
  // focusable (axe aria-hidden-focus). Escape and a click outside still close it.
  return (
    <Menu.Root modal={false}>
      <Menu.Trigger
        className="icon-btn hit-slop sq"
        aria-label={t('table.actionsFor', { code: vehicle.code })}
      >
        <Icon name="more" />
      </Menu.Trigger>
      <Menu.Portal>
        <Menu.Content className="menu sq" align="end" sideOffset={6} collisionPadding={12}>
          <Menu.Sub>
            <Menu.SubTrigger className="menu-item" disabled={!canChange}>
              {t('table.changeStatus')}
              <span className="menu-chevron">
                <Icon name="chevron" size={16} />
              </span>
            </Menu.SubTrigger>
            <Menu.Portal>
              <Menu.SubContent
                className="menu sq"
                sideOffset={4}
                alignOffset={-6}
                collisionPadding={12}
              >
                {changes.map((status) => (
                  <Menu.Item
                    key={status}
                    className="menu-item"
                    onSelect={() => onChangeStatus(vehicle, status)}
                  >
                    <span
                      className={`menu-dot menu-dot-${status.toLowerCase()}`}
                      aria-hidden="true"
                    />
                    {tui(`vehicleStatus.${status}`)}
                  </Menu.Item>
                ))}
              </Menu.SubContent>
            </Menu.Portal>
          </Menu.Sub>
          <Menu.Item
            className="menu-item"
            disabled={!canMove}
            title={!canMove ? t('table.moveBikeDisabled') : undefined}
            onSelect={() => onMoveBike(vehicle)}
          >
            {t('table.moveBike')}
          </Menu.Item>
          <Menu.Item
            className="menu-item"
            disabled={vehicle.status === 'RETIRED'}
            onSelect={() => onOpenTicket(vehicle)}
          >
            {t('table.openTicket')}
          </Menu.Item>
        </Menu.Content>
      </Menu.Portal>
    </Menu.Root>
  );
}
