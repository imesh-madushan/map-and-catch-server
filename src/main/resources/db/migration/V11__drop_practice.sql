-- Local play now counts like any other, because the local environment has its own database.
ALTER TABLE player_level DROP COLUMN practice;
