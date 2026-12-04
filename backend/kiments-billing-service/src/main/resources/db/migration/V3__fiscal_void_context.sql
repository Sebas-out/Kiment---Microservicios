ALTER TABLE billing.invoices ADD COLUMN void_reason VARCHAR(200);
ALTER TABLE billing.invoices ADD COLUMN void_previous_status VARCHAR(30);
