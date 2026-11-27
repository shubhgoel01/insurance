-- HealthDekho database schema
-- Prepared strictly from the instructor-provided seven-table specification.
-- No additional tables, columns, triggers, or architectural extensions are included.
--
-- Note: The specification does not state every SQL data type or nullability rule.
-- Types and NOT NULL declarations below follow the current project conventions
-- where the specification identifies a required key/value field.

-- ==========================================
-- TABLE 1: CUSTOMER
-- ==========================================

CREATE TABLE customer (
    customer_id UUID PRIMARY KEY,
    email TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    full_name TEXT NOT NULL,
    date_of_birth DATE NOT NULL,
    phone TEXT,
    status TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_customer_date_of_birth
        CHECK (date_of_birth <= CURRENT_DATE)
);

CREATE INDEX ix_customer_status
    ON customer(status);


-- ==========================================
-- TABLE 2: INSURANCE PRODUCT
-- ==========================================

CREATE TABLE insurance_product (
    product_id UUID PRIMARY KEY,
    product_code TEXT NOT NULL UNIQUE,
    policy_name TEXT NOT NULL,
    policy_type TEXT NOT NULL,
    term_months INTEGER NOT NULL,
    premium_frequency TEXT NOT NULL,
    premium_amount NUMERIC(19,2) NOT NULL,
    sum_insured NUMERIC(19,2) NOT NULL,
    min_entry_age INTEGER NOT NULL,
    max_entry_age INTEGER NOT NULL,
    active BOOLEAN NOT NULL,
    CONSTRAINT ck_insurance_product_premium_amount
        CHECK (premium_amount > 0),
    CONSTRAINT ck_insurance_product_sum_insured
        CHECK (sum_insured > 0)
);

CREATE INDEX ix_insurance_product_active
    ON insurance_product(active);


-- ==========================================
-- TABLE 3: CUSTOMER POLICY
-- ==========================================

CREATE TABLE customer_policy (
    policy_id UUID PRIMARY KEY,
    policy_number TEXT NOT NULL UNIQUE,
    customer_id UUID NOT NULL
        REFERENCES customer(customer_id),
    product_id UUID NOT NULL
        REFERENCES insurance_product(product_id),
    start_date DATE NOT NULL,
    maturity_date DATE NOT NULL,
    premium_frequency TEXT NOT NULL,
    premium_amount NUMERIC(19,2) NOT NULL,
    sum_insured NUMERIC(19,2) NOT NULL,
    total_premium_payable NUMERIC(19,2) NOT NULL,
    status TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_customer_policy_customer_product
        UNIQUE (customer_id, product_id)
);

CREATE INDEX ix_customer_policy_customer
    ON customer_policy(customer_id);

CREATE INDEX ix_customer_policy_status
    ON customer_policy(status);


-- ==========================================
-- TABLE 4: PREMIUM INSTALLMENT
-- ==========================================

CREATE TABLE premium_installment (
    installment_id UUID PRIMARY KEY,
    policy_id UUID NOT NULL
        REFERENCES customer_policy(policy_id),
    installment_number INTEGER NOT NULL,
    due_date DATE NOT NULL,
    grace_period_end_date DATE NOT NULL,
    scheduled_amount NUMERIC(19,2) NOT NULL,
    paid_amount NUMERIC(19,2) NOT NULL,
    payment_status TEXT NOT NULL,
    CONSTRAINT uq_premium_installment_policy_number
        UNIQUE (policy_id, installment_number),
    CONSTRAINT ck_premium_installment_paid_amount
        CHECK (paid_amount >= 0)
);

-- The upper bound for paid_amount depends on the applicable penalty.
-- The instructor's listed table has no penalty-assessment column, so that
-- cross-field/business rule must be enforced by application logic.


-- ==========================================
-- TABLE 5: PREMIUM PAYMENT
-- ==========================================

CREATE TABLE premium_payment (
    payment_id UUID PRIMARY KEY,
    installment_id UUID NOT NULL
        REFERENCES premium_installment(installment_id),
    transaction_reference TEXT NOT NULL UNIQUE,
    payment_date DATE NOT NULL,
    amount_paid NUMERIC(19,2) NOT NULL,
    penalty_amount NUMERIC(19,2) NOT NULL,
    payment_method TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_premium_payment_amount_paid
        CHECK (amount_paid > 0)
);

CREATE INDEX ix_premium_payment_installment
    ON premium_payment(installment_id);

CREATE INDEX ix_premium_payment_payment_date
    ON premium_payment(payment_date);


-- ==========================================
-- TABLE 6: AI RECOMMENDATION REQUEST
-- ==========================================

CREATE TABLE ai_recommendation_request (
    recommendation_request_id UUID PRIMARY KEY,
    customer_id UUID NOT NULL
        REFERENCES customer(customer_id),
    insurance_goals TEXT,
    preferred_term INTEGER,
    preferred_type TEXT,
    calculated_age INTEGER NOT NULL,
    model_name TEXT NOT NULL,
    model_version TEXT NOT NULL,
    prompt_version TEXT NOT NULL,
    requested_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_ai_recommendation_request_customer
    ON ai_recommendation_request(customer_id);

CREATE INDEX ix_ai_recommendation_request_requested_at
    ON ai_recommendation_request(requested_at);


-- ==========================================
-- TABLE 7: AI RECOMMENDATION ITEM
-- ==========================================

CREATE TABLE ai_recommendation_item (
    recommendation_item_id UUID PRIMARY KEY,
    recommendation_request_id UUID NOT NULL
        REFERENCES ai_recommendation_request(recommendation_request_id),
    product_id UUID NOT NULL
        REFERENCES insurance_product(product_id),
    rank_order INTEGER NOT NULL,
    recommendation_reason TEXT NOT NULL,
    suitability TEXT NOT NULL,
    selected_for_registration BOOLEAN NOT NULL,
    CONSTRAINT uq_ai_recommendation_item_request_product
        UNIQUE (recommendation_request_id, product_id)
);

-- Product-active-at-generation-time validation is enforced by application logic.
