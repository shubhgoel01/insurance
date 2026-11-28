import { useEffect, useState } from 'react'
import { api } from '../api/client.js'
import { isText } from '../api/responseValidation.js'
import { AuthContext } from './context.js'
import { readToken, sessionChangeEvent, writeToken } from './session.js'

export default function AuthProvider({ children }) {
  const [accessToken, setAccessToken] = useState(readToken)

  useEffect(() => {
    function syncToken() {
      setAccessToken(readToken())
    }
    window.addEventListener(sessionChangeEvent, syncToken)
    return () => window.removeEventListener(sessionChangeEvent, syncToken)
  }, [])

  async function signIn(credentials, signal) {
    const { status, data } = await api.post('/api/auth/login', credentials, { skipAuth: true, signal })
    if (signal?.aborted) return
    if (status !== 200 || !isText(data?.accessToken)) {
      throw new Error('The sign-in response did not include an access token.')
    }
    writeToken(data.accessToken)
  }

  function signOut() {
    writeToken(null)
  }

  return (
    <AuthContext.Provider value={{ accessToken, signIn, signOut }}>
      {children}
    </AuthContext.Provider>
  )
}
