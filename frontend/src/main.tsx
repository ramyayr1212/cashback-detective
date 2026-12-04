import { StrictMode, useEffect, useRef, useState, useSyncExternalStore } from 'react';
import { createRoot } from 'react-dom/client';
import {
  ArrowDownToLine, ArrowRight, ChartNoAxesCombined, CircleHelp, CreditCard, FileStack, Flag, LayoutDashboard,
  LogOut, Menu, RotateCcw, ShieldCheck, Upload, X,
} from 'lucide-react';
import { api, client } from './api';
import { seedDemo, isDemo, demoNames } from './demo';
import { Dashboard, emptyDashboardFilters } from './dashboard';
import { Statements, StatementReview, Ledger } from './statements';
import { Analysis, Discrepancies, ResultDetail, Refunds, Complaint } from './reconciliation';
import { Rules, Settings } from './settings';
import { Brand, Empty, ErrorNotice, Field, Loading, Notice, PageHeader, Panel, useAction, useLoad } from './ui';
import type { Session } from './types';
import './styles.css';

function currentRoute() { return window.location.hash.slice(1) || '/'; }
function subscribe(listener: () => void) {
  window.addEventListener('hashchange', listener);
  return () => window.removeEventListener('hashchange', listener);
}
export function go(path: string) { window.location.hash = path; }

const nav = [
  { to: '/dashboard', label: 'Overview', icon: LayoutDashboard },
  { to: '/statements', label: 'Statements', icon: FileStack },
  { to: '/cashback', label: 'Cashback', icon: ChartNoAxesCombined },
  { to: '/refunds', label: 'Refunds', icon: RotateCcw },
  { to: '/discrepancies', label: 'Discrepancies', icon: Flag },
  { to: '/rules', label: 'Reward rules', icon: ShieldCheck },
  { to: '/settings', label: 'Settings', icon: CreditCard },
];

function Landing({ authenticated, syntheticDemo }: { authenticated: boolean; syntheticDemo?: boolean }) {
  return <div className="landing">
    <a className="skip-link" href="#main-content" onClick={event => { event.preventDefault(); document.getElementById('main-content')?.focus(); }}>Skip to content</a>
    <header className="landing-top"><a href="#/" aria-label="Cashback Detective home"><Brand /></a>
      <a className="button secondary" href={authenticated ? '#/dashboard' : syntheticDemo ? '#/demo' : '#/sign-in'}>{authenticated ? 'Go to overview' : syntheticDemo ? 'Enter demo' : 'Sign in'}<ArrowRight size={16} aria-hidden /></a></header>
    <main id="main-content" tabIndex={-1}>
      {syntheticDemo && <div className="demo-banner"><ShieldCheck size={15} aria-hidden /> Synthetic demonstration <span>Fictional data only. Personal uploads are disabled.</span></div>}
      <section className="landing-hero">
        <div className="landing-copy"><span className="eyebrow"><ShieldCheck size={16} aria-hidden /> Statement reconciliation</span>
          <h1>Know where your<br /> rewards stand.</h1>
          <p>Compare what your card should have credited with what appears on your statements. Follow refunds and review the evidence behind each finding.</p>
          <div className="landing-actions"><a className="button primary large" href="#/demo">Open synthetic demo<ArrowRight size={18} aria-hidden /></a>
            <a className="button secondary large" href={authenticated ? '#/statements' : '#/sign-in'}>Review a statement</a></div>
        </div>
        <div className="landing-visual" aria-label="Statement reconciliation workflow">
          <span className="visual-grid" aria-hidden />
          <div className="visual-card"><span className="visual-icon"><FileStack aria-hidden /></span><div><strong>Statement evidence</strong><small>Review purchases and credits</small></div></div>
          <div className="visual-card"><span className="visual-icon"><ChartNoAxesCombined aria-hidden /></span><div><strong>Expected vs. credited</strong><small>Apply the applicable rule</small></div></div>
          <div className="visual-card"><span className="visual-icon"><CircleHelp aria-hidden /></span><div><strong>Results with explanations</strong><small>See what needs review</small></div></div>
        </div>
      </section>
      <section className="landing-steps" aria-label="How it works">
        <article><Upload aria-hidden /><h2>Import and review</h2><p>Add a supported PDF, CSV or Excel statement and verify the extracted transactions.</p></article>
        <article><ChartNoAxesCombined aria-hidden /><h2>Compare your credits</h2><p>See earned rewards, posted credits, settlement windows and refund timelines.</p></article>
        <article><ArrowDownToLine aria-hidden /><h2>Review your options</h2><p>Use the evidence to investigate a discrepancy or copy a masked complaint draft.</p></article>
      </section>
    </main>
  </div>;
}

function SignIn({ after, expired, onLogin }: { after: string; expired: boolean; onLogin: (s: Session) => void }) {
  const action = useAction();
  return <main className="auth-layout">
    <a className="auth-brand" href="#/" aria-label="Cashback Detective home"><Brand /></a>
    <div className="auth-card panel">
      <span className="auth-icon"><ShieldCheck size={24} aria-hidden /></span>
      <h1>Sign in</h1>
      <p>{after === '/demo' ? 'Sign in to your local workspace to open the synthetic demo.' : 'Use your local Cashback Detective account.'}</p>
      {expired && <Notice>Your session ended. Please sign in again.</Notice>}
      <form className="form-stack" onSubmit={event => {
        event.preventDefault();
        const data = new FormData(event.currentTarget);
        void action.run(async () => {
          onLogin(await client.login(String(data.get('login') ?? ''), String(data.get('password') ?? '')));
          go(after);
        });
      }}>
        <Field label="Login"><input name="login" autoComplete="username" required maxLength={100} /></Field>
        <Field label="Password"><input name="password" type="password" autoComplete="current-password" required maxLength={72} /></Field>
        <ErrorNotice error={action.error} />
        <button type="submit" className="button primary" disabled={action.busy}>{action.busy ? 'Signing in…' : 'Sign in'}<ArrowRight size={16} aria-hidden /></button>
      </form>
    </div>
  </main>;
}

function Demo({ curator, onReady }: { curator: boolean; onReady: (id: string) => void }) {
  const action = useAction();
  const [progress, setProgress] = useState('');
  return <>
    <PageHeader title="Synthetic demonstration" description="Explore fictional purchases, statement credits, potential discrepancies and an unverified-policy case." />
    <Panel title="Load the synthetic workspace">
      <p className="body-copy">The demo imports the repository’s fictional fixtures and runs them through the same reconciliation API. Results use an explicitly synthetic policy. A separate card shows what happens when no issuer policy is verified.</p>
      {curator ? <button className="button primary" disabled={action.busy} onClick={() => void action.run(async () => {
        try { onReady(await seedDemo(setProgress)); } finally { setProgress(''); }
      })}>{action.busy ? 'Preparing demo…' : 'Load synthetic demo'}<ArrowRight size={17} aria-hidden /></button> :
        <Notice>A local curator account is required to load the demo policy. Ask the workspace operator to enable curator access.</Notice>}
      {progress && <Loading>{progress}</Loading>}
      <ErrorNotice error={action.error} />
    </Panel>
  </>;
}

function DemoEntry({ onReady }: { onReady: (state: Session) => void }) {
  const action = useAction();
  return <main className="auth-layout"><div className="auth-card panel">
    <Brand />
    <h1>Synthetic demonstration</h1>
    <p>Open a private, temporary workspace with fictional statements and reconciliation results. Personal uploads are disabled.</p>
    <button type="button" className="button primary" disabled={action.busy} onClick={() => void action.run(async () => {
      await api.startDemo();
      onReady(await client.session());
    })}>{action.busy ? 'Preparing synthetic workspace…' : 'Start synthetic demo'}</button>
    <ErrorNotice error={action.error} />
  </div></main>;
}

function CompetitionDemo({ onReset, onPractice }: {
  onReset: (id: string) => void; onPractice: (cardId: string, statementId: string) => void;
}) {
  const action = useAction();
  const [reset, setReset] = useState(false);
  const [confirmedImport, setConfirmedImport] = useState('');
  const resetTrigger = useRef<HTMLButtonElement>(null);
  return <>
    <PageHeader title="Synthetic demonstration" description="This workspace uses fictional fixtures. Explore results or practise reviewing a bundled import." />
    <Panel title="Practice statement import">
      <p>The server supplies a fixed synthetic CSV. Review the rows, then confirm them on the practice card.</p>
      <button type="button" className="button primary" disabled={action.busy} onClick={() => void action.run(async () => {
        const result = await api.demoImport();
        if (result.state === 'CONFIRMED') {
          setConfirmedImport(result.id);
          action.setNotice('This bundled statement is already confirmed. No duplicate rows were added.');
          return;
        }
        onPractice(result.cardId, result.id);
      })}>Preview bundled statement</button>
      <Notice>{action.notice}</Notice>
      {confirmedImport && <a className="inline-link" href={'#/statements/' + confirmedImport}>Open confirmed bundled import</a>}
    </Panel>
    <Panel title="Reset your demo workspace">
      <p>Reset removes the cards, reports and schedules in this temporary workspace and reloads its fictional examples.</p>
      {reset ? <div className="button-row">
        <button type="button" className="button danger" disabled={action.busy} onClick={() => void action.run(async () => {
          const result = await api.resetDemo();
          onReset(result.cardId);
        })}>Confirm demo reset</button>
        <button type="button" className="button secondary" onClick={() => {
          setReset(false);
          requestAnimationFrame(() => resetTrigger.current?.focus());
        }}>Cancel</button>
      </div> : <button ref={resetTrigger} type="button" className="button secondary" onClick={() => setReset(true)}>Review demo reset</button>}
      {action.busy && <Loading>Preparing fictional records…</Loading>}
      <ErrorNotice error={action.error} />
    </Panel>
  </>;
}

function Workspace({ route, session, onLogout }: { route: string; session: Session; onLogout: () => Promise<void> }) {
  const cards = useLoad('cards', api.cards, true);
  const [selected, setSelected] = useState<string | null>(null);
  const [allCards, setAllCards] = useState(false);
  const [menu, setMenu] = useState(false);
  const [dashboardFilters, setDashboardFilters] = useState(emptyDashboardFilters);
  const main = useRef<HTMLElement>(null);
  const mobileToggle = useRef<HTMLButtonElement>(null);
  const action = useAction();
  const activeCard = allCards ? undefined : cards.data?.find(item => item.id === selected)
    ?? (session.syntheticDemo ? cards.data?.find(item => item.nickname === demoNames.SYNTHETIC) : undefined)
    ?? cards.data?.[0];
  const activePath = route.split('?')[0];
  useEffect(() => {
    main.current?.focus();
  }, [activePath]);

  const select = (id: string) => {
    setSelected(id || null);
    setAllCards(!id);
    setDashboardFilters(value => ({ ...value, cycle: '' }));
  };
  function closeNavigation() {
    setMenu(false);
    mobileToggle.current?.focus();
  }

  function navigateMobile(path: string) {
    if (route === path) closeNavigation();
    else {
      setMenu(false);
      go(path);
    }
  }

  const links = (mobile = false) => nav.filter(item => !session.syntheticDemo || item.to !== '/settings').map(item => {
    const Icon = item.icon;
    const active = activePath === item.to || activePath.startsWith(item.to + '/');
    return <a key={item.to} href={'#' + item.to} className={active ? 'nav-link active' : 'nav-link'}
      aria-current={active ? 'page' : undefined} onClick={event => {
        if (mobile && !event.metaKey && !event.ctrlKey && !event.shiftKey && !event.altKey) {
          event.preventDefault();
          navigateMobile(item.to);
        }
      }}><Icon size={18} aria-hidden />{item.label}</a>;
  });

  function page() {
    if (activePath === '/dashboard') return <Dashboard card={activeCard} cards={cards.data ?? []} filters={dashboardFilters} onFilters={setDashboardFilters} />;
    if (activePath === '/demo' && session.syntheticDemo) return <CompetitionDemo onReset={id => {
      select(id); cards.reload(); go('/dashboard');
    }} onPractice={(cardId, statementId) => {
      select(cardId); cards.reload(); go('/statements/' + statementId);
    }} />;
    if (activePath === '/demo') return <Demo curator={Boolean(session.canCurate)} onReady={id => { select(id); cards.reload(); go('/dashboard'); }} />;
    if (activePath === '/statements') return <Statements card={activeCard} syntheticDemo={session.syntheticDemo} />;
    if (activePath.startsWith('/statements/')) return <StatementReview id={activePath.split('/')[2]} syntheticDemo={session.syntheticDemo} />;
    if (activePath === '/ledger') return <Ledger card={activeCard} readOnly={session.syntheticDemo} />;
    if (activePath === '/cashback') return <Analysis card={activeCard} />;
    if (activePath === '/refunds') return <Refunds card={activeCard} readOnly={session.syntheticDemo} />;
    if (activePath === '/discrepancies') return <Discrepancies card={activeCard} cards={cards.data ?? []} />;
    if (activePath.startsWith('/results/')) return <ResultDetail id={activePath.split('/')[2]} cards={cards.data ?? []} readOnly={session.syntheticDemo} />;
    if (activePath.startsWith('/complaints/')) return <Complaint id={activePath.split('/')[2]} />;
    if (activePath === '/rules') return <Rules curator={Boolean(session.canCurate)} />;
    if (activePath === '/settings' && !session.syntheticDemo) return <Settings cards={cards.data ?? []} refresh={cards.reload} onSelect={select} onLogout={onLogout} />;
    return <Empty title="Page unavailable"><a className="button secondary" href="#/dashboard">Return to overview</a></Empty>;
  }

  return <div className="workspace">
    <a href="#main-content" className="skip-link" onClick={event => { event.preventDefault(); main.current?.focus(); }}>Skip to content</a>
    <aside className="sidebar">
      <a href="#/dashboard" aria-label="Cashback Detective overview" className="sidebar-brand"><Brand /></a>
      <nav aria-label="Workspace navigation">{links()}</nav>
      <div className="sidebar-bottom"><a className="demo-nav" href="#/demo"><ShieldCheck size={17} aria-hidden />Synthetic demo<ArrowRight size={15} aria-hidden /></a></div>
    </aside>
    <div className="workspace-content">
      <header className="topbar">
        <div className="mobile-brand"><a href="#/dashboard" aria-label="Cashback Detective overview"><Brand /></a></div>
        <div className="topbar-title"><span>Workspace</span><span className="crumb-separator">/</span><strong>{nav.find(item => activePath.startsWith(item.to))?.label ?? 'Review'}</strong></div>
        <div className="topbar-controls">
          <label className="card-selector"><CreditCard size={17} aria-hidden /><span className="sr-only">Active card</span>
            <select value={activeCard?.id ?? ''} onChange={event => select(event.target.value)}>
              <option value="">All cards</option>{cards.data?.map(card => <option value={card.id} key={card.id}>{card.nickname}</option>)}
            </select>
          </label>
          <button className="icon-button desktop-log-out" aria-label="Sign out" title="Sign out" onClick={() => void action.run(onLogout)}><LogOut size={18} aria-hidden /></button>
          <button ref={mobileToggle} className="icon-button mobile-menu" aria-label={menu ? 'Close navigation' : 'Open navigation'} aria-expanded={menu}
            aria-controls={menu ? 'mobile-navigation' : undefined} onClick={() => setMenu(!menu)}>{menu ? <X aria-hidden /> : <Menu aria-hidden />}</button>
        </div>
      </header>
      {menu && <nav className="mobile-navigation" aria-label="Mobile navigation" id="mobile-navigation" onKeyDown={event => {
        if (event.key === 'Escape') {
          event.preventDefault();
          closeNavigation();
        }
      }}>{links(true)}
        <button className="button secondary" onClick={() => navigateMobile('/demo')}>Synthetic demo</button>
        <button className="button secondary" onClick={() => void action.run(onLogout)}>Sign out</button></nav>}
      <main id="main-content" className="content" tabIndex={-1} ref={main}>
        <ErrorNotice error={cards.error} retry={cards.reload} /><ErrorNotice error={action.error} />
        {(session.syntheticDemo || isDemo(activeCard)) && <div className="demo-banner"><ShieldCheck size={15} aria-hidden />
          {session.syntheticDemo ? 'Synthetic demonstration' : 'Synthetic data'} <span>{session.syntheticDemo
            ? 'Fictional data only. Personal uploads are disabled.' : 'Fictional statements and results'}</span></div>}
        {cards.loading && !cards.data ? <Loading>Loading workspace…</Loading> : <div key={activePath}>{page()}</div>}
      </main>
    </div>
  </div>;
}

function App() {
  const route = useSyncExternalStore(subscribe, currentRoute);
  const [session, setSession] = useState<Session>();
  const [error, setError] = useState<unknown>();
  const [expired, setExpired] = useState(false);
  const [returnTo, setReturnTo] = useState('/dashboard');
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    const abort = new AbortController();
    client.session(abort.signal).then(setSession).catch(failure => { if (!abort.signal.aborted) setError(failure); });
    client.onExpired = () => {
      const previous = currentRoute();
      if (previous !== '/' && previous !== '/sign-in') setReturnTo(previous);
      setExpired(true);
      setSession(current => ({ authenticated: false, csrfHeader: '', csrfToken: '', syntheticDemo: current?.syntheticDemo }));
      go('/sign-in');
    };
    return () => { abort.abort(); client.onExpired = () => {}; };
  }, [retry]);

  if (route === '/') return <Landing authenticated={Boolean(session?.authenticated)} syntheticDemo={session?.syntheticDemo} />;
  if (error && !session) return <main className="auth-layout"><ErrorNotice error={error} retry={() => { setError(undefined); setRetry(value => value + 1); }} /></main>;
  if (!session) return <main className="auth-layout"><Loading>Checking session…</Loading></main>;
  if (!session.authenticated && session.syntheticDemo) {
    return <DemoEntry onReady={state => { setSession(state); setExpired(false); go('/dashboard'); }} />;
  }
  if (!session.authenticated || route === '/sign-in') {
    const after = route === '/sign-in' ? returnTo : route;
    return <SignIn after={after} expired={expired} onLogin={state => { setSession(state); setExpired(false); }} />;
  }
  return <Workspace route={route} session={session} onLogout={async () => {
    await client.logout(); setSession({ authenticated: false, csrfHeader: '', csrfToken: '', syntheticDemo: session.syntheticDemo });
    setReturnTo('/dashboard'); setExpired(false); go('/');
  }} />;
}

createRoot(document.getElementById('root')!).render(<StrictMode><App /></StrictMode>);
