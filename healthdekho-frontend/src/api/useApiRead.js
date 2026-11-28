import { useEffect, useRef, useState } from 'react'
import { api } from './client.js'
import { resolveRead } from './requestFeedback.js'

const loading = { status: 'loading' }

export function useApiRead(read, key, fallback) {
  const [version, setVersion] = useState(0)
  const [settled, setSettled] = useState(null)
  const active = useRef(null)

  useEffect(() => {
    const controller = new AbortController()
    active.current = controller
    resolveRead(() => read(api, key, controller.signal), controller.signal, fallback).then(result => {
      if (result && !controller.signal.aborted) setSettled({ key, version, result })
    })
    return () => controller.abort()
  }, [read, key, fallback, version])

  function retry() {
    active.current?.abort()
    setVersion(previous => previous + 1)
  }

  const result = settled && settled.key === key && settled.version === version ? settled.result : loading
  return { ...result, retry }
}
