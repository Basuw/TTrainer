-- Abonnement : le coach IA n'est ouvert qu'aux comptes abonnés jusqu'à cette date (incluse). Sans date : pas d'abonnement.
alter table app_user add column subscribed_until date;
-- Quota du coach : messages envoyés le jour coach_day. Sur le compte, pour qu'effacer l'historique ne le remette pas à zéro.
alter table app_user add column coach_day date;
alter table app_user add column coach_count integer not null default 0;
