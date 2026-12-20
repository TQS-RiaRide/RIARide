-- passes module: damage a technician attributed to the guest withholds the deposit (RIA-114, BR5).
alter table pass add column damage_attributed boolean not null default false;
