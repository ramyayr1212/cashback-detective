import statementSource from '../../fixtures/synthetic/reconciliation/statement.csv?raw';
import policySource from '../../fixtures/synthetic/reconciliation/policy.json?raw';
import { api, client, statementFile } from './api';
import { nextMonth } from './ui';
import type { Card, Product, Transaction, VersionInput } from './types';

export const demoNames = { SYNTHETIC: 'Harbor · Synthetic demo', FLIPKART_AXIS: 'Unverified policy · Synthetic data' };
export function isDemo(card: Card | undefined) {
  return !!card && (card.productKey === 'SYNTHETIC' || card.nickname === demoNames.FLIPKART_AXIS);
}

async function getCard(productKey: Product) {
  const nickname = demoNames[productKey];
  return (await api.cards()).find(card => card.productKey === productKey && card.nickname === nickname) ??
    api.card({ productKey, nickname, lastFour: null });
}

async function importDemo(card: Card) {
  const file = new File([statementSource], 'statement.csv', { type: 'text/csv' });
  const upload = await client.upload(card.id, statementFile(file, '2026-01-01', '2026-06-07'), () => {});
  let statement = upload.statement;
  for (let attempt = 0; statement.state === 'QUEUED' && attempt < 45; attempt++) {
    await new Promise(resolve => setTimeout(resolve, 400));
    statement = await api.statement(statement.id);
  }
  if (statement.state === 'PREVIEW') await api.confirm(statement.id, statement.revision, true, []);
  else if (statement.state !== 'CONFIRMED') throw new Error('The synthetic import could not finish. Check the statement status and try again.');
  return api.transactions(card.id);
}

const refunds = [
  { purchase: 'DEMO_REFUND_FULL', credit: 'DEMO_CREDIT_FULL', amount: '800.00', due: '2026-01-25' },
  { purchase: 'DEMO_REFUND_PARTIAL', credit: 'DEMO_CREDIT_PART', amount: '500.00', due: '2026-02-20' },
  { purchase: 'DEMO_REFUND_DELAY', credit: null, amount: '350.00', due: '2026-02-22' },
];

function classify(transaction: Transaction) {
  const reference = transaction.entry.issuerReference ?? '';
  const merchant = reference.startsWith('DEMO_REFUND') ? 'returns' : reference === 'DEMO_MAR_PART' ? 'nova' :
    reference === 'DEMO_EXCLUDED' ? 'bills' : 'harbor';
  return { merchant, category: merchant === 'returns' ? 'refund-desk' : merchant === 'bills' ? 'bills' : 'retail',
    excluded: false, evidence: 'Synthetic demonstration classification' };
}

export async function seedDemo(progress: (message: string) => void) {
  progress('Checking the synthetic policy…');
  const input = JSON.parse(policySource) as VersionInput;
  const rule = (await api.rules()).find(item => item.productKey === 'SYNTHETIC') ?? await api.rule('SYNTHETIC');
  const versions = await api.versions(rule.id);
  const version = versions.find(item => item.source === input.source && item.effectiveFrom === input.effectiveFrom) ??
    await api.version(rule.id, input);
  if (!version.approved) await api.approve(rule.id, version.id, 'Reviewed fictional demonstration fixture');

  progress('Importing and reviewing fictional statement rows…');
  const card = await getCard('SYNTHETIC');
  const transactions = await importDemo(card);
  const byReference = new Map(transactions.map(item => [item.entry.issuerReference, item]));
  for (const tx of transactions.filter(item => item.entry.kind === 'PURCHASE' && item.entry.issuerReference?.startsWith('DEMO_'))) {
    await api.classification(card.id, tx, classify(tx));
  }
  const cases = await api.refunds(card.id);
  const links = await api.links(card.id);
  for (const fixture of refunds) {
    const purchase = byReference.get(fixture.purchase);
    if (!purchase) throw new Error('A synthetic purchase is unavailable in the imported ledger.');
    const refund = cases.find(item => item.expectation.purchaseId === purchase.id)?.expectation ??
      await api.refund(card.id, { purchaseId: purchase.id, expectedAmount: fixture.amount,
        dueOn: fixture.due, timingBasis: 'USER_ENTERED', evidence: 'Synthetic return acknowledgment' });
    const credit = fixture.credit ? byReference.get(fixture.credit) : undefined;
    if (credit && !links.some(link => link.creditId === credit.id)) {
      await api.link(card.id, credit.id, credit.revision, 0, 'REFUND', refund.id, 'Synthetic refund receipt');
    }
  }

  progress('Reconciling five billing cycles…');
  for (const [start, asOf] of [
    ['2026-01-01', '2026-02-06'], ['2026-02-01', '2026-03-06'], ['2026-03-01', '2026-04-06'],
    ['2026-04-01', '2026-05-03'], ['2026-05-01', '2026-06-06'],
  ]) {
    await api.run(card.id, start, nextMonth(start), asOf);
  }
  progress('Checking the unverified-policy case…');
  const unverified = await getCard('FLIPKART_AXIS');
  await importDemo(unverified);
  await api.run(unverified.id, '2026-02-01', '2026-03-01', '2026-03-06');
  return card.id;
}
