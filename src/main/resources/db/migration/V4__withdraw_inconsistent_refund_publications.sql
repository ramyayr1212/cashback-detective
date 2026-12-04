-- Retain source runs for history while withdrawing the affected results from current views and drafts.
delete from published_reconciliation published
where exists (
    select 1
    from reconciliation_result result
    where result.run_id = published.run_id
      and result.subject_type = 'REFUND'
      and result.status <> 'INSUFFICIENT_INFORMATION'
      and (result.detail->>'deadline')::date < (result.detail->>'purchasePostedOn')::date
);
