-- Apply only to an isolated integration database, never to an operational database.
DO $$
BEGIN
    IF current_database() NOT LIKE 'round13_web_local_%' THEN
        RAISE EXCEPTION 'Isolated web-flow database required';
    END IF;
END $$;

INSERT INTO users (id, phone, role_id, trainer, phone_verified_by_staff)
SELECT v.id::uuid, v.phone, r.id, true, true
FROM (VALUES
    ('00000000-0000-4000-8000-000000009981', '+79990000981'),
    ('00000000-0000-4000-8000-000000009982', '+79990000982')
) AS v(id, phone) CROSS JOIN roles r
WHERE r.code = 'COACH'
ON CONFLICT (id) DO NOTHING;

INSERT INTO profiles (id, user_id, surname, first_name, patronymic, full_name, profile_completed)
SELECT gen_random_uuid(), u.id, 'Local', 'Trainer', right(u.phone, 2),
       'Local Trainer ' || right(u.phone, 2), true
FROM users u WHERE u.id IN ('00000000-0000-4000-8000-000000009981', '00000000-0000-4000-8000-000000009982')
ON CONFLICT (user_id) DO NOTHING;
