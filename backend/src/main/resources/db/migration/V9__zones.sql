-- Zones choisies par l'athlète (allure course, watts vélo, allure natation, FC), en JSON ; null : zones calculées depuis les repères.
alter table profile add column zones text;
