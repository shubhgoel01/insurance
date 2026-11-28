import { useEffect, useRef, useState } from 'react'
import { api } from '../api/client.js'
import { isRequestTimeout } from '../api/requestFeedback.js'
import { InvalidResponseError } from '../api/responseValidation.js'
import { useApiRead } from '../api/useApiRead.js'
import Icon from '../components/Icon.jsx'
import PageHeader from '../components/PageHeader.jsx'
import SkippedRecordsNotice from '../components/SkippedRecordsNotice.jsx'
import { useCustomerProfile } from '../profile/useCustomerProfile.js'
import { formatTerm } from '../utils/insuranceDisplay.js'
import RecommendationForm from './RecommendationForm.jsx'
import RecommendationResults from './RecommendationResults.jsx'
import { readRecommendations, recommendationGenerationError, requestRecommendations } from './recommendationApi.js'
import './RecommendationsPage.css'

const loading = { status: 'loading' }
const dateTime = new Intl.DateTimeFormat('en-IN', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Asia/Kolkata',
})

function useRecommendationRead(requestId) {
  return useApiRead(readRecommendations, requestId, requestId
    ? 'Could not load this recommendation.' : 'Could not load recommendation history.')
}

function RequestedAt({ value }) {
  return <time dateTime={value}>{dateTime.format(new Date(value))}</time>
}

function LoadError({ children, onRetry }) {
  return (
    <div className="recommendation-load-error">
      <p role="alert">{children}</p>
      {onRetry && <button type="button" className="secondary-button" onClick={onRetry}>Try again</button>}
    </div>
  )
}

function RecommendationHistory({ history, selectedId, onOpen }) {
  return (
    <section className="recommendation-card" aria-labelledby="history-title">
      <div className="recommendation-card-body">
        <header className="recommendation-panel-header">
          <span className="recommendation-panel-icon"><Icon name="history" /></span>
          <div>
            <h2 id="history-title" tabIndex={-1}>Recommendation history</h2>
            <p className="recommendation-hint">Open a saved request to see the plans and reasons.</p>
          </div>
        </header>
        {history.status === 'loading' && <p className="recommendation-hint" role="status">Loading history…</p>}
        {history.status === 'error' && (
          <LoadError onRetry={history.retry}>{history.message}</LoadError>
        )}
        <SkippedRecordsNotice count={history.data?.skipped} />
        {history.status === 'ready' && (history.data.items.length ? (
          <ul className="recommendation-history">
            {history.data.items.map(({ requestId, requestedAt, calculatedAge }) => (
              <li key={requestId} className={selectedId === requestId ? 'recommendation-history-selected' : undefined}>
                <div>
                  <RequestedAt value={requestedAt} />
                  <p className="recommendation-hint">Calculated age: {calculatedAge}</p>
                </div>
                <button
                  type="button"
                  className="secondary-button"
                  aria-label={`Open request from ${dateTime.format(new Date(requestedAt))}`}
                  aria-expanded={selectedId === requestId}
                  onClick={event => onOpen(requestId, event.currentTarget)}
                >
                  View details
                </button>
              </li>
            ))}
          </ul>
        ) : <p className="recommendation-hint" role="status">You have no saved recommendations yet.</p>)}
      </div>
    </section>
  )
}

function SavedRecommendation({ requestId, onClose }) {
  const detail = useRecommendationRead(requestId)
  const heading = useRef(null)

  useEffect(() => { heading.current?.focus() }, [])

  const info = detail.data
  const fields = info ? [
    ['Requested at', <RequestedAt value={info.requestedAt} />],
    ['Calculated age', info.calculatedAge],
    ['Insurance goals and preferences', info.insuranceGoals || 'Not specified'],
    ['Preferred policy term', info.preferredTermMonths == null ? 'Not specified' : formatTerm(info.preferredTermMonths)],
    ['Preferred insurance type', info.preferredInsuranceType || 'Not specified'],
    ...[
      ['Model name', info.modelName],
      ['Model version', info.modelVersion],
      ['Prompt version', info.promptVersion],
    ].filter(([, value]) => Boolean(value)),
  ] : []

  return (
    <section className="recommendation-card recommendation-result-card" aria-labelledby="saved-recommendation-title">
      <div className="recommendation-card-body">
        <div className="recommendation-card-heading">
          <div className="recommendation-panel-heading">
            <span className="recommendation-panel-icon"><Icon name="history" /></span>
            <h2 id="saved-recommendation-title" ref={heading} tabIndex={-1}>Saved recommendation</h2>
          </div>
          <button type="button" className="secondary-button" onClick={onClose}>Close</button>
        </div>
        {detail.status === 'loading' && <p className="recommendation-hint" role="status">Loading saved recommendation…</p>}
        {detail.status === 'error' && (detail.httpStatus === 404
          ? <LoadError onRetry={detail.retry}>This saved recommendation is unavailable.</LoadError>
          : <LoadError onRetry={detail.retry}>{detail.message}</LoadError>)}
        <SkippedRecordsNotice count={info?.skipped} />
        {info && (
          <dl className="recommendation-details">
            {fields.map(([label, value]) => (
              <div key={label}><dt>{label}</dt><dd>{value}</dd></div>
            ))}
          </dl>
        )}
      </div>
      {info && <RecommendationResults labelledBy="saved-recommendation-title" recommendations={info.recommendations} />}
    </section>
  )
}

export default function RecommendationsPage() {
  const profile = useCustomerProfile()
  const history = useRecommendationRead()
  const [result, setResult] = useState({ status: 'idle' })
  const [selectedId, setSelectedId] = useState(null)
  const pending = useRef(null)
  const historyTrigger = useRef(null)
  const resultsHeading = useRef(null)

  useEffect(() => () => pending.current?.abort(), [])
  useEffect(() => {
    if (result.status === 'ready' && document.activeElement === document.body) resultsHeading.current?.focus()
  }, [result.status])

  async function generate(inputs) {
    if (pending.current) return
    const controller = new AbortController()
    pending.current = controller
    setResult(loading)

    try {
      const data = await requestRecommendations(api, inputs, controller.signal)
      if (controller.signal.aborted) return
      setResult({ status: 'ready', data })
      history.retry()
    } catch (error) {
      if (!controller.signal.aborted) {
        setResult(recommendationGenerationError(error))
        if (isRequestTimeout(error) || error instanceof InvalidResponseError) history.retry()
      }
    } finally {
      pending.current = null
    }
  }

  function openSavedRecommendation(requestId, trigger) {
    historyTrigger.current = trigger
    setSelectedId(requestId)
  }

  function closeSavedRecommendation() {
    setSelectedId(null)
    if (historyTrigger.current?.isConnected) historyTrigger.current.focus()
    else document.getElementById('history-title')?.focus()
  }

  return (
    <div className="recommendations-page">
      <div className="recommendation-banner">
        <PageHeader
          title="AI Insurance Recommendations"
          description="Find available insurance plans based on your preferences and see why each plan was recommended."
        />
        <span className="recommendation-banner-icon"><Icon name="recommendations" /></span>
      </div>
      <div className="recommendation-workspace">
        <RecommendationForm profile={profile} result={result} onGenerate={generate} />
        <RecommendationHistory history={history} selectedId={selectedId} onOpen={openSavedRecommendation} />
      </div>
      {result.status === 'ready' && (
        <section className="recommendation-card recommendation-result-card" aria-labelledby="new-recommendations-title">
          <header className="recommendation-card-body recommendation-result-heading">
            <div className="recommendation-panel-heading">
              <span className="recommendation-panel-icon"><Icon name="recommendations" /></span>
              <h2 id="new-recommendations-title" ref={resultsHeading} tabIndex={-1}>Your recommendations</h2>
            </div>
            <p className="recommendation-age" role="status">Calculated age: {result.data.calculatedAge}</p>
          </header>
          {result.data.skipped > 0 && (
            <div className="recommendation-card-body"><SkippedRecordsNotice count={result.data.skipped} /></div>
          )}
          <RecommendationResults labelledBy="new-recommendations-title" recommendations={result.data.recommendations} />
        </section>
      )}
      {selectedId && (
        <SavedRecommendation key={selectedId} requestId={selectedId} onClose={closeSavedRecommendation} />
      )}
    </div>
  )
}
