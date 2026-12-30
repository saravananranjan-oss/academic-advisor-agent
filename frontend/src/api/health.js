import client from './client.js';

/** True when the backend answers /api/health within a few seconds. */
export async function isServerUp() {
  try {
    const { data } = await client.get('/api/health', { timeout: 8000 });
    return data?.status === 'UP';
  } catch {
    return false;
  }
}
