-- Séances ajoutées à la main ou par le coach, et séances modifiées : le recalcul du plan les garde.
alter table workout add column origin varchar(10) not null default 'PLAN';
alter table workout add column locked boolean not null default false;
alter table workout add column feedback_rpe integer;
alter table workout add column feedback_feel integer;
alter table workout add column feedback_note varchar(1000);

-- Résultats de courses, passées ou faites avant l'app : records, trophées et niveau estimé.
create table performance (
    id bigint generated always as identity primary key,
    user_id bigint not null references app_user (id) on delete cascade,
    date date not null,
    name varchar(100) not null,
    distance_m integer not null,
    time_sec integer not null,
    race_id bigint references race (id) on delete set null,
    unique (user_id, date, distance_m)
);

-- Conversation avec le coach : le texte affiché et les changements faits sur le plan.
create table coach_message (
    id bigint generated always as identity primary key,
    user_id bigint not null references app_user (id) on delete cascade,
    created_at timestamptz not null,
    role varchar(10) not null,
    content text not null,
    actions text not null default '[]'
);
create index coach_message_user on coach_message (user_id, id);
