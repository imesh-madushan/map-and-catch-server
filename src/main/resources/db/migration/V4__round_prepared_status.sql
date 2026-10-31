ALTER TABLE game_round ADD COLUMN prepared_at TIMESTAMP WITH TIME ZONE;
UPDATE game_round SET prepared_at = shown_at;
ALTER TABLE game_round ALTER COLUMN prepared_at SET NOT NULL;
ALTER TABLE game_round ALTER COLUMN shown_at DROP NOT NULL;
ALTER TABLE game_round ALTER COLUMN deadline_at DROP NOT NULL;
