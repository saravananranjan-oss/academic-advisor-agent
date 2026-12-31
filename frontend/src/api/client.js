import axios from 'axios';

// Empty base URL = same origin (Vite forwards /api to the backend in development).
const client = axios.create({
  // On Vercel, VITE_API_BASE_URL is the Render backend address, e.g. https://xxx.onrender.com
  baseURL: (import.meta.env.VITE_API_BASE_URL || '').replace(/\/+$/, ''),
  timeout: 240000, // Groq may ask us to wait (free tier: tokens per minute), and Render may be waking up
});

let onUnauthorized = () => {};
export function setUnauthorizedHandler(fn) {
  onUnauthorized = fn;
}

client.interceptors.request.use((config) => {
  const token = sessionStorage.getItem('token');
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});

client.interceptors.response.use(
  (res) => res,
  (err) => {
    if (err.response?.status === 401 && !err.config.url.endsWith('/api/auth/login')) onUnauthorized();
    return Promise.reject(err);
  },
);

export function errorMessage(err) {
  return err.response?.data?.error || (err.code === 'ECONNABORTED' ? 'The agent took too long. Please try again.' : err.message);
}

export default client;
