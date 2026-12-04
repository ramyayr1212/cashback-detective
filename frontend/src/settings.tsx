import { useRef, useState } from 'react';
import { CreditCard, LockKeyhole } from 'lucide-react';
import { api } from './api';
import { Empty, ErrorNotice, Field, Loading, money, Notice, PageHeader, Panel, readableDate, useAction, useLoad } from './ui';
import type { Card, Product, Rule, VersionInput } from './types';

function VersionForm({ rule, onSaved }: { rule: Rule; onSaved: () => void }) {
  const action = useAction();
  const items = (value: FormDataEntryValue | null) => String(value ?? '').split(',').map(item => item.trim()).filter(Boolean);
  return <form className="form-stack" onSubmit={event => {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    void action.run(async () => {
      const rates = Object.fromEntries(items(data.get('rates')).map(pair => {
        const [merchant, rate, extra] = pair.split('=').map(item => item.trim());
        if (!merchant || !rate || extra !== undefined || !/^[0-9]+(\.[0-9]{1,4})?$/.test(rate)) throw new Error('Enter merchant rates as identifier=percentage.');
        return [merchant, rate];
      }));
      const input: VersionInput = {
        effectiveFrom: String(data.get('start')), effectiveToExclusive: String(data.get('end')), source: String(data.get('source')),
        policy: { cycleDay: Number(data.get('anchor')), settlementDays: Number(data.get('settlement')), rounding: String(data.get('rounding')),
          minimumAmount: String(data.get('minimum')), monthlyCap: String(data.get('cap')), defaultPercent: String(data.get('percent')),
          merchantPercents: rates, eligibleCategories: items(data.get('eligible')), excludedCategories: items(data.get('excluded')),
          excludedMerchants: items(data.get('excludedMerchants')) },
      };
      await api.version(rule.id, input); onSaved();
    });
  }}>
    <div className="form-grid">
      <Field label="Effective from"><input type="date" name="start" required /></Field>
      <Field label="Effective to (exclusive)"><input type="date" name="end" required /></Field>
      <Field label="Synthetic source reference" hint="Start with synthetic:"><input name="source" placeholder="synthetic:reviewed-example" required /></Field>
      <Field label="Default percentage"><input name="percent" type="number" min={0} max={100} step="0.0001" required /></Field>
      <Field label="Minimum spend"><input name="minimum" type="number" min={0} step="0.01" required /></Field>
      <Field label="Monthly cap"><input name="cap" type="number" min={0} step="0.01" required /></Field>
      <Field label="Cycle anchor day"><input name="anchor" type="number" min={1} max={28} defaultValue={1} required /></Field>
      <Field label="Settlement days"><input name="settlement" type="number" min={1} max={60} defaultValue={5} required /></Field>
      <Field label="Rounding"><select name="rounding"><option value="HALF_UP">Half up</option><option value="HALF_EVEN">Half even</option>
        <option value="DOWN">Down</option><option value="UP">Up</option><option value="CEILING">Ceiling</option>
        <option value="FLOOR">Floor</option><option value="HALF_DOWN">Half down</option></select></Field>
      <Field label="Merchant overrides" hint="Comma-separated identifier=percentage"><input name="rates" /></Field>
      <Field label="Eligible categories" hint="Comma-separated identifiers"><input name="eligible" /></Field>
      <Field label="Excluded categories" hint="Comma-separated identifiers"><input name="excluded" /></Field>
      <Field label="Excluded merchants" hint="Comma-separated identifiers"><input name="excludedMerchants" /></Field>
    </div>
    <ErrorNotice error={action.error} /><div><button className="button primary" disabled={action.busy}>Save draft version</button></div>
  </form>;
}

function RuleDetail({ rule, curator }: { rule: Rule; curator: boolean }) {
  const source = useLoad(rule.id, signal => api.versions(rule.id, signal));
  const action = useAction();
  const [newVersion, setNewVersion] = useState(false);
  const synthetic = rule.productKey === 'SYNTHETIC';
  return <Panel title={synthetic ? 'Synthetic rules' : 'Flipkart Axis Bank'} subtitle={synthetic ? 'Fictional policy only' : 'Issuer terms unverified'}
    action={synthetic && curator ? <button className="button secondary" onClick={() => setNewVersion(!newVersion)}>
      {newVersion ? 'Close version form' : 'New synthetic version'}</button> : undefined}>
    {newVersion && <VersionForm rule={rule} onSaved={() => { setNewVersion(false); source.reload(); }} />}
    <ErrorNotice error={source.error} retry={source.reload} /><ErrorNotice error={action.error} /><Notice>{action.notice}</Notice>
    {source.loading && <Loading />}
    {source.data?.length === 0 && <Empty title="No versions yet" />}
    <div className="record-list">{source.data?.map(version => <details className="rule-summary" key={version.id}>
      <summary>Version {version.version} · {synthetic ? 'Synthetic' : 'Unverified'} · {version.approved ? 'Approved' : 'Draft'}</summary>
      <p>{readableDate(version.effectiveFrom)} to {readableDate(version.effectiveToExclusive)} (exclusive)</p>
      <p className="evidence-id">{version.source}</p>
      <dl className="facts">
        <div><dt>Default cashback</dt><dd>{version.policy.defaultPercent}%</dd></div>
        <div><dt>Monthly cap</dt><dd>{money(version.policy.monthlyCap)}</dd></div>
        <div><dt>Minimum spend</dt><dd>{money(version.policy.minimumAmount)}</dd></div>
        <div><dt>Settlement</dt><dd>{version.policy.settlementDays} days after cycle close</dd></div>
        <div><dt>Cycle anchor</dt><dd>Day {version.policy.cycleDay}</dd></div>
        <div><dt>Rounding</dt><dd>{version.policy.rounding.toLowerCase().replaceAll('_', ' ')}</dd></div>
        <div><dt>Eligible categories</dt><dd>{version.policy.eligibleCategories.join(', ') || 'Unrestricted'}</dd></div>
        <div><dt>Exclusions</dt><dd>{[...version.policy.excludedCategories, ...version.policy.excludedMerchants].join(', ') || 'None'}</dd></div>
        <div><dt>Merchant overrides</dt><dd>{Object.entries(version.policy.merchantPercents).map(([key, value]) => `${key} ${value}%`).join(', ') || 'None'}</dd></div>
      </dl>
      {curator && synthetic && !version.approved && <form className="form-stack" onSubmit={event => {
        event.preventDefault();
        const data = new FormData(event.currentTarget);
        void action.run(async () => {
          await api.approve(rule.id, version.id, String(data.get('note'))); source.reload();
          action.setNotice('Synthetic rule approved.');
        });
      }}><Field label="Synthetic review note"><input name="note" maxLength={200} required /></Field>
        <div><button className="button primary" disabled={action.busy}>Approve synthetic version</button></div></form>}
    </details>)}</div>
  </Panel>;
}

export function Rules({ curator }: { curator: boolean }) {
  const source = useLoad('rules', api.rules);
  const action = useAction();
  return <>
    <PageHeader title="Reward rules" description="Review the version, effective dates and source used in reconciliation." />
    <Notice>Flipkart Axis Bank terms are unverified. Synthetic policies apply only to the separate synthetic product.</Notice>
    <ErrorNotice error={source.error} retry={source.reload} /><ErrorNotice error={action.error} />
    {source.loading && <Loading />}
    {source.data && <>
      {curator && !source.data.some(rule => rule.productKey === 'SYNTHETIC') && <Panel title="Create a synthetic rule set">
        <button className="button primary" disabled={action.busy} onClick={() => void action.run(async () => { await api.rule('SYNTHETIC'); source.reload(); })}>Create synthetic rule set</button>
      </Panel>}
      {!source.data.length && !curator && <Panel title="Rule availability"><Empty title="No rule sets in this workspace">
        A curator can create and approve synthetic versions.</Empty></Panel>}
      {source.data.map(rule => <RuleDetail rule={rule} curator={curator} key={rule.id} />)}
    </>}
  </>;
}

export function Settings({ cards, refresh, onSelect, onLogout }: {
  cards: Card[]; refresh: () => void; onSelect: (id: string) => void; onLogout: () => Promise<void>;
}) {
  const action = useAction();
  const [deleting, setDeleting] = useState('');
  const deletionTrigger = useRef<HTMLButtonElement>(null);

  function cancelDeletion() {
    setDeleting('');
    deletionTrigger.current?.focus();
  }
  return <>
    <PageHeader title="Settings" description="Manage cards, your local session and statement privacy." />
    <Panel title="Cards" subtitle="Use a nickname and, optionally, the last four digits.">
      <ErrorNotice error={action.error} /><Notice>{action.notice}</Notice>
      <form className="form-stack" onSubmit={event => {
        event.preventDefault();
        const form = event.currentTarget;
        const data = new FormData(form);
        void action.run(async () => {
          const card = await api.card({ productKey: String(data.get('product')) as Product, nickname: String(data.get('nickname')),
            lastFour: String(data.get('lastFour') || '') || null });
          form.reset(); onSelect(card.id); refresh(); action.setNotice('Card added.');
        });
      }}>
        <div className="form-grid">
          <Field label="Card product"><select name="product"><option value="SYNTHETIC">Synthetic test card</option><option value="FLIPKART_AXIS">Flipkart Axis Bank · rules unverified</option></select></Field>
          <Field label="Nickname"><input name="nickname" maxLength={80} required /></Field>
          <Field label="Last four digits"><input name="lastFour" inputMode="numeric" maxLength={4} pattern="[0-9]{4}" /></Field>
        </div>
        <div><button className="button primary" disabled={action.busy}><CreditCard size={17} aria-hidden />Add card</button></div>
      </form>
      <div className="record-list settings-cards">{cards.map(card => <div className="review-row" key={card.id}>
        <div className="review-line"><div><strong>{card.nickname}</strong><p>{card.productKey === 'SYNTHETIC' ? 'Synthetic' : 'Issuer rules unverified'}
          {card.lastFour ? ' · •••• ' + card.lastFour : ''}</p></div>
          <button className="button danger-outline" disabled={action.busy} aria-expanded={deleting === card.id} onClick={event => {
            deletionTrigger.current = event.currentTarget;
            setDeleting(deleting === card.id ? '' : card.id);
          }}>
            {deleting === card.id ? 'Close deletion' : 'Review card deletion'}</button></div>
        {deleting === card.id && <form className="form-stack review-editor" onSubmit={event => {
          event.preventDefault();
          const form = event.currentTarget;
          const data = new FormData(form);
          form.reset();
          void action.run(async () => {
            await api.deleteCard(card.id, String(data.get('password')));
            setDeleting(''); refresh(); action.setNotice('Card and associated records deleted.');
          });
        }}><p>Delete this card and its statements, transactions, refunds and reconciliation results.</p>
          <Field label="Current password"><input name="password" type="password" autoComplete="current-password" maxLength={72} required /></Field>
          <div className="button-row"><button className="button danger" disabled={action.busy}>Delete card</button>
            <button type="button" className="button secondary" onClick={cancelDeletion}>Cancel</button></div></form>}
      </div>)}</div>
    </Panel>
    <ChangePassword />
    <Panel title="Privacy and local account" action={<LockKeyhole size={21} aria-hidden />}>
      <ul className="reason-list"><li>Use synthetic documents in demos and development.</li><li>Uploaded originals are removed after processing. Confirmed data stays in the local database.</li>
        <li>Card deletion requires the current password. Whole-account deletion is unavailable.</li></ul>
      <ErrorNotice error={action.error} />
      <button className="button secondary" disabled={action.busy} onClick={() => void action.run(onLogout)}>Sign out of this session</button>
    </Panel>
  </>;
}


function ChangePassword() {
  const action = useAction();
  return <Panel title="Change password" subtitle="Save a new password to end all existing sessions.">
    <form className="form-stack" onSubmit={event => {
      event.preventDefault();
      const form = event.currentTarget;
      const data = new FormData(form);
      void action.run(async () => {
        await api.changePassword(String(data.get('current')), String(data.get('replacement')));
        form.reset();
      });
    }}>
      <div className="form-grid">
        <Field label="Current account password"><input name="current" type="password" autoComplete="current-password" required maxLength={72} /></Field>
        <Field label="New account password" hint="Use at least 16 characters."><input name="replacement" type="password"
          autoComplete="new-password" required minLength={16} maxLength={72} /></Field>
      </div>
      <ErrorNotice error={action.error} />
      <div><button className="button secondary" disabled={action.busy}>Change password</button></div>
    </form>
  </Panel>;
}
