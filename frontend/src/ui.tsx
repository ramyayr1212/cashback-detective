import { useEffect, useEffectEvent, useState } from 'react';
import type { ReactNode } from 'react';
import { AlertCircle, ArrowDownRight, BadgeCheck, Clock3, FileSearch, HelpCircle, LoaderCircle, ScanSearch } from 'lucide-react';
import { errorMessage } from './api';
import type { Status } from './types';

export const statusLabels: Record<Status, string> = {
  MATCHED: 'Matched', PENDING: 'Pending', POTENTIAL_DISCREPANCY: 'Potential discrepancy',
  INSUFFICIENT_INFORMATION: 'Insufficient information',
};
const statusIcons = { MATCHED: BadgeCheck, PENDING: Clock3, POTENTIAL_DISCREPANCY: AlertCircle, INSUFFICIENT_INFORMATION: HelpCircle };
export const statuses = Object.keys(statusLabels) as Status[];

const reasons: Record<string, string> = {
  RECONCILED: 'The expected and linked credits agree.',
  EARNING_CYCLE_OPEN: 'The earning cycle is still open.',
  WINDOW_OPEN: 'The settlement deadline has not passed.',
  OVERDUE_MISSING_CREDIT: 'The deadline passed with no attributable credit in the reviewed coverage.',
  OVERDUE_PARTIAL_CREDIT: 'The deadline passed with only part of the expected credit observed.',
  EXCESS_CREDIT: 'The attributable credits exceed the expected amount.',
  MISSING_OR_INCOMPATIBLE_RULE: 'An applicable, approved policy is missing or incompatible with the cycle.',
  MISSING_EARNING_COVERAGE: 'Reviewed statements do not cover the full relevant earning period.',
  MISSING_SETTLEMENT_COVERAGE: 'Reviewed statements do not cover the full elapsed settlement period.',
  MISSING_MERCHANT_EVIDENCE: 'Merchant identity or category requires review.',
  UNRESOLVED_REFUND_CREDIT: 'One or more refund credits need a reviewed link.',
  UNRESOLVED_CASHBACK_CREDIT: 'One or more cashback credits have ambiguous cycle placement.',
  UNRESOLVED_PURCHASE_ADJUSTMENT: 'A reversal or purchase adjustment needs a reviewed link.',
  DEADLINE_UNKNOWN: 'This refund has no confirmed deadline.',
  LATE_CREDIT_OBSERVED: 'A linked credit was posted after the deadline.',
  CAP_CHANGED_WITHIN_CYCLE: 'Compatible cap terms are unavailable across this cycle.',
  PURCHASE_CHANGED_SINCE_REVIEW: 'The purchase changed after the refund expectation was recorded.',
  UNKNOWN_CAP_USAGE: 'Earlier eligibility or cap usage is uncertain.',
  REVIEWED_EXCLUSION: 'Excluded during transaction review.',
  POLICY_EXCLUSION: 'Excluded by the applicable rule.',
  BELOW_MINIMUM: 'Below the minimum eligible spend.',
  FULLY_REVERSED: 'The purchase was fully reversed.',
};
export const explain = (code: string) => reasons[code] ?? code.toLowerCase().replaceAll('_', ' ');

export function cents(value: string) {
  const negative = value.startsWith('-');
  const [whole, fraction = ''] = (negative ? value.slice(1) : value).split('.');
  return (BigInt(whole) * 100n + BigInt(fraction.padEnd(2, '0').slice(0, 2))) * (negative ? -1n : 1n);
}
export const decimal = (value: bigint) => {
  const absolute = value < 0n ? -value : value;
  return (value < 0n ? '-' : '') + absolute / 100n + '.' + String(absolute % 100n).padStart(2, '0');
};
export function money(value: string | bigint | null | undefined, compact = false) {
  if (value == null) return 'Unknown';
  const paise = typeof value === 'string' ? cents(value) : value;
  const absolute = paise < 0n ? -paise : paise;
  const fraction = absolute % 100n;
  return (paise < 0n ? '−' : '') + '₹' + new Intl.NumberFormat('en-IN').format(absolute / 100n) +
    (compact && fraction === 0n ? '' : '.' + String(fraction).padStart(2, '0'));
}
export function readableDate(value: string | null | undefined, monthOnly = false) {
  return value ? new Intl.DateTimeFormat('en-IN', { timeZone: 'UTC', month: 'short', year: 'numeric', ...(monthOnly ? {} : { day: 'numeric' }) })
    .format(new Date(value + 'T00:00:00Z')) : 'Unknown';
}
export function nextMonth(start: string) {
  const date = new Date(start + 'T00:00:00Z');
  date.setUTCMonth(date.getUTCMonth() + 1);
  return date.toISOString().slice(0, 10);
}
export function indiaToday() {
  const parts = new Intl.DateTimeFormat('en-GB', { timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit' })
    .formatToParts(new Date());
  return ['year', 'month', 'day'].map(type => parts.find(part => part.type === type)?.value).join('-');
}

type Resource<T> = { data?: T; error?: unknown; loading: boolean };
export function useLoad<T>(key: string, load: (signal: AbortSignal) => Promise<T>, keepDuringReload = false) {
  const [refresh, setRefresh] = useState(0);
  const [state, setState] = useState<{ scope: string; key: string; result: Resource<T> }>();
  const loadLatest = useEffectEvent(load);
  const scope = key + ':' + refresh;
  useEffect(() => {
    const abort = new AbortController();
    loadLatest(abort.signal).then(data => {
      if (!abort.signal.aborted) setState({ scope, key, result: { data, loading: false } });
    }).catch(error => {
      if (!abort.signal.aborted) setState({ scope, key, result: { error, loading: false } });
    });
    return () => abort.abort();
  }, [key, scope]);
  return { ...(state?.scope === scope ? state.result : { loading: true, data: keepDuringReload && state?.key === key ? state.result.data : undefined }), reload: () => setRefresh(value => value + 1) };
}
export function useAction() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>();
  const [notice, setNotice] = useState('');
  async function run(action: () => Promise<void>) {
    setBusy(true); setError(undefined); setNotice('');
    try { await action(); } catch (failure) { setError(failure); } finally { setBusy(false); }
  }
  return { busy, error, notice, setNotice, run };
}

export function Brand() {
  return <span className="brand"><span className="brand-icon"><ScanSearch size={21} strokeWidth={2.1} aria-hidden /></span><span>Cashback <span className="brand-accent">Detective</span></span></span>;
}

export function StatusBadge({ status }: { status: Status }) {
  const Icon = statusIcons[status];
  return <span className={'status-badge ' + status.toLowerCase()}><Icon size={14} aria-hidden />{statusLabels[status]}</span>;
}
export function Loading({ children = 'Loading…' }: { children?: ReactNode }) {
  return <div role="status" className="loading"><LoaderCircle size={18} aria-hidden />{children}</div>;
}
export function ErrorNotice({ error, retry }: { error: unknown; retry?: () => void }) {
  if (!error) return null;
  return <div className="error-notice" role="alert"><AlertCircle size={19} aria-hidden /><span>{errorMessage(error)}</span>
    {retry && <button className="button subtle" onClick={retry}>Retry</button>}</div>;
}
export function Notice({ children }: { children: ReactNode }) {
  return children ? <div className="notice" role="status">{children}</div> : null;
}
export function Empty({ title, children }: { title: string; children?: ReactNode }) {
  return <div className="empty"><span className="empty-icon"><FileSearch size={23} aria-hidden /></span><h3>{title}</h3>
    {children && <div>{children}</div>}</div>;
}
export function PageHeader({ title, description, children }: { title: string; description: string; children?: ReactNode }) {
  return <header className="page-heading"><div><h1>{title}</h1><p>{description}</p></div>{children && <div className="page-actions">{children}</div>}</header>;
}
export function Panel({ title, subtitle, action, children, className = '' }: {
  title: string; subtitle?: string; action?: ReactNode; children: ReactNode; className?: string;
}) {
  return <section className={'panel ' + className}><div className="panel-head"><div><h2>{title}</h2>{subtitle && <p>{subtitle}</p>}</div>{action}</div>{children}</section>;
}
export function Field({ label, children, hint }: { label: string; children: ReactNode; hint?: ReactNode }) {
  return <label className="field"><span>{label}</span>{children}{hint && <small>{hint}</small>}</label>;
}
export function Stat({ label, value, hint, icon }: { label: string; value: string; hint: string; icon: ReactNode }) {
  return <article className="stat"><div className="stat-top"><span>{label}</span><span className="stat-icon">{icon}</span></div>
    <strong>{value}</strong><p>{hint}</p></article>;
}
export function BackLink({ to, children }: { to: string; children: ReactNode }) {
  return <a className="back-link" href={to}><ArrowDownRight size={15} className="back-arrow" aria-hidden />{children}</a>;
}
