import { api } from './api';
import { ErrorNotice, Field, Loading, Notice, Panel, useAction, useLoad } from './ui';
import type { AutomationSchedule, Card, ScheduleExecution } from './types';

const labels = {
  SUCCEEDED: 'Succeeded',
  FAILED: 'Failed',
  INSUFFICIENT_INFORMATION: 'Insufficient information',
};

function scheduledTime(value: string | null, zone: string) {
  return value ? new Intl.DateTimeFormat('en-IN', {
    timeZone: zone, dateStyle: 'medium', timeStyle: 'short',
  }).format(new Date(value)) + ' · ' + zone : '—';
}

export function Automation({ card, potentialCashback }: { card?: Card; potentialCashback: string }) {
  const state = useLoad(card?.id ?? 'none', signal => card ? api.schedule(card.id, signal) : Promise.resolve(null), true);
  if (!card) return <Panel title="Monthly reconciliation">Select a card to review its automation settings and history.</Panel>;
  return <Panel title="Monthly reconciliation" subtitle="Automatic runs use the latest closed billing cycle and available statement evidence.">
    <ErrorNotice error={state.error} retry={state.reload} />
    {state.loading && <Loading>Loading automation settings…</Loading>}
    {state.data && <ScheduleSettings key={card.id} card={card} schedule={state.data} reload={state.reload} potentialCashback={potentialCashback} />}
  </Panel>;
}

function ScheduleSettings({ card, schedule, reload, potentialCashback }: {
  card: Card; schedule: AutomationSchedule; reload: () => void; potentialCashback: string;
}) {
  const action = useAction();
  return <div className="form-stack">
    <dl className="facts">
      <div><dt>Automation</dt><dd>{schedule.enabled ? 'Enabled' : 'Disabled'}</dd></div>
      <div><dt>Last execution</dt><dd>{scheduledTime(schedule.lastExecution?.finishedAt ?? null, schedule.zoneId)}</dd></div>
      <div><dt>Next scheduled execution</dt><dd>{scheduledTime(schedule.nextRetryAt ?? schedule.nextRunAt, schedule.zoneId)}
        {schedule.nextRetryAt && ' (retry)'}</dd></div>
      <div><dt>Potential cashback shortfall in view</dt><dd>{potentialCashback}</dd></div>
      <div><dt>Last status</dt><dd>{schedule.lastExecution ? labels[schedule.lastExecution.status] : 'No executions yet'}</dd></div>
    </dl>
    <form className="form-stack" onSubmit={event => {
      event.preventDefault();
      const form = new FormData(event.currentTarget);
      void action.run(async () => {
        await api.saveSchedule(card.id, {
          enabled: form.has('enabled'), zoneId: String(form.get('zone')).trim(),
          monthlyDay: Number(form.get('day')), localTime: String(form.get('time')),
        });
        reload();
        action.setNotice('Automation settings saved.');
      });
    }}>
      <label className="inline-field"><input name="enabled" type="checkbox" defaultChecked={schedule.enabled} />Enable monthly reconciliation</label>
      <div className="form-grid">
        <Field label="Day of month" hint="Choose a day from 1 to 28."><input name="day" type="number" min={1} max={28} defaultValue={schedule.monthlyDay} required /></Field>
        <Field label="Local run time"><input name="time" type="time" defaultValue={schedule.localTime} required /></Field>
        <Field label="Time zone" hint="Enter an IANA time zone such as Asia/Kolkata."><input name="zone" defaultValue={schedule.zoneId} maxLength={64} required /></Field>
      </div>
      <div className="button-row">
        <button className="button primary" disabled={action.busy}>Save automation settings</button>
        <a className="button secondary" href="#/cashback">Run manually</a>
        <a className="button secondary" href="#/discrepancies">Review potential discrepancies</a>
      </div>
    </form>
    <ErrorNotice error={action.error} />
    <Notice>{action.notice}</Notice>
    <div className="panel-head">
      <h3>Execution history</h3>
      <button type="button" className="button secondary" onClick={reload}>Refresh history</button>
    </div>
    {schedule.history.length === 0 ? <p>No scheduled executions yet.</p>
      : <ExecutionHistory items={schedule.history.slice(0, 3)} zoneId={schedule.zoneId} />}
    {schedule.history.length > 3 && <details>
      <summary>Earlier executions ({schedule.history.length - 3})</summary>
      <ExecutionHistory items={schedule.history.slice(3)} zoneId={schedule.zoneId} />
    </details>}
    <p>Scheduled runs execute while the application is running. No external notifications are sent.</p>
  </div>;
}


function ExecutionHistory({ items, zoneId }: { items: ScheduleExecution[]; zoneId: string }) {
  return <ul className="record-list">
    {items.map(item => <li key={item.scheduledAt + ':' + item.attempt}><div>
      <strong>{labels[item.status]}</strong>
      <p>{item.cycleStart} to {item.cycleEndExclusive} (exclusive) · Attempt {item.attempt}</p>
      <p>As of {item.asOf} · Finished {scheduledTime(item.finishedAt, zoneId)}</p>
      {item.errorCode && <p>Reconciliation did not publish results. Failure code: {item.errorCode}.</p>}
      {item.status === 'INSUFFICIENT_INFORMATION' && <p>Some findings require more statement or rule evidence.</p>}
    </div></li>)}
  </ul>;
}
