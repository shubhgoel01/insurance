import { useEffect, useState } from 'react'
import { api } from '../api/client.js'

export function useCustomerProfile() {
  const [result, setResult] = useState({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    api.get('/api/customers/me', { signal: controller.signal })
      .then(({ data }) => {
        if (!controller.signal.aborted) setResult({ status: 'ready', data })
      })
      .catch(() => {
        if (!controller.signal.aborted) setResult({ status: 'error' })
      })
    return () => controller.abort()
  }, [attempt])

  function retry() {
    setResult({ status: 'loading' })
    setAttempt(value => value + 1)
  }

  return { ...result, retry }
}
