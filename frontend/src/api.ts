import type {
  AutomationSchedule, ScheduleInput, Card, CreditLink, DashboardData, Draft, Entry, LinkType, Page, Product, Refund, RefundInput, RefundView,
  Result, ReviewRow, Rule, Run, Session, Statement, Transaction, Version, VersionInput,
} from './types';

const ROOT = '/api/v1';
const messages: Record<string, string> = {
  DEMO_RESTRICTION: 'This synthetic workspace allows only the bundled demonstration activities.',
  DEMO_CAPACITY: 'The synthetic demo is at capacity. Try again later.',
  RATE_LIMITED: 'Too many attempts. Wait one minute and try again.',
  REQUEST_TOO_LARGE: 'The request is larger than the allowed limit.',
  INVALID_NEW_PASSWORD: 'Use a different password of at least 16 characters and at most 72 UTF-8 bytes.',
  AUTH_REQUIRED: 'Your session has ended. Sign in again to continue.',
  INVALID_LOGIN: 'The login or password is incorrect.',
  ACCESS_DENIED: 'Your session or permissions do not allow this action. Refresh and try again.',
  CURATOR_REQUIRED: 'This action requires a curator account.',
  REAUTHENTICATION_REQUIRED: 'Enter the current account password to confirm deletion.',
  VALIDATION_FAILED: 'Check the required fields and try again.',
  MALFORMED_REQUEST: 'One or more fields have an invalid format.',
  NOT_FOUND: 'This record is unavailable in your account.',
  STALE_REVISION: 'This record changed. Refresh the latest version before retrying.',
  STALE_LEDGER_REVISION: 'The transaction changed. Refresh its latest revision before retrying.',
  POSSIBLE_DUPLICATE: 'A similar transaction is already in the ledger. Review the row before marking it distinct or excluding it.',
  REFERENCE_CONFLICT: 'A reference already exists with different transaction details. Review the conflicting row.',
  ROWS_NEED_REVIEW: 'Correct or exclude each unresolved row before confirming.',
  COVERAGE_HAS_EXCLUSIONS: 'Coverage cannot be complete when rows are excluded.',
  ROW_OUTSIDE_PERIOD: 'An accepted row falls outside the statement period.',
  PERIOD_REQUIRED: 'Complete coverage requires both statement dates.',
  INVALID_PERIOD: 'Supply both dates, with the end date after the start.',
  INVALID_CYCLE_ANCHOR: 'Use a billing-cycle start date that matches the policy anchor.',
  INVALID_CYCLE_OR_AS_OF: 'Use a valid cycle start and an as-of date within or after that cycle.',
  UNSUPPORTED_FORMAT: 'Choose a supported text PDF, CSV or XLSX file.',
  INVALID_OR_UNSUPPORTED_STATEMENT: 'The file could not be parsed. Check the supported layout and try again.',
  UPLOAD_LIMIT: 'Choose a file of 10 MB or less.',
  EMPTY_UPLOAD: 'The selected file is empty.',
  SHARED_TRANSACTION_SOURCE: 'Another import shares this statement’s transaction evidence. The full card can be deleted in Settings.',
  REFUND_ALREADY_TRACKED: 'This purchase already has a refund expectation.',
  INVALID_REFUND_AMOUNT_OR_PURCHASE: 'Enter an amount greater than zero and no higher than the original purchase.',
  INVALID_REFUND_DEADLINE: 'A deadline needs a timing basis and cannot precede the purchase.',
  INVALID_TRANSACTION: 'Check the transaction dates, amount, sign and reference.',
  OVERLAPPING_RULE_PERIOD: 'An approved rule already covers part of this period.',
  RULE_ALREADY_EXISTS: 'This product already has a rule set. Open it to add a version.',
  ISSUER_TERMS_NOT_VERIFIED: 'Issuer approval is unavailable until the source terms are verified.',
  RECONCILIATION_STALE: 'The source data changed. Run the cycle again before preparing a draft or report.',
  INVALID_SCHEDULE_ZONE: 'Choose a valid IANA time zone such as Asia/Kolkata.',
  INVALID_MERCHANT_SEARCH: 'Enter a merchant search term of up to 80 characters.',
  FILTER_REQUIRED: 'Select a card to narrow the number of published findings.',
  REPORT_EMPTY: 'This cycle has no findings to export.',
  REPORT_LIMIT: 'This cycle contains too many findings to export. The findings remain available for review.',
  OVERDUE_SHORTFALL_REQUIRED: 'Select a current overdue shortfall with enough supporting evidence.',
  DATA_UNAVAILABLE: 'The backend is temporarily unavailable. Try again shortly.',
};

export class ApiError extends Error {
  constructor(readonly status: number, readonly code: string, readonly fields: string[] = []) {
    super(messages[code] ?? (status >= 500 ? 'The server could not complete this request. Try again.' :
      code === 'NETWORK' ? 'The service could not be reached. Check the connection and try again.' :
      'The request could not be completed. Check the details and try again.'));
  }
}

export function errorMessage(error: unknown) {
  if (error instanceof ApiError) return error.fields.length ? error.message + ' Fields: ' + error.fields.join(', ') + '.' : error.message;
  return error instanceof Error ? error.message : 'Something went wrong. Try again.';
}

function problem(status: number, value: unknown) {
  const data = value as { code?: string; errors?: { field?: string }[] } | null;
  return new ApiError(status, data?.code ?? (status === 401 ? 'AUTH_REQUIRED' : 'HTTP_ERROR'),
    data?.errors?.flatMap(item => item.field ? [item.field] : []) ?? []);
}

class Client {
  private token: { header: string; value: string } | null = null;
  onExpired: () => void = () => {};

  async session(signal?: AbortSignal) {
    const session = await this.request<Session>('/session', { signal });
    this.token = { header: session.csrfHeader, value: session.csrfToken };
    return session;
  }

  async login(login: string, password: string) {
    await this.session();
    await this.write('/session', 'POST', { login, password }, true);
    return this.session();
  }

  async logout() {
    await this.write('/session', 'DELETE');
    this.token = null;
  }

  get<T>(path: string, signal?: AbortSignal) { return this.request<T>(path, { signal }); }

  async write<T>(path: string, method: 'POST' | 'PUT' | 'PATCH' | 'DELETE', body?: unknown, login = false, extra?: HeadersInit, signal?: AbortSignal) {
    if (!this.token) await this.session();
    const headers = new Headers(extra);
    if (this.token) headers.set(this.token.header, this.token.value);
    if (body !== undefined) headers.set('Content-Type', 'application/json');
    try {
      return await this.request<T>(path, { method, headers, signal, body: body === undefined ? undefined : JSON.stringify(body) }, login);
    } catch (error) {
      if (error instanceof ApiError && error.status === 403 && error.code === 'ACCESS_DENIED' && !login) {
        const state = await this.session();
        if (!state.authenticated) {
          this.expire();
          throw new ApiError(401, 'AUTH_REQUIRED');
        }
      }
      throw error;
    }
  }

  async changePassword(currentPassword: string, newPassword: string) {
    await this.write<void>('/session/password', 'PUT', { currentPassword, newPassword });
    this.expire();
  }

  async downloadReport(run: string, format: 'PDF' | 'CSV') {
    const query = new URLSearchParams({ runId: run, format });
    const response = await this.fetchResponse('/reports/reconciliation?' + query, {});
    if (!response.ok) {
      if (response.status === 401) this.expire();
      throw problem(response.status, await response.json().catch(() => null));
    }
    const expected = format === 'PDF' ? 'application/pdf' : 'text/csv';
    if (response.headers.get('content-type')?.split(';')[0] !== expected) throw new ApiError(502, 'HTTP_ERROR');
    const url = URL.createObjectURL(await response.blob());
    const link = document.createElement('a');
    link.href = url;
    link.download = 'cashback-detective-reconciliation.' + format.toLowerCase();
    document.body.append(link);
    link.click();
    link.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  private expire() {
    this.token = null;
    this.onExpired();
  }

  private async fetchResponse(path: string, init: RequestInit): Promise<Response> {
    try {
      return await fetch(ROOT + path, { ...init, credentials: 'same-origin', cache: 'no-store' });
    } catch (error) {
      if (init.signal?.aborted) throw error;
      throw new ApiError(0, 'NETWORK');
    }
  }

  private async request<T>(path: string, init: RequestInit, login = false): Promise<T> {
    const response = await this.fetchResponse(path, init);
    if (response.status === 204) return undefined as T;
    const value: unknown = await response.json().catch(() => null);
    if (!response.ok) {
      if (response.status === 401 && !login) this.expire();
      throw problem(response.status, value);
    }
    if (value == null) throw new ApiError(502, 'HTTP_ERROR');
    return value as T;
  }

  async upload(card: string, body: FormData, progress: (percent: number) => void) {
    if (!this.token) await this.session();
    const token = this.token;
    try {
      return await new Promise<{ statement: Statement; duplicate: boolean }>((resolve, reject) => {
        const xhr = new XMLHttpRequest();
        xhr.open('POST', ROOT + '/cards/' + card + '/statements');
        xhr.responseType = 'json';
        xhr.timeout = 60_000;
        if (token) xhr.setRequestHeader(token.header, token.value);
        xhr.upload.onprogress = event => {
          if (event.lengthComputable) progress(Math.round(event.loaded / event.total * 100));
        };
        xhr.onload = () => {
          if (xhr.status === 200 || xhr.status === 202) {
            if (!xhr.response) { reject(new ApiError(502, 'HTTP_ERROR')); return; }
            resolve({ statement: xhr.response as Statement, duplicate: xhr.status === 200 });
          } else reject(problem(xhr.status, xhr.response));
        };
        xhr.onerror = xhr.ontimeout = () => reject(new ApiError(0, 'NETWORK'));
        xhr.send(body);
      });
    } catch (error) {
      if (error instanceof ApiError && (error.status === 401 ||
        (error.status === 403 && error.code === 'ACCESS_DENIED' && !(await this.session()).authenticated))) {
        this.expire();
        throw new ApiError(401, 'AUTH_REQUIRED');
      }
      throw error;
    }
  }
}

export const client = new Client();

export async function list<T>(path: string, signal?: AbortSignal): Promise<T[]> {
  const items: T[] = [];
  let cursor: string | null = null;
  const join = path.includes('?') ? '&' : '?';
  const seen = new Set<string>();
  do {
    const page: Page<T> = await client.get(path + join + 'size=100' + (cursor ? '&cursor=' + encodeURIComponent(cursor) : ''), signal);
    items.push(...page.items);
    cursor = page.nextCursor;
    if (cursor && seen.has(cursor)) throw new ApiError(502, 'HTTP_ERROR');
    if (cursor) seen.add(cursor);
  } while (cursor);
  return items;
}

export const api = {
  startDemo: () => client.write<{ cardId: string }>('/demo/start', 'POST'),
  resetDemo: () => client.write<{ cardId: string }>('/demo/reset', 'POST'),
  demoImport: () => client.write<Statement>('/demo/import', 'POST'),
  confirmDemoImport: () => client.write<Statement>('/demo/confirm', 'POST'),
  changePassword: (currentPassword: string, newPassword: string) =>
    client.changePassword(currentPassword, newPassword),
  schedule: (card: string, signal?: AbortSignal) => client.get<AutomationSchedule>(`/cards/${card}/schedule`, signal),
  saveSchedule: (card: string, input: ScheduleInput) => client.write<AutomationSchedule>(`/cards/${card}/schedule`, 'PUT', input),
  cards: (signal?: AbortSignal) => list<Card>('/cards', signal),
  card: (input: Pick<Card, 'productKey' | 'nickname' | 'lastFour'>) => client.write<Card>('/cards', 'POST', input),
  deleteCard: (id: string, password: string) => client.write<void>('/cards/' + id, 'DELETE', { password }),
  statements: (card: string, signal?: AbortSignal) => list<Statement>(`/cards/${card}/statements`, signal),
  statement: (id: string, signal?: AbortSignal) => client.get<Statement>('/statements/' + id, signal),
  rows: (id: string, signal?: AbortSignal) => list<ReviewRow>(`/statements/${id}/rows`, signal),
  review: (id: string, row: string, revision: number, entry: Entry | null, exclude: boolean) =>
    client.write<Statement>(`/statements/${id}/rows/${row}`, 'PATCH', { revision, entry, exclude }),
  confirm: (id: string, revision: number, coverageComplete: boolean, distinctRows: string[]) =>
    client.write<Statement>(`/statements/${id}/confirm`, 'POST', { revision, coverageComplete, distinctRows }),
  discard: (id: string, password?: string) => client.write<void>('/statements/' + id, 'DELETE', password ? { password } : undefined),
  transactions: (card: string, signal?: AbortSignal) => list<Transaction>(`/cards/${card}/transactions`, signal),
  correction: (id: string, revision: number, entry: Entry, reason: string) =>
    client.write<Transaction>('/transactions/' + id, 'PATCH', { revision, entry, reason }),
  classification: (card: string, transaction: Transaction, data: { merchant: string | null; category: string | null; excluded: boolean; evidence: string }) =>
    client.write(`/cards/${card}/transactions/${transaction.id}/classification`, 'PUT', { ledgerRevision: transaction.revision, ...data }),
  rules: (signal?: AbortSignal) => client.get<Rule[]>('/rules', signal),
  rule: (productKey: Product) => client.write<Rule>('/rules', 'POST', { productKey }),
  versions: (id: string, signal?: AbortSignal) => client.get<Version[]>(`/rules/${id}/versions`, signal),
  version: (id: string, input: VersionInput) => client.write<Version>(`/rules/${id}/versions`, 'POST', input),
  approve: (rule: string, version: string, reviewNote: string) =>
    client.write<Version>(`/rules/${rule}/versions/${version}/approval`, 'POST', { reviewNote }),
  refunds: (card: string, signal?: AbortSignal) => list<RefundView>(`/cards/${card}/refunds`, signal),
  refund: (card: string, input: RefundInput & { purchaseId: string }) => client.write<Refund>(`/cards/${card}/refunds`, 'POST', input),
  updateRefund: (id: string, input: RefundInput & { revision: number }) => client.write<Refund>('/refunds/' + id, 'PATCH', input),
  links: (card: string, signal?: AbortSignal) => client.get<CreditLink[]>(`/cards/${card}/credit-links`, signal),
  link: (card: string, credit: string, ledgerRevision: number, revision: number, subjectType: LinkType, subjectKey: string | null, reason: string) =>
    client.write<CreditLink>(`/cards/${card}/credit-links/${credit}`, 'PUT', { ledgerRevision, revision, subjectType, subjectKey, reason }),
  run: (card: string, periodStart: string, periodEndExclusive: string, asOf: string, key = crypto.randomUUID()) =>
    client.write<Run>(`/cards/${card}/runs`, 'POST', { periodStart, periodEndExclusive, asOf }, false, { 'Idempotency-Key': key }),
  results: (run: string, signal?: AbortSignal) => list<Result>(`/runs/${run}/results`, signal),
  result: (id: string, signal?: AbortSignal) => client.get<Result>('/results/' + id, signal),
  merchantMatches: (card: string | null, merchant: string, signal?: AbortSignal) => {
    const query = new URLSearchParams({ merchant });
    if (card) query.set('cardId', card);
    return client.get<string[]>('/dashboard/merchant-matches?' + query, signal);
  },
  dashboard: (card: string | null, cycle: string | null, signal?: AbortSignal) => {
    const query = new URLSearchParams();
    if (card) query.set('cardId', card);
    if (cycle) query.set('cycle', cycle);
    return client.get<DashboardData>('/dashboard?' + query, signal);
  },
  draft: (id: string, signal?: AbortSignal) =>
    client.write<Draft>('/complaint-drafts', 'POST', { resultIds: [id] }, false, undefined, signal),
};

export function statementFile(file: File, start: string, end: string) {
  const types: Record<string, string> = { pdf: 'application/pdf', csv: 'text/csv', xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' };
  const type = types[file.name.split('.').at(-1)?.toLowerCase() ?? ''];
  if (!type) throw new ApiError(415, 'UNSUPPORTED_FORMAT');
  if (file.size > 10_000_000) throw new ApiError(413, 'UPLOAD_LIMIT');
  if (!file.size) throw new ApiError(422, 'EMPTY_UPLOAD');
  if (Boolean(start) !== Boolean(end) || (start && start >= end)) throw new ApiError(422, 'INVALID_PERIOD');
  const body = new FormData();
  body.set('file', new File([file], file.name, { type }));
  if (start && end) {
    body.set('startDate', start);
    body.set('endDateExclusive', end);
  }
  return body;
}
