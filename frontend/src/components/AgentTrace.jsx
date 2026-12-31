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
          <p key={p} className="problem">Problem found: {p.replace(/^Missing prerequisite: /, '')}</p>
        ))}
        {!problems.length && isClashCheck && <p className="fine">Plan check passed</p>}
        {isClashCheck && step.output?.askedForButNotInPlan?.length > 0 && (
          <p className="note">Asked for but not in this plan: {step.output.askedForButNotInPlan.join(', ')}</p>
        )}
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
  const warned = !failed && (step.warnings || []).length > 0;
  return (
    <li className={`step check ${failed ? 'has-problem' : warned ? 'warned' : 'passed'}`}>
      <span className="tag">{failed ? 'Self-check failed' : warned ? 'Self-check: warning' : 'Self-check'}</span>
      <div>
        <p>{step.text}</p>
        {(step.problems || []).map((p) => <p key={p} className="problem">{p}</p>)}
        {(step.warnings || []).map((w) => <p key={w} className="warning">Warning: {w}</p>)}
      </div>
    </li>
  );
}

function planStatus(result) {
  if (!result.steps.some((s) => s.type === 'self_check')) return { text: '—', cls: '' };
  if (!result.planVerified) return { text: 'Not verified', cls: 'bad' };
  const warnings = (result.planWarnings || []).length;
  if (warnings) return { text: `Verified, ${warnings} warning${warnings > 1 ? 's' : ''}`, cls: 'warn' };
  return { text: result.problemsFound > 0 ? 'Fixed and verified' : 'Verified', cls: 'ok' };
}

/** The agent's steps, in order: reasoning, tool calls with their results, and the backend self-check. */
export default function AgentTrace({ result, selectedStep, onSelectStep }) {
  if (!result) {
    return <p className="mute empty">Ask the agent something. Each reasoning step, tool call and fix will appear here.</p>;
  }
  const status = planStatus(result);
  return (
    <>
      <dl className="counters">
        <div><dt>Tool calls</dt><dd>{result.toolCalls}</dd></div>
        <div><dt>Problems found</dt><dd className={result.problemsFound ? 'bad' : ''}>{result.problemsFound}</dd></div>
        <div><dt>Final plan</dt><dd className={status.cls}>{status.text}</dd></div>
        <div><dt>Time</dt><dd>{(result.elapsedMs / 1000).toFixed(1)} s</dd></div>
      </dl>
      <p className="note">Model: {result.model} (Groq) · {result.tokensUsed.toLocaleString()} tokens</p>
      {result.timeLimits && <p className="note">Remembered time limits: <b>{result.timeLimits}</b></p>}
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
