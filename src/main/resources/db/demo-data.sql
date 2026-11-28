-- Opt-in psql seed for the existing local HealthDekho development database.
-- The schema must already be loaded. Spring SQL initialization remains disabled.
\set ON_ERROR_STOP on
BEGIN ISOLATION LEVEL READ COMMITTED;
SET LOCAL TIME ZONE 'Asia/Kolkata';
SET LOCAL search_path TO public;

DO $guard$
BEGIN
    IF current_database() <> 'healthdekho_db'
        OR inet_server_addr() IS NULL
        OR inet_server_addr() NOT IN (inet '127.0.0.1', inet '::1') THEN
        RAISE EXCEPTION 'Run this seed over localhost TCP against the local healthdekho_db.';
    END IF;
END
$guard$;

\if :{?load_main_dev_demo}
    SELECT :'load_main_dev_demo' = '1' AS main_dev_seed_confirmed \gset
\else
    \set main_dev_seed_confirmed false
\endif
\if :main_dev_seed_confirmed
\else
    DO $confirm$
    BEGIN
        RAISE EXCEPTION 'Explicit opt-in required: pass -v load_main_dev_demo=1 to psql.';
    END
    $confirm$;
\endif

-- Keep the checks and inserts atomic, allow reads, and fail promptly if another writer is active.
LOCK TABLE customer, insurance_product, customer_policy, premium_installment, premium_payment,
           ai_recommendation_request, ai_recommendation_item IN SHARE ROW EXCLUSIVE MODE NOWAIT;

SELECT EXISTS (
    SELECT 1 FROM customer
    WHERE customer_id = 'de000001-0000-4000-8000-000000000001'
      AND email = 'customer-a@healthdekho.example'
) AND EXISTS (
    SELECT 1 FROM customer
    WHERE customer_id = 'de000001-0000-4000-8000-000000000002'
      AND email = 'customer-b@healthdekho.example'
) AND EXISTS (
    SELECT 1 FROM insurance_product
    WHERE product_id = 'de000002-0000-4000-8000-000000000001'
      AND product_code = 'DEMO-M-HEALTH'
) AS already_seeded \gset

\if :already_seeded
    \echo Demo data is already loaded. Existing records and demo activity were preserved.
\else
    DO $pristine$
    BEGIN
        IF EXISTS (
            SELECT 1 FROM customer
            WHERE customer_id NOT IN (
                'd26f0695-c3a6-4305-a782-b43381c68383',
                'e11ae508-5e13-45d7-9cec-57e9269ce1a0'
            )
            OR lower(email) IN ('customer-a@healthdekho.example', 'customer-b@healthdekho.example')
        ) THEN
            RAISE EXCEPTION 'Refusing first load: unexpected customer records or demo email conflict.';
        END IF;

        IF EXISTS (SELECT 1 FROM insurance_product)
            OR EXISTS (SELECT 1 FROM customer_policy)
            OR EXISTS (SELECT 1 FROM premium_installment)
            OR EXISTS (SELECT 1 FROM premium_payment)
            OR EXISTS (SELECT 1 FROM ai_recommendation_request)
            OR EXISTS (SELECT 1 FROM ai_recommendation_item) THEN
            RAISE EXCEPTION 'Refusing first load: catalog, policy, payment, and recommendation tables must be empty.';
        END IF;
    END
    $pristine$;

    \if :{?demo_as_of}
    \else
        SELECT CURRENT_DATE AS demo_as_of \gset
    \endif

    SELECT :'demo_as_of'::date <= CURRENT_DATE AS valid_demo_date \gset
    \if :valid_demo_date
    \else
        DO $date$
        BEGIN
            RAISE EXCEPTION 'demo_as_of cannot be in the future in Asia/Kolkata.';
        END
        $date$;
    \endif

    -- Synthetic identities. The hashes were generated with Spring's BCryptPasswordEncoder.
    INSERT INTO customer (
        customer_id, email, password_hash, full_name, date_of_birth, phone, status, created_at, updated_at
    )
    VALUES
        ('de000001-0000-4000-8000-000000000001', 'customer-a@healthdekho.example',
         '$2a$10$.pmwc8dt95hkGslIDEWZg.M7Xx36RW8qp20v5hesgFHdl.J/ujCJC', 'Demo Customer A',
         (:'demo_as_of'::date - INTERVAL '36 years 6 months')::date, NULL, 'ACTIVE',
         :'demo_as_of'::date - 365 + TIME '09:00', :'demo_as_of'::date - 365 + TIME '09:00'),
        ('de000001-0000-4000-8000-000000000002', 'customer-b@healthdekho.example',
         '$2a$10$aDwzGQeG032jBP.fZ5yNE.sV/i6UHvkw8ZQcnCn8yQ3Mll0ZSsTFO', 'Demo Customer B',
         (:'demo_as_of'::date - INTERVAL '39 years 6 months')::date, NULL, 'ACTIVE',
         :'demo_as_of'::date - 365 + TIME '09:00', :'demo_as_of'::date - 365 + TIME '09:00');

    INSERT INTO insurance_product (
        product_id, product_code, policy_name, policy_type, term_months, premium_frequency, premium_amount,
        sum_insured, min_entry_age, max_entry_age, active
    )
    SELECT format('de000002-0000-4000-8000-%s', lpad(fixture_no::text, 12, '0'))::uuid,
           product_code, policy_name, policy_type, term_months, premium_frequency, premium_amount,
           sum_insured, min_entry_age, max_entry_age, active
    FROM (VALUES
        (1, 'DEMO-M-HEALTH',   'Demo Monthly Health',   'HEALTH',   12, 'MONTHLY',    1000.00,  500000.00, 18, 65, TRUE),
        (2, 'DEMO-Q-TERM',     'Demo Quarterly Term',   'TERM',     12, 'QUARTERLY',  2400.00, 1000000.00, 18, 65, TRUE),
        (3, 'DEMO-Y-HEALTH',   'Demo Yearly Health',    'HEALTH',   24, 'YEARLY',     8400.00,  800000.00, 18, 65, TRUE),
        (4, 'DEMO-Y-TERM',     'Demo Yearly Term',      'TERM',     24, 'YEARLY',    11000.00, 1500000.00, 18, 65, TRUE),
        (5, 'DEMO-M-ACCIDENT', 'Demo Monthly Accident', 'ACCIDENT',  6, 'MONTHLY',     500.00,  250000.00, 18, 65, TRUE),
        (6, 'DEMO-Q-TRAVEL',   'Demo Quarterly Travel', 'TRAVEL',   12, 'QUARTERLY',  1800.00,  300000.00, 18, 65, TRUE),
        (7, 'DEMO-M-LIFE',     'Demo Monthly Life',     'LIFE',     18, 'MONTHLY',    1200.00,  900000.00, 18, 65, TRUE),
        (8, 'DEMO-Q-FAMILY',   'Demo Quarterly Family', 'HEALTH',   24, 'QUARTERLY',  3000.00, 1200000.00, 21, 60, TRUE),
        (9, 'DEMO-INACTIVE',   'Demo Inactive Health',  'HEALTH',   12, 'YEARLY',     9500.00,  700000.00, 18, 65, FALSE)
    ) AS products(fixture_no, product_code, policy_name, policy_type, term_months, premium_frequency,
                  premium_amount, sum_insured, min_entry_age, max_entry_age, active);

    -- Public number uses the registration year, even when the start date is in another year.
    WITH fixtures(policy_key, customer_key, product_code, start_offset, registration_offset) AS (VALUES
        (1, 1, 'DEMO-M-HEALTH',    7,  -2),
        (2, 1, 'DEMO-Q-TERM',    -10, -11),
        (3, 1, 'DEMO-Y-HEALTH',  -45, -46),
        (4, 2, 'DEMO-Y-TERM',      5,  -3),
        (5, 2, 'DEMO-M-ACCIDENT',-46, -47),
        (6, 2, 'DEMO-Q-TRAVEL',    6,  -4)
    ), dated AS (
        SELECT f.*, :'demo_as_of'::date + start_offset AS start_on,
               :'demo_as_of'::date + registration_offset AS registered_on
        FROM fixtures f
    ), numbered AS (
        SELECT d.*, EXTRACT(YEAR FROM registered_on)::integer AS registration_year,
               row_number() OVER (PARTITION BY EXTRACT(YEAR FROM registered_on)
                                  ORDER BY registered_on, policy_key) AS policy_sequence
        FROM dated d
    )
    INSERT INTO customer_policy (
        policy_id, policy_number, customer_id, product_id, start_date, maturity_date,
        premium_frequency, premium_amount, sum_insured, total_premium_payable, status, created_at
    )
    SELECT format('de000003-0000-4000-8000-%s', lpad(n.policy_key::text, 12, '0'))::uuid,
           format('HDP-%s-%s', n.registration_year, lpad(n.policy_sequence::text, 4, '0')),
           format('de000001-0000-4000-8000-%s', lpad(n.customer_key::text, 12, '0'))::uuid,
           p.product_id, n.start_on, (n.start_on + make_interval(months => p.term_months) - INTERVAL '1 day')::date,
           p.premium_frequency, p.premium_amount, p.sum_insured,
           p.premium_amount * (p.term_months / frequency.months), 'ACTIVE', n.registered_on + TIME '09:00'
    FROM numbered n
    JOIN insurance_product p USING (product_code)
    JOIN (VALUES ('MONTHLY', 1), ('QUARTERLY', 3), ('HALF_YEARLY', 6), ('YEARLY', 12))
        AS frequency(code, months) ON frequency.code = p.premium_frequency;

    -- Anchor each due date to the policy start, then add one month for the grace period.
    WITH schedule AS (
        SELECT p.policy_id, p.premium_amount, n.installment_number,
               (p.start_date + make_interval(months => (n.installment_number - 1) * frequency.months))::date AS due_on
        FROM customer_policy p
        JOIN insurance_product i USING (product_id)
        JOIN (VALUES ('MONTHLY', 1), ('QUARTERLY', 3), ('HALF_YEARLY', 6), ('YEARLY', 12))
            AS frequency(code, months) ON frequency.code = p.premium_frequency
        CROSS JOIN LATERAL generate_series(1, i.term_months / frequency.months) AS n(installment_number)
    )
    INSERT INTO premium_installment (
        installment_id, policy_id, installment_number, due_date, grace_period_end_date,
        scheduled_amount, paid_amount, payment_status
    )
    SELECT format('de000004-0000-4000-8000-%s',
                  lpad((right(policy_id::text, 12)::integer * 100 + installment_number)::text, 12, '0'))::uuid,
           policy_id, installment_number, due_on, (due_on + INTERVAL '1 month')::date,
           premium_amount, 0, 'PENDING'
    FROM schedule;

    -- Historical fixtures only. No payment endpoint or payment processor is invoked.
    -- B's two full-year allocations share the same processing timestamp.
    WITH allocations(payment_key, policy_key, installment_number, day_offset, processing_time,
                     principal, penalty, payment_method) AS (VALUES
        (1, 2, 1,  -5, TIME '11:00',       600.00,  0.00, 'UPI'),
        (2, 3, 1, -35, TIME '13:00',      8389.95,  0.00, 'CREDIT_CARD'),
        (3, 4, 1,  -1, TIME '12:30',     11000.00,  0.00, 'NET_BANKING'),
        (4, 4, 2,  -1, TIME '12:30',     11000.00,  0.00, 'NET_BANKING'),
        (5, 5, 1,  -1, TIME '11:00',       100.00, 50.00, 'DEBIT_CARD'),
        (6, 6, 1,  -2, TIME '15:00',      1800.00,  0.00, 'UPI')
    ), ledger AS (
        SELECT format('de000005-0000-4000-8000-%s', lpad(a.payment_key::text, 12, '0'))::uuid AS payment_id,
               i.installment_id, :'demo_as_of'::date + a.day_offset AS paid_on,
               a.processing_time, a.principal, a.penalty, a.payment_method
        FROM allocations a
        JOIN premium_installment i
          ON i.policy_id = format('de000003-0000-4000-8000-%s', lpad(a.policy_key::text, 12, '0'))::uuid
         AND i.installment_number = a.installment_number
    )
    INSERT INTO premium_payment (
        payment_id, installment_id, transaction_reference, payment_date, amount_paid,
        penalty_amount, payment_method, created_at
    )
    SELECT payment_id, installment_id, 'HDP-PAY-' || payment_id::text,
           paid_on, principal + penalty, penalty, payment_method, paid_on + processing_time
    FROM ledger;

    -- Match the backend's stored status on the last payment date. Reads derive the effective status for today.
    WITH totals AS (
        SELECT installment_id, sum(amount_paid - penalty_amount) AS principal, max(payment_date) AS last_paid_on
        FROM premium_payment
        GROUP BY installment_id
    )
    UPDATE premium_installment i
    SET paid_amount = t.principal,
        payment_status = CASE
            WHEN t.principal = i.scheduled_amount THEN 'PAID'
            WHEN t.last_paid_on > i.grace_period_end_date THEN 'OVERDUE'
            ELSE 'PARTIALLY_PAID'
        END
    FROM totals t
    WHERE i.installment_id = t.installment_id;

    -- These required metadata columns identify fixtures and do not assert model execution.
    WITH requests(request_key, customer_key, days_ago, insurance_goals, preferred_term, preferred_type) AS (VALUES
        (1, 1, 1, 'Seeded demo history: explore family health cover.', 24, 'HEALTH'),
        (2, 1, 3, 'Seeded demo history: compare travel and protection options.', NULL, NULL),
        (3, 2, 2, 'Seeded demo history: explore monthly protection.', 18, 'LIFE')
    )
    INSERT INTO ai_recommendation_request (
        recommendation_request_id, customer_id, insurance_goals, preferred_term, preferred_type,
        calculated_age, model_name, model_version, prompt_version, requested_at
    )
    SELECT format('de000006-0000-4000-8000-%s', lpad(r.request_key::text, 12, '0'))::uuid,
           c.customer_id, r.insurance_goals, r.preferred_term, r.preferred_type,
           EXTRACT(YEAR FROM age((:'demo_as_of'::date - r.days_ago)::timestamp, c.date_of_birth::timestamp))::integer,
           'Seeded demo history (no Bedrock call)', 'fixture-v1', 'fixture-v1',
           :'demo_as_of'::date - r.days_ago + TIME '10:00'
    FROM requests r
    JOIN customer c
      ON c.customer_id = format('de000001-0000-4000-8000-%s', lpad(r.customer_key::text, 12, '0'))::uuid;

    WITH items(request_key, product_code, rank_order, explanation, suitability) AS (VALUES
        (1, 'DEMO-Q-FAMILY', 1, 'Seeded example: family health cover.', 'Illustrates a quarterly purchase option.'),
        (1, 'DEMO-M-LIFE',   2, 'Seeded example: monthly life cover.', 'Illustrates a different product type.'),
        (2, 'DEMO-Q-TRAVEL', 1, 'Seeded example: travel cover.',      'Illustrates a shorter product term.'),
        (2, 'DEMO-Y-TERM',   2, 'Seeded example: yearly term cover.', 'Illustrates a yearly payment frequency.'),
        (3, 'DEMO-M-LIFE',   1, 'Seeded example: monthly life cover.', 'Illustrates the preferred term.'),
        (3, 'DEMO-M-HEALTH', 2, 'Seeded example: monthly health cover.', 'Illustrates an alternative monthly product.')
    )
    INSERT INTO ai_recommendation_item (
        recommendation_item_id, recommendation_request_id, product_id, rank_order,
        recommendation_reason, suitability, selected_for_registration
    )
    SELECT format('de000007-0000-4000-8000-%s', lpad((i.request_key * 100 + i.rank_order)::text, 12, '0'))::uuid,
           r.recommendation_request_id, p.product_id, i.rank_order, i.explanation, i.suitability, FALSE
    FROM items i
    JOIN ai_recommendation_request r
      ON r.recommendation_request_id = format('de000006-0000-4000-8000-%s', lpad(i.request_key::text, 12, '0'))::uuid
    JOIN insurance_product p USING (product_code);
\endif

COMMIT;
