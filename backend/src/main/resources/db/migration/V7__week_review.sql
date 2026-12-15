-- Bilan de la semaine passée, fait à la première ouverture de la semaine : il règle le volume de la semaine qui commence.
create table week_review (
    id bigint generated always as identity primary key,
    user_id bigint not null references app_user (id) on delete cascade,
    week_start date not null, -- lundi de la semaine réglée ; le bilan porte sur la semaine d'avant
    planned_min integer not null,
    done_min integer not null,
    sessions_planned integer not null,
    sessions_done integer not null,
    feel double precision,
    adjust varchar(10),
    message varchar(500),
    created_at timestamptz not null,
    unique (user_id, week_start)
);
