-- =====================================================================
-- Learning Hub platform schema (PostgreSQL 17)
--
-- Design notes
--  * Multi-user from day one: every progress table is keyed by user_id.
--    Login is not implemented yet; the app resolves "me" to a default
--    learner, so adding authentication later does not change this schema.
--  * Relational columns hold what we filter, join, order or constrain on
--    (ids, slugs, positions, foreign keys). Rich lesson content that is
--    always read as a whole (diagrams, code, quiz...) lives in JSONB.
--  * Content rows are upserted by slug and never hard-deleted while
--    learners may have progress on them: removed lessons get archived_at.
--  * XP is a ledger (xp_event): one row per award, made idempotent by a
--    unique key, so the total is always explainable and never double-counted.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Users
-- ---------------------------------------------------------------------
CREATE TABLE app_user (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email          VARCHAR(320) NOT NULL,
    display_name   VARCHAR(100) NOT NULL,
    password_hash  VARCHAR(255),                 -- NULL until password login exists / for OAuth-only users
    role           VARCHAR(20)  NOT NULL DEFAULT 'LEARNER'
                   CHECK (role IN ('LEARNER', 'ADMIN')),
    status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                   CHECK (status IN ('ACTIVE', 'DISABLED')),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_login_at  TIMESTAMPTZ
);
-- Case-insensitive uniqueness: "An@Mail.com" and "an@mail.com" are the same account
CREATE UNIQUE INDEX ux_app_user_email ON app_user (lower(email));

-- External sign-in methods (Google, GitHub...). One user may link several.
CREATE TABLE user_identity (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID         NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    provider          VARCHAR(30)  NOT NULL,     -- e.g. 'google', 'github'
    provider_subject  VARCHAR(255) NOT NULL,     -- the user's id at that provider
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (provider, provider_subject)
);
CREATE INDEX ix_user_identity_user ON user_identity (user_id);

-- ---------------------------------------------------------------------
-- Catalog (course content)
-- ---------------------------------------------------------------------
CREATE TABLE course (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    slug          VARCHAR(60)  NOT NULL UNIQUE,  -- URL id: /spring-ai
    title         VARCHAR(200) NOT NULL,
    emoji         VARCHAR(16),
    tagline       VARCHAR(300),
    description   TEXT,
    docs_url      VARCHAR(500),
    settings      JSONB        NOT NULL DEFAULT '{}'::jsonb,  -- per-course UI settings (hints, health check...)
    status        VARCHAR(20)  NOT NULL DEFAULT 'PUBLISHED'
                  CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    position      INT          NOT NULL DEFAULT 0,             -- order on the hub page
    content_hash  VARCHAR(64),                                 -- hash of the imported source files
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE chapter (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    course_id   UUID         NOT NULL REFERENCES course (id) ON DELETE CASCADE,
    number      INT          NOT NULL,           -- displayed chapter number, also its stable key
    title       VARCHAR(200) NOT NULL,
    subtitle    VARCHAR(300),
    emoji       VARCHAR(16),
    position    INT          NOT NULL,
    archived_at TIMESTAMPTZ,
    UNIQUE (course_id, number)
);

CREATE TABLE lesson (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    course_id   UUID         NOT NULL REFERENCES course (id) ON DELETE CASCADE,
    chapter_id  UUID         NOT NULL REFERENCES chapter (id),
    slug        VARCHAR(80)  NOT NULL,           -- URL id: /spring-ai/lesson/memory
    title       VARCHAR(200) NOT NULL,
    summary     VARCHAR(500),
    emoji       VARCHAR(16),
    minutes     INT,
    position    INT          NOT NULL,           -- order within the whole course
    content     JSONB        NOT NULL,           -- problem, analogy, concepts, diagram, code, demos, quiz...
    archived_at TIMESTAMPTZ,                     -- removed from the course; progress rows are kept
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (course_id, slug)
);
CREATE INDEX ix_lesson_course_position ON lesson (course_id, position) WHERE archived_at IS NULL;

CREATE TABLE exercise (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    lesson_id          UUID         NOT NULL REFERENCES lesson (id) ON DELETE CASCADE,
    slug               VARCHAR(80)  NOT NULL DEFAULT 'main',  -- several exercises per lesson are possible
    level              SMALLINT     NOT NULL CHECK (level BETWEEN 1 AND 5),
    title              VARCHAR(200) NOT NULL,
    requirement_count  SMALLINT     NOT NULL,
    content            JSONB        NOT NULL,   -- scenario, requirements, starter, hints, verify, solution
    archived_at        TIMESTAMPTZ,
    UNIQUE (lesson_id, slug)
);

CREATE TABLE glossary_term (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    course_id   UUID         NOT NULL REFERENCES course (id) ON DELETE CASCADE,
    term        VARCHAR(120) NOT NULL,
    definition  TEXT         NOT NULL,
    lesson_id   UUID         REFERENCES lesson (id) ON DELETE SET NULL,  -- where it is explained best
    UNIQUE (course_id, term)
);

-- ---------------------------------------------------------------------
-- Learning progress (per user)
-- ---------------------------------------------------------------------
CREATE TABLE enrollment (
    user_id         UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    course_id       UUID        NOT NULL REFERENCES course (id) ON DELETE CASCADE,
    enrolled_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_lesson_id  UUID        REFERENCES lesson (id) ON DELETE SET NULL,  -- "continue where I left off"
    last_active_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at    TIMESTAMPTZ,
    PRIMARY KEY (user_id, course_id)
);

CREATE TABLE lesson_progress (
    user_id         UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    lesson_id       UUID        NOT NULL REFERENCES lesson (id) ON DELETE CASCADE,
    quiz_passed_at  TIMESTAMPTZ,                -- the lesson counts as completed once set
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, lesson_id)
);

CREATE TABLE demo_run (
    user_id             UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    lesson_id           UUID        NOT NULL REFERENCES lesson (id) ON DELETE CASCADE,
    demo_key            VARCHAR(60) NOT NULL,   -- demo id inside the lesson content
    first_succeeded_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, lesson_id, demo_key)
);

CREATE TABLE exercise_progress (
    user_id       UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    exercise_id   UUID        NOT NULL REFERENCES exercise (id) ON DELETE CASCADE,
    checked       BOOLEAN[]   NOT NULL DEFAULT '{}',  -- one flag per requirement
    completed_at  TIMESTAMPTZ,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, exercise_id)
);

-- XP ledger: total XP = SUM(points). (source_type, source_ref) makes each award happen once.
CREATE TABLE xp_event (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id      UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    course_id    UUID        REFERENCES course (id) ON DELETE SET NULL,
    source_type  VARCHAR(30) NOT NULL CHECK (source_type IN ('LESSON_QUIZ', 'DEMO_RUN', 'EXERCISE', 'IMPORT')),
    source_ref   VARCHAR(200) NOT NULL,         -- e.g. lesson id, "lessonId:demoKey", exercise id
    points       INT         NOT NULL CHECK (points >= 0),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, source_type, source_ref)
);
CREATE INDEX ix_xp_event_user_course ON xp_event (user_id, course_id);

-- ---------------------------------------------------------------------
-- Default learner, used until login exists (see CurrentUser)
-- ---------------------------------------------------------------------
INSERT INTO app_user (id, email, display_name, role)
VALUES ('00000000-0000-0000-0000-000000000001', 'learner@local', 'Người học', 'ADMIN');
