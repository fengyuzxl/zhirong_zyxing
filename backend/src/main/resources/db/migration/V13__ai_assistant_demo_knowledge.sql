-- AI 能力中心演示知识库：文本已完成切分，可由真实大模型在检索结果范围内回答。
INSERT INTO file_object
    (id, enterprise_id, object_key, original_name, content_type, file_size, sha256, storage_provider, status, uploaded_by)
VALUES
    (101,1,'knowledge/finance-policy-v1.txt','财务资金管理制度（演示）.txt','text/plain',2048,
     '7b6e7f8a9c0d1e2f3a4b5c6d7e8f901234567890abcdef1234567890abcdef','LOCAL','ACTIVE',1),
    (102,1,'knowledge/financing-product-v1.txt','融资产品与材料清单（演示）.txt','text/plain',2048,
     '6a5b4c3d2e1f0a9b8c7d6e5f401234567890abcdef1234567890abcdef1234','LOCAL','ACTIVE',1)
ON DUPLICATE KEY UPDATE original_name = VALUES(original_name);

INSERT INTO knowledge_document
    (id, enterprise_id, knowledge_base_id, file_id, document_name, document_type, status, page_count, chunk_count, uploaded_by, completed_at)
VALUES
    (101,1,1,101,'财务资金管理制度（演示）.txt','TXT','READY',1,2,1,CURRENT_TIMESTAMP(3)),
    (102,1,1,102,'融资产品与材料清单（演示）.txt','TXT','READY',1,2,1,CURRENT_TIMESTAMP(3))
ON DUPLICATE KEY UPDATE status='READY', chunk_count=VALUES(chunk_count), completed_at=VALUES(completed_at);

INSERT INTO knowledge_chunk
    (id, enterprise_id, document_id, chunk_no, page_no, heading_text, content_text, content_hash, vector_point_id, token_count, status)
VALUES
    (101,1,101,1,1,'资金收支确认规则','资金收支流水应以已确认状态计入财务统计。收入、支出和现金余额分别以现金流水方向、期初余额及已确认流水计算；未确认或作废记录不得计入报表。',
     '1111111111111111111111111111111111111111111111111111111111111111','demo-finance-101',68,'READY'),
    (102,1,101,2,1,'风险与人工复核','异常检测用于识别重复流水、金额异常、逾期应收应付和凭证借贷不平。高风险结论只能作为提示，必须由企业管理员复核后才能作为业务处理依据。',
     '2222222222222222222222222222222222222222222222222222222222222222','demo-finance-102',72,'READY'),
    (103,1,102,1,1,'融资匹配说明','融资产品匹配根据融资金额、期限、可接受综合成本、应收账款、现金流和风险画像评分。系统展示淘汰原因与材料清单，但智能助手不得修改规则评分或审批结论。',
     '3333333333333333333333333333333333333333333333333333333333333333','demo-finance-103',75,'READY'),
    (104,1,102,2,1,'融资材料清单','经营周转贷款通常需要营业执照、近一年财务报表和银行流水；应收账款融资通常需要应收账款凭证和交易合同。提交前应核验材料时效性与完整性。',
     '4444444444444444444444444444444444444444444444444444444444444444','demo-finance-104',69,'READY')
ON DUPLICATE KEY UPDATE content_text=VALUES(content_text), heading_text=VALUES(heading_text), status='READY';
