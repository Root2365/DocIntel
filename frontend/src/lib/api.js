import axios from 'axios'

const configuredApiUrl = import.meta.env.VITE_API_URL ?? '/api'
const normalizedApiUrl = configuredApiUrl.replace(/\/+$/, '')
const apiBaseUrl = normalizedApiUrl.endsWith('/api')
  ? normalizedApiUrl
  : `${normalizedApiUrl}/api`

const api = axios.create({
  baseURL: apiBaseUrl,
})

api.interceptors.request.use((config) => {
  const token = localStorage.getItem('docintel-token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status === 401) {
      localStorage.removeItem('docintel-token')
      window.location.href = '/login'
    }
    return Promise.reject(error)
  }
)

export default api
