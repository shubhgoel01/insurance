# HealthDekho demo data

Use the [demo seed](src/main/resources/db/demo-data.sql) with the existing local PostgreSQL database `healthdekho_db`. It requires the existing HealthDekho schema, a loopback TCP connection, and explicit opt-in. The first load preserves the two reviewed test customer records and rejects unexpected customers, a conflicting demo email, or data in the catalog, policy, payment, or recommendation tables. After a successful load, rerunning the seed skips all writes when the demo identity markers are present.

## Load and run locally

Once the initial load has been approved, run these PowerShell commands from the project root. Enter the local PostgreSQL password when prompted. The script uses a single transaction and stops if another writer holds an incompatible lock.

```powershell
psql -X -h localhost -p 5432 -U postgres -d healthdekho_db -v ON_ERROR_STOP=1 -v load_main_dev_demo=1 -f src/main/resources/db/demo-data.sql
if ($LASTEXITCODE -ne 0) { throw 'Demo seed failed.' }
```

The first load uses the current `Asia/Kolkata` date to anchor registration dates, installments, historical payments, and saved recommendation requests. For a reproducible first load, add `-v demo_as_of=YYYY-MM-DD` with a non-future date. The displayed installment and policy payment statuses use the backend's current business date, so a historical snapshot can age into different statuses. A rerun keeps the original dates and balances.

Spring Boot validates the database schema and keeps SQL initialization disabled. Run the backend with the `dev` profile and point it at `healthdekho_db`. Set the local PostgreSQL password and a Base64 JWT signing key that decodes to at least 32 random bytes in that shell before running the backend.

```powershell
$env:SPRING_PROFILES_ACTIVE = 'dev'
$env:SPRING_DATASOURCE_URL = 'jdbc:postgresql://localhost:5432/healthdekho_db'
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Local PostgreSQL password' -AsSecureString)).Password
$demoJwtKey = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($demoJwtKey)
$env:JWT_SECRET = [Convert]::ToBase64String($demoJwtKey)
mvn.cmd spring-boot:run
```

Use the frontend at `http://localhost:5173` and the demo backend at `http://localhost:8080`. Use separate browser profiles for the two accounts when checking ownership. Start only the intended backend on port 8080.

## Demo accounts

These credentials are public test fixtures for local development and demonstrations.

| Customer | Email | Password |
|---|---|---|
| Demo Customer A | `customer-a@healthdekho.example` | `DemoHealthA!2026` |
| Demo Customer B | `customer-b@healthdekho.example` | `DemoHealthB!2026` |

## Policies and scenarios

The examples below describe balances and effective payment statuses on the seed date. Use the policy number displayed on the customer's dashboard. The seed assigns the normal `HDP-YYYY-NNNN` numbers using the registration year, so the labels can vary by the anchor date.

| Customer | Product code | Schedule | What to demonstrate |
|---|---|---|---|
| A | `DEMO-M-HEALTH` | 12 monthly installments at ₹1,000 | **Unpaid** with a future start date, pending installments, and empty payment history. |
| A | `DEMO-Q-TERM` | 4 quarterly installments at ₹2,400 | **Partially paid**. Installment 1 has ₹600 paid and ₹1,800 outstanding within the grace period, with zero applicable penalty. |
| A | `DEMO-Y-HEALTH` | 2 yearly installments at ₹8,400 | **Overdue**. Installment 1 has ₹10.05 outstanding after an earlier payment within grace. Its first late penalty rounds to ₹1.01. Select only that row to see ₹11.06 payable. |
| B | `DEMO-Y-TERM` | 2 yearly installments at ₹11,000 | **Fully paid**. Both installments were paid early. The two payment entries have distinct references and share a processing timestamp. |
| B | `DEMO-M-ACCIDENT` | 6 monthly installments at ₹500 | **Overdue**. Installment 1 has ₹400 outstanding. Its historical ₹150 payment includes a ₹50 late penalty, so the current applicable penalty is zero. |
| B | `DEMO-Q-TRAVEL` | 4 quarterly installments at ₹1,800 | **Unpaid** at policy level under the backend's status rules. The first installment is paid early and the other three are pending. |

`DEMO-M-LIFE` and `DEMO-Q-FAMILY` are available to both customers for a registration walkthrough. `DEMO-INACTIVE` stays out of both available-product lists. Search for an A-owned policy as B to verify that the API returns the same `404` as an unknown policy.

The seed includes two saved recommendation requests for A and one for B. Their model metadata and text explicitly identify them as seeded demo history. History and detail work with Bedrock unconfigured. Generating new recommendations requires the normal Bedrock settings and credentials. The seeded payment rows represent historical examples for the simulated payment workflow.

## Test penalty dates without recording payments

With the backend stopped, set `HEALTHDEKHO_PAYMENT_OVERRIDE_DATE` to a date in `YYYY-MM-DD` format, using today in `Asia/Kolkata` or a later date. Restart with the `dev` profile. For example, in PowerShell this selects a date 31 days from today in Kolkata.

```powershell
$kolkata = [TimeZoneInfo]::FindSystemTimeZoneById('India Standard Time')
$env:HEALTHDEKHO_PAYMENT_OVERRIDE_DATE = [TimeZoneInfo]::ConvertTime([DateTimeOffset]::UtcNow, $kolkata).AddDays(31).ToString('yyyy-MM-dd', [Globalization.CultureInfo]::InvariantCulture)
mvn.cmd spring-boot:run
```

Confirm the startup warning names the configured date and says payment submissions are disabled. Open an owned policy in **Payments** and check the installment due and grace dates against the simulated date. For an unpaid balance with no previous late payment, `applicablePenalty` is zero on the grace-end date and becomes applicable the day after. A valid payment submission returns `503` while the override is active. Verify that payment history and stored principal remain unchanged. The override affects payment status and penalty reads. Historical payment dates, policy registration, and the system clock retain their normal behavior.

To return to real time, stop the backend, run `Remove-Item Env:HEALTHDEKHO_PAYMENT_OVERRIDE_DATE` in the launching shell, and restart. If `prod` is active, the override is ignored even when `dev` is also active.

## Reruns

The seed checks fixed IDs and identifiers for both demo customers and the monthly health product. If all three markers are present, it skips all writes and keeps any policies, payments, and recommendations added after the initial load. The markers indicate the initial seed was applied. They do not repair partial manual deletions.
