alter table account add column curator boolean not null default false;
alter table ledger_transaction add unique (card_id,id);

create table cashback_rule (
    id uuid primary key,
    owner_id uuid not null references account(id),
    product_key varchar(40) not null check (product_key in ('SYNTHETIC','FLIPKART_AXIS')),
    unique(owner_id,product_key)
);

create table cashback_rule_version (
    id uuid primary key,
    rule_id uuid not null references cashback_rule(id),
    version_no integer not null check (version_no > 0),
    effective_from date not null,
    effective_to date not null,
    source varchar(300) not null,
    policy jsonb not null,
    approved_at timestamptz,
    review_note varchar(200),
    unique(rule_id,version_no),
    check(effective_from < effective_to)
);
create index cashback_rule_dates on cashback_rule_version(rule_id,effective_from,effective_to);

create table merchant_evidence (
    card_id uuid not null,
    transaction_id uuid not null,
    ledger_revision integer not null,
    merchant varchar(80),
    category varchar(80),
    excluded boolean not null,
    evidence varchar(200) not null,
    primary key(transaction_id, ledger_revision),
    foreign key(card_id,transaction_id) references ledger_transaction(card_id,id) on delete cascade,
    foreign key(transaction_id,ledger_revision)
      references transaction_revision(transaction_id,revision) on delete cascade
);

create table refund_case (
    id uuid primary key,
    card_id uuid not null references credit_card(id) on delete cascade,
    purchase_id uuid not null unique,
    expected_amount numeric(19,2) not null check(expected_amount > 0),
    due_on date,
    timing_basis varchar(32) not null check(timing_basis in ('DOCUMENTED','USER_ENTERED','UNKNOWN')),
    evidence varchar(200) not null,
    revision integer not null default 1 check(revision > 0),
    foreign key(card_id,purchase_id) references ledger_transaction(card_id,id) on delete cascade,
    check ((due_on is null) = (timing_basis = 'UNKNOWN'))
);
create index refund_card_idx on refund_case(card_id,id);

create table review_credit_link (
    card_id uuid not null,
    credit_id uuid primary key,
    ledger_revision integer not null,
    subject_type varchar(20) not null check(subject_type in ('CASHBACK','REFUND','PURCHASE_ADJUSTMENT','EXCLUDED')),
    subject_key varchar(40),
    decision_revision integer not null check(decision_revision > 0),
    reason varchar(200) not null,
    foreign key(card_id,credit_id) references ledger_transaction(card_id,id) on delete cascade,
    foreign key(credit_id,ledger_revision) references transaction_revision(transaction_id,revision) on delete cascade,
    check ((subject_type = 'EXCLUDED') = (subject_key is null))
);

create table reconciliation_run (
    id uuid primary key,
    owner_id uuid not null,
    card_id uuid not null,
    period_start date not null,
    period_end date not null,
    as_of date not null,
    digest char(64) not null,
    manifest jsonb not null,
    created_at timestamptz not null default now(),
    foreign key(owner_id,card_id) references credit_card(owner_id,id) on delete cascade,
    unique(card_id,digest),
    unique(card_id,period_start,period_end,id),
    unique(card_id,id),
    check(period_start < period_end and period_start <= as_of)
);
create index reconciliation_run_owner_idx on reconciliation_run(owner_id,created_at);

create table reconciliation_request (
    card_id uuid not null,
    request_key varchar(100) not null,
    request_digest char(64) not null,
    run_id uuid not null,
    primary key(card_id,request_key),
    foreign key(card_id,run_id) references reconciliation_run(card_id,id) on delete cascade
);
create table published_reconciliation (
    card_id uuid not null,
    period_start date not null,
    period_end date not null,
    run_id uuid not null,
    primary key(card_id,period_start),
    foreign key(card_id,period_start,period_end,run_id)
      references reconciliation_run(card_id,period_start,period_end,id) on delete cascade
);

create table reconciliation_result (
    id uuid primary key,
    run_id uuid not null references reconciliation_run(id) on delete cascade,
    subject_type varchar(8) not null check(subject_type in ('CASHBACK','REFUND')),
    subject_key varchar(40) not null,
    status varchar(32) not null check(status in ('MATCHED','PENDING','POTENTIAL_DISCREPANCY','INSUFFICIENT_INFORMATION')),
    detail jsonb not null,
    unique(run_id,subject_type,subject_key),
    unique(run_id,id)
);
create index reconciliation_result_search on reconciliation_result(run_id,status,id);

create table credit_allocation (
    run_id uuid not null,
    result_id uuid not null,
    credit_id uuid not null,
    ledger_revision integer not null,
    credited_amount numeric(19,2) not null check(credited_amount > 0),
    primary key(run_id,credit_id),
    foreign key(run_id,result_id) references reconciliation_result(run_id,id) on delete cascade,
    foreign key(credit_id,ledger_revision) references transaction_revision(transaction_id,revision)
);
