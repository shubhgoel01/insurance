import { useEffect, useRef, useState } from 'react'
import { api } from '../api/client.js'
import { formatTerm } from '../utils/insuranceDisplay.js'
import RecommendationForm from './RecommendationForm.jsx'
import RecommendationResults from './RecommendationResults.jsx'
import './RecommendationsPage.css'

const recommendationEndpoint = '/api/recommendations'
const loading = { status: 'loading' }
const dateTime = new Intl.DateTimeFormat('en-IN', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Asia/Kolkata',
})

function useRecommendationRead(endpoint) {
  const [result, setResult] = useState(loading)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()

    api.get(endpoint, { signal: controller.signal })
      .then(({ data }) => {
        if (!controller.signal.aborted) setResult({ status: 'ready', data })
      })
      .catch(error => {
        if (!controller.signal.aborted) setResult({ status: 'error', httpStatus: error.response?.status })
      })

    return () => controller.abort()
  }, [endpoint, attempt])

  function reload() {
    setResult(loading)
    setAttempt(previous => previous + 1)
  }

  return { ...result, reload }
}

function generationError(error) {
  const { status, data } = error.response ?? {}
  if (status === 400) {
    return {
      status: 'error',
      message: data?.detail || 'Check your recommendation inputs and try again.',
      errors: data?.errors,
    }
  }

  const message = {
    502: 'The recommendation provider could not return usable results. Please try again.',
    503: 'The recommendation service is currently unavailable. Please try again later.',
  }[status] || 'Could not generate recommendations. Please try again.'
  return { status: 'error', message }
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
        <h2 id="history-title">Recommendation history</h2>
        {history.status === 'loading' && <p className="recommendation-hint" role="status">Loading history…</p>}
        {history.status === 'error' && (
          <LoadError onRetry={history.reload}>Could not load recommendation history.</LoadError>
        )}
        {history.status === 'ready' && (history.data.length ? (
          <ul className="recommendation-history">
            {history.data.map(({ requestId, requestedAt, calculatedAge }) => (
              <li key={requestId}>
                <div>
                  <RequestedAt value={requestedAt} />
                  <p className="recommendation-hint">Calculated age: {calculatedAge}</p>
                </div>
                <button
                  type="button"
                  className="secondary-button"
                  aria-label={`Open request from ${dateTime.format(new Date(requestedAt))}`}
                  aria-expanded={selectedId === requestId}
                  onClick={() => onOpen(requestId)}
                >
                  Open
                </button>
              </li>
            ))}
          </ul>
        ) : <p className="recommendation-hint">You have no saved recommendations yet.</p>)}
      </div>
    </section>
  )
}

function SavedRecommendation({ requestId, onClose }) {
  const detail = useRecommendationRead(`${recommendationEndpoint}/${encodeURIComponent(requestId)}`)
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
    <section className="recommendation-card" aria-labelledby="saved-recommendation-title">
      <div className="recommendation-card-body">
        <div className="recommendation-card-heading">
          <h2 id="saved-recommendation-title" ref={heading} tabIndex={-1}>Saved recommendation</h2>
          <button type="button" className="secondary-button" onClick={onClose}>Close</button>
        </div>
        {detail.status === 'loading' && <p className="recommendation-hint" role="status">Loading saved recommendation…</p>}
        {detail.status === 'error' && (detail.httpStatus === 404
          ? <LoadError>This saved recommendation is unavailable.</LoadError>
          : <LoadError onRetry={detail.reload}>Could not load this saved recommendation.</LoadError>)}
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
  const history = useRecommendationRead(recommendationEndpoint)
  const [result, setResult] = useState({ status: 'idle' })
  const [selectedId, setSelectedId] = useState(null)
  const pending = useRef(null)

  useEffect(() => () => pending.current?.abort(), [])

  async function generate(inputs) {
    if (pending.current) return
    const controller = new AbortController()
    pending.current = controller
    setResult(loading)

    try {
      const { data } = await api.post(recommendationEndpoint, inputs, { signal: controller.signal })
      if (controller.signal.aborted) return
      setResult({ status: 'ready', data })
      history.reload()
    } catch (error) {
      if (!controller.signal.aborted) setResult(generationError(error))
    } finally {
      pending.current = null
    }
  }

  return (
    <div className="recommendations-page">
      <h1>Recommendations</h1>
      <div className="recommendation-workspace">
        <RecommendationForm result={result} onGenerate={generate} />
        <RecommendationHistory history={history} selectedId={selectedId} onOpen={setSelectedId} />
      </div>
      {selectedId && (
        <SavedRecommendation key={selectedId} requestId={selectedId} onClose={() => setSelectedId(null)} />
      )}
      {result.status === 'ready' && (
        <section className="recommendation-card" aria-labelledby="new-recommendations-title">
          <div className="recommendation-card-body">
            <h2 id="new-recommendations-title">Your recommendations</h2>
            <p className="recommendation-hint" role="status">Calculated age: {result.data.calculatedAge}</p>
          </div>
          <RecommendationResults labelledBy="new-recommendations-title" recommendations={result.data.recommendations} />
        </section>
      )}
    </div>
  )
}
