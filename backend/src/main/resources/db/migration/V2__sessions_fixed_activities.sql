alter table profile add column sessions text not null default '{}';
alter table profile add column fixed_activities text not null default '[]';

-- Activités importées depuis la montre. Seul le résumé est gardé, pas la trace GPS ni les mesures seconde par seconde.
create table activity (
    id           bigint generated always as identity primary key,
    user_id      bigint      not null references app_user (id) on delete cascade,
    start_time   timestamptz not null,
    sport        varchar(20) not null,
    duration_sec integer     not null,
    distance_m   integer,
    ascent_m     integer,
    avg_hr       integer,
    max_hr       integer,
    avg_power    integer,
    best_5k_sec  integer,
    best_10k_sec integer,
    best_20min_w integer,
    unique (user_id, start_time)
);
