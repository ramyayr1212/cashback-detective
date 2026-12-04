import { useState } from 'react';
import { ArrowRight, CalendarDays, Check, Clipboard, FileText, Play, ShieldCheck } from 'lucide-react';
import { api, client } from './api';
import { CardRequired, published, ResultTable } from './dashboard';
import { isDemo } from './demo';
import {
  BackLink, cents, Empty, ErrorNotice, explain, Field, indiaToday, Loading, money, nextMonth, Notice, PageHeader, Panel,
  readableDate, Stat, StatusBadge, statusLabels, statuses, useAction, useLoad,
} from './ui';
import type { Card, Credit, RefundInput, RefundView, Result, Status, Timing, Transaction } from './types';

export function Analysis({ card }: { card?: Card }) {
  const results = useLoad(card?.id ?? 'none', signal => card ? published(card.id, signal) : Promise.resolve(null));
  const [cycle, setCycle] = useState('');
  const action = useAction();
  if (!card) return <><PageHeader title="Cashback analysis" description="Review expected rewards and statement credits by billing cycle." /><CardRequired /></>;
  const available = (results.data?.results ?? []).filter(item => item.subjectType === 'CASHBACK')
    .sort((a, b) => b.cycle.start.localeCompare(a.cycle.start));
  const chosen = available.find(item => item.cycle.start === cycle) ?? available[0];
  return <>
    <PageHeader title="Cashback analysis" description="Compare cycle-level credits with the rewards expected under the applicable rule." />
    <Panel title="Run a billing cycle" subtitle={card.nickname}>
      <form className="form-stack" onSubmit={event => {
        event.preventDefault();
        const data = new FormData(event.currentTarget);
        const start = String(data.get('start'));
        void action.run(async () => {
          await api.run(card.id, start, nextMonth(start), String(data.get('asOf')));
          setCycle(start); results.reload(); action.setNotice('Reconciliation complete.');
        });
      }}>
        <div className="form-grid">
          <Field label="Cycle start" hint="Use the rule's billing anchor day. The cycle spans one month.">
            <input type="date" name="start" defaultValue={indiaToday().slice(0, 7) + '-01'} required />
          </Field>
          <Field label="As-of date" hint="The latest day included when comparing posted credits."><input type="date" name="asOf" defaultValue={indiaToday()} required /></Field>
        </div>
        <ErrorNotice error={action.error} /><Notice>{action.notice}</Notice>
        <div><button className="button primary" disabled={action.busy}><Play size={16} aria-hidden />{action.busy ? 'Running…' : 'Run reconciliation'}</button></div>
      </form>
    </Panel>
    <ErrorNotice error={results.error} retry={results.reload} />{results.loading && <Loading />}
    {results.data && <Panel title="Cashback results" subtitle="Credits are attributed at cycle level"
      action={available.length ? <label className="inline-field">Billing cycle<select value={chosen?.cycle.start ?? ''} onChange={event => setCycle(event.target.value)}>
        {available.map(item => <option key={item.id} value={item.cycle.start}>{readableDate(item.cycle.start, true)}</option>)}
      </select></label> : undefined}>
      {chosen ? <>
        <ResultTable results={[chosen]} cards={[card]} />
        <ReportDownloads key={chosen.runId} run={chosen.runId} />
      </> :
        <Empty title="No published cashback results">Import and confirm statements, then reconcile a cycle.</Empty>}
    </Panel>}
  </>;
}

function ReportDownloads({ run }: { run: string }) {
  const action = useAction();
  return <section className="form-stack" aria-label="Reconciliation report">
    <p>Download masked evidence for the selected cycle, including cashback and refunds.</p>
    <div className="button-row">
      {(['PDF', 'CSV'] as const).map(format =>
        <button type="button" key={format} className="button secondary" disabled={action.busy}
          onClick={() => void action.run(async () => {
            await client.downloadReport(run, format);
            action.setNotice(format + ' report download started.');
          })}><FileText size={16} aria-hidden />Download {format} report</button>)}
    </div>
    {action.busy && <Loading>Preparing report…</Loading>}
    <ErrorNotice error={action.error} />
    <Notice>{action.notice}</Notice>
  </section>;
}

export function Discrepancies({ card, cards }: { card?: Card; cards: Card[] }) {
  const source = useLoad(card?.id ?? 'all', signal => published(card?.id ?? null, signal));
  const [status, setStatus] = useState<Status | ''>('');
  const [subject, setSubject] = useState<'CASHBACK' | 'REFUND' | ''>('');
  const filtered = (source.data?.results ?? []).filter(item => (!status || item.status === status) &&
    (!subject || item.subjectType === subject)).sort((a, b) => b.cycle.start.localeCompare(a.cycle.start));
  return <>
    <PageHeader title="Discrepancies" description="Review all outcomes. A potential discrepancy is an evidence-based flag for review." />
    <Panel title="Reconciliation findings" subtitle={card?.nickname ?? 'All cards'} action={<div className="button-row">
      <label className="inline-field">Status<select value={status} onChange={event => setStatus(event.target.value as Status | '')}>
        <option value="">All statuses</option>{statuses.map(item => <option key={item} value={item}>{statusLabels[item]}</option>)}</select></label>
      <label className="inline-field">Type<select value={subject} onChange={event => setSubject(event.target.value as typeof subject)}>
        <option value="">All types</option><option value="CASHBACK">Cashback</option><option value="REFUND">Refund</option></select></label>
    </div>}>
      <ErrorNotice error={source.error} retry={source.reload} />{source.loading && <Loading />}
      {source.data && <ResultTable results={filtered} cards={cards} includeSubject />}
    </Panel>
  </>;
}

function CreditReview({ result, credit, refresh }: { result: Result; credit: Credit; refresh: () => void }) {
  const action = useAction();
  return <form className="form-stack credit-review" onSubmit={event => {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    void action.run(async () => {
      const existing = (await api.links(result.cardId)).find(link => link.creditId === credit.transactionId);
      if (existing && existing.ledgerRevision === credit.revision) throw new Error('A review decision already exists. Refresh and rerun this cycle.');
      const exclude = data.get('decision') === 'exclude';
      await api.link(result.cardId, credit.transactionId, credit.revision, existing?.revision ?? 0,
        exclude ? 'EXCLUDED' : result.subjectType, exclude ? null : result.subjectKey, String(data.get('reason')));
      const run = await api.run(result.cardId, result.cycle.start, result.cycle.endExclusive, result.asOf);
      const fresh = (await api.results(run.id)).find(item => item.subjectType === result.subjectType && item.subjectKey === result.subjectKey);
      if (fresh) window.location.hash = '/results/' + fresh.id;
      else refresh();
    });
  }}>
    <div className="form-grid">
      <Field label="Review decision"><select name="decision"><option value="link">Link to this finding</option><option value="exclude">Exclude from matching</option></select></Field>
      <Field label="Evidence for this decision"><input name="reason" required maxLength={200} /></Field>
    </div>
    <ErrorNotice error={action.error} /><div><button className="button secondary" disabled={action.busy}>Save review and rerun</button></div>
  </form>;
}

export function ResultDetail({ id, cards, readOnly }: { id: string; cards: Card[]; readOnly?: boolean }) {
  const source = useLoad(id, signal => api.result(id, signal));
  const result = source.data;
  if (!result) return <><BackLink to="#/discrepancies">Findings</BackLink>
    <ErrorNotice error={source.error} retry={source.reload} />{source.loading && <Loading>Loading evidence…</Loading>}</>;
  const card = cards.find(item => item.id === result.cardId);
  const shortfall = result.status === 'POTENTIAL_DISCREPANCY' && result.difference != null && cents(result.difference) > 0n &&
    result.deadline != null && result.asOf > result.deadline;
  return <>
    <BackLink to="#/discrepancies">Findings</BackLink>
    <PageHeader title={result.subjectType === 'CASHBACK' ? 'Cashback evidence' : 'Refund evidence'}
      description={`${readableDate(result.cycle.start, true)} · As of ${readableDate(result.asOf)}`}>
      {shortfall && <a className="button primary" href={'#/complaints/' + result.id}><FileText size={17} aria-hidden />Prepare complaint draft</a>}
    </PageHeader>
    <Panel title="Finding" subtitle={card?.nickname} action={<StatusBadge status={result.status} />}>
      {isDemo(card) && <Notice>Synthetic demonstration data and results.</Notice>}
      <div className="stat-strip"><div><span>Expected</span><strong>{money(result.expectedAmount)}</strong></div>
        <div><span>Credited</span><strong>{money(result.creditedAmount)}</strong></div><div><span>Difference</span><strong>{money(result.difference)}</strong></div></div>
      <dl className="facts"><div><dt>Settlement deadline</dt><dd>{readableDate(result.deadline)}{result.deadline ? ' inclusive' : ''}</dd></div>
        <div><dt>Evidence window opens</dt><dd>{readableDate(result.windowStart)}</dd></div>
        <div><dt>Reviewed statements</dt><dd>{result.coverageStatementIds.length}</dd></div>
        {result.refund && <div><dt>Deadline basis</dt><dd>{result.refund.timingBasis.replaceAll('_', ' ').toLowerCase()}</dd></div>}</dl>
      <ul className="reason-list">{result.reasonCodes.map(code => <li key={code}><ShieldCheck size={15} aria-hidden />{explain(code)}</li>)}</ul>
      {result.coverageStatementIds.length > 0 && <details><summary>Supporting statements</summary><ul className="evidence-ids">
        {result.coverageStatementIds.map(id => <li key={id}><a className="inline-link" href={'#/statements/' + id}>{id}</a></li>)}</ul></details>}
    </Panel>
    {result.subjectType === 'CASHBACK' && <Panel title="Reward calculations"
      subtitle="Expected amounts are calculated by purchase. Posted cashback is attributed to the billing cycle.">
      {result.ruleVersions.length === 0 && <Empty title="No verified policy applies">The expected amount is unknown.</Empty>}
      {result.ruleVersions.map(version => <div className="rule-summary" key={version.id}>
        <strong>Rule version {version.version} · {version.source.startsWith('synthetic:') ? 'Synthetic' : 'Issuer source'}</strong>
        <p>{version.source} · {version.policy.rounding.replaceAll('_', ' ').toLowerCase()} rounding · Monthly cap {money(version.policy.monthlyCap)}</p>
      </div>)}
      {result.calculations.length > 0 && <div className="table-wrap"><table className="data-table"><thead><tr>
        <th scope="col">Purchase</th><th scope="col">Eligible</th><th scope="col">Rate</th><th scope="col">Rounded</th><th scope="col">Expected</th></tr></thead>
        <tbody>{result.calculations.map(line => <tr key={line.transactionId}>
          <td data-label="Purchase">{readableDate(line.postedOn)}<small>Original {money(line.originalAmount)}</small>
            <details><summary>Source and cap</summary><p className="evidence-id">Row {line.sourceRowId}</p>
              <p>Cap left {money(line.capRemainingBefore)} · Adjustments {money(line.adjustmentAmount)}</p>
              {line.rawCashback && <p>Before rounding: INR {line.rawCashback}</p>}</details></td>
          <td data-label="Eligible">{money(line.eligibleAmount)}</td>
          <td data-label="Rate">{line.exclusion ? explain(line.exclusion) : line.percent == null ? 'Unknown' : line.percent + '%'}</td>
          <td data-label="Rounded">{money(line.roundedCashback)}</td><td data-label="Expected">{money(line.expectedCashback)}</td>
        </tr>)}</tbody></table></div>}
    </Panel>}
    <Panel title="Observed credits" subtitle="Statement credits associated with this finding">
      {result.credits.length === 0 && <Empty title="No attributable credits in this result" />}
      <ul className="record-list">{result.credits.map(credit => <li key={credit.transactionId}><div><strong>{money(credit.amount)}</strong>
        <p>{readableDate(credit.postedOn)} · source row <span className="evidence-id">{credit.sourceRowId}</span></p></div></li>)}</ul>
    </Panel>
    {result.reviewCandidates.length > 0 && <Panel title="Credits needing review" subtitle="Check external evidence before linking a credit to this finding.">
      {result.reviewCandidates.map(credit => <details key={credit.transactionId} className="review-candidate">
        <summary>{money(credit.amount)} posted {readableDate(credit.postedOn)}</summary><p className="evidence-id">Source row {credit.sourceRowId}</p>
        {!readOnly && <CreditReview result={result} credit={credit} refresh={source.reload} />}</details>)}
    </Panel>}
  </>;
}

function RefundForm({ card, purchases, view, onDone }: { card: Card; purchases: Transaction[]; view?: RefundView; onDone: () => void }) {
  const action = useAction();
  const [timing, setTiming] = useState<Timing>(view?.expectation.timingBasis ?? 'UNKNOWN');
  return <form className="form-stack" onSubmit={event => {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const input: RefundInput = { expectedAmount: String(data.get('amount')), dueOn: String(data.get('due') || '') || null,
      timingBasis: timing, evidence: String(data.get('evidence')) };
    void action.run(async () => {
      if (view) await api.updateRefund(view.expectation.id, { ...input, revision: view.expectation.revision });
      else await api.refund(card.id, { ...input, purchaseId: String(data.get('purchase')) });
      onDone();
    });
  }}>
    {!view && <Field label="Purchase"><select name="purchase" required defaultValue=""><option value="" disabled>Choose a confirmed purchase</option>
      {purchases.map(item => <option key={item.id} value={item.id}>{readableDate(item.entry.postedOn)} · {item.entry.description} · {money(item.entry.signedAmount)}</option>)}
    </select></Field>}
    <div className="form-grid">
      <Field label="Expected refund (INR)"><input name="amount" inputMode="decimal" required defaultValue={view?.expectation.expectedAmount} pattern="[0-9]+(\.[0-9]{1,2})?" /></Field>
      <Field label="Deadline basis"><select value={timing} onChange={event => setTiming(event.target.value as Timing)}>
        <option value="UNKNOWN">Unknown</option><option value="DOCUMENTED">Documented</option><option value="USER_ENTERED">User entered</option></select></Field>
      {timing !== 'UNKNOWN' && <Field label="Expected by"><input name="due" type="date" required defaultValue={view?.expectation.dueOn ?? ''} /></Field>}
    </div>
    <Field label="Supporting evidence"><input name="evidence" maxLength={200} required defaultValue={view?.expectation.evidence} /></Field>
    <ErrorNotice error={action.error} /><div><button className="button primary" disabled={action.busy}>{view ? 'Update expectation' : 'Save expected refund'}</button></div>
  </form>;
}

export function Refunds({ card, readOnly }: { card?: Card; readOnly?: boolean }) {
  const source = useLoad(card?.id ?? 'none', async signal => card ? {
    views: await api.refunds(card.id, signal), purchases: (await api.transactions(card.id, signal)).filter(item => item.entry.kind === 'PURCHASE'),
  } : null);
  const [edit, setEdit] = useState('');
  const [add, setAdd] = useState(false);
  const [notice, setNotice] = useState('');
  if (!card) return <><PageHeader title="Refund tracker" description="Track merchant refunds against confirmed statement credits." /><CardRequired /></>;
  const views = source.data?.views ?? [];
  const available = source.data?.purchases.filter(item => !views.some(view => view.expectation.purchaseId === item.id)) ?? [];
  const total = views.reduce((sum, item) => sum + cents(item.expectation.expectedAmount), 0n);
  const posted = views.reduce((sum, item) => sum + cents(item.latestResult?.creditedAmount ?? '0.00'), 0n);
  return <>
    <PageHeader title="Refund tracker" description="Record expected refunds, verify posted credits and review potential delays.">
      {!readOnly && available.length > 0 && <button className="button primary" onClick={() => setAdd(!add)}>{add ? 'Close form' : 'Record expected refund'}</button>}
    </PageHeader>
    <ErrorNotice error={source.error} retry={source.reload} /><Notice>{notice}</Notice>{source.loading && <Loading />}
    {source.data && <>
      <div className="stats-grid refund-stats">
        <Stat label="Expected refunds" value={money(total, true)} hint={`${views.length} tracked case(s)`} icon={<CalendarDays size={19} aria-hidden />} />
        <Stat label="Received refunds" value={money(posted, true)} hint="Linked credits in published findings" icon={<Check size={19} aria-hidden />} />
        <Stat label="Potential delays" value={String(views.filter(item => item.latestResult?.status === 'POTENTIAL_DISCREPANCY' &&
          item.latestResult.difference && cents(item.latestResult.difference) > 0n).length)} hint="Cases with an evidenced shortfall" icon={<ShieldCheck size={19} aria-hidden />} />
      </div>
      {!readOnly && add && <Panel title="Expected refund"><RefundForm card={card} purchases={available} onDone={() => {
        setAdd(false); source.reload(); setNotice('Refund recorded. Reconcile the original purchase cycle to calculate its status.');
      }} /></Panel>}
      <Panel title="Refund cases" subtitle={card.nickname}>
        {views.length === 0 && <Empty title="No refunds recorded">{available.length ? 'Record an expectation for a confirmed purchase.' : 'Confirm a statement with a purchase first.'}</Empty>}
        <div className="record-list">{views.map(view => {
          const value = view.expectation;
          const result = view.latestResult;
          const purchase = source.data?.purchases.find(item => item.id === value.purchaseId);
          return <div className="review-row" key={value.id}>
            <div className="review-line"><div><strong>{purchase?.entry.description ?? 'Reviewed purchase'}</strong><p>
              Expected {money(value.expectedAmount)} · Received {result ? money(result.creditedAmount) : 'Awaiting reconciliation'} · Due {readableDate(value.dueOn)}</p></div>
              {result ? <StatusBadge status={result.status} /> : <span className="tag">Awaiting reconciliation</span>}</div>
            <div className="button-row">{result && <a className="inline-link" href={'#/results/' + result.id}>
              {result.reviewCandidates.length ? 'Review candidate credits' : 'View refund evidence'}<ArrowRight size={15} aria-hidden /></a>}
              {!readOnly && <button className="button subtle" onClick={() => setEdit(edit === value.id ? '' : value.id)}>{edit === value.id ? 'Close edit' : 'Edit expectation'}</button>}</div>
            {!readOnly && edit === value.id && <div className="review-editor"><RefundForm card={card} purchases={[]} view={view} onDone={() => {
              setEdit(''); source.reload(); setNotice('Expectation updated. Rerun the original purchase cycle.');
            }} /></div>}
          </div>;
        })}</div>
      </Panel>
    </>}
  </>;
}

function DraftEditor({ initial }: { initial: { subject: string; body: string } }) {
  const [subject, setSubject] = useState(initial.subject);
  const [body, setBody] = useState(initial.body);
  const action = useAction();
  return <Panel title="Draft email" subtitle="Review and edit the draft before sharing it yourself.">
    <div className="form-stack">
      <Field label="Subject"><input value={subject} onChange={event => setSubject(event.target.value)} /></Field>
      <Field label="Message"><textarea value={body} rows={14} onChange={event => setBody(event.target.value)} /></Field>
      <ErrorNotice error={action.error} /><Notice>{action.notice}</Notice>
      <div><button className="button primary" disabled={action.busy} onClick={() => void action.run(async () => {
        try { await navigator.clipboard.writeText(subject + '\n\n' + body); } catch { throw new Error('Clipboard access is unavailable. Select and copy the draft text manually.'); }
        action.setNotice('Draft copied to clipboard.');
      })}><Clipboard size={17} aria-hidden />Copy draft</button></div>
    </div>
  </Panel>;
}

export function Complaint({ id }: { id: string }) {
  const source = useLoad(id, signal => api.draft(id, signal));
  return <>
    <BackLink to={'#/results/' + id}>Finding evidence</BackLink>
    <PageHeader title="Complaint draft" description="Prepare a factual request for review using the masked reconciliation evidence." />
    <ErrorNotice error={source.error} retry={source.reload} />{source.loading && <Loading>Preparing draft…</Loading>}
    {source.data && <><DraftEditor initial={source.data} /><Panel title="Supporting evidence">
      <ul className="record-list">{source.data.evidence.map(item => <li key={item.resultId}><div><strong>{item.subjectType === 'CASHBACK' ? 'Cashback' : 'Refund'}</strong>
        <p>{item.statementIds.length} reviewed statements · {item.purchaseRows.length} source rows · {item.confirmedCredits.length} linked credits</p></div>
        <a className="inline-link" href={'#/results/' + item.resultId}>Open finding<ArrowRight size={15} aria-hidden /></a></li>)}</ul>
    </Panel></>}
  </>;
}
