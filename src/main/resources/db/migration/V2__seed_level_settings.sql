INSERT INTO level (
    id, level_no, type, required_correct, seconds_per_round,
    starting_hearts, base_points, time_bonus_points, bonus_after_correct
) VALUES
    (1, 1, 'NORMAL', 3, 40, 5, 50, 50, 2),
    (2, 2, 'NORMAL', 5, 30, 5, 50, 50, 3),
    (3, 3, 'NORMAL', 7, 25, 5, 50, 50, 4),
    (4, 4, 'NORMAL', 10, 20, 5, 50, 50, 5),
    (5, 5, 'ENDLESS', 12, 18, 5, 10, 10, 6),
    (6, NULL, 'BONUS', 1, 10, NULL, 50, 200, NULL);

ALTER TABLE level ALTER COLUMN id RESTART WITH 7;
