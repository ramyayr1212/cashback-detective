create index statement_row_confirmed_overlap_idx
on statement_row(card_id, posted_on, signed_amount, description, kind, issuer_reference)
where transaction_id is not null;
