--
-- V2 — Tag-Based Generation, Phase 1 (E1 / T1.1)
--
-- Adds the two reference tables that back user-authored generation tags:
--   ref.tag             — one row per tag (the vocabulary users compose in a request)
--   ref.tag_constraint  — the tag-authoring language: N constraint rows per tag,
--                         each a code-known ConstraintKey primitive + operator + operand.
--
-- Follows the established ref.* pattern (bigint id backed by a sequence, OWNER TO
-- starcreator_dev, table/column COMMENTs, CHECK constraints, seed data). A new *tag*
-- is pure data (rows here); a new *primitive kind* is code (see design D1 / X1).
--
-- VALUE-SHAPE DECISION (resolved for T1.1/T1.2; design §5):
--   tag_constraint stores its operand in a SINGLE scalar column `value varchar(255)`
--   plus an `operator`, NOT typed columns and NOT JSON. The code-known ConstraintKey
--   enum interprets its own value shape, so the DB stays a dumb store (D1). Encoding:
--     REQUIRE_BODY_TYPE     operator=IN,               value = comma-separated *_type_ref names/codes
--     REQUIRE_HABITABILITY  operator=IN,               value = comma-separated HabitabilityClass names
--     REQUIRE_COLONIZATION  operator=IN,               value = comma-separated ColonizationSuitability names
--     REQUIRE_WATER         operator=GTE,              value = LiquidInventory threshold (e.g. MODERATE)
--     REQUIRE_RINGS         operator=REQUIRE_PRESENCE, value = NULL
--     REQUIRE_BODY_COUNT    operator=EQ/GTE/LTE,       value = integer; a bounded range is two rows (GTE+LTE)
--   Type names contain spaces but never commas, so comma-splitting a set is unambiguous.
--
-- NOTE: matching column differs by scope for REQUIRE_BODY_TYPE — planet/star types match
--   on `*_type_ref.name` (e.g. "Lava Planet", "White Dwarf"); belts match on
--   `belt_type.code` (e.g. "INNER_ROCKY"). The Phase 2/3 validator resolves this per scope.
--

-- ---------------------------------------------------------------------------
-- Table: ref.tag
-- ---------------------------------------------------------------------------

CREATE TABLE ref.tag (
    id bigint NOT NULL,
    name character varying(100) NOT NULL,
    display_name character varying(100),
    description text,
    object_type character varying(30) NOT NULL,
    enabled boolean DEFAULT true NOT NULL,
    created_at timestamp without time zone DEFAULT now(),
    CONSTRAINT tag_object_type_check CHECK (object_type IN
        ('SYSTEM', 'STAR', 'PLANET', 'MOON', 'BELT', 'ASTEROID', 'SECTOR'))
);

ALTER TABLE ref.tag OWNER TO starcreator_dev;

COMMENT ON TABLE ref.tag IS 'User-authorable generation tags. A tag is composed of ref.tag_constraint rows; adding a tag is data-only (design D1/X1).';
COMMENT ON COLUMN ref.tag.name IS 'Unique tag name used in the API request, e.g. "Habitable World"';
COMMENT ON COLUMN ref.tag.display_name IS 'Human-facing label (defaults to name if null)';
COMMENT ON COLUMN ref.tag.object_type IS 'TagObjectType enum — the body type this tag binds to (SYSTEM/STAR/PLANET/MOON/BELT/ASTEROID/SECTOR)';
COMMENT ON COLUMN ref.tag.enabled IS 'Soft toggle; disabled tags are hidden from generation and listings';

CREATE SEQUENCE ref.tag_id_seq
    AS integer
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE ref.tag_id_seq OWNER TO starcreator_dev;
ALTER SEQUENCE ref.tag_id_seq OWNED BY ref.tag.id;
ALTER TABLE ONLY ref.tag ALTER COLUMN id SET DEFAULT nextval('ref.tag_id_seq'::regclass);

ALTER TABLE ONLY ref.tag ADD CONSTRAINT tag_pkey PRIMARY KEY (id);
ALTER TABLE ONLY ref.tag ADD CONSTRAINT tag_name_key UNIQUE (name);

-- ---------------------------------------------------------------------------
-- Table: ref.tag_constraint
-- ---------------------------------------------------------------------------

CREATE TABLE ref.tag_constraint (
    id bigint NOT NULL,
    tag_id bigint NOT NULL,
    constraint_key character varying(50) NOT NULL,
    scope character varying(30) NOT NULL,
    operator character varying(20) NOT NULL,
    value character varying(255),
    CONSTRAINT tag_constraint_key_check CHECK (constraint_key IN
        ('REQUIRE_BODY_TYPE', 'REQUIRE_HABITABILITY', 'REQUIRE_COLONIZATION',
         'REQUIRE_WATER', 'REQUIRE_RINGS', 'REQUIRE_BODY_COUNT')),
    CONSTRAINT tag_constraint_scope_check CHECK (scope IN
        ('SELF', 'CHILD_STAR', 'CHILD_PLANET', 'CHILD_MOON', 'CHILD_BELT',
         'CHILD_ASTEROID', 'ANY_BODY')),
    CONSTRAINT tag_constraint_operator_check CHECK (operator IN
        ('EQ', 'GTE', 'LTE', 'IN', 'REQUIRE_PRESENCE')),
    -- REQUIRE_PRESENCE (e.g. REQUIRE_RINGS) is the only value-less operator.
    CONSTRAINT tag_constraint_value_presence_check CHECK (
        (operator = 'REQUIRE_PRESENCE') OR (value IS NOT NULL))
);

ALTER TABLE ref.tag_constraint OWNER TO starcreator_dev;

COMMENT ON TABLE ref.tag_constraint IS 'The tag-authoring language: one code-known constraint primitive per row. A tag is the AND of its constraint rows.';
COMMENT ON COLUMN ref.tag_constraint.constraint_key IS 'ConstraintKey enum — the code-known primitive (REQUIRE_BODY_TYPE, REQUIRE_HABITABILITY, REQUIRE_COLONIZATION, REQUIRE_WATER, REQUIRE_RINGS, REQUIRE_BODY_COUNT)';
COMMENT ON COLUMN ref.tag_constraint.scope IS 'ConstraintScope enum — the body checked/retried relative to the tag''s bound body (SELF or a CHILD_* / ANY_BODY)';
COMMENT ON COLUMN ref.tag_constraint.operator IS 'ConstraintOperator enum — EQ/GTE/LTE/IN/REQUIRE_PRESENCE; tells the validator how to compare value';
COMMENT ON COLUMN ref.tag_constraint.value IS 'Operand interpreted by constraint_key: comma-separated set (IN), threshold/count (EQ/GTE/LTE), or NULL (REQUIRE_PRESENCE)';

CREATE SEQUENCE ref.tag_constraint_id_seq
    AS integer
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE ref.tag_constraint_id_seq OWNER TO starcreator_dev;
ALTER SEQUENCE ref.tag_constraint_id_seq OWNED BY ref.tag_constraint.id;
ALTER TABLE ONLY ref.tag_constraint ALTER COLUMN id SET DEFAULT nextval('ref.tag_constraint_id_seq'::regclass);

ALTER TABLE ONLY ref.tag_constraint ADD CONSTRAINT tag_constraint_pkey PRIMARY KEY (id);
ALTER TABLE ONLY ref.tag_constraint
    ADD CONSTRAINT tag_constraint_tag_id_fkey FOREIGN KEY (tag_id)
    REFERENCES ref.tag(id) ON DELETE CASCADE;

CREATE INDEX tag_constraint_tag_id_idx ON ref.tag_constraint (tag_id);

-- ---------------------------------------------------------------------------
-- Seed data — the 14 MVP tags (design §6a). Explicit ids so constraint rows can
-- reference their tag; sequences are re-synced with setval below.
-- ---------------------------------------------------------------------------

INSERT INTO ref.tag (id, name, display_name, description, object_type, enabled) VALUES
    (1,  'Lava Planet',           'Lava Planet',           'A planet of the Lava Planet type (molten surface).',                             'PLANET', true),
    (2,  'Ocean Planet',          'Ocean Planet',          'A planet of the Ocean Planet type (deep global oceans).',                        'PLANET', true),
    (3,  'Gas Giant',             'Gas Giant',             'A planet of the Gas Giant type.',                                                'PLANET', true),
    (4,  'Hot Jupiter',           'Hot Jupiter',           'A gas giant orbiting very close to its star. Rarely satisfiable today (migration gap) — kept as a best-effort demo (design D3).', 'PLANET', true),
    (5,  'Water World',           'Water World',           'A planet with a moderate-or-greater liquid water inventory.',                    'PLANET', true),
    (6,  'Habitable World',       'Habitable World',       'A surface-habitable planet (Earth-analog or marginally habitable).',              'PLANET', true),
    (7,  'Shirt-Sleeve',          'Shirt-Sleeve',          'A planet a human could walk on with no equipment.',                              'PLANET', true),
    (8,  'Ringed',                'Ringed',                'A planet that has a ring system.',                                               'PLANET', true),
    (9,  'Ringed Habitable',      'Ringed Habitable',      'A saved stack: one planet that is both ringed and surface-habitable.',            'PLANET', true),
    (10, 'Inner Belt',            'Inner Belt',            'An inner rocky asteroid belt (Main-Belt analog).',                               'BELT',   true),
    (11, 'Dead Star',             'Dead Star',             'A stellar remnant — white dwarf or neutron star.',                               'STAR',   true),
    (12, 'Subsurface Ocean Moon', 'Subsurface Ocean Moon', 'A moon with a subsurface-habitable ocean (Europa/Enceladus-like).',               'MOON',   true),
    (13, 'Binary System',         'Binary System',         'A system with exactly two stars.',                                               'SYSTEM', true),
    (14, 'Single Star',           'Single Star',           'A system with exactly one star.',                                                'SYSTEM', true);

INSERT INTO ref.tag_constraint (tag_id, constraint_key, scope, operator, value) VALUES
    -- 1 Lava Planet
    (1,  'REQUIRE_BODY_TYPE',    'SELF',       'IN',              'Lava Planet'),
    -- 2 Ocean Planet
    (2,  'REQUIRE_BODY_TYPE',    'SELF',       'IN',              'Ocean Planet'),
    -- 3 Gas Giant
    (3,  'REQUIRE_BODY_TYPE',    'SELF',       'IN',              'Gas Giant'),
    -- 4 Hot Jupiter
    (4,  'REQUIRE_BODY_TYPE',    'SELF',       'IN',              'Hot Jupiter'),
    -- 5 Water World
    (5,  'REQUIRE_WATER',        'SELF',       'GTE',             'MODERATE'),
    -- 6 Habitable World
    (6,  'REQUIRE_HABITABILITY', 'SELF',       'IN',              'EARTH_ANALOG,HABITABLE_MARGINAL'),
    -- 7 Shirt-Sleeve
    (7,  'REQUIRE_COLONIZATION', 'SELF',       'IN',              'SHIRT_SLEEVE'),
    -- 8 Ringed
    (8,  'REQUIRE_RINGS',        'SELF',       'REQUIRE_PRESENCE', NULL),
    -- 9 Ringed Habitable (two-constraint saved stack: Ringed + Habitable World)
    (9,  'REQUIRE_RINGS',        'SELF',       'REQUIRE_PRESENCE', NULL),
    (9,  'REQUIRE_HABITABILITY', 'SELF',       'IN',              'EARTH_ANALOG,HABITABLE_MARGINAL'),
    -- 10 Inner Belt (belts match on belt_type.code)
    (10, 'REQUIRE_BODY_TYPE',    'SELF',       'IN',              'INNER_ROCKY'),
    -- 11 Dead Star
    (11, 'REQUIRE_BODY_TYPE',    'SELF',       'IN',              'White Dwarf,Neutron Star'),
    -- 12 Subsurface Ocean Moon
    (12, 'REQUIRE_HABITABILITY', 'SELF',       'IN',              'SUBSURFACE_HABITABLE'),
    -- 13 Binary System (count child stars == 2)
    (13, 'REQUIRE_BODY_COUNT',   'CHILD_STAR', 'EQ',              '2'),
    -- 14 Single Star (count child stars == 1)
    (14, 'REQUIRE_BODY_COUNT',   'CHILD_STAR', 'EQ',              '1');

-- Re-sync sequences past the explicitly-seeded ids so future inserts don't collide.
SELECT pg_catalog.setval('ref.tag_id_seq', 14, true);
SELECT pg_catalog.setval('ref.tag_constraint_id_seq', (SELECT max(id) FROM ref.tag_constraint), true);
