import { useEffect, useState } from 'react'
import { login } from '../api/client.js'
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

  async function signIn(credentials) {
    const { data } = await login(credentials)
    if (typeof data?.accessToken !== 'string' || !data.accessToken.trim()) {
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
