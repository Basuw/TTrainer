create table app_user (
    id             bigint generated always as identity primary key,
    email          varchar(254) not null unique,
    password_hash  varchar(100) not null,
    calendar_token varchar(64)  not null unique,
    consent_at     timestamptz  not null,
    created_at     timestamptz  not null
);

create table profile (
    user_id            bigint primary key references app_user (id) on delete cascade,
    level              varchar(20) not null,
    weekly_minutes     integer     not null,
    max_weekly_minutes integer     not null,
    days               varchar(80) not null,
    long_day           varchar(10) not null,
    ref_distance_m     integer,
    ref_time_sec       integer,
    ftp                integer,
    css_sec            integer,
    max_hr             integer,
    plan_start         date        not null
);

create table race (
    id                bigint generated always as identity primary key,
    user_id           bigint       not null references app_user (id) on delete cascade,
    name              varchar(100) not null,
    date              date         not null,
    format            varchar(20)  not null,
    custom_distance_m integer,
    priority          varchar(1)   not null,
    target_sec        integer,
    unique (user_id, date)
);

create table workout (
    id           bigint generated always as identity primary key,
    user_id      bigint       not null references app_user (id) on delete cascade,
    race_id      bigint       references race (id) on delete set null,
    -- Identifiant stable de la séance dans le plan : il survit aux recalculs et aux déplacements.
    slot         varchar(60)  not null,
    date         date         not null,
    sport        varchar(20)  not null,
    type         varchar(20)  not null,
    title        varchar(120) not null,
    purpose      varchar(300) not null,
    duration_min integer      not null,
    distance_m   integer,
    blocks       text         not null,
    status       varchar(10)  not null,
    unique (user_id, slot)
);
create index workout_user_date on workout (user_id, date);

-- Schéma fourni par Spring Session.
create table spring_session (
    primary_id            char(36) not null primary key,
    session_id            char(36) not null,
    creation_time         bigint   not null,
    last_access_time      bigint   not null,
    max_inactive_interval int      not null,
    expiry_time           bigint   not null,
    principal_name        varchar(100)
);
create unique index spring_session_ix1 on spring_session (session_id);
create index spring_session_ix2 on spring_session (expiry_time);
create index spring_session_ix3 on spring_session (principal_name);

create table spring_session_attributes (
    session_primary_id char(36)     not null references spring_session (primary_id) on delete cascade,
    attribute_name     varchar(200) not null,
    attribute_bytes    bytea        not null,
    primary key (session_primary_id, attribute_name)
);
