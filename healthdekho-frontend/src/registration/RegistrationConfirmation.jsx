import { useEffect, useRef } from 'react'
import { Link } from 'react-router'
import { useApiRead } from '../api/useApiRead.js'
import DataTable from '../components/DataTable.jsx'
import DetailList from '../components/DetailList.jsx'
import Feedback from '../components/Feedback.jsx'
import Icon from '../components/Icon.jsx'
import PageHeader from '../components/PageHeader.jsx'
import SkippedRecordsNotice from '../components/SkippedRecordsNotice.jsx'
import { formatDate, formatLabel, formatMoney } from '../utils/insuranceDisplay.js'
import { readRegisteredSchedule } from './registrationApi.js'

const scheduleColumns = [
  { field: 'installmentNumber', label: 'Installment' },
  { field: 'dueDate', label: 'Due date', format: formatDate },
  { field: 'gracePeriodEndDate', label: 'Grace period ends', format: formatDate },
  { field: 'scheduledPremiumAmount', label: 'Scheduled premium', format: formatMoney, number: true },
  { field: 'paymentStatus', label: 'Status', format: formatLabel },
]

function RegisteredSchedule({ policyNumber }) {
  const schedule = useApiRead(readRegisteredSchedule, policyNumber, 'Could not load installments for the registered policy.')

  return (
    <section className="registration-card" aria-labelledby="registered-schedule-title">
      <header className="registration-card-body registration-section-title">
        <span className="registration-icon"><Icon name="history" /></span>
        <h2 id="registered-schedule-title">Installment schedule</h2>
      </header>
      {schedule.status === 'ready' && schedule.data.items.length > 0 ? (
        <>
          {schedule.data.skipped > 0 && (
            <div className="registration-card-body registration-schedule-feedback">
              <SkippedRecordsNotice count={schedule.data.skipped} />
            </div>
          )}
          <DataTable labelledBy="registered-schedule-title" columns={scheduleColumns}
            rows={schedule.data.items} rowId="installmentNumber" />
        </>
      ) : (
        <div className="registration-card-body registration-schedule-feedback">
          {schedule.status === 'loading' && <Feedback>Loading your installment schedule…</Feedback>}
          {schedule.status === 'error' && (
            <>
              <Feedback tone="error">{schedule.message}</Feedback>
              <button type="button" className="secondary-button" onClick={schedule.retry}>Retry schedule</button>
            </>
          )}
          {schedule.status === 'ready' && <Feedback>No installments were returned for this policy.</Feedback>}
        </div>
      )}
    </section>
  )
}

export default function RegistrationConfirmation({ policy }) {
  const confirmation = useRef(null)
  useEffect(() => { confirmation.current?.focus() }, [])
  const payments = new URLSearchParams({ policyNumber: policy.policyNumber })
  const fields = [
    ['Policy name', policy.policyName],
    ['Start date', policy.startDate, formatDate],
    ['Maturity date', policy.maturityDate, formatDate],
    ['Premium frequency', policy.premiumFrequency, formatLabel],
    ['Premium per installment', policy.premiumAmount, formatMoney],
    ['Total premium payable', policy.totalPremiumPayable, formatMoney],
    ['Installment count', policy.installmentCount],
  ].map(([label, value, format]) => [label, format ? format(value) : value])

  return (
    <>
      <section className="registration-card registration-confirmation" aria-labelledby="registration-confirmation-title"
        ref={confirmation} tabIndex={-1}>
        <div className="registration-card-body">
          <div className="registration-confirmed-heading">
            <span className="registration-icon"><Icon name="check-circle" /></span>
            <PageHeader id="registration-confirmation-title" title="Policy registered" description={policy.message} />
          </div>
          <div className="registration-policy-number">
            <span>Policy number</span>
            <strong>{policy.policyNumber}</strong>
          </div>
          <DetailList fields={fields} />
          <div className="registration-actions">
            <Link className="secondary-button" to="/dashboard">Back to dashboard</Link>
            <Link className="primary-button" to={`/payments?${payments}`}>Go to payments</Link>
          </div>
        </div>
      </section>
      <RegisteredSchedule key={policy.policyNumber} policyNumber={policy.policyNumber} />
    </>
  )
}
