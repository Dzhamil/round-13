\getenv panel_login ROUND13_PANEL_ADMIN_LOGIN
\getenv panel_hash ROUND13_PANEL_ADMIN_PASSWORD_HASH

INSERT INTO admin_accounts (login, password_hash, is_active)
VALUES (:'panel_login', :'panel_hash', true);
