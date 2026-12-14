ALTER TABLE stock_account ADD COLUMN email VARCHAR(254);
ALTER TABLE stock_account ADD CONSTRAINT stock_account_email_key UNIQUE (email);
