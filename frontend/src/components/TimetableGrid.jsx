const DAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri'];
const HOURS = [9, 10, 11, 14];

/** Weekly grid built from one CheckTimetableClashTool result. Clashing cells are red. */
export default function TimetableGrid({ report, title }) {
  const cells = {};
  for (const c of report.courses || []) {
    for (const label of c.slots || []) {
      const [day, time] = label.split(' ');
      const key = `${day}|${parseInt(time, 10)}`;
      (cells[key] ||= []).push(c.code);
    }
  }
  const hours = [...new Set([...HOURS, ...Object.keys(cells).map((k) => Number(k.split('|')[1]))])].sort((a, b) => a - b);

  return (
    <figure className="tt">
      <figcaption>
        {title}{' '}
        <span className={report.noClashes ? 'badge ok' : 'badge bad'}>
          {report.noClashes ? 'No clashes' : `${(report.clashes || []).length} clash`}
        </span>{' '}
        <span className="mute">· {report.totalCredits} credits</span>
      </figcaption>
      <div className="tt-scroll">
        <table>
          <thead>
            <tr>
              <th scope="col">Time</th>
              {DAYS.map((d) => <th scope="col" key={d}>{d}</th>)}
            </tr>
          </thead>
          <tbody>
            {hours.map((h) => (
              <tr key={h}>
                <th scope="row">{String(h).padStart(2, '0')}:00</th>
                {DAYS.map((d) => {
                  const codes = cells[`${d}|${h}`] || [];
                  return (
                    <td key={d} className={codes.length > 1 ? 'clash' : codes.length ? 'busy' : ''}>
                      {codes.join(' + ')}
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </figure>
  );
}
