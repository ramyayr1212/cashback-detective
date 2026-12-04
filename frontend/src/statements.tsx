import { useEffect, useEffectEvent, useState } from 'react';
import { ArrowRight, FileCheck2, FileUp, Upload } from 'lucide-react';
import { api, client, statementFile } from './api';
import { CardRequired } from './dashboard';
import { BackLink, Empty, ErrorNotice, explain, Field, Loading, money, Notice, PageHeader, Panel, readableDate, useAction, useLoad } from './ui';
import type { Card, Entry, Kind, Statement, Transaction } from './types';

const kinds: Kind[] = ['PURCHASE', 'CASHBACK_CREDIT', 'REFUND_CREDIT', 'REVERSAL', 'OTHER'];
const kindLabel: Record<Kind, string> = { PURCHASE: 'Purchase', CASHBACK_CREDIT: 'Cashback credit', REFUND_CREDIT: 'Refund credit',
  REVERSAL: 'Reversal', OTHER: 'Other' };
const stateLabel = { QUEUED: 'Processing', PREVIEW: 'Ready to review', FAILED: 'Import failed', CONFIRMED: 'Confirmed' };

export function Statements({ card, syntheticDemo }: { card?: Card; syntheticDemo?: boolean }) {
  const source = useLoad(card?.id ?? 'none', signal => card ? api.statements(card.id, signal) : Promise.resolve([]));
  const upload = useAction();
  const [progress, setProgress] = useState(0);
  function submit(form: HTMLFormElement) {
    const data = new FormData(form);
    if (!card) return;
    void upload.run(async () => {
      setProgress(0);
      const file = data.get('file');
      if (!(file instanceof File)) throw new Error('Select a statement file.');
      const body = statementFile(file, String(data.get('start')), String(data.get('end')));
      const result = await client.upload(card.id, body, setProgress);
      form.reset();
      source.reload();
      upload.setNotice(result.duplicate ? 'This file already exists. Open the existing import below.' : 'File received. The backend is extracting statement rows.');
    });
  }
  return <>
    <PageHeader title="Statements" description="Import statement files, review extracted rows and confirm what belongs in your ledger.">
      <a className="button secondary" href="#/ledger">Transaction ledger<ArrowRight size={16} aria-hidden /></a>
    </PageHeader>
    {!card ? <CardRequired /> : <>
      {syntheticDemo ? <Panel title="Synthetic statement import">
        <p>Open the demo to review a bundled statement. Personal uploads are disabled.</p>
        <a className="button secondary" href="#/demo">Open demo import</a>
      </Panel> : <Panel title="Import a statement" subtitle={card.nickname}>
        <form className="form-stack" onSubmit={event => { event.preventDefault(); submit(event.currentTarget); }}>
          <div className="drop-area"><span className="empty-icon"><FileUp size={22} aria-hidden /></span>
            <Field label="Statement file" hint="Text PDF, UTF-8 CSV or XLSX. Up to 10 MB and 1,000 rows. Scans and encrypted PDFs are unsupported.">
              <input type="file" name="file" accept=".pdf,.csv,.xlsx" required aria-describedby="supported-layout" />
            </Field>
            <details id="supported-layout"><summary>Supported layouts</summary><p>Use the six columns posted_on, purchase_on, description, amount, kind, reference. PDFs use the text layout documented in the repository. XLSX uses one sheet.</p></details>
          </div>
          <div className="form-grid">
            <Field label="Statement start date"><input name="start" type="date" /></Field>
            <Field label="End date (exclusive)"><input name="end" type="date" /></Field>
          </div>
          <p className="muted">Dates are optional for import. Add both to confirm complete coverage.</p>
          {upload.busy && <div className="progress"><label htmlFor="upload-progress">Uploading · {progress}%</label><progress id="upload-progress" max={100} value={progress} /></div>}
          <ErrorNotice error={upload.error} /><Notice>{upload.notice}</Notice>
          <div><button className="button primary" disabled={upload.busy}><Upload size={17} aria-hidden />{upload.busy ? 'Uploading…' : 'Upload statement'}</button></div>
        </form>
      </Panel>}
      <Panel title="Import history" subtitle="Statement coverage and review status">
        <ErrorNotice error={source.error} retry={source.reload} />{source.loading && <Loading />}
        {source.data?.length === 0 && <Empty title="No statements yet">{syntheticDemo ? 'Preview the bundled statement to practise an import.' : 'Upload a supported file to start.'}</Empty>}
        {source.data?.length ? <ul className="record-list">{[...source.data].sort((a,b) => (b.startDate ?? '').localeCompare(a.startDate ?? '')).map(item =>
          <li key={item.id}><span className="record-icon"><FileCheck2 size={19} aria-hidden /></span><div><strong>{item.format} statement</strong>
            <p>{item.startDate ? readableDate(item.startDate) : 'Period not supplied'} · {item.rowCount} rows</p></div>
            <span className="tag">{stateLabel[item.state]}</span><a className="inline-link" href={'#/statements/' + item.id}>Open import<ArrowRight size={15} aria-hidden /></a></li>)}</ul> : null}
      </Panel>
    </>}
  </>;
}

function formEntry(form: HTMLFormElement): Entry {
  const data = new FormData(form);
  return { postedOn: String(data.get('postedOn')), purchaseOn: String(data.get('purchaseOn') || '') || null,
    description: String(data.get('description')), signedAmount: String(data.get('signedAmount')),
    kind: String(data.get('kind')) as Kind, issuerReference: String(data.get('issuerReference') || '') || null };
}

function EntryForm({ entry, reason = false, preserveReference = false, busy, onSave }: {
  entry: Entry | null; reason?: boolean; preserveReference?: boolean; busy: boolean; onSave: (entry: Entry, reason: string) => void;
}) {
  return <form className="form-stack entry-form" onSubmit={event => {
    event.preventDefault();
    onSave(formEntry(event.currentTarget), String(new FormData(event.currentTarget).get('reason') ?? ''));
  }}>
    <div className="form-grid">
      <Field label="Posted date"><input name="postedOn" type="date" defaultValue={entry?.postedOn} required /></Field>
      <Field label="Purchase date"><input name="purchaseOn" type="date" defaultValue={entry?.purchaseOn ?? ''} /></Field>
      <Field label="Description"><input name="description" maxLength={200} defaultValue={entry?.description} required /></Field>
      <Field label="Signed amount (INR)"><input name="signedAmount" inputMode="decimal" maxLength={21}
        pattern="-?[0-9]+(\.[0-9]{1,2})?" defaultValue={entry?.signedAmount} required /></Field>
      <Field label="Transaction type"><select name="kind" defaultValue={entry?.kind ?? 'PURCHASE'}>
        {kinds.map(kind => <option key={kind} value={kind}>{kindLabel[kind]}</option>)}</select></Field>
      <Field label="Issuer reference"><input name="issuerReference" maxLength={80} defaultValue={entry?.issuerReference ?? ''} readOnly={preserveReference} /></Field>
    </div>
    {reason && <Field label="Reason for correction"><input name="reason" maxLength={200} required /></Field>}
    <div><button className="button primary" disabled={busy}>Save correction</button></div>
  </form>;
}

export function StatementReview({ id, syntheticDemo }: { id: string; syntheticDemo?: boolean }) {
  const source = useLoad(id, async signal => {
    const statement = await api.statement(id, signal);
    return { statement, rows: statement.state === 'QUEUED' ? [] : await api.rows(id, signal) };
  });
  const reload = useEffectEvent(source.reload);
  const [onlyReview, setOnlyReview] = useState(false);
  const [distinct, setDistinct] = useState<string[]>([]);
  const [editing, setEditing] = useState('');
  const action = useAction();
  const statement = source.data?.statement;
  useEffect(() => {
    if (statement?.state !== 'QUEUED') return;
    const timer = setTimeout(() => reload(), 700);
    return () => clearTimeout(timer);
  }, [statement]);
  const rows = source.data?.rows ?? [];
  const pendingRows = rows.filter(row => row.warning && !row.excluded);
  return <>
    <BackLink to="#/statements">Statements</BackLink>
    <PageHeader title="Review statement" description="Confirm the extracted rows and any evidence of statement coverage." />
    <ErrorNotice error={source.error} retry={source.reload} />
    {source.loading && <Loading>Checking import…</Loading>}
    {statement && <>
      <Panel title={statement.format + ' statement'} subtitle={`${statement.rowCount} extracted rows · ${stateLabel[statement.state]}`}>
        {statement.state === 'QUEUED' && <Loading>Processing statement…</Loading>}
        {statement.warning && <div className="error-notice" role="alert">{statement.warning === 'INVALID_OR_UNSUPPORTED_STATEMENT'
          ? 'The file could not be parsed. Check the supported layout in Statements.' : explain(statement.warning)}</div>}
        {statement.state === 'CONFIRMED' && <Notice>Import confirmed. {statement.coverageComplete ? 'Complete coverage was asserted.' : 'Complete coverage was not asserted.'}</Notice>}
        {statement.state === 'PREVIEW' && syntheticDemo && <button type="button" className="button primary"
          disabled={action.busy} onClick={() => void action.run(async () => {
            await api.confirmDemoImport(); source.reload();
          })}>Confirm bundled import</button>}
        {statement.state === 'PREVIEW' && !syntheticDemo && <form className="form-stack" onSubmit={event => {
          event.preventDefault();
          const data = new FormData(event.currentTarget);
          void action.run(async () => {
            await api.confirm(id, statement.revision, data.get('coverage') === 'on', distinct);
            setEditing(''); source.reload();
          });
        }}>
          <p className="muted">{pendingRows.length ? `${pendingRows.length} row(s) need correction or exclusion.` : 'Review the rows below before confirming.'}</p>
          {statement.startDate && <label className="check"><input name="coverage" type="checkbox" />I reviewed all rows and confirm complete coverage for the stated period</label>}
          <div className="button-row"><button className="button primary" disabled={action.busy || pendingRows.length > 0}>Confirm import</button>
            <button type="button" className="button secondary" onClick={source.reload}>Refresh revision</button></div>
        </form>}
        <ErrorNotice error={action.error} />
      </Panel>
      {rows.length > 0 && <Panel title="Extracted transactions" subtitle="Rows keep their original source location"
        action={<label className="check"><input type="checkbox" checked={onlyReview} onChange={event => setOnlyReview(event.target.checked)} />Needs review</label>}>
        <div className="record-list">{(onlyReview ? pendingRows : rows).map(row => <div className="review-row" key={row.id}>
          <div className="review-line"><div><strong>{row.entry?.description ?? 'Unresolved row'}</strong><p>{row.locator} · {row.entry ? kindLabel[row.entry.kind] : 'Check source values'}
            {row.excluded ? ' · Excluded' : ''}</p></div>
          <span className="numeric">{money(row.entry?.signedAmount)}</span>
          {!syntheticDemo && statement.state === 'PREVIEW' && <button className="button subtle" onClick={() => setEditing(editing === row.id ? '' : row.id)}>
            {editing === row.id ? 'Close row' : 'Review row'}</button>}</div>
          {!syntheticDemo && statement.state === 'PREVIEW' && editing === row.id && <div className="review-editor">
            <EntryForm entry={row.entry} busy={action.busy} onSave={entry => void action.run(async () => {
              await api.review(id, row.id, statement.revision, entry, false); setEditing(''); source.reload();
            })} />
            <label className="check"><input type="checkbox" checked={distinct.includes(row.id)} onChange={event =>
              setDistinct(current => event.target.checked ? [...current, row.id] : current.filter(item => item !== row.id))} />
              If the ledger flags overlap, I verified this is a distinct transaction</label>
            <button className="button danger-outline" disabled={action.busy || row.excluded} onClick={() => void action.run(async () => {
              await api.review(id, row.id, statement.revision, null, true); setEditing(''); source.reload();
            })}>Exclude row</button>
          </div>}
        </div>)}
        {onlyReview && pendingRows.length === 0 && <Empty title="No unresolved rows" />}
        </div>
      </Panel>}
      {!syntheticDemo && statement.state !== 'QUEUED' && <DeleteStatement statement={statement} />}
    </>}
  </>;
}

function DeleteStatement({ statement }: { statement: Statement }) {
  const [open, setOpen] = useState(false);
  const action = useAction();
  const confirmed = statement.state === 'CONFIRMED';
  return <Panel title={confirmed ? 'Delete confirmed statement' : 'Discard import'}
    subtitle={confirmed ? 'This may remove ledger rows and reconciliation results derived from this statement.' : 'Discard this preview and its extracted rows.'}>
    {!open ? <button className="button danger-outline" onClick={() => setOpen(true)}>{confirmed ? 'Review deletion' : 'Review discard'}</button> :
      <form className="form-stack" onSubmit={event => {
        event.preventDefault();
        const data = new FormData(event.currentTarget);
        void action.run(async () => {
          await api.discard(statement.id, confirmed ? String(data.get('password')) : undefined); window.location.hash = '/statements';
        });
      }}>
        {confirmed && <Field label="Current password"><input name="password" type="password" autoComplete="current-password" required /></Field>}
        <div className="button-row"><button className="button danger" disabled={action.busy}>{confirmed ? 'Delete statement' : 'Discard import'}</button>
          <button className="button secondary" type="button" onClick={() => setOpen(false)}>Cancel</button></div>
        <ErrorNotice error={action.error} />
      </form>}
  </Panel>;
}

function Classification({ card, tx }: { card: Card; tx: Transaction }) {
  const action = useAction();
  return <form className="form-stack" onSubmit={event => {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    void action.run(async () => {
      await api.classification(card.id, tx, { merchant: String(data.get('merchant') || '') || null,
        category: String(data.get('category') || '') || null, excluded: data.get('excluded') === 'on', evidence: String(data.get('evidence')) });
      action.setNotice('Merchant evidence saved. Rerun reconciliation to see updated findings.');
    });
  }}>
    <div className="form-grid">
      <Field label="Merchant identifier"><input name="merchant" maxLength={80} pattern="[A-Za-z][A-Za-z0-9_\-]*" /></Field>
      <Field label="Category identifier"><input name="category" maxLength={80} pattern="[A-Za-z][A-Za-z0-9_\-]*" /></Field>
    </div>
    <Field label="Evidence for classification"><input name="evidence" required maxLength={200} /></Field>
    <label className="check"><input type="checkbox" name="excluded" />Exclude this purchase from rewards</label>
    <ErrorNotice error={action.error} /><Notice>{action.notice}</Notice>
    <div><button className="button secondary" disabled={action.busy}>Save classification</button></div>
  </form>;
}

export function Ledger({ card, readOnly }: { card?: Card; readOnly?: boolean }) {
  const source = useLoad(card?.id ?? 'none', signal => card ? api.transactions(card.id, signal) : Promise.resolve([]));
  const action = useAction();
  const [selected, setSelected] = useState('');
  return <>
    <BackLink to="#/statements">Statements</BackLink>
    <PageHeader title="Transaction ledger" description="Review confirmed ledger entries and record changes with a revision." />
    {!card ? <CardRequired /> : <Panel title="Confirmed transactions" subtitle={card.nickname}>
      <ErrorNotice error={source.error} retry={source.reload} /><ErrorNotice error={action.error} /><Notice>{action.notice}</Notice>
      {source.loading && <Loading />}
      {source.data?.length === 0 && <Empty title="No confirmed transactions"><a className="inline-link" href="#/statements">Import a statement</a></Empty>}
      <div className="record-list">{source.data?.map(tx => <div className="review-row" key={tx.id}>
        <div className="review-line"><div><strong>{tx.entry.description}</strong><p>{readableDate(tx.entry.postedOn)} · {kindLabel[tx.entry.kind]} · revision {tx.revision}</p></div>
          <span className="numeric">{money(tx.entry.signedAmount)}</span>
          {!readOnly && <button className="button subtle" onClick={() => setSelected(selected === tx.id ? '' : tx.id)}>{selected === tx.id ? 'Close entry' : 'Review entry'}</button>}</div>
        {!readOnly && selected === tx.id && <div className="review-editor" key={tx.revision}>
          <EntryForm entry={tx.entry} reason preserveReference busy={action.busy} onSave={(entry, reason) => void action.run(async () => {
            await api.correction(tx.id, tx.revision, entry, reason); source.reload(); action.setNotice('Correction saved.');
          })} />
          {tx.entry.kind === 'PURCHASE' && <details><summary>Record merchant and category evidence</summary><Classification card={card} tx={tx} /></details>}
        </div>}
      </div>)}</div>
    </Panel>}
  </>;
}
