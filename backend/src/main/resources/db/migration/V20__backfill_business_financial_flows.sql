-- 补齐第二阶段上线前已完成业务的财务流水与跨模块链路。
-- 仅处理尚未同步的数据；缺少启用资金账户的企业会保留原业务，待维护账户后由业务操作重新触发。

-- 已成功支付：支付交易 -> 财务支出流水。
INSERT INTO cash_transaction
(enterprise_id,account_id,transaction_no,transaction_date,direction,category_code,partner_id,amount,currency,source_type,source_id,status,remark,created_by)
SELECT pt.enterprise_id, fa.id, CONCAT('FLOW-PAYMENT-',pt.id), DATE(COALESCE(pt.callback_at,pt.request_at,CURRENT_TIMESTAMP)),
       -- V14 为历史订单补充的 settlement_amount 默认值为 0；回填时必须回退到实际支付交易金额。
       'OUT','PAYMENT_OUT',o.payee_partner_id,COALESCE(NULLIF(o.settlement_amount,0),pt.amount),COALESCE(o.settlement_currency,pt.currency),
       'PAYMENT',pt.id,'CONFIRMED',CONCAT('历史支付订单 ',o.order_no,' 自动回填入账'),o.created_by
FROM payment_transaction pt
JOIN payment_order o ON o.id=pt.order_id AND o.enterprise_id=pt.enterprise_id
JOIN finance_account fa ON fa.id=(SELECT f.id FROM finance_account f WHERE f.enterprise_id=pt.enterprise_id AND f.status='ACTIVE' AND f.currency=COALESCE(o.settlement_currency,pt.currency) ORDER BY CASE f.account_type WHEN 'BANK' THEN 0 WHEN 'CASH' THEN 1 ELSE 2 END,f.id LIMIT 1)
LEFT JOIN cash_transaction ct ON ct.enterprise_id=pt.enterprise_id AND ct.source_type='PAYMENT' AND ct.source_id=pt.id
WHERE pt.status='SUCCESS' AND ct.id IS NULL;

INSERT IGNORE INTO business_flow_link(enterprise_id,source_type,source_id,target_type,target_id,link_type,business_no)
SELECT ct.enterprise_id,'PAYMENT',ct.source_id,'CASH_TRANSACTION',ct.id,'POSTED_TO_LEDGER',o.order_no
FROM cash_transaction ct JOIN payment_transaction pt ON pt.id=ct.source_id JOIN payment_order o ON o.id=pt.order_id
WHERE ct.source_type='PAYMENT';

-- 已放款融资申请 -> 财务收入流水。
INSERT INTO cash_transaction
(enterprise_id,account_id,transaction_no,transaction_date,direction,category_code,amount,currency,source_type,source_id,status,remark,created_by)
SELECT a.enterprise_id, fa.id, CONCAT('FLOW-FINANCING-',a.id), DATE(COALESCE(a.completed_at,a.updated_at,CURRENT_TIMESTAMP)),
       'IN','FINANCING_IN',a.apply_amount,n.currency,'FINANCING',a.id,'CONFIRMED',CONCAT('历史融资申请 ',a.application_no,' 自动回填放款入账'),a.owner_user_id
FROM financing_application a JOIN financing_need n ON n.id=a.need_id
JOIN finance_account fa ON fa.id=(SELECT f.id FROM finance_account f WHERE f.enterprise_id=a.enterprise_id AND f.status='ACTIVE' AND f.currency=n.currency ORDER BY CASE f.account_type WHEN 'BANK' THEN 0 WHEN 'CASH' THEN 1 ELSE 2 END,f.id LIMIT 1)
LEFT JOIN cash_transaction ct ON ct.enterprise_id=a.enterprise_id AND ct.source_type='FINANCING' AND ct.source_id=a.id
WHERE a.status='DISBURSED' AND ct.id IS NULL;

INSERT IGNORE INTO business_flow_link(enterprise_id,source_type,source_id,target_type,target_id,link_type,business_no)
SELECT ct.enterprise_id,'FINANCING',ct.source_id,'CASH_TRANSACTION',ct.id,'POSTED_TO_LEDGER',a.application_no
FROM cash_transaction ct JOIN financing_application a ON a.id=ct.source_id
WHERE ct.source_type='FINANCING';

-- 已确认股权投资 -> 财务收入流水。
INSERT INTO cash_transaction
(enterprise_id,account_id,transaction_no,transaction_date,direction,category_code,amount,currency,source_type,source_id,status,remark,created_by)
SELECT e.enterprise_id, fa.id, CONCAT('FLOW-EQUITY-',i.id), DATE(COALESCE(i.invested_at,CURRENT_TIMESTAMP)),
       'IN','EQUITY_IN',i.amount,'CNY','EQUITY',i.id,'CONFIRMED',CONCAT('历史股权融资事件 ',e.event_no,' 自动回填投资到账'),i.investor_user_id
FROM equity_investment i JOIN equity_financing_event e ON e.id=i.event_id
JOIN finance_account fa ON fa.id=(SELECT f.id FROM finance_account f WHERE f.enterprise_id=e.enterprise_id AND f.status='ACTIVE' AND f.currency='CNY' ORDER BY CASE f.account_type WHEN 'BANK' THEN 0 WHEN 'CASH' THEN 1 ELSE 2 END,f.id LIMIT 1)
LEFT JOIN cash_transaction ct ON ct.enterprise_id=e.enterprise_id AND ct.source_type='EQUITY' AND ct.source_id=i.id
WHERE i.status='CONFIRMED' AND ct.id IS NULL;

INSERT IGNORE INTO business_flow_link(enterprise_id,source_type,source_id,target_type,target_id,link_type,business_no)
SELECT ct.enterprise_id,'EQUITY',ct.source_id,'CASH_TRANSACTION',ct.id,'POSTED_TO_LEDGER',e.event_no
FROM cash_transaction ct JOIN equity_investment i ON i.id=ct.source_id JOIN equity_financing_event e ON e.id=i.event_id
WHERE ct.source_type='EQUITY';

-- 历史成功支付关联应付款时，同步台账结清状态；保留已存在的更高结清金额。
UPDATE receivable_payable rp
JOIN (
    SELECT o.enterprise_id,o.payable_id,SUM(COALESCE(NULLIF(o.settlement_amount,0),o.amount)) AS paid_amount
    FROM payment_order o
    WHERE o.status='SUCCESS' AND o.payable_id IS NOT NULL
    GROUP BY o.enterprise_id,o.payable_id
) paid ON paid.enterprise_id=rp.enterprise_id AND paid.payable_id=rp.id
SET rp.settled_amount=GREATEST(rp.settled_amount,LEAST(rp.total_amount,paid.paid_amount)),
    rp.status=CASE WHEN GREATEST(rp.settled_amount,LEAST(rp.total_amount,paid.paid_amount))>=rp.total_amount THEN 'SETTLED' ELSE 'PARTIAL' END
WHERE rp.business_type='PAYABLE' AND rp.status NOT IN ('CANCELLED','SETTLED');
