import { useEffect, useMemo, useRef, useState } from 'react';
import { useAuth } from '../../auth/AuthContext.jsx';
import { clearHistory, getHistory, sendMessage } from '../../api/chat.js';
import { errorMessage } from '../../api/client.js';
import AgentTrace from '../../components/AgentTrace.jsx';
import Markdown from '../../components/Markdown.jsx';
import TimetableGrid from '../../components/TimetableGrid.jsx';

const SUGGESTIONS = [
  'Plan my subjects for next semester. I want Machine Learning, Web Technologies and Cloud Computing as electives.',
  'I cannot come for classes after 1 PM. Please change my plan.',
  'Remove Theory of Computation from my plan.',
  'Can I take Machine Learning next semester?',
  'Show me the grades of student 22CS114.',
];

export default function ChatPage() {
  const { user, logout } = useAuth();
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState('');
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);
  const [selectedStep, setSelectedStep] = useState(null);
  const listRef = useRef(null);

  useEffect(() => {
    getHistory()
      .then((h) => setMessages(h.map((m) => ({ role: m.role, text: m.content }))))
      .catch(() => {});
  }, []);

  useEffect(() => {
    listRef.current?.scrollTo({ top: listRef.current.scrollHeight, behavior: 'smooth' });
  }, [messages, busy]);

  const ask = async (text) => {
    const q = text.trim();
    if (!q || busy) return;
    setInput('');
    setMessages((m) => [...m, { role: 'user', text: q }]);
    setBusy(true);
    try {
      const res = await sendMessage(q);
      setResult(res);
      setSelectedStep(null);
      setMessages((m) => [...m, { role: 'assistant', text: res.answer }]);
    } catch (err) {
      setMessages((m) => [...m, { role: 'error', text: errorMessage(err) }]);
    } finally {
      setBusy(false);
    }
  };

  const clear = async () => {
    await clearHistory();
    setMessages([]);
    setResult(null);
  };

  // Timetable shown: the clash check the user picked in the trace, or else the last one
  const checks = useMemo(
    () => (result?.steps || []).map((s, i) => ({ s, i })).filter(({ s }) => s.tool === 'CheckTimetableClashTool'),
    [result],
  );
  const shown = checks.find((c) => c.i === selectedStep) || checks[checks.length - 1];
  const shownTitle = shown
    ? `Timetable check ${checks.indexOf(shown) + 1} of ${checks.length}${shown === checks[checks.length - 1] ? ' (final plan)' : ''}`
    : '';

  return (
    <>
      <header>
        <div className="wrap bar">
          <div>
            <h1>AI Academic Advisor Agent</h1>
            <p>Phase 1 · UC1 Subject suggestions · live LLM via Groq</p>
          </div>
          <div className="who">
            <span><b>{user.name}</b> · {user.studentId}</span>
            <button className="ghost" onClick={logout}>Sign out</button>
          </div>
        </div>
      </header>

      <main className="wrap grid">
        <section className="panel chat" aria-label="Chat with the advisor agent">
          <div className="ph">
            <h2>Chat</h2>
            <button className="link" onClick={clear} disabled={busy}>Clear chat</button>
          </div>
          <div className="msgs" ref={listRef} aria-live="polite">
            {!messages.length && (
              <p className="mute empty">
                Hi {user.name.split(' ')[0]}. I read your transcript, the course list and the timetable from the
                college database, then suggest next semester's subjects. Try the first suggestion below.
              </p>
            )}
            {messages.map((m, i) => (
              <div key={i} className={`m ${m.role}`}>
                {m.role === 'assistant' ? <Markdown text={m.text} /> : m.text}
              </div>
            ))}
            {busy && <div className="m assistant working">Agent is working: calling tools and checking the plan… (up to a minute if the free AI limit makes it wait)</div>}
          </div>
          <div className="chips">
            {SUGGESTIONS.map((s) => (
              <button key={s} className="chip" onClick={() => ask(s)} disabled={busy}>{s}</button>
            ))}
          </div>
          <form className="composer" onSubmit={(e) => { e.preventDefault(); ask(input); }}>
            <label className="sr" htmlFor="q">Your question</label>
            <input id="q" value={input} onChange={(e) => setInput(e.target.value)} placeholder="Ask about next semester's subjects…" maxLength={1000} disabled={busy} />
            <button className="primary" disabled={busy || !input.trim()}>Send</button>
          </form>
        </section>

        <section className="side">
          <div className="panel">
            <div className="ph"><h2>Agent trace</h2><span>what the agent did, step by step</span></div>
            <div className="trace">
              <AgentTrace result={result} selectedStep={shown?.i} onSelectStep={setSelectedStep} />
            </div>
          </div>
          {shown && (
            <div className="panel">
              <div className="ph"><h2>Timetable</h2><span>from CheckTimetableClashTool</span></div>
              <TimetableGrid report={shown.s.output} title={shownTitle} />
            </div>
          )}
        </section>
      </main>
    </>
  );
}
