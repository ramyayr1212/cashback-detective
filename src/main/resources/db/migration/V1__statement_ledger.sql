create table account (
    id uuid primary key,
    login varchar(100) not null unique,
    password_hash text not null
);

create table credit_card (
    id uuid primary key,
    owner_id uuid not null references account(id),
    product_key varchar(40) not null check (product_key in ('FLIPKART_AXIS', 'SYNTHETIC')),
    nickname varchar(80) not null,
    last_four varchar(4) check (last_four ~ '^[0-9]{4}$'),
    currency char(3) not null default 'INR' check (currency = 'INR'),
    unique (owner_id, id)
);

create table statement (
    id uuid primary key,
    owner_id uuid not null,
    card_id uuid not null,
    keyed_digest char(64) not null,
    format varchar(4) not null check (format in ('CSV', 'XLSX', 'PDF')),
    state varchar(16) not null check (state in ('QUEUED', 'PREVIEW', 'FAILED', 'CONFIRMED')),
    warning varchar(40),
    start_date date,
    end_exclusive date,
    coverage_complete boolean not null default false,
    revision integer not null default 0,
    created_at timestamptz not null default now(),
    expires_at timestamptz not null default now() + interval '24 hours',
    foreign key (owner_id, card_id) references credit_card(owner_id, id),
    unique (owner_id, card_id, id),
    unique (card_id, keyed_digest),
    check ((start_date is null and end_exclusive is null) or
        (start_date is not null and end_exclusive is not null and start_date < end_exclusive)),
    check (not coverage_complete or (state = 'CONFIRMED' and start_date is not null))
);
create index statement_card_date_idx on statement(card_id, start_date);
create index statement_queue_idx on statement(created_at, id) where state = 'QUEUED';
create index statement_expiry_idx on statement(expires_at) where state <> 'CONFIRMED';

create table ledger_transaction (
    id uuid primary key,
    owner_id uuid not null,
    card_id uuid not null,
    issuer_reference varchar(80),
    foreign key (owner_id, card_id) references credit_card(owner_id, id),
    unique (owner_id, card_id, id),
    unique (card_id, issuer_reference)
);

create table statement_row (
    id uuid primary key,
    owner_id uuid not null,
    card_id uuid not null,
    statement_id uuid not null,
    locator varchar(40) not null,
    posted_on date,
    purchase_on date,
    description varchar(200),
    signed_amount numeric(19,2),
    kind varchar(20),
    issuer_reference varchar(80),
    warning varchar(40),
    excluded boolean not null default false,
    transaction_id uuid,
    foreign key (owner_id, card_id, statement_id) references statement(owner_id, card_id, id) on delete cascade,
    foreign key (owner_id, card_id, transaction_id) references ledger_transaction(owner_id, card_id, id),
    unique (statement_id, locator),
    unique (owner_id, card_id, id)
);
create index statement_row_transaction_idx on statement_row(transaction_id);

create table transaction_revision (
    transaction_id uuid not null,
    revision integer not null check (revision >= 1),
    owner_id uuid not null,
    card_id uuid not null,
    source_row_id uuid not null,
    posted_on date not null,
    purchase_on date,
    description varchar(200) not null,
    signed_amount numeric(19,2) not null check (signed_amount <> 0),
    kind varchar(20) not null check (kind in ('PURCHASE', 'CASHBACK_CREDIT', 'REFUND_CREDIT', 'REVERSAL', 'OTHER')),
    check ((kind <> 'PURCHASE' or signed_amount > 0) and
        (kind not in ('CASHBACK_CREDIT', 'REFUND_CREDIT') or signed_amount < 0)),
    primary key (transaction_id, revision),
    foreign key (owner_id, card_id, transaction_id) references ledger_transaction(owner_id, card_id, id),
    foreign key (owner_id, card_id, source_row_id) references statement_row(owner_id, card_id, id)
);
create index transaction_revision_card_date_idx on transaction_revision(card_id, posted_on, transaction_id);

create table audit_event (
    id uuid primary key,
    owner_id uuid not null references account(id),
    subject_id uuid not null,
    action varchar(40) not null,
    occurred_at timestamptz not null default now()
);
create index audit_owner_date_idx on audit_event(owner_id, occurred_at);
