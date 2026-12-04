export type Status = 'MATCHED' | 'PENDING' | 'POTENTIAL_DISCREPANCY' | 'INSUFFICIENT_INFORMATION';
export type Kind = 'PURCHASE' | 'CASHBACK_CREDIT' | 'REFUND_CREDIT' | 'REVERSAL' | 'OTHER';
export type Product = 'SYNTHETIC' | 'FLIPKART_AXIS';
export type Timing = 'DOCUMENTED' | 'USER_ENTERED' | 'UNKNOWN';
export type Subject = 'CASHBACK' | 'REFUND';
export type LinkType = Subject | 'PURCHASE_ADJUSTMENT' | 'EXCLUDED';
export type Money = string;
export type Page<T> = { items: T[]; nextCursor: string | null };
export type Session = { authenticated: boolean; csrfToken: string; csrfHeader: string; canCurate?: boolean; syntheticDemo?: boolean };
export type Card = { id: string; productKey: Product; nickname: string; lastFour: string | null; currency: 'INR' };
export type Entry = {
  postedOn: string; purchaseOn: string | null; description: string; signedAmount: Money; kind: Kind;
  issuerReference: string | null;
};
export type Transaction = { id: string; revision: number; sourceRowId: string; entry: Entry };
export type ReviewRow = { id: string; locator: string; entry: Entry | null; warning: string | null; excluded: boolean; transactionId: string | null };
export type Statement = {
  id: string; cardId: string; format: 'CSV' | 'PDF' | 'XLSX'; state: 'QUEUED' | 'PREVIEW' | 'FAILED' | 'CONFIRMED';
  warning: string | null; startDate: string | null; endDateExclusive: string | null; coverageComplete: boolean;
  revision: number; rowCount: number;
};
export type Period = { start: string; endExclusive: string };
export type Policy = {
  cycleDay: number; settlementDays: number; rounding: string; minimumAmount: Money; monthlyCap: Money; defaultPercent: Money;
  merchantPercents: Record<string, string | number>; eligibleCategories: string[]; excludedCategories: string[]; excludedMerchants: string[];
};
export type Rule = { id: string; productKey: Product };
export type VersionInput = { effectiveFrom: string; effectiveToExclusive: string; source: string; policy: Policy };
export type Version = VersionInput & { id: string; ruleId: string; version: number; approved: boolean; reviewNote: string | null };
export type Credit = { transactionId: string; revision: number; sourceRowId: string; postedOn: string; amount: Money };
export type Calculation = {
  transactionId: string; revision: number; sourceRowId: string; postedOn: string; ruleVersionId: string | null;
  ruleSource: string | null; exclusion: string | null; originalAmount: Money; adjustmentAmount: Money;
  eligibleAmount: Money | null; percent: string | null; rawCashback: Money | null; roundedCashback: Money | null;
  monthlyCap: Money | null; capRemainingBefore: Money | null; expectedCashback: Money | null; adjustments: Credit[];
};
export type RefundInput = { expectedAmount: Money; dueOn: string | null; timingBasis: Timing; evidence: string };
export type Refund = RefundInput & { id: string; purchaseId: string; revision: number };
export type Result = {
  id: string; runId: string; cardId: string; cycle: Period; asOf: string; subjectType: Subject; subjectKey: string;
  status: Status; reasonCodes: string[]; windowStart: string | null; deadline: string | null; currency: 'INR';
  expectedAmount: Money | null; creditedAmount: Money; difference: Money | null; calculations: Calculation[];
  credits: Credit[]; reviewCandidates: Credit[]; coverageStatementIds: string[]; ruleVersions: Version[];
  refund: Refund | null; purchaseSourceRowId: string | null; purchasePostedOn: string | null;
};
export type RefundView = { expectation: Refund; latestResult: Result | null };
export type CreditLink = { creditId: string; ledgerRevision: number; subjectType: LinkType; subjectKey: string | null; revision: number; reason: string };
export type Run = { id: string; cardId: string; cycle: Period; asOf: string; state: string; counts: Partial<Record<Status, number>> };
export type Totals = { expectedAmount: Money; creditedAmount: Money; unknownExpected: number; counts: Partial<Record<Status, number>> };
export type DashboardData = { currency: string; cashback: Totals; refunds: Totals; currentRunIds: string[] };
export type Draft = { subject: string; body: string; evidence: { resultId: string; runId: string; subjectType: Subject; statementIds: string[]; purchaseRows: string[]; confirmedCredits: Credit[] }[] };

export type ScheduleInput = { enabled: boolean; zoneId: string; monthlyDay: number; localTime: string };
export type ScheduleExecution = {
  scheduledAt: string; attempt: number; finishedAt: string; cycleStart: string; cycleEndExclusive: string;
  asOf: string; status: 'SUCCEEDED' | 'FAILED' | 'INSUFFICIENT_INFORMATION'; errorCode: string | null; runId: string | null;
};
export type AutomationSchedule = ScheduleInput & {
  nextRunAt: string | null; nextRetryAt: string | null; lastExecution: ScheduleExecution | null; history: ScheduleExecution[];
};
