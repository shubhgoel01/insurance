# HealthDekho Frontend Plan

**Status** — FR-1 through FR-4 are implemented in the Vite app at `healthdekho-frontend/`. Live Bedrock configuration and testing remain deferred.

**Approved scope** — FR-1 dashboard and login, FR-2 recommendations, FR-3 policy registration, and FR-4 premium payments. FR-5 customer policy search remains excluded from this phase, although it appears in the assessment. FE-1 AI-assisted claim assessment remains excluded. Keep the customer-facing enhancements already documented here, including sign-up, recommendation history and detail, and payment receipts. [Assessment](PROJECT-REQUIREMENTS.md#3-functional-requirements) · [Confirmed decisions](IMPLEMENTATION-DECISIONS.md)

## 1. Customer flows

Use React functional components and Hooks, Axios for REST, and clear loading, empty, validation, error, and success states. Use tables for policies, available products, recommendations, installments, and payment history. Support policy-number lookup in the payment flow. The assessment defines the display requirements. Sign-up, recommendation history and detail, and the detailed payment receipt are included as implemented customer-facing capabilities.

| Screen | Workflow |
|---|---|
| Login and sign-up | Sign in with email and password and go to the dashboard. Show the generic credential error on the login form. Require name, email, password, DOB, and an Indian mobile number at sign-up. Show inline email and phone errors and a live checklist for the five password requirements. Explain that the percentage measures requirement completion only. After sign-up, show confirmation and direct the customer to login. Logout clears the client session. |
| Dashboard | Load the customer profile, **My Policies**, and **Available Products** independently. Greet the customer by name, show their email, and show policy and available-product counts from the two lists. Use the display fields below and handle each empty list independently. Offer **Register** on available products, **Pay premiums** on owned policies, and a link to **Recommendations**. |
| Recommendations | Require at least one meaningful input in the browser. Each field remains individually optional, and blank fields are omitted. Submit to the existing API and show actual recommendations with calculated age, ranked results, and a **Register** action per row. Handle loading, empty results, and API errors. Provide **History** and a detail view of saved preferences, generation metadata, and ranked products. Reuse the results table for saved detail. |
| Register policy | Load `GET /api/customers/me`, display the read-only profile and selected-product information, and default the editable start date to today in `Asia/Kolkata`. Send only `productId` and `startDate`. After `201`, show the backend's policy number, maturity date, total premium payable, installment count, and other confirmation fields listed below. Skip financial and maturity previews and leave eligibility and financial calculations to the backend. |
| Premium payments | Accept a trimmed policy number in `HDP-YYYY-NNNN` format with four or more sequence digits, or open from a dashboard policy. The backend verifies existence and ownership. Display the policy summary, complete installment schedule, and policy-wise history. Selecting an installment also selects preceding rows with eligible status and outstanding principal. Clearing one removes it and later selections. Display **Total Payable** as the sum of server-provided `outstandingPremium + applicablePenalty` for selected rows, and default the editable **Amount Customer Wants to Pay** to that total. Select a simulated payment method. On `201`, show the receipt with each allocation/reference and refresh summary, schedule, and history. |
| Payment History | Show paginated transactions across the signed-in customer's policies in the server's newest-first order. Include the policy number as a link to the corresponding payment screen. Keep history within each policy available. |
| Profile | Show name, date of birth, email, and phone as read-only using `GET /api/customers/me`. Show an unavailable value for a missing phone. |

### Assessment field checklist

| Screen and timing | Display labels and controls | Source |
|---|---|---|
| FR-1 Login | Email, Password, Sign In, and the invalid-credentials message. Redirect to the dashboard on success. | Login request `email`, `password`, and login `401` Problem Detail `detail`. Store the access token in `sessionStorage`. |
| FR-1 My Policies table | Policy Identifier (Policy Number), Policy Name, Policy Type, Policy Term, Policy Start Date, Policy Maturity Date, Premium Frequency, Premium Amount per Installment, Sum Insured, Policy Status. Show a no-policies message for an empty list. | `GET /api/policies`. Policy Identifier is `policyNumber`. |
| FR-1 Available Products table | Product Code, Policy Name, Policy Type, Policy Term, Sum Insured, Premium Frequency, Premium Amount per Installment, Action (Register). | `GET /api/products/available`. Use `productId` for the action and `productCode` for display. |
| FR-2 Recommendation form | Date of Birth, Insurance Goals and Preferences, Preferred Policy Term (months), Insurance Type. | Optional request fields `dateOfBirth`, `insuranceGoals`, `preferredTermMonths`, `preferredInsuranceType`. |
| FR-2 Results and saved-detail tables | Product Code, Policy Name, Policy Type, Policy Term, Sum Insured, Premium Frequency, Premium Amount per Installment, Recommendation Reason, Suitability, Action (Register). Show Calculated Age above the table and Rank per row. | `POST /api/recommendations` or `GET /api/recommendations/{requestId}`. Use `recommendations[].productId` for Register. |
| FR-2 History and saved detail | History shows Requested At and Calculated Age with an action to open detail. Detail shows saved Goals and Preferences, Preferred Policy Term, Preferred Insurance Type, and generation metadata (Model Name, Model Version, Prompt Version). The entered DOB is absent from the detail DTO. | `GET /api/recommendations` and `GET /api/recommendations/{requestId}`. Use `requestId` to open detail. |
| FR-3 Before submission, customer | Customer Name, Date of Birth, Contact Information (Email and Phone). Render a missing phone as unavailable. | `GET /api/customers/me` fields `fullName`, `dateOfBirth`, `email`, `phone`. |
| FR-3 Before submission, product and start date | Policy Type, Policy Name, Policy Term, Premium Payment Frequency, Premium Amount per Installment, Sum Insured, and the editable Policy Start Date. | Selected catalog or recommendation record. Policy Start Date is the `startDate` form input, defaulted to today in `Asia/Kolkata`. |
| FR-3 After successful registration | Policy Identifier (Policy Number), Confirmation Message, Policy Name, Policy Start Date, Policy Maturity Date, Premium Payment Frequency, Premium Amount per Installment, Total Premium Payable, Installment Count. | The `201` from `POST /api/policies`. Policy Identifier is `policyNumber`, and `policyId` is an internal UUID. Maturity, total premium, and installment count first appear here. |
| FR-4 Lookup and policy summary | Policy Identifier (Policy Number), Customer Name, Policy Name, Policy Term, Policy Start Date, Policy Maturity Date, Total Premium Payable, Total Premium Paid, Total Remaining Premium Amount, Overall Payment Status. | Enter `policyNumber` or use the dashboard row. Display the response from `GET /api/policies/by-number/{policyNumber}`. Overall Payment Status is `policyPaymentStatus`. |
| FR-4 Installment schedule | Installment Number, Scheduled Premium Amount, Due Date, Grace Period End Date, Payment Status, Payment Selection (checkbox on eligible rows), Outstanding Premium, Applicable Penalty. | `GET /api/policies/by-number/{policyNumber}/installments`. Use `paymentStatus` and `outstandingPremium` for checkbox availability, with final eligibility decided on submission. |
| FR-4 Before payment submission | Selected installments, read-only Total Payable, editable Amount Customer Wants to Pay, Payment Method (UPI, Debit Card, Credit Card, Net Banking). | Use selected `installmentNumbers` and sum the selected rows' `outstandingPremium` and `applicablePenalty` for the default `amount`. The chosen method is `paymentMethod`. |
| FR-4 After successful payment, receipt | Policy Number, Payment Date, Processing Time, Payment Method, Total Amount Paid, Overall Payment Status. Per allocation show Installment Number, Transaction Reference, Amount Paid, Premium Applied, Penalty Paid, Cumulative Premium Paid, Outstanding Premium, and Payment Status. | The `201` from `POST /api/policies/by-number/{policyNumber}/payments`, including `createdAt` and `allocations[]`. Then reload the summary, schedule, and history. |
| FR-4 Payment history | Payment Date, Amount Paid (including penalty), Penalty Paid, Transaction Reference, Payment Method. Show one row per allocation. | `GET /api/policies/by-number/{policyNumber}/payments`. Processing time and installment number are available in the immediate receipt, with no such fields in history. |

The registration assessment lists maturity and total premium under the form's display fields. The approved flow displays both in the confirmation after registration. The API has no pre-submit calculation response. It also omits numerical entry-age limits from customer-facing product DTOs, so the form surfaces the backend eligibility result instead of displaying or guessing those bounds.

## 2. Verified API contracts

Dates are `YYYY-MM-DD` strings. Instants are ISO-8601 timestamp strings. UUIDs are strings. Money is a JSON number backed by Java `BigDecimal`, denominated in INR. Term, rank, age, and installment counts/numbers are integers. POST bodies use JSON. GETs take no body. Only account registration and login are public. All other routes take `Authorization: Bearer <accessToken>`. The server obtains customer identity from the authenticated UUID. [Controllers](src/main/java/com/healthdekho/controller) · [Request DTOs](src/main/java/com/healthdekho/dto/request) · [Response DTOs](src/main/java/com/healthdekho/dto/response) · [Security](src/main/java/com/healthdekho/config/SecurityConfig.java)

### Requests

| Method and path | Request fields and validation |
|---|---|
| `POST /api/auth/register` | Required JSON strings `fullName`, `email`, `password`, and `phone`, plus `dateOfBirth` as a non-future date. Email must have a valid local part and a dotted domain with a suffix of at least two characters. Password requires 8–16 Unicode code points, including uppercase, lowercase, a digit, and punctuation or a symbol. The backend retains the 72 UTF-8 byte BCrypt limit. Phone must contain ten digits starting with 6–9, optionally prefixed by `+91`. Name and phone reject NUL. |
| `POST /api/auth/login` | Required nonblank JSON strings `email` and `password`. Email must be valid. Maximum password size is 72 UTF-8 bytes. |
| `GET /api/customers/me` | No inputs. |
| `GET /api/policies` | No inputs. |
| `GET /api/products/available` | No inputs. |
| `POST /api/recommendations` | JSON object, including `{}`. Optional `dateOfBirth` is a non-future date. Omission or null uses profile DOB. Optional `insuranceGoals` and `preferredInsuranceType` are strings without NUL. Optional `preferredTermMonths` is a positive integer. The API also accepts aliases `preferredTerm` and `preferredType`. Use the canonical names. |
| `GET /api/recommendations` | No inputs. |
| `GET /api/recommendations/{requestId}` | Required path UUID `requestId`. |
| `POST /api/policies` | Required `productId` UUID from the selected available or recommended product, and `startDate` as a date on or after today in `Asia/Kolkata`. |
| `GET /api/policies/by-number/{policyNumber}` | Required path string `policyNumber`. Use the public policy number and URL-encode it. The server strips surrounding whitespace and rejects blank values and ISO control characters. |
| `GET /api/policies/by-number/{policyNumber}/installments` | Same policy-number path input. |
| `GET /api/policies/by-number/{policyNumber}/payments` | Same policy-number path input. |
| `GET /api/payments/history` | Optional integer query parameters `page` (zero-based, default `0`) and `size` (default `20`, range `1`–`100`). Invalid pagination returns `400`. |
| `POST /api/policies/by-number/{policyNumber}/payments` | Same policy-number path input. Required `installmentNumbers` is a nonempty array of unique integers from the owned policy's eligible schedule. Required `amount` is a positive JSON number with at most two decimal places. Required `paymentMethod` is one of `UPI`, `DEBIT_CARD`, `CREDIT_CARD`, or `NET_BANKING`. |

### Success responses

| Method and path | Status | Complete fields |
|---|---:|---|
| `POST /api/auth/register` | 201 | `customerId`, `fullName`, `email`, `dateOfBirth`, `phone` (nullable), `customerStatus`, `createdAt`, `updatedAt` |
| `POST /api/auth/login` | 200 | `accessToken`, `tokenType` (`Bearer`), `expiresIn` (900 seconds) |
| `GET /api/customers/me` | 200 | `fullName`, `dateOfBirth`, `email`, `phone` (nullable) |
| `GET /api/policies` | 200 | Array of `policyNumber`, `policyName`, `policyType`, `termMonths`, `startDate`, `maturityDate`, `premiumFrequency`, `premiumAmount`, `sumInsured`, `policyStatus` |
| `GET /api/products/available` | 200 | Array of `productId`, `productCode`, `policyName`, `policyType`, `termMonths`, `sumInsured`, `premiumFrequency`, `premiumAmount` |
| `POST /api/recommendations` | 201 | `requestId`, `calculatedAge`, `recommendations` (recommended product array) |
| `GET /api/recommendations` | 200 | Array of `requestId`, `calculatedAge`, `requestedAt` |
| `GET /api/recommendations/{requestId}` | 200 | `requestId`, `insuranceGoals`, `preferredTermMonths`, `preferredInsuranceType` (each preference nullable), `calculatedAge`, `modelName`, `modelVersion`, `promptVersion`, `requestedAt`, `recommendations` (recommended product array) |
| `POST /api/policies` | 201 | `policyId`, `policyNumber`, `policyName`, `startDate`, `maturityDate`, `premiumFrequency`, `premiumAmount`, `totalPremiumPayable`, `installmentCount`, `message` |
| `GET /api/policies/by-number/{policyNumber}` | 200 | `policyNumber`, `customerName`, `policyName`, `termMonths`, `startDate`, `maturityDate`, `totalPremiumPayable`, `totalPremiumPaid`, `totalRemainingPremiumAmount`, `policyPaymentStatus` |
| `GET /api/policies/by-number/{policyNumber}/installments` | 200 | Array of `installmentNumber`, `scheduledPremiumAmount`, `dueDate`, `gracePeriodEndDate`, `paymentStatus`, `outstandingPremium`, `applicablePenalty` |
| `GET /api/policies/by-number/{policyNumber}/payments` | 200 | Array of `paymentDate`, `amountPaid`, `penaltyAmount`, `transactionReference`, `paymentMethod` |
| `GET /api/payments/history` | 200 | `items` (array of `policyNumber`, `paymentDate`, `amountPaid`, `penaltyAmount`, `transactionReference`, `paymentMethod`), `page`, `size`, `hasNext`. Empty history returns an empty `items` array. |
| `POST /api/policies/by-number/{policyNumber}/payments` | 201 | `policyNumber`, `paymentDate`, `createdAt`, `paymentMethod`, `totalAmountPaid`, `policyPaymentStatus`, `allocations` (payment allocation array) |

- **Recommended product** has `productId`, `productCode`, `policyName`, `policyType`, `termMonths`, `sumInsured`, `premiumFrequency`, `premiumAmount`, `recommendationReason`, `suitability`, and `rankOrder`.
- **Payment allocation** has `installmentNumber`, `installmentId`, `transactionReference`, `amountPaid`, `premiumApplied`, `penaltyAmount`, `cumulativePremiumPaid`, `outstandingPremium`, and `paymentStatus`. The submission uses installment numbers. The receipt UUID is read-only.
- Array endpoints return `[]` when there are no rows. Generation can also return `recommendations: []` with a saved request ID. Account registration returns profile data without a password, hash, or access token.

### Errors and client behavior

Auth, recommendation, and payment controller errors use Spring Problem Detail (`type`, `title`, `status`, `detail`, `instance`). Field-level auth and recommendation validation can also include an `errors` map. Policy registration uses `status`, `error`, `message`, and `timestamp`. Handle empty responses before trying to parse a body. Route, media negotiation, and unhandled failures can use framework responses. [Exception handlers](src/main/java/com/healthdekho/exception) · [JWT filter](src/main/java/com/healthdekho/security/JwtAuthenticationFilter.java)

| Status | Conditions and UI handling |
|---|---|
| 400 | Preserve form values. Use field errors where supplied. Policy registration reports a single message for DTO, media type, start date, age, and catalog or calculation validation. Payment uses a request-level message for invalid number, malformed input, duplicate or unknown selection, or invalid amount/scale. Recommendation detail with a malformed UUID can receive a framework `400`. |
| 401 | On login, show `Invalid email or password.` Invalid, missing, or expired Bearer credentials on protected routes include `WWW-Authenticate: Bearer` and an empty body, except for the policy-registration JSON envelope. Inactive or deleted customers also get the empty challenge outside policy registration. Clear the local session and redirect once on protected `401`. |
| 403 | Policy registration reports an inactive customer. Spring Security also denies unapproved routes for authenticated users. Show an account or access error. |
| 404 | A policy lookup or recommendation detail uses the same not-found response for unknown and foreign records. Policy registration distinguishes missing customer and missing product with safe messages. |
| 409 | Sign-up reports duplicate email. Policy registration reports an inactive product, duplicate registration, or retryable policy-number collision. Payment reports a fully paid selection or a transaction reference collision. Refresh stale data before another attempt. |
| 415 / 406 | Framework media type or response negotiation errors. Send JSON and accept JSON or Problem Detail. Policy registration handles unsupported body media type as `400`. |
| 422 | Payment allocation rejects overpayment, an amount that cannot fully settle the next applicable penalty, or an allocation exceeding the supported monetary range. Show the safe reason and preserve the selection and amount. |
| 502 | Recommendation provider failed or returned invalid output. Offer a deliberate retry. |
| 503 | Recommendation configuration is incomplete, payment processing is temporarily unavailable, or payment submission is disabled by the development business-date override. A database failure during the JWT customer lookup returns an empty `503` outside policy registration. |
| 500 | Show a safe failure message. Covered examples include database errors and internal processing failures. Policy registration also uses its own `500` envelope when JWT customer lookup fails. |
| Network error or unexpected payload | Show a connection or integration error. Refresh payment balances and history after an ambiguous payment outcome before permitting another attempt. |

## 3. Rules the UI relies on

### Login and product discovery

- JWTs expire after 15 minutes. Login and account registration use email/password validation. New accounts are active. The client handles logout because authentication is stateless and there is no logout or refresh API.
- My Policies and Available Products are customer-scoped. The catalog contains active products with no prior registration for that customer, regardless of the prior policy's lifecycle status. The available list does not apply the FR-3 age check. Neither dashboard endpoint guarantees order or supports pagination. A simple client-side sort or filter can be used if useful for the demo.

### Recommendations and registration handoff

- A supplied DOB affects that recommendation only. The backend calculates age in completed years and recommends only from active, unregistered products. PostgreSQL supplies product facts and eligibility data. The model supplies rank, reasons, and suitability for catalog products.
- Both recommendation responses with product rows provide the catalog UUID. On **Register** from either recommendations or the dashboard, carry the UUID into the policy form. Use the available-products API to refresh the selected record by UUID when reopening the form or using a saved recommendation. If absent from the current catalog, show that the product is unavailable. The registration POST revalidates catalog data and eligibility.
- Recommendation history is newest first, with ascending request ID when timestamps tie. Detail loads stored preferences, calculated age, generation metadata, and ranked recommendations. Product fields reflect the currently linked catalog. A successful generation persists the request and its items. With valid configuration, an empty catalog is saved without a model call. Failed generation creates no request. History and detail never invoke the model.
- Missing model configuration yields `503` even for an empty eligible catalog. History and detail can still be used. See the deferred Bedrock work below.

### Policy registration

- The backend uses actual profile DOB and checks eligibility on the proposed start date, including both product entry-age bounds. The catalog response does not expose those bounds. Surface the server validation message if registration fails. Positive term, installment premium, and sum insured are required. The same customer can register each product only once.
- Months between installments are 1, 3, 6, and 12 for `MONTHLY`, `QUARTERLY`, `HALF_YEARLY`, and `YEARLY` respectively. The term must divide into a whole installment count. Total premium is per-installment premium times count. Maturity is start plus term months minus one day, using calendar-month arithmetic.
- A successful submission creates an `ACTIVE` policy and its `PENDING` installments atomically. The first due date is the start date. Later due dates are calculated from that original date and the frequency. Grace ends one calendar month after each due date. The public number uses the Kolkata **registration year**, including when the policy starts in a later year. Use the returned confirmation values as authoritative.

### Premium payments

- Installments are ordered by number. The backend returns effective `PENDING`, `PARTIALLY_PAID`, `OVERDUE`, or `PAID` status. Allow selection for the first three when principal remains, including eligible future installments. The server rejects the entire selection if any entry is invalid or fully paid.
- The schedule's `applicablePenalty` is zero before and on the grace-end date, after a prior late payment, or on a paid installment. When due, it is 10% of outstanding principal rounded to two decimals with `HALF_UP`. Use the supplied field for display and add the selected amounts with decimal-safe arithmetic. The backend revalidates the current balance and penalty on submission.
- Allocation follows due date, then installment number. Each applicable penalty must be fully settled before principal for that installment. If a positive remainder cannot cover the next penalty, the entire submission is rejected. If nothing remains, later selected installments stay untouched. Successful payments are simulated and atomic. Disable submission while in flight and avoid automatic POST retries. Separate submissions are not serialized and there is no idempotency guarantee.
- The policy summary reports principal paid and remaining, excluding penalties. Overall status precedence is `FULLY_PAID` for a nonempty all-paid schedule, then `OVERDUE`, then `PARTIALLY_PAID`, then `UNPAID`. An empty schedule has zero paid, the original premium remaining, and `UNPAID`. Keep overall payment status distinct from policy lifecycle.
- Each allocation has its own reference. `amountPaid` includes the penalty and `premiumApplied` is principal. The backend captures the processing timestamp and `Asia/Kolkata` payment date during submission and returns them in the successful receipt. Both the per-policy and customer-wide histories return one row per allocation, newest processing timestamp first with transaction reference ascending on ties. History rows expose the business payment date only.
- A startup-only development override can simulate the payment business date for reading balances, statuses, and penalties. It disables payment submission while active. [Development instructions](DEMO-DATA.md#test-penalty-dates-without-recording-payments)

[Policy rules](src/main/java/com/healthdekho/service/impl/PolicyServiceImpl.java) · [Recommendation preparation](src/main/java/com/healthdekho/service/recommendation/RecommendationInputService.java) · [Payment calculator](src/main/java/com/healthdekho/service/impl/PaymentCalculator.java) · [Payment API service](src/main/java/com/healthdekho/service/impl/PaymentServiceImpl.java)

## 4. Approved frontend decisions

### Visual direction

- Use a clean, modern insurance dashboard with deep blue as the primary color, teal accents, and a light grey background. Use white cards with rounded corners and subtle shadows.
- Use a sidebar for Dashboard, Recommendations, Payments, Payment History, and Profile. Make the layout responsive for laptop and mobile. Keep tables readable and status badges clear. Avoid excessive animation, gradients, and visual complexity.

### Direct API requests and CORS

- Use one Axios client to call Spring Boot directly. Configure the API base URL through the Vite environment, with `http://localhost:8080` as the local default. Group API calls by feature. Do not use a Vite development proxy.
- When implementing integration, use controller-level `@CrossOrigin` annotations on frontend-accessible API controllers to allow `http://localhost:5173`. Use explicit origins and no wildcard origins.
- Verify that Spring Security processes legitimate CORS preflight requests for the allowed origin, methods, and headers, including `Authorization` and `Content-Type`. Verify that a disallowed origin is rejected and that actual protected API operations still require a valid Bearer JWT.

### Authentication

- Use one authentication context and a private-route guard. Store the JWT in `sessionStorage` so the session survives refresh in the same tab and ends when the tab closes. Logout clears the stored session.
- Send the JWT in `Authorization: Bearer <accessToken>` on protected requests. Treat the backend's 15-minute expiry as authoritative. On an expired or invalid token response from a protected request, clear the stored session and redirect to login once. The login form handles its own credential errors. There is no refresh-token implementation.

### Implementation and verification

- Share loading, empty, and error states plus INR and date formatting. Keep feature-specific tables and forms local until reuse warrants a shared component. Treat date-only values as calendar dates.
- Suggested build order is auth and shared API handling, dashboard and profile, registration, recommendations, then payments. Verify both registration entry points, the CORS cases above, same-tab refresh, expired login, ownership boundaries, empty states, stale products, successful and rejected payments, and ambiguous payment outcomes. Show success after the relevant backend response.

## 5. Deferred Bedrock configuration and live testing

Build the FR-2 form, API integration, and rendering of real backend responses in this frontend phase. Use loading, empty, and error states, including when generation is unavailable. Do not substitute mock or hardcoded recommendations.

AWS credentials, Bedrock model or inference profile configuration (`BEDROCK_CONVERSE_MODEL`, `BEDROCK_MODEL_NAME`, `BEDROCK_MODEL_VERSION`), and live AI integration testing are deferred.

## 6. Excluded assessment scope

FR-5 asks for Customer Name, Policy Identifier, and Date of Birth as inputs, with lookups by policy identifier, by customer name, or by policy identifier plus DOB. The results require Policy Identifier, Customer Name, Date of Birth, Policy Name, Policy Type, Policy Start Date, Policy Maturity Date, Total Premium Payable, Premium Payment Status, Total Premium Paid, and Remaining Premium. The assessment also requires criteria validation, a no-results state, and pagination or bounding where appropriate. The existing FR-4 exact policy-number lookup does not provide the FR-5 search contract. FE-1 AI-assisted claim assessment stays out of scope.
