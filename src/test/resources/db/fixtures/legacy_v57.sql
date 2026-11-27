CREATE TABLE admin_accounts (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    login character varying(64) NOT NULL,
    password_hash character varying(255) NOT NULL,
    is_active boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE boxer_potential_measurements (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    member_id uuid NOT NULL,
    measured_at timestamp with time zone NOT NULL,
    created_by_user_id uuid NOT NULL,
    norm_group character varying(16) NOT NULL,
    norm_set character varying(16) NOT NULL,
    age_at_measurement integer NOT NULL,
    gender_at_measurement character varying(16) NOT NULL,
    push_ups_90_sec numeric(8,2) NOT NULL,
    pull_ups numeric(8,2) NOT NULL,
    jump_squats_90_sec numeric(8,2) NOT NULL,
    punch_force_kg numeric(8,2) NOT NULL,
    burpees_5_min numeric(8,2) NOT NULL,
    punches_20_sec numeric(8,2) NOT NULL,
    rope_jumps_60_sec numeric(8,2) NOT NULL,
    double_unders_60_sec numeric(8,2) NOT NULL,
    push_ups_score numeric(5,2) NOT NULL,
    pull_ups_score numeric(5,2) NOT NULL,
    jump_squats_score numeric(5,2) NOT NULL,
    punch_force_score numeric(5,2) NOT NULL,
    burpees_score numeric(5,2) NOT NULL,
    punches_score numeric(5,2) NOT NULL,
    rope_jumps_score numeric(5,2) NOT NULL,
    double_unders_score numeric(5,2) NOT NULL,
    strength_score numeric(5,2) NOT NULL,
    endurance_score numeric(5,2) NOT NULL,
    speed_score numeric(5,2) NOT NULL,
    agility_score numeric(5,2) NOT NULL,
    potential_score numeric(5,2) NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_by_user_id uuid,
    CONSTRAINT ck_boxer_potential_age_non_negative CHECK ((age_at_measurement >= 0)),
    CONSTRAINT ck_boxer_potential_norm_group CHECK (((norm_group)::text = ANY ((ARRAY['MALE_16_PLUS'::character varying, 'FEMALE'::character varying, 'CHILD'::character varying])::text[]))),
    CONSTRAINT ck_boxer_potential_norm_set CHECK (((norm_set)::text = ANY ((ARRAY['MALE'::character varying, 'FEMALE_CHILD'::character varying])::text[]))),
    CONSTRAINT ck_boxer_potential_raw_non_negative CHECK (((push_ups_90_sec >= (0)::numeric) AND (pull_ups >= (0)::numeric) AND (jump_squats_90_sec >= (0)::numeric) AND (punch_force_kg >= (0)::numeric) AND (burpees_5_min >= (0)::numeric) AND (punches_20_sec >= (0)::numeric) AND (rope_jumps_60_sec >= (0)::numeric) AND (double_unders_60_sec >= (0)::numeric))),
    CONSTRAINT ck_boxer_potential_scores_range CHECK ((((push_ups_score >= (0)::numeric) AND (push_ups_score <= (100)::numeric)) AND ((pull_ups_score >= (0)::numeric) AND (pull_ups_score <= (100)::numeric)) AND ((jump_squats_score >= (0)::numeric) AND (jump_squats_score <= (100)::numeric)) AND ((punch_force_score >= (0)::numeric) AND (punch_force_score <= (100)::numeric)) AND ((burpees_score >= (0)::numeric) AND (burpees_score <= (100)::numeric)) AND ((punches_score >= (0)::numeric) AND (punches_score <= (100)::numeric)) AND ((rope_jumps_score >= (0)::numeric) AND (rope_jumps_score <= (100)::numeric)) AND ((double_unders_score >= (0)::numeric) AND (double_unders_score <= (100)::numeric)) AND ((strength_score >= (0)::numeric) AND (strength_score <= (100)::numeric)) AND ((endurance_score >= (0)::numeric) AND (endurance_score <= (100)::numeric)) AND ((speed_score >= (0)::numeric) AND (speed_score <= (100)::numeric)) AND ((agility_score >= (0)::numeric) AND (agility_score <= (100)::numeric)) AND ((potential_score >= (0)::numeric) AND (potential_score <= (100)::numeric))))
);

CREATE TABLE club_event_participants (
    id uuid NOT NULL,
    event_id uuid NOT NULL,
    user_id uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    charged_entitlement_id uuid,
    charged_at timestamp with time zone
);

CREATE TABLE club_events (
    id uuid NOT NULL,
    title character varying(256) NOT NULL,
    description text,
    type character varying(32) NOT NULL,
    starts_at timestamp with time zone NOT NULL,
    ends_at timestamp with time zone NOT NULL,
    location character varying(256),
    created_by_user_id uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    trainer_user_id uuid
);

CREATE TABLE critical_error_events (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    occurred_at timestamp with time zone DEFAULT now() NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    severity character varying(16) NOT NULL,
    source character varying(16) NOT NULL,
    status character varying(16) DEFAULT 'OPEN'::character varying NOT NULL,
    error_code character varying(64),
    http_status integer,
    exception_class character varying(256),
    error_type character varying(128),
    message character varying(1000),
    stack_trace text,
    request_method character varying(16),
    request_path character varying(512),
    query_string character varying(1000),
    request_id character varying(128),
    fingerprint character varying(128) NOT NULL,
    actor_user_id uuid,
    panel_admin_id uuid,
    remote_addr character varying(128),
    user_agent character varying(512),
    resolution_note character varying(1000),
    resolved_at timestamp with time zone,
    resolved_by_user_id uuid,
    CONSTRAINT ck_critical_error_events_http_status CHECK (((http_status IS NULL) OR ((http_status >= 100) AND (http_status <= 599)))),
    CONSTRAINT ck_critical_error_events_resolution CHECK (((((status)::text = 'OPEN'::text) AND (resolved_at IS NULL) AND (resolved_by_user_id IS NULL)) OR ((status)::text = ANY ((ARRAY['RESOLVED'::character varying, 'IGNORED'::character varying])::text[])))),
    CONSTRAINT ck_critical_error_events_severity CHECK (((severity)::text = ANY ((ARRAY['ERROR'::character varying, 'CRITICAL'::character varying, 'CLIENT_ERROR'::character varying])::text[]))),
    CONSTRAINT ck_critical_error_events_source CHECK (((source)::text = ANY ((ARRAY['BACKEND'::character varying, 'FRONTEND'::character varying])::text[]))),
    CONSTRAINT ck_critical_error_events_status CHECK (((status)::text = ANY ((ARRAY['OPEN'::character varying, 'RESOLVED'::character varying, 'IGNORED'::character varying])::text[])))
);

CREATE TABLE flyway_schema_history (
    installed_rank integer NOT NULL,
    version character varying(50),
    description character varying(200) NOT NULL,
    type character varying(20) NOT NULL,
    script character varying(1000) NOT NULL,
    checksum integer,
    installed_by character varying(100) NOT NULL,
    installed_on timestamp without time zone DEFAULT now() NOT NULL,
    execution_time integer NOT NULL,
    success boolean NOT NULL
);

CREATE TABLE google_sheet_spaces (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    display_name character varying(160) NOT NULL,
    spreadsheet_url text NOT NULL,
    spreadsheet_id character varying(160) NOT NULL,
    service_account_email character varying(320),
    credentials_env_var character varying(128),
    access_details text,
    active boolean DEFAULT false NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE info_pages (
    code character varying(64) NOT NULL,
    title character varying(256) NOT NULL,
    content text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE phone_verification (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    phone character varying(32) NOT NULL,
    verification_code_hash character varying(255) NOT NULL,
    attempts_count integer NOT NULL,
    last_attempt_time timestamp without time zone NOT NULL,
    is_verified boolean NOT NULL
);

CREATE TABLE profiles (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    full_name character varying(256),
    birth_date date,
    avatar_url text,
    debut_date date,
    clan character varying(128),
    profile_completed boolean DEFAULT false NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    gender character varying(16),
    about_me text,
    surname character varying(128),
    first_name character varying(128),
    patronymic character varying(128)
);

CREATE TABLE refresh_tokens (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    token_hash character varying(256) NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    revoked boolean DEFAULT false NOT NULL
);

CREATE TABLE roles (
    id bigint NOT NULL,
    code character varying(32) NOT NULL
);

CREATE SEQUENCE roles_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE roles_id_seq OWNED BY roles.id;

CREATE TABLE rules (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    code character varying(64) NOT NULL,
    title character varying(256) NOT NULL,
    content text NOT NULL,
    sort_order integer NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE shop_categories (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    title character varying(128) NOT NULL,
    description character varying(2000) NOT NULL,
    is_active boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    preview_image bytea,
    preview_image_content_type character varying(100),
    type character varying(32) DEFAULT 'MERCH'::character varying NOT NULL
);

CREATE TABLE shop_order_items (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    order_id uuid NOT NULL,
    product_id uuid NOT NULL,
    quantity integer NOT NULL,
    unit_amount integer NOT NULL,
    line_amount integer NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT chk_shop_order_items_qty CHECK ((quantity > 0))
);

CREATE TABLE shop_order_training_requests (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    order_item_id uuid NOT NULL,
    product_id uuid NOT NULL,
    trainer_id uuid,
    requested_start_time timestamp with time zone NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE shop_orders (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    status character varying(16) NOT NULL,
    total_amount integer NOT NULL,
    currency character varying(8) DEFAULT 'RUB'::character varying NOT NULL,
    payment_provider character varying(32),
    provider_payment_id character varying(128),
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE shop_products (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    code character varying(64) NOT NULL,
    title character varying(256) NOT NULL,
    description text,
    category_id uuid NOT NULL,
    price_amount integer NOT NULL,
    currency character varying(8) DEFAULT 'RUB'::character varying NOT NULL,
    image_url character varying(512),
    is_active boolean DEFAULT true NOT NULL,
    sort_order integer DEFAULT 0 NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    image_data bytea,
    image_content_type character varying(100),
    entitlement_type character varying(32),
    entitlement_quantity integer,
    trainer_id uuid
);

CREATE TABLE student_verification_requests (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    student_id uuid NOT NULL,
    trainer_id uuid NOT NULL,
    training_types character varying(128) NOT NULL,
    status character varying(16) DEFAULT 'PENDING'::character varying NOT NULL,
    data_confirmed boolean DEFAULT false NOT NULL,
    relationship_confirmed boolean DEFAULT false NOT NULL,
    reviewed_at timestamp with time zone,
    reviewed_by_user_id uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE training_balance_events (
    id uuid NOT NULL,
    trainer_id uuid NOT NULL,
    student_id uuid NOT NULL,
    delta integer NOT NULL,
    balance_after integer NOT NULL,
    event_type character varying(32) NOT NULL,
    created_by_user_id uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT chk_training_balance_events_balance_after_non_negative CHECK ((balance_after >= 0)),
    CONSTRAINT chk_training_balance_events_delta_non_zero CHECK ((delta <> 0))
);

CREATE TABLE training_participants (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    session_id uuid NOT NULL,
    user_id uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    attendance_status character varying(16) DEFAULT 'ABSENT'::character varying NOT NULL,
    attendance_marked_at timestamp with time zone,
    attendance_marked_by_user_id uuid,
    attendance_comment text,
    attendance_updated_at timestamp with time zone,
    attendance_version bigint DEFAULT 0 NOT NULL,
    paid boolean DEFAULT false NOT NULL
);

CREATE TABLE training_sessions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    title character varying(256) NOT NULL,
    description text,
    type character varying(16) NOT NULL,
    start_time timestamp with time zone NOT NULL,
    duration_minutes integer NOT NULL,
    capacity integer,
    location character varying(256),
    coach_user_id uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    schedule2_enabled boolean DEFAULT false NOT NULL,
    timezone character varying(64) DEFAULT 'Europe/Moscow'::character varying NOT NULL,
    version bigint DEFAULT 1 NOT NULL,
    schedule_active boolean DEFAULT true NOT NULL,
    attendance_sheet_sync_status character varying(16) DEFAULT 'NEW'::character varying NOT NULL,
    attendance_sheet_sync_attempted_at timestamp with time zone,
    attendance_sheet_synced_at timestamp with time zone,
    schedule_series_id uuid,
    price_per_person_kopecks bigint,
    sheet_projection_pending boolean DEFAULT false NOT NULL,
    weekly_repeat_anchor boolean DEFAULT false NOT NULL,
    CONSTRAINT chk_attendance_sheet_sync_status CHECK (((attendance_sheet_sync_status)::text = ANY ((ARRAY['NEW'::character varying, 'NOT_SYNCED'::character varying, 'SYNCED'::character varying])::text[]))),
    CONSTRAINT ck_weekly_training_anchor CHECK (((NOT weekly_repeat_anchor) OR ((schedule_series_id IS NOT NULL) AND (coach_user_id IS NOT NULL) AND schedule2_enabled))),
    CONSTRAINT training_sessions_price_per_person_kopecks_check CHECK ((price_per_person_kopecks >= 0))
);

CREATE TABLE user_entitlement_events (
    id uuid NOT NULL,
    entitlement_id uuid NOT NULL,
    user_id uuid NOT NULL,
    type character varying(32) NOT NULL,
    delta integer NOT NULL,
    balance_after integer NOT NULL,
    club_event_id uuid,
    note character varying(512),
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE user_entitlements (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    source_order_id uuid,
    type character varying(32) NOT NULL,
    quantity integer,
    valid_until timestamp with time zone,
    note character varying(512),
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    product_id uuid,
    remaining_quantity integer,
    trainer_id uuid,
    activated_at timestamp with time zone,
    CONSTRAINT chk_user_entitlements_remaining_quantity_non_negative CHECK (((remaining_quantity IS NULL) OR (remaining_quantity >= 0)))
);

CREATE TABLE user_stats (
    user_id uuid NOT NULL,
    fights_count integer DEFAULT 0 NOT NULL,
    wins_count integer DEFAULT 0 NOT NULL,
    defeats_count integer DEFAULT 0 NOT NULL,
    knockouts_count integer DEFAULT 0 NOT NULL,
    knockdowns_count integer DEFAULT 0 NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    trainings_attended_count integer DEFAULT 0 NOT NULL,
    points integer DEFAULT 0 NOT NULL,
    status_label character varying(64) DEFAULT '—'::character varying NOT NULL,
    trainings_missed_count integer DEFAULT 0 NOT NULL,
    CONSTRAINT chk_user_stats_non_negative CHECK (((fights_count >= 0) AND (wins_count >= 0) AND (defeats_count >= 0) AND (knockouts_count >= 0) AND (knockdowns_count >= 0))),
    CONSTRAINT chk_user_stats_trainings_attended_non_negative CHECK ((trainings_attended_count >= 0))
);

CREATE TABLE user_trainer_links (
    id uuid NOT NULL,
    trainer_id uuid NOT NULL,
    student_id uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    remaining_trainings integer DEFAULT 0 NOT NULL,
    coach_note text,
    coach_note_updated_at timestamp with time zone,
    coach_note_updated_by_user_id uuid,
    training_types character varying(128) DEFAULT 'GROUP'::character varying NOT NULL,
    CONSTRAINT chk_user_trainer_links_remaining_trainings_non_negative CHECK ((remaining_trainings >= 0))
);

CREATE TABLE users (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    phone character varying(32),
    nickname character varying(64),
    password_hash character varying(255),
    role_id bigint NOT NULL,
    status character varying(64) DEFAULT 'ACTIVE'::character varying NOT NULL,
    telegram_user_id bigint,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    phone_verified boolean DEFAULT false NOT NULL,
    phone_verified_by_staff boolean DEFAULT false NOT NULL,
    deleted_at timestamp with time zone,
    phone_hidden boolean DEFAULT false NOT NULL,
    trainer boolean DEFAULT false NOT NULL,
    permanently_deleted boolean DEFAULT false NOT NULL,
    status_before_block character varying(16),
    version bigint DEFAULT 0 NOT NULL
);

ALTER TABLE ONLY roles ALTER COLUMN id SET DEFAULT nextval('roles_id_seq'::regclass);

ALTER TABLE ONLY admin_accounts
    ADD CONSTRAINT admin_accounts_login_key UNIQUE (login);

ALTER TABLE ONLY admin_accounts
    ADD CONSTRAINT admin_accounts_pkey PRIMARY KEY (id);

ALTER TABLE ONLY boxer_potential_measurements
    ADD CONSTRAINT boxer_potential_measurements_pkey PRIMARY KEY (id);

ALTER TABLE ONLY club_event_participants
    ADD CONSTRAINT club_event_participants_pkey PRIMARY KEY (id);

ALTER TABLE ONLY club_events
    ADD CONSTRAINT club_events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY critical_error_events
    ADD CONSTRAINT critical_error_events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY flyway_schema_history
    ADD CONSTRAINT flyway_schema_history_pk PRIMARY KEY (installed_rank);

ALTER TABLE ONLY google_sheet_spaces
    ADD CONSTRAINT google_sheet_spaces_pkey PRIMARY KEY (id);

ALTER TABLE ONLY info_pages
    ADD CONSTRAINT info_pages_pkey PRIMARY KEY (code);

ALTER TABLE ONLY phone_verification
    ADD CONSTRAINT phone_verification_pkey PRIMARY KEY (id);

ALTER TABLE ONLY profiles
    ADD CONSTRAINT profiles_pkey PRIMARY KEY (id);

ALTER TABLE ONLY refresh_tokens
    ADD CONSTRAINT refresh_tokens_pkey PRIMARY KEY (id);

ALTER TABLE ONLY refresh_tokens
    ADD CONSTRAINT refresh_tokens_token_hash_key UNIQUE (token_hash);

ALTER TABLE ONLY roles
    ADD CONSTRAINT roles_code_key UNIQUE (code);

ALTER TABLE ONLY roles
    ADD CONSTRAINT roles_pkey PRIMARY KEY (id);

ALTER TABLE ONLY rules
    ADD CONSTRAINT rules_code_key UNIQUE (code);

ALTER TABLE ONLY rules
    ADD CONSTRAINT rules_pkey PRIMARY KEY (id);

ALTER TABLE ONLY shop_categories
    ADD CONSTRAINT shop_categories_pkey PRIMARY KEY (id);

ALTER TABLE ONLY shop_categories
    ADD CONSTRAINT shop_categories_title_key UNIQUE (title);

ALTER TABLE ONLY shop_order_items
    ADD CONSTRAINT shop_order_items_pkey PRIMARY KEY (id);

ALTER TABLE ONLY shop_order_training_requests
    ADD CONSTRAINT shop_order_training_requests_order_item_id_key UNIQUE (order_item_id);

ALTER TABLE ONLY shop_order_training_requests
    ADD CONSTRAINT shop_order_training_requests_pkey PRIMARY KEY (id);

ALTER TABLE ONLY shop_orders
    ADD CONSTRAINT shop_orders_pkey PRIMARY KEY (id);

ALTER TABLE ONLY shop_products
    ADD CONSTRAINT shop_products_code_key UNIQUE (code);

ALTER TABLE ONLY shop_products
    ADD CONSTRAINT shop_products_pkey PRIMARY KEY (id);

ALTER TABLE ONLY student_verification_requests
    ADD CONSTRAINT student_verification_requests_pkey PRIMARY KEY (id);

ALTER TABLE ONLY training_balance_events
    ADD CONSTRAINT training_balance_events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY training_participants
    ADD CONSTRAINT training_participants_pkey PRIMARY KEY (id);

ALTER TABLE ONLY training_sessions
    ADD CONSTRAINT training_sessions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY profiles
    ADD CONSTRAINT uk_profiles_user_id UNIQUE (user_id);

ALTER TABLE ONLY user_trainer_links
    ADD CONSTRAINT uk_user_trainer_links_pair UNIQUE (trainer_id, student_id);

ALTER TABLE ONLY users
    ADD CONSTRAINT uk_users_telegram_user_id UNIQUE (telegram_user_id);

ALTER TABLE ONLY club_event_participants
    ADD CONSTRAINT uq_club_event_participants_event_user UNIQUE (event_id, user_id);

ALTER TABLE ONLY training_sessions
    ADD CONSTRAINT uq_schedule_series_session UNIQUE (coach_user_id, schedule_series_id, start_time);

ALTER TABLE ONLY user_trainer_links
    ADD CONSTRAINT uq_trainer_student UNIQUE (trainer_id, student_id);

ALTER TABLE ONLY training_participants
    ADD CONSTRAINT uq_training_participants_session_user UNIQUE (session_id, user_id);

ALTER TABLE ONLY student_verification_requests
    ADD CONSTRAINT uq_verification_request_student_trainer UNIQUE (student_id, trainer_id);

ALTER TABLE ONLY user_entitlement_events
    ADD CONSTRAINT user_entitlement_events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY user_entitlements
    ADD CONSTRAINT user_entitlements_pkey PRIMARY KEY (id);

ALTER TABLE ONLY user_stats
    ADD CONSTRAINT user_stats_pkey PRIMARY KEY (user_id);

ALTER TABLE ONLY user_trainer_links
    ADD CONSTRAINT user_trainer_links_pkey PRIMARY KEY (id);

ALTER TABLE ONLY users
    ADD CONSTRAINT users_nickname_key UNIQUE (nickname);

ALTER TABLE ONLY users
    ADD CONSTRAINT users_phone_key UNIQUE (phone);

ALTER TABLE ONLY users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);

CREATE INDEX flyway_schema_history_s_idx ON flyway_schema_history USING btree (success);

CREATE INDEX idx_admin_accounts_active ON admin_accounts USING btree (is_active);

CREATE INDEX idx_admin_accounts_login ON admin_accounts USING btree (login);

CREATE INDEX idx_boxer_potential_leaderboard ON boxer_potential_measurements USING btree (norm_group, potential_score DESC, measured_at DESC);

CREATE INDEX idx_boxer_potential_member_measured_at ON boxer_potential_measurements USING btree (member_id, measured_at DESC, created_at DESC);

CREATE INDEX idx_club_event_participants_event_id ON club_event_participants USING btree (event_id);

CREATE INDEX idx_club_event_participants_user_id ON club_event_participants USING btree (user_id);

CREATE INDEX idx_club_events_starts_at ON club_events USING btree (starts_at);

CREATE INDEX idx_club_events_trainer_user_id ON club_events USING btree (trainer_user_id);

CREATE INDEX idx_club_events_type ON club_events USING btree (type);

CREATE INDEX idx_critical_error_events_fingerprint ON critical_error_events USING btree (fingerprint, occurred_at DESC);

CREATE INDEX idx_critical_error_events_http_status ON critical_error_events USING btree (http_status);

CREATE INDEX idx_critical_error_events_occurred_at ON critical_error_events USING btree (occurred_at DESC);

CREATE INDEX idx_critical_error_events_request_path ON critical_error_events USING btree (request_path);

CREATE INDEX idx_critical_error_events_status_occurred_at ON critical_error_events USING btree (status, occurred_at DESC);

CREATE INDEX idx_refresh_tokens_expires_at ON refresh_tokens USING btree (expires_at);

CREATE INDEX idx_refresh_tokens_revoked ON refresh_tokens USING btree (revoked);

CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens USING btree (user_id);

CREATE INDEX idx_rules_sort_order ON rules USING btree (sort_order);

CREATE INDEX idx_schedule2_training_coach_start ON training_sessions USING btree (coach_user_id, start_time) WHERE schedule2_enabled;

CREATE INDEX idx_schedule_pending_projection ON training_sessions USING btree (coach_user_id) WHERE (schedule2_enabled AND schedule_active AND sheet_projection_pending);

CREATE INDEX idx_shop_order_items_order ON shop_order_items USING btree (order_id);

CREATE INDEX idx_shop_order_training_requests_item ON shop_order_training_requests USING btree (order_item_id);

CREATE INDEX idx_shop_order_training_requests_product ON shop_order_training_requests USING btree (product_id);

CREATE INDEX idx_shop_order_training_requests_requested_start_time ON shop_order_training_requests USING btree (requested_start_time);

CREATE INDEX idx_shop_orders_status ON shop_orders USING btree (status);

CREATE INDEX idx_shop_orders_user ON shop_orders USING btree (user_id);

CREATE INDEX idx_shop_products_active ON shop_products USING btree (is_active);

CREATE INDEX idx_shop_products_category ON shop_products USING btree (category_id);

CREATE INDEX idx_shop_products_sort ON shop_products USING btree (sort_order);

CREATE INDEX idx_training_balance_events_student_created_at ON training_balance_events USING btree (student_id, created_at DESC);

CREATE INDEX idx_training_balance_events_trainer_created_at ON training_balance_events USING btree (trainer_id, created_at DESC);

CREATE INDEX idx_training_participants_session ON training_participants USING btree (session_id);

CREATE INDEX idx_training_participants_user ON training_participants USING btree (user_id);

CREATE INDEX idx_training_sessions_coach ON training_sessions USING btree (coach_user_id);

CREATE INDEX idx_training_sessions_start_time ON training_sessions USING btree (start_time);

CREATE INDEX idx_training_sessions_type ON training_sessions USING btree (type);

CREATE INDEX idx_user_entitlement_events_entitlement_id ON user_entitlement_events USING btree (entitlement_id);

CREATE INDEX idx_user_entitlement_events_user_id_created_at ON user_entitlement_events USING btree (user_id, created_at DESC);

CREATE INDEX idx_user_entitlements_type ON user_entitlements USING btree (type);

CREATE INDEX idx_user_entitlements_user ON user_entitlements USING btree (user_id);

CREATE INDEX idx_user_stats_fights ON user_stats USING btree (fights_count);

CREATE INDEX idx_user_stats_points ON user_stats USING btree (points);

CREATE INDEX idx_user_stats_trainings_attended ON user_stats USING btree (trainings_attended_count);

CREATE INDEX idx_user_stats_wins ON user_stats USING btree (wins_count);

CREATE INDEX idx_users_deleted_at ON users USING btree (deleted_at);

CREATE INDEX idx_users_role_id ON users USING btree (role_id);

CREATE INDEX idx_users_status ON users USING btree (status);

CREATE INDEX idx_users_telegram_user_id ON users USING btree (telegram_user_id);

CREATE INDEX ix_user_trainer_links_student_id ON user_trainer_links USING btree (student_id);

CREATE INDEX ix_user_trainer_links_trainer_id ON user_trainer_links USING btree (trainer_id);

CREATE UNIQUE INDEX uq_google_sheet_spaces_active ON google_sheet_spaces USING btree (active) WHERE active;

CREATE UNIQUE INDEX uq_schedule_weekly_anchor ON training_sessions USING btree (coach_user_id, schedule_series_id) WHERE weekly_repeat_anchor;

CREATE UNIQUE INDEX ux_phone_verification_phone ON phone_verification USING btree (phone);

ALTER TABLE ONLY boxer_potential_measurements
    ADD CONSTRAINT boxer_potential_measurements_created_by_user_id_fkey FOREIGN KEY (created_by_user_id) REFERENCES users(id) ON DELETE RESTRICT;

ALTER TABLE ONLY boxer_potential_measurements
    ADD CONSTRAINT boxer_potential_measurements_member_id_fkey FOREIGN KEY (member_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY boxer_potential_measurements
    ADD CONSTRAINT boxer_potential_measurements_updated_by_user_id_fkey FOREIGN KEY (updated_by_user_id) REFERENCES users(id) ON DELETE RESTRICT;

ALTER TABLE ONLY critical_error_events
    ADD CONSTRAINT critical_error_events_actor_user_id_fkey FOREIGN KEY (actor_user_id) REFERENCES users(id) ON DELETE SET NULL;

ALTER TABLE ONLY critical_error_events
    ADD CONSTRAINT critical_error_events_panel_admin_id_fkey FOREIGN KEY (panel_admin_id) REFERENCES admin_accounts(id) ON DELETE SET NULL;

ALTER TABLE ONLY critical_error_events
    ADD CONSTRAINT critical_error_events_resolved_by_user_id_fkey FOREIGN KEY (resolved_by_user_id) REFERENCES admin_accounts(id) ON DELETE SET NULL;

ALTER TABLE ONLY club_event_participants
    ADD CONSTRAINT fk_club_event_participants_event FOREIGN KEY (event_id) REFERENCES club_events(id) ON DELETE CASCADE;

ALTER TABLE ONLY club_event_participants
    ADD CONSTRAINT fk_club_event_participants_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY club_events
    ADD CONSTRAINT fk_club_events_created_by FOREIGN KEY (created_by_user_id) REFERENCES users(id);

ALTER TABLE ONLY club_events
    ADD CONSTRAINT fk_club_events_trainer FOREIGN KEY (trainer_user_id) REFERENCES users(id);

ALTER TABLE ONLY shop_order_items
    ADD CONSTRAINT fk_shop_order_items_order FOREIGN KEY (order_id) REFERENCES shop_orders(id) ON DELETE CASCADE;

ALTER TABLE ONLY shop_order_items
    ADD CONSTRAINT fk_shop_order_items_product FOREIGN KEY (product_id) REFERENCES shop_products(id);

ALTER TABLE ONLY shop_order_training_requests
    ADD CONSTRAINT fk_shop_order_training_requests_item FOREIGN KEY (order_item_id) REFERENCES shop_order_items(id) ON DELETE CASCADE;

ALTER TABLE ONLY shop_order_training_requests
    ADD CONSTRAINT fk_shop_order_training_requests_product FOREIGN KEY (product_id) REFERENCES shop_products(id) ON DELETE RESTRICT;

ALTER TABLE ONLY shop_order_training_requests
    ADD CONSTRAINT fk_shop_order_training_requests_trainer FOREIGN KEY (trainer_id) REFERENCES users(id) ON DELETE SET NULL;

ALTER TABLE ONLY shop_orders
    ADD CONSTRAINT fk_shop_orders_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY shop_products
    ADD CONSTRAINT fk_shop_products_trainer FOREIGN KEY (trainer_id) REFERENCES users(id) ON DELETE SET NULL;

ALTER TABLE ONLY training_balance_events
    ADD CONSTRAINT fk_training_balance_events_created_by FOREIGN KEY (created_by_user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY training_balance_events
    ADD CONSTRAINT fk_training_balance_events_student FOREIGN KEY (student_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY training_balance_events
    ADD CONSTRAINT fk_training_balance_events_trainer FOREIGN KEY (trainer_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY training_participants
    ADD CONSTRAINT fk_training_participants_attendance_marked_by FOREIGN KEY (attendance_marked_by_user_id) REFERENCES users(id);

ALTER TABLE ONLY training_participants
    ADD CONSTRAINT fk_training_participants_session FOREIGN KEY (session_id) REFERENCES training_sessions(id) ON DELETE CASCADE;

ALTER TABLE ONLY training_participants
    ADD CONSTRAINT fk_training_participants_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY training_sessions
    ADD CONSTRAINT fk_training_sessions_coach FOREIGN KEY (coach_user_id) REFERENCES users(id);

ALTER TABLE ONLY user_entitlement_events
    ADD CONSTRAINT fk_user_entitlement_events_club_event FOREIGN KEY (club_event_id) REFERENCES club_events(id) ON DELETE SET NULL;

ALTER TABLE ONLY user_entitlement_events
    ADD CONSTRAINT fk_user_entitlement_events_entitlement FOREIGN KEY (entitlement_id) REFERENCES user_entitlements(id) ON DELETE CASCADE;

ALTER TABLE ONLY user_entitlement_events
    ADD CONSTRAINT fk_user_entitlement_events_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY user_entitlements
    ADD CONSTRAINT fk_user_entitlements_order FOREIGN KEY (source_order_id) REFERENCES shop_orders(id) ON DELETE SET NULL;

ALTER TABLE ONLY user_entitlements
    ADD CONSTRAINT fk_user_entitlements_product FOREIGN KEY (product_id) REFERENCES shop_products(id) ON DELETE SET NULL;

ALTER TABLE ONLY user_entitlements
    ADD CONSTRAINT fk_user_entitlements_trainer FOREIGN KEY (trainer_id) REFERENCES users(id) ON DELETE SET NULL;

ALTER TABLE ONLY user_entitlements
    ADD CONSTRAINT fk_user_entitlements_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY user_stats
    ADD CONSTRAINT fk_user_stats_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY user_trainer_links
    ADD CONSTRAINT fk_user_trainer_links_note_updated_by FOREIGN KEY (coach_note_updated_by_user_id) REFERENCES users(id) ON DELETE SET NULL;

ALTER TABLE ONLY user_trainer_links
    ADD CONSTRAINT fk_user_trainer_links_student FOREIGN KEY (student_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY user_trainer_links
    ADD CONSTRAINT fk_user_trainer_links_trainer FOREIGN KEY (trainer_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY profiles
    ADD CONSTRAINT profiles_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY refresh_tokens
    ADD CONSTRAINT refresh_tokens_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY shop_products
    ADD CONSTRAINT shop_products_category_id_fkey FOREIGN KEY (category_id) REFERENCES shop_categories(id) ON DELETE RESTRICT;

ALTER TABLE ONLY student_verification_requests
    ADD CONSTRAINT student_verification_requests_reviewed_by_user_id_fkey FOREIGN KEY (reviewed_by_user_id) REFERENCES users(id);

ALTER TABLE ONLY student_verification_requests
    ADD CONSTRAINT student_verification_requests_student_id_fkey FOREIGN KEY (student_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY student_verification_requests
    ADD CONSTRAINT student_verification_requests_trainer_id_fkey FOREIGN KEY (trainer_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE ONLY users
    ADD CONSTRAINT users_role_id_fkey FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE RESTRICT;

INSERT INTO flyway_schema_history VALUES (0, NULL, '<< Flyway Schema Creation >>', 'SCHEMA', '"baseline_capture_20261119_57"', NULL, 'round13_test', '2026-11-19 19:46:06.020333', 0, true);
INSERT INTO flyway_schema_history VALUES (1, '1', 'extensions', 'SQL', 'V1__extensions.sql', 1058312965, 'round13_test', '2026-11-19 19:46:06.037163', 5, true);
INSERT INTO flyway_schema_history VALUES (2, '2', 'roles', 'SQL', 'V2__roles.sql', 2001992302, 'round13_test', '2026-11-19 19:46:06.054274', 5, true);
INSERT INTO flyway_schema_history VALUES (3, '3', 'users', 'SQL', 'V3__users.sql', -1034235269, 'round13_test', '2026-11-19 19:46:06.066078', 9, true);
INSERT INTO flyway_schema_history VALUES (4, '4', 'profiles', 'SQL', 'V4__profiles.sql', 1917636884, 'round13_test', '2026-11-19 19:46:06.081148', 5, true);
INSERT INTO flyway_schema_history VALUES (5, '5', 'refresh tokens', 'SQL', 'V5__refresh_tokens.sql', 1057572884, 'round13_test', '2026-11-19 19:46:06.092478', 8, true);
INSERT INTO flyway_schema_history VALUES (6, '6', 'create rules', 'SQL', 'V6__create_rules.sql', -428126293, 'round13_test', '2026-11-19 19:46:06.106509', 6, true);
INSERT INTO flyway_schema_history VALUES (7, '7', 'create phone verification', 'SQL', 'V7__create_phone_verification.sql', -1669834735, 'round13_test', '2026-11-19 19:46:06.119038', 4, true);
INSERT INTO flyway_schema_history VALUES (8, '8', 'add phone verified to users', 'SQL', 'V8__add_phone_verified_to_users.sql', -243755936, 'round13_test', '2026-11-19 19:46:06.128807', 4, true);
INSERT INTO flyway_schema_history VALUES (9, '9', 'create training tables', 'SQL', 'V9__create_training_tables.sql', 1883933979, 'round13_test', '2026-11-19 19:46:06.138116', 13, true);
INSERT INTO flyway_schema_history VALUES (10, '10', 'create shop tables', 'SQL', 'V10__create_shop_tables.sql', 1857099691, 'round13_test', '2026-11-19 19:46:06.159627', 23, true);
INSERT INTO flyway_schema_history VALUES (11, '11', 'create user stats', 'SQL', 'V11__create_user_stats.sql', 611413785, 'round13_test', '2026-11-19 19:46:06.189643', 6, true);
INSERT INTO flyway_schema_history VALUES (12, '12', 'alter users status length', 'SQL', 'V12__alter_users_status_length.sql', -424211996, 'round13_test', '2026-11-19 19:46:06.202242', 2, true);
INSERT INTO flyway_schema_history VALUES (13, '13', 'create info pages', 'SQL', 'V13__create_info_pages.sql', 253934099, 'round13_test', '2026-11-19 19:46:06.209006', 5, true);
INSERT INTO flyway_schema_history VALUES (14, '14', 'add trainings attended count to user stats', 'SQL', 'V14__add_trainings_attended_count_to_user_stats.sql', 1489121747, 'round13_test', '2026-11-19 19:46:06.218544', 4, true);
INSERT INTO flyway_schema_history VALUES (15, '15', 'add points cache to user stats', 'SQL', 'V15__add_points_cache_to_user_stats.sql', -542132216, 'round13_test', '2026-11-19 19:46:06.228906', 3, true);
INSERT INTO flyway_schema_history VALUES (16, '16', 'create admin accounts', 'SQL', 'V16__create_admin_accounts.sql', 1302376526, 'round13_test', '2026-11-19 19:46:06.23733', 8, true);
INSERT INTO flyway_schema_history VALUES (17, '17', 'bootstrap adminpanel account', 'SQL', 'V17__bootstrap_adminpanel_account.sql', 1413578518, 'round13_test', '2026-11-19 19:46:06.250302', 2, true);
INSERT INTO flyway_schema_history VALUES (18, '18', 'add gender to profiles', 'SQL', 'V18__add_gender_to_profiles.sql', 1099618449, 'round13_test', '2026-11-19 19:46:06.256945', 1, true);
INSERT INTO flyway_schema_history VALUES (19, '19', 'add unique telegram user id', 'SQL', 'V19__add_unique_telegram_user_id.sql', -369356983, 'round13_test', '2026-11-19 19:46:06.263509', 4, true);
INSERT INTO flyway_schema_history VALUES (20, '20', 'add about me and phone verified by staff', 'SQL', 'V20__add_about_me_and_phone_verified_by_staff.sql', -1593274520, 'round13_test', '2026-11-19 19:46:06.277302', 2, true);
INSERT INTO flyway_schema_history VALUES (21, '21', 'add user trainer link table', 'SQL', 'V21__add_user_trainer_link_table.sql', -435397186, 'round13_test', '2026-11-19 19:46:06.285699', 7, true);
INSERT INTO flyway_schema_history VALUES (22, '22', 'update shop categories', 'SQL', 'V22__update_shop_categories.sql', -2142566658, 'round13_test', '2026-11-19 19:46:06.298896', 2, true);
INSERT INTO flyway_schema_history VALUES (23, '23', 'add constraint uq trainer student', 'SQL', 'V23__add_constraint_uq_trainer_student.sql', 1972415327, 'round13_test', '2026-11-19 19:46:06.306145', 2, true);
INSERT INTO flyway_schema_history VALUES (24, '24', 'add binary image to shop products', 'SQL', 'V24__add_binary_image_to_shop_products.sql', -1007237976, 'round13_test', '2026-11-19 19:46:06.314463', 1, true);
INSERT INTO flyway_schema_history VALUES (25, '25', 'create club events', 'SQL', 'V25__create_club_events.sql', -373403467, 'round13_test', '2026-11-19 19:46:06.322781', 8, true);
INSERT INTO flyway_schema_history VALUES (26, '26', 'add remaining trainings to user trainer links', 'SQL', 'V26__add_remaining_trainings_to_user_trainer_links.sql', 981188768, 'round13_test', '2026-11-19 19:46:06.336396', 2, true);
INSERT INTO flyway_schema_history VALUES (27, '27', 'create club event participants', 'SQL', 'V27__create_club_event_participants.sql', -1796187165, 'round13_test', '2026-11-19 19:46:06.345013', 5, true);
INSERT INTO flyway_schema_history VALUES (28, '28', 'create training balance events', 'SQL', 'V28__create_training_balance_events.sql', -1058591726, 'round13_test', '2026-11-19 19:46:06.356421', 5, true);
INSERT INTO flyway_schema_history VALUES (29, '29', 'add status fields to training participants', 'SQL', 'V29__add_status_fields_to_training_participants.sql', -876557533, 'round13_test', '2026-11-19 19:46:06.368316', 5, true);
INSERT INTO flyway_schema_history VALUES (30, '30', 'add trainings missed count to user stats', 'SQL', 'V30__add_trainings_missed_count_to_user_stats.sql', 57132458, 'round13_test', '2026-11-19 19:46:06.379688', 2, true);
INSERT INTO flyway_schema_history VALUES (31, '31', 'add type to shop categories', 'SQL', 'V31__add_type_to_shop_categories.sql', -330067720, 'round13_test', '2026-11-19 19:46:06.38694', 2, true);
INSERT INTO flyway_schema_history VALUES (32, '32', 'extend training products and entitlements', 'SQL', 'V32__extend_training_products_and_entitlements.sql', -739188963, 'round13_test', '2026-11-19 19:46:06.394413', 5, true);
INSERT INTO flyway_schema_history VALUES (33, '33', 'add charge tracking to club event participants', 'SQL', 'V33__add_charge_tracking_to_club_event_participants.sql', 62115797, 'round13_test', '2026-11-19 19:46:06.405134', 1, true);
INSERT INTO flyway_schema_history VALUES (34, '34', 'add trainer to club events', 'SQL', 'V34__add_trainer_to_club_events.sql', 521039278, 'round13_test', '2026-11-19 19:46:06.412341', 4, true);
INSERT INTO flyway_schema_history VALUES (35, '35', 'create news posts', 'SQL', 'V35__create_news_posts.sql', -1360137751, 'round13_test', '2026-11-19 19:46:06.420913', 7, true);
INSERT INTO flyway_schema_history VALUES (36, '36', 'create user entitlement events', 'SQL', 'V36__create_user_entitlement_events.sql', -1978450202, 'round13_test', '2026-11-19 19:46:06.433763', 7, true);
INSERT INTO flyway_schema_history VALUES (37, '37', 'extend user trainer links with notes', 'SQL', 'V37__extend_user_trainer_links_with_notes.sql', -685045841, 'round13_test', '2026-11-19 19:46:06.446658', 4, true);
INSERT INTO flyway_schema_history VALUES (38, '38', 'drop news posts', 'SQL', 'V38__drop_news_posts.sql', -1598103331, 'round13_test', '2026-11-19 19:46:06.45615', 2, true);
INSERT INTO flyway_schema_history VALUES (39, '39', 'seed group training shop products', 'SQL', 'V39__seed_group_training_shop_products.sql', -1604473879, 'round13_test', '2026-11-19 19:46:06.463529', 3, true);
INSERT INTO flyway_schema_history VALUES (40, '40', 'add user deleted at', 'SQL', 'V40__add_user_deleted_at.sql', 511582770, 'round13_test', '2026-11-19 19:46:06.473329', 3, true);
INSERT INTO flyway_schema_history VALUES (41, '41', 'create shop order training requests', 'SQL', 'V41__create_shop_order_training_requests.sql', 659470939, 'round13_test', '2026-11-19 19:46:06.481949', 7, true);
INSERT INTO flyway_schema_history VALUES (42, '42', 'add phone hidden to users', 'SQL', 'V42__add_phone_hidden_to_users.sql', 866250093, 'round13_test', '2026-11-19 19:46:06.495466', 1, true);
INSERT INTO flyway_schema_history VALUES (43, '43', 'create boxer potential measurements', 'SQL', 'V43__create_boxer_potential_measurements.sql', -265226257, 'round13_test', '2026-11-19 19:46:06.502647', 8, true);
INSERT INTO flyway_schema_history VALUES (44, '44', 'create critical error events', 'SQL', 'V44__create_critical_error_events.sql', -1359275416, 'round13_test', '2026-11-19 19:46:06.517986', 13, true);
INSERT INTO flyway_schema_history VALUES (45, '45', 'add boxer potential update audit', 'SQL', 'V45__add_boxer_potential_update_audit.sql', 2090933512, 'round13_test', '2026-11-19 19:46:06.537225', 2, true);
INSERT INTO flyway_schema_history VALUES (46, '46', 'normalize user phones and passwords', 'SQL', 'V46__normalize_user_phones_and_passwords.sql', -714366248, 'round13_test', '2026-11-19 19:46:06.545432', 3, true);
INSERT INTO flyway_schema_history VALUES (47, '47', 'schedule2 registration verification attendance', 'SQL', 'V47__schedule2_registration_verification_attendance.sql', 250918964, 'round13_test', '2026-11-19 19:46:06.554362', 16, true);
INSERT INTO flyway_schema_history VALUES (48, '48', 'explicit trainer identity', 'SQL', 'V48__explicit_trainer_identity.sql', 1121129572, 'round13_test', '2026-11-19 19:46:06.575949', 2, true);
INSERT INTO flyway_schema_history VALUES (49, '49', 'admin user lifecycle', 'SQL', 'V49__admin_user_lifecycle.sql', 1719443499, 'round13_test', '2026-11-19 19:46:06.583619', 3, true);
INSERT INTO flyway_schema_history VALUES (50, '50', 'backfill missing profiles', 'SQL', 'V50__backfill_missing_profiles.sql', -1803282187, 'round13_test', '2026-11-19 19:46:06.59095', 1, true);
INSERT INTO flyway_schema_history VALUES (51, '51', 'trainer sheet schedule2 import', 'SQL', 'V51__trainer_sheet_schedule2_import.sql', 1590317169, 'round13_test', '2026-11-19 19:46:06.59638', 3, true);
INSERT INTO flyway_schema_history VALUES (52, '52', 'trainer sheet payment', 'SQL', 'V52__trainer_sheet_payment.sql', 1045143537, 'round13_test', '2026-11-19 19:46:06.603785', 1, true);
INSERT INTO flyway_schema_history VALUES (53, '53', 'schedule2 attendance delivery', 'SQL', 'V53__schedule2_attendance_delivery.sql', -542570198, 'round13_test', '2026-11-19 19:46:06.608853', 2, true);
INSERT INTO flyway_schema_history VALUES (54, '54', 'remove legacy timetable', 'SQL', 'V54__remove_legacy_timetable.sql', -131378550, 'round13_test', '2026-11-19 19:46:06.615038', 1, true);
INSERT INTO flyway_schema_history VALUES (55, '55', 'remove legacy training participant status', 'SQL', 'V55__remove_legacy_training_participant_status.sql', 160887636, 'round13_test', '2026-11-19 19:46:06.62092', 2, true);
INSERT INTO flyway_schema_history VALUES (56, '56', 'schedule database source of truth', 'SQL', 'V56__schedule_database_source_of_truth.sql', -1756403292, 'round13_test', '2026-11-19 19:46:06.626732', 5, true);
INSERT INTO flyway_schema_history VALUES (57, '57', 'weekly training recurrence', 'SQL', 'V57__weekly_training_recurrence.sql', -882020951, 'round13_test', '2026-11-19 19:46:06.636448', 2, true);

INSERT INTO roles VALUES (1, 'ATHLETE');
INSERT INTO roles VALUES (2, 'COACH');
INSERT INTO roles VALUES (3, 'ADMIN');

SELECT pg_catalog.setval('roles_id_seq', 3, true);
