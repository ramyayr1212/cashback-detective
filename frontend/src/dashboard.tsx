import { useState } from 'react';
import { ArrowRight, CircleAlert, Clock3, Coins, CreditCard, RotateCcw, TrendingUp, Upload, Wallet } from 'lucide-react';
import { Automation } from './automation';
import { api } from './api';
import { isDemo } from './demo';
import { cents, Empty, ErrorNotice, Loading, money, PageHeader, Panel, readableDate, Stat, StatusBadge, useLoad } from './ui';
import type { Card, Result } from './types';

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

export function Dashboard({ card, cards }: { card?: Card; cards: Card[] }) {
  const source = useLoad(card?.id ?? 'all', signal => published(card?.id ?? null, signal));
  const [cycle, setCycle] = useState('');
  const results = source.data?.results ?? [];
  const cycles = [...new Set(results.map(item => item.cycle.start))].sort().reverse();
  const activeCycle = cycles.includes(cycle) ? cycle : '';
  const filtered = results.filter(item => !activeCycle || item.cycle.start === activeCycle);
  const rewards = filtered.filter(item => item.subjectType === 'CASHBACK');
  const refunds = filtered.filter(item => item.subjectType === 'REFUND');
  const potential = rewards.filter(item => item.status === 'POTENTIAL_DISCREPANCY' && item.difference && cents(item.difference) > 0n);
  const pending = rewards.filter(item => item.status === 'PENDING');
  const recent = filtered.filter(item => item.status === 'POTENTIAL_DISCREPANCY')
    .sort((a, b) => b.asOf.localeCompare(a.asOf)).slice(0, 5);
  const total = (responses: Result[], field: 'expectedAmount' | 'creditedAmount' | 'difference') => responses.reduce(
    (sum, item) => item[field] == null ? sum : sum + cents(item[field]), 0n);
  const unknown = rewards.filter(item => item.expectedAmount == null).length;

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
      <div className="section-line"><h2>Cashback summary</h2><label className="inline-field">Billing cycle
        <select value={cycles.includes(cycle) ? cycle : ''} onChange={event => setCycle(event.target.value)}>
          <option value="">All available cycles</option>{cycles.map(item => <option key={item} value={item}>{readableDate(item, true)}</option>)}
        </select>
      </label></div>
      <div className="stats-grid">
        <Stat label="Expected cashback" value={unknown > 0 && !rewards.some(item => item.expectedAmount !== null) ? 'Unknown' : money(total(rewards, 'expectedAmount'), true)}
          hint={unknown ? `${unknown} unknown expectation(s) excluded` : 'From applicable reward rules'} icon={<Coins size={20} aria-hidden />} />
        <Stat label="Received cashback" value={money(total(rewards, 'creditedAmount'), true)} hint="Attributable statement credits" icon={<Wallet size={20} aria-hidden />} />
        <Stat label="Potential missing" value={money(total(potential, 'difference'), true)} hint={`${potential.length} cycle(s) to review`} icon={<CircleAlert size={20} aria-hidden />} />
        <Stat label="Pending cashback" value={money(total(pending, 'difference'), true)} hint="Settlement window still open" icon={<Clock3 size={20} aria-hidden />} />
      </div>
      <div className="overview-grid">
        <Panel title="Monthly cashback" subtitle="Expected rewards and attributable credits by cycle" className="chart-panel"><Chart results={results} /></Panel>
        <Panel title="Refund summary" subtitle="Based on reconciled refund cases" action={<RotateIcon />}>
          <div className="refund-metrics"><div><span>Expected</span><strong>{money(total(refunds, 'expectedAmount'), true)}</strong></div>
            <div><span>Received</span><strong>{money(total(refunds, 'creditedAmount'), true)}</strong></div>
            <div><span>Potential delay</span><strong>{money(total(refunds.filter(item => item.status === 'POTENTIAL_DISCREPANCY' &&
              item.difference && cents(item.difference) > 0n), 'difference'), true)}</strong></div></div>
          <a className="inline-link panel-link" href="#/refunds">Open refund tracker<ArrowRight size={16} aria-hidden /></a>
        </Panel>
      </div>
      <Panel title="Recent discrepancies" subtitle="Findings with evidence to review" action={<a className="inline-link" href="#/discrepancies">View all<ArrowRight size={16} aria-hidden /></a>}>
        {recent.length ? <ResultTable results={recent} cards={cards} includeSubject /> :
          <Empty title="No potential discrepancies in this view"><a href={cards.length ? '#/cashback' : '#/settings'} className="inline-link">{cards.length ? 'Open cashback analysis' : 'Add a card'}<ArrowRight size={15} aria-hidden /></a></Empty>}
      </Panel>
    </>}
    <Automation card={card} potentialCashback={source.data ? money(total(potential, 'difference'), true) : '—'} />
  </>;
}
function RotateIcon() { return <span className="stat-icon"><RotateCcw size={18} aria-hidden /></span>; }

export function CardRequired() {
  return <Empty title="Select a card to continue"><CreditCard size={17} aria-hidden /> Choose an active card, or <a className="inline-link" href="#/settings">add a card in Settings</a>.</Empty>;
}
