# HealthDekho Implementation Decisions

## A. Purpose and sources

Use this document during FR-4 and FR-5 development, React development, API integration, and final testing. Read the sources in this order.

1. **Assessment requirements** come from [PROJECT-REQUIREMENTS.md](PROJECT-REQUIREMENTS.md). It is authoritative for the capstone's required scope and behavior.
2. **Actual implementation** comes from the linked source files, DTOs, schema, and tests. These describe what this checkout currently does.
3. **Confirmed implementation decisions** come from explicit project discussions and task briefs. These fill in details the assessment leaves open. A proposed design remains pending until approved.

Entries marked **Pending clarification** describe open decisions. **Deferred** identifies work explicitly outside the current scope.

## B. General technical decisions

| Topic | Assessment or confirmed decision | Actual implementation |
|---|---|---|
| Backend | Java 21, Spring Boot 3.5.7, Spring Web, Spring Security, Spring Data JPA, PostgreSQL, and Bean Validation. Spring AI is required for FR-2. | Maven also imports the Spring AI 1.1.8 BOM and declares the Bedrock Converse starter for FR-2. [pom.xml](pom.xml) |
| Frontend | React functional components and Hooks with Axios for REST API calls, form validation, and clear loading, success, and error states. | This checkout contains the backend. Browser integration is pending. [Assessment §2.2](PROJECT-REQUIREMENTS.md#22-frontend-technologies) |
| Layers and API | Controllers handle HTTP and DTOs. Services apply business rules and transaction boundaries. Repositories handle persistence. | The implemented endpoints use JSON request and response DTOs. Entities remain in the persistence layer. [Assessment §2.3](PROJECT-REQUIREMENTS.md#23-application-architecture-guidelines) · [Policy registration controller](src/main/java/com/healthdekho/controller/PolicyRegistrationController.java) |
| Database | Retain the professor-provided seven-table PostgreSQL design. | The schema uses UUID keys, `NUMERIC(19,2)` for money, `DATE` for dates, and `TIMESTAMPTZ` for audit timestamps. Hibernate uses `ddl-auto=validate` and automatic SQL initialization is disabled. [Schema](src/main/resources/schema.sql) · [Application settings](src/main/resources/application.properties) |
| Currency | **Confirmed** — amounts are denominated in INR. The assessment specifies monetary precision and does not name a currency. | The backend uses `BigDecimal` and returns numeric amounts. The response DTOs have no currency field. [Policy registration response](src/main/java/com/healthdekho/dto/response/PolicyRegistrationResponse.java) |
| Authentication | The assessment requires Spring Security. The project chose stateless JWT Bearer authentication. | The security chain sets `SessionCreationPolicy.STATELESS` and uses a deny-by-default policy for unrelated routes. [Security configuration](src/main/java/com/healthdekho/config/SecurityConfig.java) |

## C. Authentication and customer management

**Assessment requirement.** Authenticate configured customer credentials with Spring Security, show an appropriate error for invalid credentials, redirect after successful login, and restrict customer-specific dashboard information. Self-registration and the specific JWT contract are project decisions. [Assessment FR-1.A](PROJECT-REQUIREMENTS.md#a-customer-authentication)

**Confirmed and implemented contracts.**

| Endpoint | Request | Successful response |
|---|---|---|
| `POST /api/auth/register` | Required `fullName`, `email`, `password`, `dateOfBirth`, and `phone` | `201 Created` with `customerId`, `fullName`, `email`, `dateOfBirth`, `phone`, `customerStatus`, `createdAt`, and `updatedAt` |
| `POST /api/auth/login` | `email` and `password` | `200 OK` with `accessToken`, `tokenType` (`Bearer`), and `expiresIn` (`900` seconds) |
| `GET /api/customers/me` | Valid Bearer JWT | `200 OK` with `fullName`, `dateOfBirth`, `email`, and `phone` (nullable) |

- Registration requires a dotted email domain with a suffix of at least two characters, a non-future DOB, and an Indian mobile number starting with 6–9 with optional `+91`. New passwords must contain 8–16 Unicode code points, including uppercase, lowercase, a digit, and punctuation or a symbol. Registration rejects NUL in `fullName` and `phone`, hashes the password with BCrypt, and creates an `ACTIVE` customer. Duplicate email returns `409`. Registration and login retain the 72 UTF-8 byte BCrypt limit. Existing passwords and null phone numbers remain usable for existing customers. Response DTOs omit the raw password and hash. [Auth controller](src/main/java/com/healthdekho/controller/AuthController.java) · [Registration request](src/main/java/com/healthdekho/dto/request/CustomerRegistrationRequest.java) · [Auth service](src/main/java/com/healthdekho/service/impl/AuthServiceImpl.java)
- Login verifies the stored BCrypt credentials with Spring Security. An unknown email, incorrect password, or inactive customer receives the same generic `401`. The token is signed with HS256 and expires after 15 minutes. Claims are `sub` (customer UUID), `email` (informational), `iat`, and `exp`. The server requires a `JWT_SECRET` containing at least 32 random bytes encoded in standard Base64. [Auth errors](src/main/java/com/healthdekho/exception/GlobalExceptionHandler.java) · [JWT service](src/main/java/com/healthdekho/security/JwtService.java)
- Registration and login are public. The profile, policy, product, recommendation, and payment routes require authentication. The JWT filter validates the token and looks up the customer by `sub`. Only a customer with status exactly `ACTIVE` becomes authenticated. The filter sets the customer UUID as the Spring Security principal. Ownership comes from that principal. [Security configuration](src/main/java/com/healthdekho/config/SecurityConfig.java) · [JWT filter](src/main/java/com/healthdekho/security/JwtAuthenticationFilter.java)
- Missing, invalid, or expired Bearer credentials receive `401` on the protected routes. A valid token for an inactive or deleted customer receives an empty `401` with `WWW-Authenticate: Bearer` on protected reads, including `GET /api/customers/me`. On `POST /api/policies`, an inactive customer receives `403` and a deleted customer receives `404`. [JWT filter](src/main/java/com/healthdekho/security/JwtAuthenticationFilter.java)

**Profile API implementation decision.** The assessment requires customer name, DOB, and contact information to be prepopulated in the FR-3 form. The approved profile endpoint supports that requirement and reads the four profile fields from PostgreSQL using only the authenticated principal. [Profile controller](src/main/java/com/healthdekho/controller/CustomerProfileController.java)

**Frontend implications.** Send `Authorization: Bearer <accessToken>` with protected requests. The response from login supplies a token, and React is responsible for the dashboard redirect. **Pending clarification** — token storage, client behavior after expiry, and browser origin or proxy configuration. The current backend has neither a refresh endpoint nor a configured CORS policy. [Auth controller](src/main/java/com/healthdekho/controller/AuthController.java) · [CORS config stub](src/main/java/com/healthdekho/config/CorsConfig.java)

## D. FR-1 — Customer dashboard and product discovery

**Assessment requirements.** Show the authenticated customer's registered policies and the active products they have yet to register for. Show an appropriate message if the customer has no policies. Each available product has a Register action that prepopulates the registration form. [Assessment FR-1.B–C](PROJECT-REQUIREMENTS.md#b-customer-dashboard)

**Confirmed and implemented contracts.** Both routes return `200 OK` with a JSON array. An empty result is `[]`.

| Endpoint | Fields | Selection and data sources |
|---|---|---|
| `GET /api/policies` | `policyNumber`, `policyName`, `policyType`, `termMonths`, `startDate`, `maturityDate`, `premiumFrequency`, `premiumAmount`, `sumInsured`, `policyStatus` | Lists policies owned by the JWT customer UUID. Fetches name, type, and term from the linked catalog product in the same query. Dates, financial values, frequency, and status come from the policy row. |
| `GET /api/products/available` | `productId` (UUID), `productCode`, `policyName`, `policyType`, `termMonths`, `sumInsured`, `premiumFrequency`, `premiumAmount` | Lists active catalog products with no policy for the authenticated customer and product pair. A policy held by another customer leaves the product available. Entry-age validation belongs to FR-3. |

[Dashboard controller](src/main/java/com/healthdekho/controller/PolicyController.java) · [Policy repository](src/main/java/com/healthdekho/repository/PolicyRepository.java) · [Product repository](src/main/java/com/healthdekho/repository/InsuranceProductRepository.java) · [Policy response](src/main/java/com/healthdekho/dto/response/PolicyResponse.java) · [Available product response](src/main/java/com/healthdekho/dto/response/AvailableInsuranceProductResponse.java)

**Frontend integration decision.** Render the returned rows and handle empty arrays. Use the catalog entity's `productId` directly in the existing policy registration request and display `productCode` in the assessment table. **Pending clarification** — whether dashboard sorting or pagination needs a contract.

## E. FR-2 — AI insurance recommendations

**Assessment requirements.** Provide recommendations from the dashboard using Spring AI and a configured model. Let the customer provide one or more of DOB, insurance goals and preferences, preferred term, and insurance type where applicable. Calculate age with Java Time. Use active products from PostgreSQL and exclude products already held by the customer. Recommendations may reference only products retrieved from the database. Show the product details, rationale, and suitability, allow the customer to select a recommendation to prepopulate registration, and persist recommendations against the customer. Keep deterministic validation and financial calculations in the backend. [Assessment FR-2](PROJECT-REQUIREMENTS.md#fr-2-ai-insurance-recommendation) · [Assessment §2.3](PROJECT-REQUIREMENTS.md#23-application-architecture-guidelines)

**Confirmed implementation decisions.** AWS Bedrock Converse is the FR-2 chat provider, configured through Spring AI. Supply the model or inference profile ID through `BEDROCK_CONVERSE_MODEL`. The exact model is pending, and the shared configuration leaves the model value empty until it is supplied. The initial region is `ap-south-1`, overridable through `AWS_REGION`. Credentials come from the AWS SDK for Java default provider chain, using an AWS profile, workload role, or another supported SDK credential source. Application properties contain no AWS credentials. Both profiles inherit the shared Bedrock settings. [Application settings](src/main/resources/application.properties)

**Confirmed persistence metadata approach.** Supply the verified name and version for the selected model through `BEDROCK_MODEL_NAME` and `BEDROCK_MODEL_VERSION`. Their actual values remain pending model selection. The metadata configuration uses the same invocation ID as Spring AI and does not derive a name or version from it. Startup allows unset metadata. The persistence flow requires all three settings. Prompt version remains application-controlled at `v1`. [Application settings](src/main/resources/application.properties) · [Metadata binding](src/main/java/com/healthdekho/config/BedrockModelMetadataProperties.java)

**Confirmed Stage 1 input handling.** A supplied DOB takes precedence over the JWT customer's profile DOB. Calculate age in completed years on the application clock's current date and reject future dates. Preferred term is a positive duration in months when supplied. The stored preference fields have no assessment or schema-defined text length limit or insurance-type allowlist. Stage 1 carries preferences forward and uses the active, unregistered catalog as the candidate set. [Input preparation service](src/main/java/com/healthdekho/service/recommendation/RecommendationInputService.java)

**Actual implementation.** Spring AI 1.1.8 and the Bedrock Converse starter provide the configuration foundation. Stage 1 validates inputs and prepares eligible product data through an internal read-only service. Stage 2 maps both recommendation tables. Stage 3 uses the application-controlled `v1` prompt and validates structured product IDs, ranks, reasons, and suitability against Stage 1 data. Returned product details come from the prepared catalog. Stage 4 saves one request and all its items in one transaction after generation. An empty eligible catalog saves a request with no items and skips Bedrock. Stored metadata uses the configured model name and version. The invocation ID is checked against the generation result and has no database column. [Schema](src/main/resources/schema.sql) · [Prompt v1](src/main/resources/prompts/recommendations-v1.txt) · [Persistence service](src/main/java/com/healthdekho/service/recommendation/RecommendationPersistenceService.java)

**Stage 5 API.** `POST /api/recommendations` requires a Bearer JWT for an active customer and uses the JWT principal for ownership. The JSON body accepts optional `dateOfBirth`, `insuranceGoals`, `preferredTermMonths`, and `preferredInsuranceType`. The API also accepts `preferredTerm` and `preferredType` as aliases. After persistence it returns `201` with `requestId`, `calculatedAge`, and rank-ordered recommendations. An empty eligible catalog returns the saved request ID and an empty array. Input errors return `400`, invalid authentication follows the existing Bearer `401` challenge, provider or model-output errors return `502`, missing model configuration returns `503`, and persistence failures return a generic `500`. [Recommendation controller](src/main/java/com/healthdekho/controller/RecommendationController.java) · [Response contract](src/main/java/com/healthdekho/dto/response/RecommendationResponse.java)

**Pending clarification** — exact model ID, name and version, and any additional ranking or suitability semantics.

**Stage 6 implementation enhancement.** The assessment requires saving recommendations against the customer and does not specify history retrieval. `GET /api/recommendations` returns the authenticated customer's request summaries with `requestId`, `calculatedAge`, and `requestedAt`, ordered by timestamp descending and request UUID ascending. `GET /api/recommendations/{requestId}` returns the owned request's saved preferences, age, model name and version, prompt version, timestamp, and recommendations ordered by rank. Product fields reflect the linked catalog records at read time. Foreign and unknown request IDs return the same `404`. Both endpoints read stored data without invoking Bedrock. [Assessment persistence requirement](PROJECT-REQUIREMENTS.md#d-ai-based-policy-recommendations) · [Recommendation reads](src/main/java/com/healthdekho/service/recommendation/RecommendationReadService.java)

**Register handoff.** Recommended products in the POST and detail GET responses include the linked catalog `productId` UUID and `productCode`. The frontend can pass the selected `productId` with a `startDate` to the existing policy registration API. [Recommendation response](src/main/java/com/healthdekho/dto/response/RecommendationResponse.java) · [Policy request](src/main/java/com/healthdekho/dto/request/PolicyRequest.java)

## F. FR-3 — Insurance policy registration

### API and form

**Assessment requirements.** Prepopulate customer and product information, default the start date to today, calculate maturity and total premium, validate age and product terms, persist the policy and schedule, and show the policy identifier and confirmation on success. [Assessment FR-3](PROJECT-REQUIREMENTS.md#fr-3-insurance-policy-registration)

**Confirmed and implemented API.** `POST /api/policies` requires a Bearer JWT. The request record accepts `productId` (UUID) and `startDate` (date). The backend takes customer identity from the JWT principal, loads customer and product details from PostgreSQL, and uses the stored product pricing and coverage. The request must include the selected date. [Policy request](src/main/java/com/healthdekho/dto/request/PolicyRequest.java) · [Policy registration controller](src/main/java/com/healthdekho/controller/PolicyRegistrationController.java)

**Confirmed React form behavior.**

- Prepopulate customer name, DOB, and contact information from the authenticated profile. Display these profile values without sending edits or a customer ID in the registration request.
- Prepopulate and display product name, type, term, premium frequency, premium amount per installment, and sum insured as read-only values from the selected product.
- Default `startDate` to today and let the customer edit it to today or a future date. Past start dates are invalid.
- Display maturity and total premium calculated by the backend, surface backend validation errors, and display the successful policy number and confirmation message.

**Confirmed implementation decisions.** Load the authenticated profile from `GET /api/customers/me`. Both available-product and recommendation responses provide the catalog `productId` used to register. Policy registration derives today and the registration year in `Asia/Kolkata`. Policy numbers continue to use the registration year and the existing sequence. The backend returns authoritative calculated values after successful registration. **Pending clarification** — the pre-submit calculation preview. [Policy registration clock](src/main/java/com/healthdekho/config/PolicyRegistrationConfig.java) · [Policy registration service](src/main/java/com/healthdekho/service/impl/PolicyServiceImpl.java)

### Business rules and calculations

- The customer must exist, be `ACTIVE`, and have a DOB no later than today. Calculate age on the selected start date. Both product entry-age bounds are inclusive.
- The product must exist and be active. Term, premium amount, and sum insured must be positive. The term must produce a whole number of installments for its frequency.
- A customer may register different products. Each customer and product pair may be registered once, regardless of start date. The database unique constraint is the final safeguard.
- New policies start as `ACTIVE`, including future-start policies. Installments start as `PENDING` with a paid amount of zero.
- The service uses the following frequency mappings.

| Frequency | Installments per year | Months between due dates |
|---|---:|---:|
| `MONTHLY` | 12 | 1 |
| `QUARTERLY` | 4 | 3 |
| `HALF_YEARLY` | 2 | 6 |
| `YEARLY` | 1 | 12 |

- Installment count is term months divided by months between installments. Total premium payable is the premium per installment multiplied by that count using `BigDecimal`.
- Maturity is `startDate.plusMonths(termMonths).minusDays(1)`. The first installment is due on the start date. Later due dates add the frequency interval to the original start date for each installment, using calendar-month adjustment for shorter months. The grace date is the due date plus one calendar month. Each scheduled amount equals the premium per installment.

[Policy service](src/main/java/com/healthdekho/service/impl/PolicyServiceImpl.java) · [Policy and installment schema](src/main/resources/schema.sql)

### Policy number and transaction

**Confirmed and implemented.** The public policy number uses `HDP-{YEAR}-{SEQUENCE}`. The year is the registration year, so registration in December 2026 for coverage starting in January 2027 uses `HDP-2026-…`. The sequence starts at `0001` each year. The service reads the highest numeric sequence for that year, increments it, and pads to at least four digits. Simultaneous requests can calculate the same number. PostgreSQL's existing unique constraint protects the number and the losing request receives a retryable `409` for a number collision. The approach uses the existing database constraints.

Spring's declarative `@Transactional` covers both the policy and all installment writes. Any failure rolls back the registration. A PostgreSQL integration test forces an installment constraint violation and checks that the policy and installments were rolled back. [Policy repository](src/main/java/com/healthdekho/repository/PolicyRepository.java) · [Policy service](src/main/java/com/healthdekho/service/impl/PolicyServiceImpl.java) · [Registration tests](src/test/java/com/healthdekho/PolicyRegistrationTests.java)

### Response and errors

**Success.** `201 Created` returns `policyId`, `policyNumber`, `policyName`, `startDate`, `maturityDate`, `premiumFrequency`, `premiumAmount`, `totalPremiumPayable`, `installmentCount`, and `message`. [Registration response](src/main/java/com/healthdekho/dto/response/PolicyRegistrationResponse.java)

**Errors for this POST.** The JSON envelope is `status`, `error`, `message`, and `timestamp`. React can display the safe `message`. Auth registration and login use Spring `ProblemDetail`, whose message field is `detail`. [Policy error DTO](src/main/java/com/healthdekho/dto/response/PolicyRegistrationError.java) · [Policy error handler](src/main/java/com/healthdekho/exception/PolicyRegistrationExceptionHandler.java) · [Auth error handler](src/main/java/com/healthdekho/exception/GlobalExceptionHandler.java)

| HTTP status | Condition |
|---|---|
| `400` | Missing, malformed, or invalid input, including failed date, age, or catalog-term validation. |
| `401` | Missing, invalid, or expired JWT. The response includes the Bearer challenge. |
| `403` | Valid JWT for an inactive customer. |
| `404` | Valid JWT for a deleted customer, or the requested product does not exist. |
| `409` | Inactive product, duplicate customer/product registration, or retryable policy-number collision. |
| `500` | Unexpected database failure during the registration request. |

## G. FR-4 — Premium payment management

**Assessment requirements.** Look up a policy by its unique identifier and show the payment summary, including total premium payable, paid, and remaining, and its installment schedule. Capture payments against eligible pending installments, store transaction details and payment date, maintain history, recalculate balances, prevent duplicate and excess payments, and support partial payments. Apply a 10% penalty to the outstanding premium when payment is made after the one-month grace period. Mark the policy fully paid only after all applicable installments are paid. The schedule displays `PAID`, `PENDING`, `PARTIALLY PAID`, and `OVERDUE`. [Assessment FR-4](PROJECT-REQUIREMENTS.md#fr-4-insurance-premium-payment-management)

**Confirmed and implemented contracts.** All four routes require Bearer JWT and scope the policy lookup to the authenticated customer.

| Endpoint | Successful response |
|---|---|
| `GET /api/policies/by-number/{policyNumber}` | `200 OK` with the policy and customer summary, premium totals, and overall payment status. |
| `GET /api/policies/by-number/{policyNumber}/installments` | `200 OK` with the installment schedule in installment-number order. |
| `GET /api/policies/by-number/{policyNumber}/payments` | `200 OK` with policy-wise payment history ordered by processing timestamp descending and transaction reference ascending on ties. |
| `POST /api/policies/by-number/{policyNumber}/payments` | `201 Created` with the receipt and per-installment allocations. The request supplies `installmentNumbers`, `amount`, and `paymentMethod`. |

**Schedule response implementation decision.** Each row exposes `applicablePenalty` alongside `outstandingPremium`. The read uses the same calculator and Kolkata business date as payment processing. It returns the rounded penalty or zero and makes no changes to installment balances or payment records. The frontend can sum the two amounts for selected installments. Payment submission validates again using the current business date and stored balances. [Payment controller](src/main/java/com/healthdekho/controller/PaymentController.java) · [Payment service](src/main/java/com/healthdekho/service/impl/PaymentServiceImpl.java)

The following FR-4 decisions were confirmed by the project owner.

### Partial payments and installment eligibility

- A customer can make multiple partial payments against the same installment until its outstanding premium reaches zero.
- Future installments can be paid before their due dates. Full payment of the outstanding premium before the due date marks the installment `PAID` immediately. Early payment leaves the original due date and grace-period end date in place and incurs no late-payment penalty.
- Installments marked `OVERDUE` remain eligible for payment.

### Allocation across selected installments

- A customer can select one or more installments in one submission. Allocate the submitted amount in ascending due-date order, completing the allocation for one installment before moving to the next.
- Reject an amount above the combined outstanding amount of the selected installments. Limit the allocation to the installments the customer selected.
- If settling an earlier installment in full exhausts the submitted amount, accept the payment and leave later selected installments untouched.

### Late-payment penalty

- Assess a one-time penalty of 10% of the outstanding premium when the first payment is made after the installment's grace-period end date. Later payments against that installment incur no further penalty.
- Round the penalty to two decimal places using Java `RoundingMode.HALF_UP`. For example, 10% of ₹10.05 is ₹1.005, which rounds to ₹1.01. Use that same rounded value for frontend display, backend payment validation, payment allocation, and database persistence.
- Settle each applicable installment penalty in full before allocating any amount to its premium. If a positive remaining amount cannot cover the next applicable penalty in full, reject the entire submission. A rejected submission leaves all payment allocations and installment balances unchanged.

### Installment payment status

- An installment becomes `OVERDUE` only after the grace-period end date has passed and outstanding premium remains.
- A fully paid installment stays `PAID` regardless of its original due date. A future installment paid in full becomes `PAID` immediately.
- An overdue installment becomes `PAID` once its outstanding premium and applicable penalty are fully settled.

### Overall policy payment status

Derive this value from the statuses of applicable installments. The overall policy payment status has no independently maintained value. Apply the first matching condition in this order.

| Priority | Status | Condition |
|---:|---|---|
| 1 | `FULLY_PAID` | All applicable installments are `PAID`. |
| 2 | `OVERDUE` | At least one applicable installment is `OVERDUE`. |
| 3 | `PARTIALLY_PAID` | At least one applicable installment is `PARTIALLY_PAID`. |
| 4 | `UNPAID` | Otherwise. |

### Payment amount interface and validation

| Field | Confirmed behavior |
|---|---|
| **Total Payable** | Read-only. Shows the combined outstanding premium and applicable penalties for the selected installments. |
| **Amount Customer Wants to Pay** | Editable. Defaults to Total Payable. The customer can enter a lower amount subject to backend validation. |

The backend rejects submissions that exceed the combined outstanding amount of the selected installments, leave an applicable penalty incompletely settled, or violate any other confirmed payment rule. The frontend may suggest valid amounts. Backend validation is authoritative.

### Payment transaction records

- Use the existing `premium_payment` table for payment history. Record one row per installment allocation and give every row its own unique `transaction_reference`.
- Process all allocation records for one submission in a single database transaction. The submission succeeds or rolls back as a whole.
- Use the fixed schema and existing tables for this operation. [Payment table](src/main/resources/schema.sql#L116)

### Payment amount columns

| Column or value | Confirmed interpretation | Example |
|---|---|---:|
| `premium_payment.amount_paid` | Total collected for the allocation, including its premium and penalty components | ₹1,100 |
| `premium_payment.penalty_amount` | Penalty component included in `amount_paid` | ₹100 |
| Premium component | `amount_paid - penalty_amount` | ₹1,000 |
| `premium_installment.paid_amount` | Tracks only the premium paid. This example adds ₹1,000 to the installment's premium paid total. | ₹1,000 increase |

### Payment methods and simulation

The available methods are UPI, Debit Card, Credit Card, and Net Banking. Processing is simulated. A payment succeeds when all backend validation and business rules pass. This scope excludes payment gateways, actual fund transfers, bank integration, and artificial or random payment failures.

### Payment date and time

**Confirmed decision.** The backend generates both values automatically after successful payment processing.

| Column | Stored value | Example |
|---|---|---|
| `premium_payment.payment_date` (`DATE`) | Business payment date in `Asia/Kolkata` | `2026-11-27` |
| `premium_payment.created_at` (`TIMESTAMPTZ`) | Exact payment processing timestamp | `2026-11-27T10:45:00+05:30` |

The backend uses `Asia/Kolkata` to derive the payment date and keep business-time handling consistent. Both fields are backend-controlled and excluded from frontend submissions and edits. The existing schema supports both values, and the fixed-schema constraint applies. [Payment table](src/main/resources/schema.sql#L116)

### Policy-wise payment history

**Assessment flow.** Customers view payment history within an individual policy. Each entry shows payment date, total amount paid, penalty amount, transaction reference, and payment method.

**Approved enhancement.** `GET /api/payments/history` uses the JWT customer UUID to return these same fields plus the policy number across owned policies. It orders by processing timestamp descending and transaction reference ascending on ties. It accepts zero-based `page` (default `0`) and `size` (default `20`, range `1`–`100`) and returns `items`, `page`, `size`, and `hasNext`. The sidebar links to this history alongside the existing per-policy flow.

**Development testing.** `HEALTHDEKHO_PAYMENT_OVERRIDE_DATE` can set the effective business date used by payment summary and schedule reads. It accepts today in `Asia/Kolkata` or a future ISO date only under `dev` without `prod`. Payment submissions return `503` while it is active. Production, policy registration, recorded payment timestamps, and the system clock continue to use their normal time sources. [Enable and verify the override](DEMO-DATA.md#test-penalty-dates-without-recording-payments)

### Duplicate payment submissions

Disable the Pay button while a payment request is in progress. The backend still validates every submission. A separate idempotency mechanism is **deferred**.

**Stage 4 concurrency limitation.** A single submission is atomic under `READ_COMMITTED`. Overlapping submissions for the same policy can read the same unpaid balance and late-payment history before either commits, which can produce excess collections, repeat penalties, or lost installment balance updates. The existing unique constraint protects transaction references only. Explicit locking, optimistic versioning, and submission idempotency are deferred.

## H. FR-5 — Customer insurance policy search

**Assessment requirements.** The React form offers Customer Name, Policy Identifier, and DOB. Support searches by policy identifier, by customer name, or by policy identifier and DOB together. Validate inputs, return matching policies, show a no-results message, use efficient Spring Data JPA queries, and support pagination or bounded retrieval where appropriate.

Results show policy identifier, customer name, DOB, policy name and type, start date, maturity date, total premium payable, premium payment status, total premium paid, and remaining premium. Use record DTOs for search responses. [Assessment FR-5](PROJECT-REQUIREMENTS.md#fr-5-customer-insurance-policy-search)

**Pending clarification** — endpoints and DTO contract, matching and normalization rules, search authorization policy, default ordering, and the pagination or result-limit contract. The current controller has no search route. [Policy controller](src/main/java/com/healthdekho/controller/PolicyController.java)

## I. Frontend design and interaction decisions

| Area | Confirmed behavior | Pending clarification |
|---|---|---|
| Sign-in and navigation | Show a generic invalid-login error and navigate to the dashboard on successful login. Use the Register action on available or recommended products to open the prepopulated form. | Route names and navigation after successful policy registration. |
| Registration form | Load the customer profile and use the selected product's UUID. Display product fields as read-only. Default the start date to today in `Asia/Kolkata` and let the customer edit it. Show calculated maturity and total premium. | Pre-submit calculation preview. |
| Premium payments | Use the contracts in section G. Show read-only Total Payable and editable Amount Customer Wants to Pay, defaulted to Total Payable. Disable Pay while the request is in progress. Show history within each policy. | — |
| Loading and empty states | Show loading states. Show appropriate messages for empty registered-policy and search results. Dashboard empty results arrive as `[]`. | Visual treatment, exact copy, and the available-products empty-state design. |
| Errors and success | Present backend validation errors and a policy-number confirmation on successful registration. Auth errors provide `detail`. Policy registration errors provide `message`. | Field placement, visual treatment, and retry interaction for policy-number collisions. |
| API integration | Use Axios for REST, JSON for payloads, and the Bearer header for protected requests. Show amounts in INR. | Token storage and expiry handling, frontend origin and CORS or proxy setup, and display formatting. |

[Assessment §2.2 and FR-1](PROJECT-REQUIREMENTS.md#22-frontend-technologies) · [Assessment FR-3.A](PROJECT-REQUIREMENTS.md#a-policy-registration-interface) · [Policy error DTO](src/main/java/com/healthdekho/dto/response/PolicyRegistrationError.java)

## J. Decision status summary

| Decision | Area | Status | Source |
|---|---|---|---|
| Required stack, DTO-based REST, and fixed PostgreSQL design | General | CONFIRMED | Assessment §2 and §5 and project implementation scope |
| INR denomination | General | CONFIRMED | Project decision brief |
| BCrypt and stateless JWT with UUID subject and 15-minute expiry | Auth | CONFIRMED | Authentication decisions and JWT implementation |
| Owner-scoped dashboard and active products excluding only the customer's existing registrations | FR-1 | CONFIRMED | Assessment FR-1 and dashboard implementation |
| Bedrock Converse provider, Spring AI integration, environment-backed model setting, AWS region and credential chain | FR-2 | CONFIRMED | Project-owner FR-2 configuration decisions |
| Explicit Bedrock model name and version configuration for recommendation persistence | FR-2 | CONFIRMED | Project-owner FR-2 metadata decision |
| Authenticated recommendation generation and persistence API | FR-2 | CONFIRMED | Project-owner FR-2 Stage 5 scope |
| Authenticated recommendation history and detail API | FR-2 | CONFIRMED ENHANCEMENT | Project-owner FR-2 Stage 6 scope |
| Exact recommendation model, its name and version values, and any additional ranking or suitability semantics | FR-2 | PENDING | Assessment FR-2 with implementation decisions open |
| Inclusive age check on policy start date and atomic registration and schedule writes | FR-3 | CONFIRMED | Assessment FR-3 and policy registration brief |
| Registration-year numbering, `ACTIVE` policies, and `PENDING` installments | FR-3 | CONFIRMED | Explicit project decisions and policy registration implementation |
| POST-specific inactive and deleted-customer JWT responses | FR-3 | CONFIRMED | Explicit project decision and JWT filter implementation |
| Authenticated profile read, catalog product UUID, and registration business date in `Asia/Kolkata` | FR-1/FR-3 | CONFIRMED | Approved frontend integration decisions |
| Calculation preview and browser integration details | FR-3 and frontend | PENDING | Current API contracts with frontend decisions open |
| Payment eligibility, allocation, penalties, payment statuses, simulation, and policy-wise history | FR-4 | CONFIRMED | Finalized project-owner FR-4 decisions |
| Payment amount fields and per-installment transaction records | FR-4 | CONFIRMED | Finalized project-owner FR-4 decisions |
| Backend-generated `Asia/Kolkata` business date in `payment_date` and exact processing timestamp in `created_at` | FR-4 | CONFIRMED | Finalized project-owner date and timestamp decision |
| Two-decimal penalty rounding with `RoundingMode.HALF_UP` across display, validation, allocation, and persistence | FR-4 | CONFIRMED | Finalized project-owner penalty rounding decision |
| Lookup, installment schedule with `applicablePenalty`, policy-wise history, and payment submission API contracts | FR-4 | CONFIRMED | Implemented payment APIs and approved frontend integration decisions |
| Separate payment idempotency mechanism | FR-4 | DEFERRED | Finalized project-owner FR-4 decisions |
| Search contract, matching, access, and paging defaults | FR-5 | PENDING | Assessment FR-5 with implementation decisions open |
| AI-assisted claim assessment and approval | FE-1 | DEFERRED | Assessment §4 scope note |
