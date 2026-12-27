import client from './client.js';

export async function sendMessage(message) {
  const { data } = await client.post('/api/chat', { message });
  return data; // { answer, steps, model, toolCalls, problemsFound, planVerified, tokensUsed, elapsedMs }
}

export async function getHistory() {
  const { data } = await client.get('/api/chat/history');
  return data;
}

export async function clearHistory() {
  await client.delete('/api/chat/history');
}
