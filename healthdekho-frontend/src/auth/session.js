const tokenKey = 'healthdekho.accessToken'
export const sessionChangeEvent = 'healthdekho:session-change'

export function readToken() {
  return sessionStorage.getItem(tokenKey)
}

export function writeToken(token) {
  if (token) {
    sessionStorage.setItem(tokenKey, token)
  } else {
    sessionStorage.removeItem(tokenKey)
  }
  window.dispatchEvent(new Event(sessionChangeEvent))
}
