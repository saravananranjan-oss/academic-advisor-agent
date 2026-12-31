import { useEffect, useState } from 'react';
import { isServerUp } from '../api/health.js';

/**
 * The free Render backend sleeps when nobody uses it and takes 2-4 minutes to wake up.
 * Shows a "server is starting" message with a timer until /api/health answers.
 */
export default function ServerStatus() {
  const [state, setState] = useState('checking'); // checking | starting | ready
  const [seconds, setSeconds] = useState(0);

  useEffect(() => {
    let stopped = false;
    const started = Date.now();
    const tick = setInterval(() => setSeconds(Math.round((Date.now() - started) / 1000)), 1000);
    // Only call it "starting" if the first check is slow, so a server that is already up shows nothing
    const slow = setTimeout(() => !stopped && setState((s) => (s === 'checking' ? 'starting' : s)), 2500);
    const poll = async () => {
      while (!stopped) {
        if (await isServerUp()) {
          if (!stopped) setState((s) => (s === 'checking' ? 'up' : 'ready'));
          return;
        }
        if (!stopped) setState('starting');
        await new Promise((r) => setTimeout(r, 4000));
      }
    };
    poll();
    return () => {
      stopped = true;
      clearInterval(tick);
      clearTimeout(slow);
    };
  }, []);

  if (state === 'checking' || state === 'up') return null;
  if (state === 'ready') {
    return <p className="server ready" role="status">Server is ready. You can sign in now.</p>;
  }
  const m = Math.floor(seconds / 60);
  const s = String(seconds % 60).padStart(2, '0');
  return (
    <div className="server starting" role="status" aria-live="polite">
      <span className="spinner" aria-hidden="true" />
      <div>
        <b>The server is starting.</b> The free hosting puts it to sleep when nobody uses it, and waking it
        up takes 2 to 4 minutes. This page checks every few seconds and tells you when it is ready.
        <span className="mute"> Waiting {m}:{s}</span>
      </div>
    </div>
  );
}
