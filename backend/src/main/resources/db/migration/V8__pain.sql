-- Douleur notée après une séance : intensité de 0 (aucune) à 10, et zone du corps. Suivie dans la rubrique Santé.
alter table workout add column feedback_pain integer;
alter table workout add column feedback_pain_area varchar(20);
