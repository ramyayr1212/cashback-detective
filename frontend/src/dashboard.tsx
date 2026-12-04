import { useState } from 'react';
import { ArrowRight, CircleAlert, Clock3, Coins, CreditCard, RotateCcw, TrendingUp, Upload, Wallet } from 'lucide-react';
import { Automation } from './automation';
import { api } from './api';
import { isDemo } from './demo';
import { cents, Empty, ErrorNotice, Loading, money, PageHeader, Panel, readableDate, Stat, StatusBadge, statuses, statusLabels, useLoad } from './ui';
import type { Card, Result, Status } from './types';

export async function published(card: string | null, signal: AbortSignal) {
  const summary = await api.dashboard(card, null, signal);
  const results: Result[] = [];
  // Keep connections bounded if a card has a long history.
  for (let index = 0; index < summary.currentRunIds.length; index += 6) {
    const batch = summary.currentRunIds.slice(index, index + 6);
    results.push(...(await Promise.all(batch.map(id => api.results(id, signal)))).flat());
  }
  return { summary, results };
}

export function ResultTable({ results, cards = [], includeSubject = false }: { results: Result[]; cards?: Card[]; includeSubject?: boolean }) {
  if (!results.length) return <Empty title="No findings to display">Run reconciliation or choose another filter.</Empty>;
  return <div className="table-wrap"><table className="data-table"><thead><tr>
    <th scope="col">Finding</th><th scope="col">Status</th><th scope="col">Expected</th><th scope="col">Credited</th>
    <th scope="col">Difference</th><th scope="col"><span className="sr-only">Details</span></th></tr></thead>
    <tbody>{results.map(item => {
      const card = cards.find(value => value.id === item.cardId);
      return <tr key={item.id}>
        <td data-label="Finding"><strong>{includeSubject && item.subjectType === 'REFUND' ? 'Refund' : 'Cashback'}</strong>
          <small>{readableDate(item.cycle.start, true)}{card ? ' · ' + card.nickname : ''}</small>
          {isDemo(card) && <span className="synthetic-label">Synthetic</span>}</td>
        <td data-label="Status"><StatusBadge status={item.status} /></td>
        <td className="numeric" data-label="Expected">{money(item.expectedAmount)}</td><td className="numeric" data-label="Credited">{money(item.creditedAmount)}</td>
        <td className="numeric" data-label="Difference">{money(item.difference)}</td>
        <td><a className="inline-link" href={'#/results/' + item.id} aria-label={`View evidence for ${item.subjectType.toLowerCase()} in ${readableDate(item.cycle.start, true)}`}>
          Evidence<ArrowRight size={15} aria-hidden /></a></td>
      </tr>;
    })}</tbody></table></div>;
}

function Chart({ results }: { results: Result[] }) {
  const groups = new Map<string, { expected: bigint; credited: bigint; unknown: number }>();
  for (const result of results) {
    if (result.subjectType !== 'CASHBACK') continue;
    const month = result.cycle.start.slice(0, 7) + '-01';
    const group = groups.get(month) ?? { expected: 0n, credited: 0n, unknown: 0 };
    if (result.expectedAmount == null) group.unknown++;
    else group.expected += cents(result.expectedAmount);
    group.credited += cents(result.creditedAmount);
    groups.set(month, group);
  }
  const months = [...groups].sort(([a], [b]) => a.localeCompare(b)).slice(-6);
  if (!months.length) return <Empty title="Your monthly trend will appear here">Reconcile a statement cycle to compare expected and credited cashback.</Empty>;
  const max = months.reduce((value, [, month]) => [value, month.expected, month.credited].reduce((a, b) => a > b ? a : b), 1n);
  const height = (value: bigint) => Number(value * 1000n / max) / 10 + '%';
  return <>
    <div className="chart-legend"><span><i className="legend-expected" />Expected</span><span><i className="legend-credited" />Credited</span></div>
    <div className="chart" aria-hidden="true">
      <div className="chart-grid"><span>{money(max, true)}</span><span>{money(max / 2n, true)}</span><span>₹0</span></div>
      <div className="chart-series">{months.map(([month, value]) => <div className="chart-month" key={month}>
        <div className="chart-pair"><i className="expected-bar" style={{ height: height(value.expected) }} /><i className="credited-bar" style={{ height: height(value.credited) }} /></div>
        <span>{readableDate(month, true).split(' ')[0]}</span>
      </div>)}</div>
    </div>
    <details className="chart-values"><summary>View chart values</summary>
      <ul>{months.map(([month, value]) => <li key={month}>{readableDate(month, true)} · Expected {money(value.expected)} · Credited {money(value.credited)}
        {value.unknown ? ` · ${value.unknown} unknown expectation(s)` : ''}</li>)}</ul>
    </details>
  </>;
}

export type DashboardFilters = {
  cycle: string; from: string; to: string; cashback: Status | ''; refund: Status | ''; merchant: string;
};
export const emptyDashboardFilters: DashboardFilters = { cycle: '', from: '', to: '', cashback: '', refund: '', merchant: '' };

const total = (results: Result[], field: 'expectedAmount' | 'creditedAmount' | 'difference') => results.reduce(
  (sum, item) => item[field] == null ? sum : sum + cents(item[field]), 0n);

function positiveDifferences(results: Result[], status: Status) {
  return results.filter(item => item.status === status && item.difference != null && cents(item.difference) > 0n);
}

function expectedTotal(items: Result[]) {
  const unknown = items.filter(item => item.expectedAmount == null).length;
  return {
    value: !items.length ? '—' : unknown === items.length ? 'Unknown' : money(total(items, 'expectedAmount'), true),
    hint: unknown ? `${unknown} unknown expectation(s) excluded` : 'From included findings',
  };
}

function StatusSelect({ label, value, change }: { label: string; value: Status | ''; change: (value: Status | '') => void }) {
  return <label className="field"><span>{label}</span>
    <select value={value} onChange={event => change(event.target.value as Status | '')}>
      <option value="">All statuses</option>
      {statuses.map(status => <option key={status} value={status}>{statusLabels[status]}</option>)}
    </select>
  </label>;
}

function Filters({ filters, cycles, onChange, count, ready }: {
  filters: DashboardFilters; cycles: string[]; onChange: (value: DashboardFilters) => void; count: number; ready: boolean;
}) {
  const [merchant, setMerchant] = useState(filters.merchant);
  const update = (changes: Partial<DashboardFilters>) => onChange({ ...filters, ...changes });
  const invalidDates = filters.from && filters.to && filters.from > filters.to;
  return <Panel title="Dashboard filters" subtitle="Use Active card to switch cards. Dates include whole cycles by their start date.">
    <div className="form-grid">
      <label className="field"><span>Billing cycle</span>
        <select value={cycles.includes(filters.cycle) ? filters.cycle : ''} onChange={event => update({ cycle: event.target.value })}>
          <option value="">All available cycles</option>
          {cycles.map(item => <option key={item} value={item}>{readableDate(item, true)}</option>)}
        </select>
      </label>
      <label className="field"><span>Cycle starts on or after</span>
        <input type="date" value={filters.from} aria-invalid={Boolean(invalidDates)}
          aria-describedby={invalidDates ? 'dashboard-date-error' : undefined} onChange={event => update({ from: event.target.value })} />
      </label>
      <label className="field"><span>Cycle starts on or before</span>
        <input type="date" value={filters.to} aria-invalid={Boolean(invalidDates)}
          aria-describedby={invalidDates ? 'dashboard-date-error' : undefined} onChange={event => update({ to: event.target.value })} />
      </label>
      <StatusSelect label="Cashback status" value={filters.cashback} change={cashback => update({ cashback })} />
      <StatusSelect label="Refund status" value={filters.refund} change={refund => update({ refund })} />
    </div>
    {invalidDates && <p id="dashboard-date-error" className="error-notice" role="alert">The first date must be on or before the last date.</p>}
    <form className="form-stack" role="search" aria-label="Reviewed merchant search" onSubmit={event => {
      event.preventDefault();
      update({ merchant: merchant.trim() });
    }}>
      <label className="field"><span>Reviewed merchant</span>
        <input type="search" maxLength={80} value={merchant} onChange={event => setMerchant(event.target.value)}
          aria-describedby="dashboard-merchant-hint" />
      </label>
      <p id="dashboard-merchant-hint" className="small-text">Searches saved merchant classifications. A merchant match includes the whole cashback cycle and any matching refund cases.</p>
      <div className="button-row">
        <button className="button secondary">Search merchants</button>
        <button type="button" className="button secondary" onClick={() => {
          setMerchant('');
          onChange(emptyDashboardFilters);
        }}>Reset dashboard filters</button>
      </div>
    </form>
    {ready && !invalidDates && <p className="notice" role="status">
      {count} matching {count === 1 ? 'finding' : 'findings'}{filters.merchant && ' for the merchant search'}
    </p>}
  </Panel>;
}

export function Dashboard({ card, cards, filters, onFilters }: {
  card?: Card; cards: Card[]; filters: DashboardFilters; onFilters: (value: DashboardFilters) => void;
}) {
  const scope = card?.id ?? 'all';
  const source = useLoad(scope, signal => published(card?.id ?? null, signal));
  const matches = useLoad(scope + ':' + filters.merchant,
    signal => filters.merchant ? api.merchantMatches(card?.id ?? null, filters.merchant, signal) : Promise.resolve(null));
  const results = source.data?.results ?? [];
  const cycles = [...new Set(results.map(item => item.cycle.start))].sort().reverse();
  const activeCycle = cycles.includes(filters.cycle) ? filters.cycle : '';
  const refined = Boolean(activeCycle || filters.from || filters.to || filters.cashback || filters.refund || filters.merchant);
  const invalidDates = Boolean(filters.from && filters.to && filters.from > filters.to);
  const searching = Boolean(filters.merchant) && matches.loading;
  const ready = Boolean(source.data) && (!filters.merchant || Boolean(matches.data));
  const ids = new Set(matches.data ?? []);
  const filtered = ready && !invalidDates ? results.filter(item => {
    const cycle = item.cycle.start;
    const status = item.subjectType === 'CASHBACK' ? filters.cashback : filters.refund;
    return (!activeCycle || activeCycle === cycle) && (!filters.from || cycle >= filters.from)
      && (!filters.to || cycle <= filters.to) && (!status || status === item.status)
      && (!filters.merchant || ids.has(item.id));
  }) : [];
  const rewards = filtered.filter(item => item.subjectType === 'CASHBACK');
  const refunds = filtered.filter(item => item.subjectType === 'REFUND');
  const potential = positiveDifferences(rewards, 'POTENTIAL_DISCREPANCY');
  const pending = positiveDifferences(rewards, 'PENDING');
  const potentialRefunds = positiveDifferences(refunds, 'POTENTIAL_DISCREPANCY');
  const displayed = (refined ? filtered : filtered.filter(item => item.status === 'POTENTIAL_DISCREPANCY'))
    .sort((a, b) => b.asOf.localeCompare(a.asOf) || a.id.localeCompare(b.id));
  const displayLimit = refined ? 25 : 5;
  const expectedCashback = expectedTotal(rewards);
  const expectedRefunds = expectedTotal(refunds);

  return <>
    <PageHeader title="Overview" description="Track expected rewards, posted credits and refunds in one place.">
      <a className="button primary" href="#/statements"><Upload size={17} aria-hidden />Import statement</a>
    </PageHeader>
    <section className="overview-hero" aria-label="Reconciliation summary">
      <div><span className="hero-kicker"><TrendingUp size={16} aria-hidden /> CREDIT RECONCILIATION</span>
        <h2>Know what’s been credited.</h2><p>Compare expected cashback with the credits in your reviewed statements.</p></div>
      <a className="button hero-button" href="#/cashback">Explore cashback<ArrowRight size={17} aria-hidden /></a>
    </section>
    <ErrorNotice error={source.error} retry={source.reload} />
    {source.loading && <Loading>Loading reconciliation results…</Loading>}
    {source.data && <>
      <Filters filters={filters} cycles={cycles} onChange={onFilters} count={filtered.length} ready={ready} />
      {filters.merchant && <ErrorNotice error={matches.error} retry={matches.reload} />}
      {searching && <Loading>Searching published merchant evidence…</Loading>}
      {ready && !invalidDates && <>
        <div className="section-line"><h2>Cashback summary</h2><span>{refined ? 'Filtered findings · INR' : 'All available findings for the active selection · INR'}</span></div>
        {refined && <p className="small-text">Totals, trend and findings reflect these filters. Both status filters apply independently. Cashback amounts remain cycle-level, including with merchant search.</p>}
        <div className="stats-grid">
          <Stat label="Expected cashback" value={expectedCashback.value} hint={expectedCashback.hint} icon={<Coins size={20} aria-hidden />} />
          <Stat label="Actual credited cashback" value={rewards.length ? money(total(rewards, 'creditedAmount'), true) : '—'} hint="Attributable statement credits" icon={<Wallet size={20} aria-hidden />} />
          <Stat label="Potential cashback shortfall" value={rewards.length ? money(total(potential, 'difference'), true) : '—'}
            hint={potential.length ? `${potential.length} cycle(s) to review` : 'No shortfall established'} icon={<CircleAlert size={20} aria-hidden />} />
          <Stat label="Pending cashback" value={rewards.length ? money(total(pending, 'difference'), true) : '—'} hint="Within the settlement window" icon={<Clock3 size={20} aria-hidden />} />
        </div>
        <p className="small-text">Potential discrepancies are findings to review. Missing terms, coverage or ambiguous evidence can prevent a conclusion.</p>
        <div className="overview-grid">
          <Panel title="Monthly cashback" subtitle={refined ? 'Trend for the included cashback findings' : 'Expected rewards and attributable credits by cycle'}
            className="chart-panel"><Chart results={rewards} /></Panel>
          <Panel title="Refund summary" subtitle={refined ? 'Included refund findings' : 'Based on reconciled refund cases'} action={<RotateIcon />}>
            <div className="refund-metrics"><div><span>Expected refunds</span><strong>{expectedRefunds.value}</strong></div>
              <div><span>Credited refunds</span><strong>{refunds.length ? money(total(refunds, 'creditedAmount'), true) : '—'}</strong></div>
              <div><span>Potential refund delay</span><strong>{refunds.length ? money(total(potentialRefunds, 'difference'), true) : '—'}</strong></div></div>
            {expectedRefunds.value !== '—' && refunds.some(item => item.expectedAmount == null) && <p>{expectedRefunds.hint}</p>}
            <a className="inline-link panel-link" href="#/refunds">Open refund tracker<ArrowRight size={17} aria-hidden /></a>
          </Panel>
        </div>
        <Panel title={refined ? 'Matching findings' : 'Recent discrepancies'} subtitle="Open a finding to review its status and evidence"
          action={<a className="inline-link" href="#/discrepancies">View all<ArrowRight size={16} aria-hidden /></a>}>
          {displayed.length ? <>
            {displayed.length > displayLimit && <p>Showing {displayLimit} of {displayed.length} findings. Narrow the filters to see a smaller set.</p>}
            <ResultTable results={displayed.slice(0, displayLimit)} cards={cards} includeSubject />
          </> : <Empty title={refined ? 'No findings match these filters' : results.length
            ? 'No potential discrepancies in this view' : 'No published reconciliation findings'}>
            {refined ? 'Clear or broaden your dashboard filters.' : <>
              {!results.length && <p>Import and confirm a statement, then reconcile a billing cycle.</p>}
              <a href={cards.length ? '#/cashback' : '#/settings'} className="inline-link">
                {cards.length ? 'Open cashback analysis' : 'Add a card'}<ArrowRight size={15} aria-hidden />
              </a>
            </>}
          </Empty>}
        </Panel>
      </>}
    </>}
    <Automation card={card} potentialCashback={ready && rewards.length ? money(total(potential, 'difference'), true) : '—'} />
  </>;
}
function RotateIcon() { return <span className="stat-icon"><RotateCcw size={18} aria-hidden /></span>; }

export function CardRequired() {
  return <Empty title="Select a card to continue"><CreditCard size={17} aria-hidden /> Choose an active card, or <a className="inline-link" href="#/settings">add a card in Settings</a>.</Empty>;
}
