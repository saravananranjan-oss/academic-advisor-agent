import { useState } from 'react';

function Thinking({ text }) {
  const [open, setOpen] = useState(false);
  const short = text.length > 220 && !open ? text.slice(0, 220) + '…' : text;
  return (
    <li className="step thinking">
      <span className="tag">Reason</span>
      <p>
        {short}{' '}
        {text.length > 220 && (
          <button className="link" onClick={() => setOpen(!open)}>{open ? 'less' : 'more'}</button>
        )}
      </p>
    </li>
  );
}

function ToolCall({ step, selected, onSelect }) {
  const problems = step.problems || [];
  const isClashCheck = step.tool === 'CheckTimetableClashTool';
  const args = step.input && Object.keys(step.input).length ? JSON.stringify(step.input) : '(no arguments)';
  return (
    <li className={`step tool ${problems.length ? 'has-problem' : ''}`}>
      <span className="tag">Tool call</span>
      <div>
        <p className="tool-name">
          <code>{step.tool}</code> <span className="mute args">{args}</span>
        </p>
        {problems.map((p) => (
          <p key={p} className="problem">Problem found: {p.replace(/^[^:]+: /, '')}</p>
        ))}
        {!problems.length && isClashCheck && <p className="fine">No clashes</p>}
        <div className="step-actions">
          {isClashCheck && (
            <button className={`chip small ${selected ? 'on' : ''}`} onClick={onSelect} aria-pressed={selected}>
              Show this timetable
            </button>
          )}
          <details>
            <summary>Tool result (from MySQL)</summary>
            <pre>{JSON.stringify(step.output, null, 2)}</pre>
          </details>
        </div>
      </div>
    </li>
  );
}

function SelfCheck({ step }) {
  const failed = (step.problems || []).length > 0;
  return (
    <li className={`step check ${failed ? 'has-problem' : 'passed'}`}>
      <span className="tag">{failed ? 'Self-check failed' : 'Self-check'}</span>
      <div>
        <p>{step.text}</p>
        {(step.problems || []).map((p) => <p key={p} className="problem">{p}</p>)}
      </div>
    </li>
  );
}

/** The agent's steps, in order: reasoning, tool calls with their results, and the backend self-check. */
export default function AgentTrace({ result, selectedStep, onSelectStep }) {
  if (!result) {
    return <p className="mute empty">Ask the agent something. Each reasoning step, tool call and fix will appear here.</p>;
  }
  const fixed = result.planVerified && result.problemsFound > 0;
  return (
    <>
      <dl className="counters">
        <div><dt>Tool calls</dt><dd>{result.toolCalls}</dd></div>
        <div><dt>Problems found</dt><dd className={result.problemsFound ? 'bad' : ''}>{result.problemsFound}</dd></div>
        <div><dt>Final plan</dt><dd className={result.planVerified ? 'ok' : ''}>{result.planVerified ? (fixed ? 'Fixed and verified' : 'Verified') : '—'}</dd></div>
        <div><dt>Time</dt><dd>{(result.elapsedMs / 1000).toFixed(1)} s</dd></div>
      </dl>
      <p className="note">Model: {result.model} (Groq) · {result.tokensUsed.toLocaleString()} tokens</p>
      <ol className="steps">
        {result.steps.map((s, i) =>
          s.type === 'thinking' ? (
            <Thinking key={i} text={s.text} />
          ) : s.type === 'self_check' ? (
            <SelfCheck key={i} step={s} />
          ) : (
            <ToolCall key={i} step={s} selected={selectedStep === i} onSelect={() => onSelectStep(i)} />
          ),
        )}
      </ol>
    </>
  );
}
