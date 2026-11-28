import DetailList from '../components/DetailList.jsx'
import Icon from '../components/Icon.jsx'
import StatusBadge from '../components/StatusBadge.jsx'
import { formatDate, formatLabel, formatMoney, formatTerm } from '../utils/insuranceDisplay.js'
import { startDateIssue } from './registrationApi.js'
import { ageOnStartDate, catalogCommitment } from './registrationPreview.js'

function CustomerDetails({ customer }) {
  return (
    <section className="registration-facts" aria-labelledby="customer-information-title">
      <h3 id="customer-information-title">Customer information</h3>
      <DetailList fields={[
        ['Customer name', customer.fullName],
        ['Date of birth', formatDate(customer.dateOfBirth)],
        ['Email', customer.email],
        ['Phone', customer.phone || 'Unavailable'],
      ]} />
    </section>
  )
}

function ProductDetails({ product, startDate }) {
  return (
    <section className="registration-facts" aria-labelledby="selected-product-title">
      <h3 id="selected-product-title">Selected product</h3>
      <DetailList fields={[
        ['Policy name', product.policyName],
        ['Product code', product.productCode],
        ['Policy type', formatLabel(product.policyType)],
        ...(startDate
          ? [['Start date', formatDate(startDate)]]
          : [
              ['Sum insured', formatMoney(product.sumInsured)],
              ['Premium per installment', formatMoney(product.premiumAmount)],
            ]),
      ]} />
    </section>
  )
}

function EligibilityChecks({ product, customer, startDate, summary = false }) {
  const age = startDateIssue(startDate) ? null : ageOnStartDate(customer.dateOfBirth, startDate)

  return (
    <section className="registration-checks" aria-labelledby="registration-checks-title">
      <header className="registration-panel-heading">
        <h3 id="registration-checks-title">{summary ? 'Eligibility summary' : 'Eligibility & Policy Checks'}</h3>
        <StatusBadge tone="warning">Server verification pending</StatusBadge>
      </header>
      {product ? (
        <div className={summary ? 'registration-check-grid registration-check-grid--summary' : 'registration-check-grid'}>
          <div className="registration-check">
            <span className="registration-check-icon registration-check-icon--listed"><Icon name="check-circle" /></span>
            <div>
              <h4>Catalog availability</h4>
              <strong>Listed as available</strong>
              <p>The catalog excludes products you’ve already registered.</p>
            </div>
          </div>
          <div className="registration-check">
            <span className="registration-check-icon"><Icon name="user" /></span>
            <div>
              <h4>Age on the start date</h4>
              <strong>{age == null ? 'Unavailable' : `${age} ${age === 1 ? 'year' : 'years'}`}</strong>
              <p>Entry-age limits aren’t in the catalog. HealthDekho verifies eligibility at registration.</p>
            </div>
          </div>
          {!summary && (
            <div className="registration-check">
              <span className="registration-check-icon"><Icon name="history" /></span>
              <div>
                <h4>Policy term and frequency</h4>
                <strong>{formatTerm(product.termMonths)} · {formatLabel(product.premiumFrequency)}</strong>
              </div>
            </div>
          )}
        </div>
      ) : <p className="registration-panel-note">Choose an available product to see the policy checks.</p>}
    </section>
  )
}

function InstallmentCadence({ installmentCount, monthsBetween }) {
  const installments = installmentCount <= 4
    ? Array.from({ length: installmentCount }, (_, index) => index + 1)
    : [1, 2, 'remaining', installmentCount]

  return (
    <div className="registration-cadence">
      <header className="registration-panel-heading">
        <h4>Expected installment sequence</h4>
        <span>{installmentCount === 1 ? 'Single installment' : `Every ${formatTerm(monthsBetween)}`}</span>
      </header>
      <ol className="registration-cadence-list" role="list"
        style={{ '--registration-cadence-columns': installments.length }}>
        {installments.map(installment => (
          <li key={installment} className={installment === 'remaining' ? 'registration-cadence-remaining' : undefined}>
            <span className="registration-cadence-marker" aria-hidden="true">{installment === 'remaining' ? '…' : installment}</span>
            <span>{installment === 'remaining' ? `${installmentCount - 3} more installments` : `Installment ${installment}`}</span>
          </li>
        ))}
      </ol>
    </div>
  )
}

function PremiumCommitment({ product, showCadence = false }) {
  const { installmentCount, monthsBetween, indicativeTotal } = catalogCommitment(product)

  return (
    <section className="registration-commitment" aria-labelledby="registration-commitment-title">
      <header className="registration-panel-heading">
        <h3 id="registration-commitment-title">Premium commitment</h3>
        {showCadence && <span>{product.policyName}</span>}
      </header>
      <dl className="registration-premium-values">
        <div>
          <dt>Premium per installment</dt>
          <dd>{formatMoney(product.premiumAmount)}</dd>
        </div>
        <div>
          <dt>Indicative total premium</dt>
          <dd>{indicativeTotal == null ? 'Unavailable' : formatMoney(indicativeTotal)}</dd>
        </div>
      </dl>
      <DetailList fields={[
        ['Policy duration', formatTerm(product.termMonths)],
        ['Premium frequency', formatLabel(product.premiumFrequency)],
        ['Expected installments', installmentCount ?? 'Unavailable'],
        ['Sum insured', formatMoney(product.sumInsured)],
      ]} />
      {showCadence && installmentCount != null && <InstallmentCadence installmentCount={installmentCount} monthsBetween={monthsBetween} />}
      <p className="registration-panel-note">
        <Icon name="history" />
        <span>
          {indicativeTotal == null ? '' : 'The total is an estimate based on catalog pricing. '}
          HealthDekho confirms the final premium and creates the actual schedule after successful registration.
        </span>
      </p>
    </section>
  )
}

export default function RegistrationStep({ step, product, customer, startDate, inputs }) {
  if (step === 0) {
    return (
      <div className="registration-step-content">
        <div className="registration-details-grid">
          <div className="registration-step-content">
            {inputs}
            {product && <ProductDetails product={product} />}
          </div>
          <CustomerDetails customer={customer} />
        </div>
        <EligibilityChecks product={product} customer={customer} startDate={startDate} />
      </div>
    )
  }
  if (!product) return null
  if (step === 1) return <PremiumCommitment product={product} showCadence />

  return (
    <div className="registration-step-content">
      <div className="registration-details-grid">
        <ProductDetails product={product} startDate={startDate} />
        <CustomerDetails customer={customer} />
      </div>
      <EligibilityChecks product={product} customer={customer} startDate={startDate} summary />
      <PremiumCommitment product={product} />
    </div>
  )
}
