alter table account add column credential_version bigint not null default 0;
alter table account add column demo_expires_at timestamptz;
create index account_demo_expiry_idx on account(demo_expires_at) where demo_expires_at is not null;
