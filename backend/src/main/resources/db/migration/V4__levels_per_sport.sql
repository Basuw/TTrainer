-- Niveau par sport ({"RUN":"ADVANCED","SWIM":"BEGINNER"}). Un sport absent prend le niveau général (colonne level).
alter table profile add column levels text not null default '{}';
