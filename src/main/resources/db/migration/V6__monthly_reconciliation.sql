create table reconciliation_schedule (
    card_id uuid primary key,
    owner_id uuid not null,
    enabled boolean not null,
    zone_id varchar(64) not null,
    monthly_day smallint not null check(monthly_day between 1 and 28),
    local_time time(0) not null,
    next_run_at timestamptz,
    retry_at timestamptz,
    foreign key(owner_id,card_id) references credit_card(owner_id,id) on delete cascade,
    check(enabled = (next_run_at is not null)),
    check(enabled or retry_at is null)
);
create index reconciliation_schedule_due on reconciliation_schedule(next_run_at, card_id) where enabled;

create table reconciliation_execution (
    card_id uuid not null references reconciliation_schedule(card_id) on delete cascade,
    scheduled_at timestamptz not null,
    attempt smallint not null check(attempt between 1 and 3),
    finished_at timestamptz not null,
    cycle_start date not null,
    cycle_end_exclusive date not null,
    as_of date not null,
    status varchar(24) not null check(status in ('SUCCEEDED','FAILED','INSUFFICIENT_INFORMATION')),
    error_code varchar(50),
    run_id uuid,
    primary key(card_id,scheduled_at,attempt),
    foreign key(card_id,run_id) references reconciliation_run(card_id,id) on delete cascade,
    check((status = 'FAILED') = (error_code is not null)),
    check((status = 'FAILED') = (run_id is null))
);
create index reconciliation_execution_recent on reconciliation_execution(card_id,finished_at desc,scheduled_at desc,attempt desc);
