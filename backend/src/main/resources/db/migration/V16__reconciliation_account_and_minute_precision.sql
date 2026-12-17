-- 对账展示需保留渠道/平台账号掩码和分钟级时间比对依据
ALTER TABLE payment_transaction ADD COLUMN payer_account_masked VARCHAR(64) NULL AFTER currency;
ALTER TABLE channel_statement ADD COLUMN channel_account_masked VARCHAR(64) NULL AFTER currency;
UPDATE channel_statement SET channel_account_masked='渠道账户 **** 8831' WHERE channel_account_masked IS NULL;
