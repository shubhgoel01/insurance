import axios from 'axios'
import { readToken, writeToken } from '../auth/session.js'

export const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL?.trim() || 'http://localhost:8080',
})

api.interceptors.request.use((config) => {
  const token = config.skipAuth ? null : readToken()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

api.interceptors.response.use(undefined, (error) => {
  const token = readToken()
  // Ignore stale failures after logout or a new login.
  if (error.response?.status === 401 && token && !error.config?.skipAuth
    && error.config?.headers?.get('Authorization') === `Bearer ${token}`) {
    writeToken(null)
  }
  return Promise.reject(error)
})

export function login(credentials) {
  return api.post('/api/auth/login', credentials, { skipAuth: true })
}

export function registerCustomer(details) {
  return api.post('/api/auth/register', details, { skipAuth: true })
}
