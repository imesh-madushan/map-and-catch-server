ALTER TABLE round_guess ADD COLUMN request_id VARCHAR(64);
CREATE UNIQUE INDEX ux_round_guess_request ON round_guess(round_id, request_id);
