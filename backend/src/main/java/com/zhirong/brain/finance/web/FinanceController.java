package com.zhirong.brain.finance.web;

import com.zhirong.brain.common.ApiResponse;
import com.zhirong.brain.finance.service.CashflowFundingRecommendationService;
import com.zhirong.brain.finance.service.CashflowForecastService;
import com.zhirong.brain.ai.service.AiBusinessInsightService;
import com.zhirong.brain.system.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/finance")
public class FinanceController {
    private final CashflowForecastService forecasts;
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final CashflowFundingRecommendationService fundingRecommendation;
    private final AiBusinessInsightService aiInsights;

    public FinanceController(JdbcTemplate jdbc, AuthService auth, CashflowFundingRecommendationService fundingRecommendation, AiBusinessInsightService aiInsights, CashflowForecastService forecasts) {
        this.forecasts=forecasts;
        this.jdbc = jdbc;
        this.auth = auth;
        this.fundingRecommendation = fundingRecommendation;
        this.aiInsights = aiInsights;
    }

    @GetMapping("/overview")
    public ApiResponse<Map<String, Object>> overview(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        return ApiResponse.ok(buildOverview(session.enterpriseId()));
    }

    @GetMapping("/master-data")
    public ApiResponse<Map<String, Object>> masterData(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("subjects", jdbc.queryForList("SELECT id, subject_code AS subjectCode, subject_name AS subjectName, subject_type AS subjectType, balance_direction AS balanceDirection, status FROM account_subject WHERE enterprise_id=? ORDER BY subject_code", session.enterpriseId()));
        data.put("periods", jdbc.queryForList("SELECT id, period_year AS periodYear, period_month AS periodMonth, start_date AS startDate, end_date AS endDate, status FROM accounting_period WHERE enterprise_id=? ORDER BY period_year DESC, period_month DESC", session.enterpriseId()));
        data.put("accounts", jdbc.queryForList("SELECT id, account_code AS accountCode, account_name AS accountName, account_type AS accountType, account_no_masked AS accountNoMasked, opening_balance AS openingBalance,currency, status FROM finance_account WHERE enterprise_id=? ORDER BY id", session.enterpriseId()));
        data.put("partners", jdbc.queryForList("SELECT id, partner_code AS partnerCode, partner_name AS partnerName, partner_type AS partnerType,status FROM business_partner WHERE enterprise_id=? ORDER BY id", session.enterpriseId()));
        return ApiResponse.ok(data);
    }

    /** 管理员维护基础资料；三类数据均使用企业隔离和编码唯一约束。 */
    @PostMapping("/master-data/{kind}")
    @Transactional
    public ApiResponse<Map<String,Object>> createMasterData(@PathVariable String kind, @RequestBody Map<String,Object> body,
                                                             @RequestHeader(value="Authorization",required=false) String authorization) {
        AuthService.LoginSession s=adminSession(authorization); String code=text(body,"code"), name=text(body,"name"), type=text(body,"type");
        if(code.isBlank()||name.isBlank()||type.isBlank()) throw new IllegalArgumentException("编码、名称和类型不能为空");
        switch(kind.toUpperCase()) {
            case "ACCOUNT" -> jdbc.update("INSERT INTO finance_account(enterprise_id,account_code,account_name,account_type,account_no_masked,opening_balance,status) VALUES(?,?,?,?,?,?, 'ACTIVE')",s.enterpriseId(),code,name,type,text(body,"accountNoMasked"),decimal(body,"openingBalance"));
            case "PARTNER" -> jdbc.update("INSERT INTO business_partner(enterprise_id,partner_code,partner_name,partner_type,status) VALUES(?,?,?,?, 'ACTIVE')",s.enterpriseId(),code,name,type);
            case "SUBJECT" -> jdbc.update("INSERT INTO account_subject(enterprise_id,subject_code,subject_name,subject_type,balance_direction,level_no,status,created_by,updated_by) VALUES(?,?,?,?,?,1,'ACTIVE',?,?)",s.enterpriseId(),code,name,type,text(body,"balanceDirection").isBlank()?"DEBIT":text(body,"balanceDirection"),s.userId(),s.userId());
            default -> throw new IllegalArgumentException("仅支持维护资金账户、往来单位和会计科目");
        }
        return ApiResponse.ok(Map.of("id", jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class),"message","基础资料已新增"));
    }

    @PutMapping("/master-data/{kind}/{id}")
    @Transactional
    public ApiResponse<Void> updateMasterData(@PathVariable String kind,@PathVariable long id,@RequestBody Map<String,Object> body,@RequestHeader(value="Authorization",required=false) String authorization){
        AuthService.LoginSession s=adminSession(authorization); String name=text(body,"name"),type=text(body,"type"); if(name.isBlank()||type.isBlank())throw new IllegalArgumentException("名称和类型不能为空");
        int changed=switch(kind.toUpperCase()){
            case "ACCOUNT" -> jdbc.update("UPDATE finance_account SET account_name=?,account_type=?,account_no_masked=?,opening_balance=? WHERE id=? AND enterprise_id=?",name,type,text(body,"accountNoMasked"),decimal(body,"openingBalance"),id,s.enterpriseId());
            case "PARTNER" -> jdbc.update("UPDATE business_partner SET partner_name=?,partner_type=? WHERE id=? AND enterprise_id=?",name,type,id,s.enterpriseId());
            case "SUBJECT" -> jdbc.update("UPDATE account_subject SET subject_name=?,subject_type=?,balance_direction=?,updated_by=? WHERE id=? AND enterprise_id=?",name,type,text(body,"balanceDirection"),s.userId(),id,s.enterpriseId());
            default -> throw new IllegalArgumentException("不支持的资料类型");};
        if(changed==0)throw new IllegalArgumentException("资料不存在或不属于当前企业"); return ApiResponse.ok(null);
    }

    @PostMapping("/master-data/{kind}/{id}/toggle")
    public ApiResponse<Void> toggleMasterData(@PathVariable String kind,@PathVariable long id,@RequestHeader(value="Authorization",required=false) String authorization){
        AuthService.LoginSession s=adminSession(authorization); String table=switch(kind.toUpperCase()){case "ACCOUNT"->"finance_account";case "PARTNER"->"business_partner";case "SUBJECT"->"account_subject";default->throw new IllegalArgumentException("不支持的资料类型");};
        if("account_subject".equals(table)) jdbc.update("UPDATE account_subject SET status=IF(status='ACTIVE','DISABLED','ACTIVE'),updated_by=? WHERE id=? AND enterprise_id=?",s.userId(),id,s.enterpriseId()); else jdbc.update("UPDATE "+table+" SET status=IF(status='ACTIVE','DISABLED','ACTIVE') WHERE id=? AND enterprise_id=?",id,s.enterpriseId()); return ApiResponse.ok(null);
    }

    @PostMapping(value="/master-data/import-csv",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public ApiResponse<Map<String,Object>> importMasterData(@RequestParam String kind,@RequestParam("file") MultipartFile file,@RequestHeader(value="Authorization",required=false) String authorization) throws Exception {
        AuthService.LoginSession s=adminSession(authorization); if(file.isEmpty())throw new IllegalArgumentException("请选择 CSV 文件");
        String[] lines=new String(file.getBytes(),java.nio.charset.StandardCharsets.UTF_8).replace("\uFEFF","").split("\\r?\\n"); int success=0,failed=0;
        for(int i=1;i<lines.length;i++){if(lines[i].isBlank())continue;try{String[] c=lines[i].split(",",-1);if(c.length<3)throw new IllegalArgumentException();Map<String,Object> row=new LinkedHashMap<>();row.put("code",c[0].trim());row.put("name",c[1].trim());row.put("type",c[2].trim());if(c.length>3)row.put("accountNoMasked",c[3].trim());if(c.length>4)row.put("openingBalance",c[4].trim());createMasterData(kind,row,authorization);success++;}catch(Exception ex){failed++;}}
        return ApiResponse.ok(Map.of("successCount",success,"failureCount",failed,"message","已按 CSV 表头：编码,名称,类型,账号掩码,期初余额 导入"));
    }

    @GetMapping("/transactions")
    public ApiResponse<List<Map<String, Object>>> transactions(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        return ApiResponse.ok(jdbc.queryForList("""
                SELECT c.id,c.transaction_no AS transactionNo,c.transaction_date AS transactionDate,c.direction,c.category_code AS categoryCode,
                       c.amount,c.status,c.remark,c.source_type AS sourceType,c.source_origin AS sourceOrigin,c.source_reference AS sourceReference,c.verified_at AS verifiedAt,c.source_id AS sourceId,a.account_name AS accountName,p.partner_name AS partnerName,
                       COALESCE(po.order_no,fa.application_no,ee.event_no) AS sourceBusinessNo,
                       CASE c.source_type WHEN 'PAYMENT' THEN '支付订单' WHEN 'FINANCING' THEN '融资放款' WHEN 'EQUITY' THEN '股权到账' WHEN 'BUSINESS_SCENARIO' THEN '业务案例' WHEN 'SIMULATED_SCENARIO' THEN '模拟经营业务' WHEN 'DEMO_CASE' THEN '模拟经营业务' ELSE '手工/导入' END AS sourceLabel
                FROM cash_transaction c JOIN finance_account a ON a.id=c.account_id
                LEFT JOIN business_partner p ON p.id=c.partner_id
                LEFT JOIN payment_transaction pt ON c.source_type='PAYMENT' AND pt.id=c.source_id
                LEFT JOIN payment_order po ON po.id=pt.order_id
                LEFT JOIN financing_application fa ON c.source_type='FINANCING' AND fa.id=c.source_id
                LEFT JOIN equity_investment ei ON c.source_type='EQUITY' AND ei.id=c.source_id
                LEFT JOIN equity_financing_event ee ON ee.id=ei.event_id
                WHERE c.enterprise_id=? ORDER BY c.transaction_date DESC,c.id DESC LIMIT 100
                """, session.enterpriseId()));
    }

    @GetMapping("/transactions/export-csv")
    public ResponseEntity<String> exportTransactions(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                      @RequestParam(required = false) String month,
                                                      @RequestParam(required = false) String status,
                                                      @RequestParam(required = false) String user) {
        AuthService.LoginSession session = readSession(authorization);
        StringBuilder sql = new StringBuilder("""
                SELECT c.transaction_date AS transactionDate,c.direction,c.transaction_no AS transactionNo,c.category_code AS categoryCode,
                       a.account_name AS accountName,p.partner_name AS partnerName,c.amount,c.status,c.remark,u.username AS createdUsername,u.real_name AS createdName
                FROM cash_transaction c JOIN finance_account a ON a.id=c.account_id LEFT JOIN business_partner p ON p.id=c.partner_id
                JOIN sys_user u ON u.id=c.created_by WHERE c.enterprise_id=?
                """);
        List<Object> args = new ArrayList<>(); args.add(session.enterpriseId());
        if(month != null && month.matches("\\d{4}-\\d{2}")){sql.append(" AND DATE_FORMAT(c.transaction_date,'%Y-%m')=?");args.add(month);}
        if(status != null && !status.isBlank()){sql.append(" AND c.status=?");args.add(status);}
        if(user != null && !user.isBlank()){sql.append(" AND (u.username LIKE ? OR u.real_name LIKE ?)");args.add("%"+user.trim()+"%");args.add("%"+user.trim()+"%");}
        sql.append(" ORDER BY c.transaction_date DESC,c.id DESC");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        StringBuilder csv = new StringBuilder("\uFEFF交易日期,收支方向,流水号,业务分类,资金账户,往来单位,金额,状态,创建用户,备注\n");
        for (Map<String, Object> row : rows) {
            csv.append(row.get("transactionDate")).append(',').append("IN".equals(row.get("direction")) ? "收入" : "支出").append(',')
                    .append(csvCell(row.get("transactionNo"))).append(',').append(csvCell(row.get("categoryCode"))).append(',')
                    .append(csvCell(row.get("accountName"))).append(',').append(csvCell(row.get("partnerName"))).append(',')
                    .append(row.get("amount")).append(',').append("CONFIRMED".equals(row.get("status")) ? "已确认" : csvCell(row.get("status"))).append(',')
                    .append(csvCell(row.get("createdName") == null ? row.get("createdUsername") : row.get("createdName"))).append(',')
                    .append(csvCell(row.get("remark"))).append('\n');
        }
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=finance-transactions.csv")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).body(csv.toString());
    }

    @GetMapping("/receivable-payable")
    public ApiResponse<List<Map<String, Object>>> receivablePayable(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        return ApiResponse.ok(jdbc.queryForList("""
                SELECT r.id,r.partner_id AS partnerId,r.business_no AS businessNo,r.business_type AS businessType,r.occurrence_date AS occurrenceDate,
                       r.due_date AS dueDate,r.currency,r.total_amount AS totalAmount,r.settled_amount AS settledAmount,r.status,p.partner_name AS partnerName
                FROM receivable_payable r JOIN business_partner p ON p.id=r.partner_id
                WHERE r.enterprise_id=? ORDER BY r.due_date ASC,r.id DESC
                """, session.enterpriseId()));
    }

    /** 新增应收款直接写入财务往来台账，融资办理页读取同一份台账。 */
    @PostMapping("/receivable-payable/receivables")
    @Transactional
    public ApiResponse<Map<String, Object>> createReceivable(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                              @Valid @RequestBody ReceivableRequest request,
                                                              HttpServletRequest servletRequest) {
        AuthService.LoginSession session = writeSession(authorization);
        if (request.occurrenceDate() == null || request.dueDate() == null) {
            throw new IllegalArgumentException("请填写业务发生日期和预计到期日");
        }
        if (request.dueDate().isBefore(request.occurrenceDate())) {
            throw new IllegalArgumentException("预计到期日不能早于业务发生日期");
        }
        String currency = request.currency() == null || request.currency().isBlank()
                ? "CNY" : request.currency().trim().toUpperCase();
        if (!currency.matches("[A-Z]{3}")) throw new IllegalArgumentException("币种必须为三位英文代码");

        List<Long> partnerIds = jdbc.queryForList("""
                SELECT id FROM business_partner
                WHERE enterprise_id=? AND partner_name=? AND status='ACTIVE'
                  AND partner_type IN ('CUSTOMER','BOTH')
                ORDER BY id LIMIT 1
                """, Long.class, session.enterpriseId(), request.partnerName().trim());
        Long partnerId;
        if (partnerIds.isEmpty()) {
            String partnerCode = "CUS-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
            jdbc.update("INSERT INTO business_partner (enterprise_id,partner_code,partner_name,partner_type,status) VALUES (?,?,?,?, 'ACTIVE')",
                    session.enterpriseId(), partnerCode, request.partnerName().trim(), "CUSTOMER");
            partnerId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } else {
            partnerId = partnerIds.get(0);
        }
        String no = "AR-" + request.occurrenceDate().toString().replace("-", "") + "-" + String.format("%05d", System.currentTimeMillis() % 100000);
        String remark = request.remark() == null || request.remark().isBlank()
                ? "通过应收账款融资办理页新增，待依据合同、发票及履约材料核对"
                : request.remark().trim();
        jdbc.update("""
                INSERT INTO receivable_payable
                  (enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,source_type,remark,created_by)
                VALUES (?,?, 'RECEIVABLE', ?,?,?,?,?,0,?,'OPEN','MANUAL_ENTRY',?,?)
                """, session.enterpriseId(), no, partnerId, request.occurrenceDate(), request.dueDate(), request.amount(), currency, remark, session.userId());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        auth.writeAudit(session.enterpriseId(), session.userId(), "FINANCE", "CREATE_RECEIVABLE", "receivable_payable", String.valueOf(id), "SUCCESS", servletRequest.getRemoteAddr(), "{\"businessNo\":\"" + no + "\"}");
        return ApiResponse.ok(Map.of("id", id, "businessNo", no, "partnerName", request.partnerName().trim(), "message", "应收款已新增并进入财务往来台账"));
    }

    @PostMapping("/transactions")
    @Transactional
    public ApiResponse<Map<String, Object>> createTransaction(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                               @Valid @RequestBody CashRequest request, HttpServletRequest servletRequest) {
        AuthService.LoginSession session = writeSession(authorization);
        assertAccount(session.enterpriseId(), request.accountId());
        String no = "CASH-" + request.transactionDate().toString().replace("-", "") + "-" + System.currentTimeMillis() % 100000;
        jdbc.update("""
                INSERT INTO cash_transaction (enterprise_id,account_id,transaction_no,transaction_date,direction,category_code,partner_id,amount,source_origin,source_reference,remark,created_by)
                VALUES (?,?,?,?,?,?,?,?,'MANUAL_ENTRY','财务人员手工录入，待按原始单据核验',?,?)
                """, session.enterpriseId(), request.accountId(), no, request.transactionDate(), request.direction(), request.categoryCode(), request.partnerId(), request.amount(), request.remark(), session.userId());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        detectTransactionRisk(session.enterpriseId(), id, request.amount(), request.direction(), request.transactionDate(), request.accountId());
        auth.writeAudit(session.enterpriseId(), session.userId(), "FINANCE", "CREATE_CASH_TRANSACTION", "cash_transaction", String.valueOf(id), "SUCCESS", servletRequest.getRemoteAddr(), "{\"direction\":\"" + request.direction() + "\"}");
        return ApiResponse.ok(Map.of("id", id, "transactionNo", no));
    }

    @PostMapping(value = "/transactions/import-csv", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public ApiResponse<Map<String, Object>> importCsv(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                       @RequestParam("file") MultipartFile file, HttpServletRequest servletRequest) throws Exception {
        AuthService.LoginSession session = writeSession(authorization);
        if (file.isEmpty() || !file.getOriginalFilename().toLowerCase().endsWith(".csv")) throw new IllegalArgumentException("请上传 CSV 文件");
        String objectKey = "finance-import/" + UUID.randomUUID() + ".csv";
        jdbc.update("INSERT INTO file_object (enterprise_id,object_key,original_name,content_type,file_size,uploaded_by) VALUES (?,?,?,?,?,?)",
                session.enterpriseId(), objectKey, file.getOriginalFilename(), file.getContentType(), file.getSize(), session.userId());
        Long fileId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO finance_import_batch (enterprise_id,import_type,file_id,status,created_by,started_at) VALUES (?,?,?,'PROCESSING',?,CURRENT_TIMESTAMP(3))",
                session.enterpriseId(), "CASH_TRANSACTION", fileId, session.userId());
        Long batchId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        String[] lines = new String(file.getBytes(), java.nio.charset.StandardCharsets.UTF_8).replace("\uFEFF", "").split("\\r?\\n");
        int total = 0, success = 0, failed = 0;
        for (int index = 1; index < lines.length; index++) {
            if (lines[index].isBlank()) continue;
            total++;
            try {
                String[] cell = lines[index].split(",", -1);
                if (cell.length < 6) throw new IllegalArgumentException("列数不足，需要：交易日期、方向、账户ID、金额、分类、备注");
                LocalDate date = LocalDate.parse(cell[0].trim()); String direction = cell[1].trim().toUpperCase();
                long accountId = Long.parseLong(cell[2].trim()); BigDecimal amount = new BigDecimal(cell[3].trim()); String category = cell[4].trim();
                if (!direction.equals("IN") && !direction.equals("OUT")) throw new IllegalArgumentException("收支方向只能是 IN 或 OUT");
                if (amount.signum() <= 0 || category.isBlank()) throw new IllegalArgumentException("金额必须大于零，分类不能为空");
                assertAccount(session.enterpriseId(), accountId);
                String no = "IMP-" + date.toString().replace("-", "") + "-" + batchId + "-" + total;
                jdbc.update("INSERT INTO cash_transaction (enterprise_id,account_id,transaction_no,transaction_date,direction,category_code,amount,source_type,source_origin,source_reference,remark,created_by) VALUES (?,?,?,?,?,?,?,'IMPORT','IMPORTED_FILE',?,?,?)",
                        session.enterpriseId(), accountId, no, date, direction, category, amount, "CSV 文件：" + file.getOriginalFilename(), cell[5].trim(), session.userId());
                success++;
            } catch (Exception error) {
                failed++;
                jdbc.update("INSERT INTO finance_import_error (batch_id,row_no,error_code,error_message,raw_value) VALUES (?,?,?,?,?)", batchId, index + 1, "ROW_INVALID", error.getMessage(), lines[index]);
            }
        }
        String status = failed == 0 ? "SUCCESS" : success == 0 ? "FAILED" : "PARTIAL";
        jdbc.update("UPDATE finance_import_batch SET status=?,total_count=?,success_count=?,failure_count=?,finished_at=CURRENT_TIMESTAMP(3) WHERE id=?", status, total, success, failed, batchId);
        auth.writeAudit(session.enterpriseId(), session.userId(), "FINANCE", "IMPORT_CSV", "finance_import_batch", String.valueOf(batchId), "SUCCESS", servletRequest.getRemoteAddr(), "{\"successCount\":" + success + "}");
        return ApiResponse.ok(Map.of("batchId", batchId, "status", status, "totalCount", total, "successCount", success, "failureCount", failed,
                "errors", jdbc.queryForList("SELECT row_no AS rowNo,error_message AS errorMessage FROM finance_import_error WHERE batch_id=?", batchId)));
    }

    @GetMapping("/vouchers")
    public ApiResponse<List<Map<String, Object>>> vouchers(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        return ApiResponse.ok(jdbc.queryForList("""
                SELECT v.id,v.voucher_no AS voucherNo,v.voucher_date AS voucherDate,v.summary,v.total_debit AS totalDebit,
                       v.total_credit AS totalCredit,v.status,p.period_year AS periodYear,p.period_month AS periodMonth,
                       COUNT(e.id) AS entryCount
                FROM voucher v JOIN accounting_period p ON p.id=v.period_id LEFT JOIN voucher_entry e ON e.voucher_id=v.id
                WHERE v.enterprise_id=? GROUP BY v.id,v.voucher_no,v.voucher_date,v.summary,v.total_debit,v.total_credit,v.status,p.period_year,p.period_month
                ORDER BY v.voucher_date DESC,v.id DESC LIMIT 100
                """, session.enterpriseId()));
    }

    @GetMapping("/vouchers/{id}")
    public ApiResponse<Map<String, Object>> voucherDetail(@PathVariable long id, @RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("header", jdbc.queryForMap("""
                SELECT v.id,v.voucher_no AS voucherNo,v.voucher_date AS voucherDate,v.summary,v.total_debit AS totalDebit,
                       v.total_credit AS totalCredit,v.status,p.period_year AS periodYear,p.period_month AS periodMonth,
                       v.source_origin AS sourceOrigin,v.source_reference AS sourceReference,v.attachment_count AS attachmentCount,v.created_at AS createdAt,v.submitted_at AS submittedAt,v.approved_at AS approvedAt
                FROM voucher v JOIN accounting_period p ON p.id=v.period_id WHERE v.id=? AND v.enterprise_id=?
                """, id, session.enterpriseId()));
        data.put("entries", jdbc.queryForList("""
                SELECT e.line_no AS lineNo,s.subject_code AS subjectCode,s.subject_name AS subjectName,e.line_summary AS lineSummary,
                       e.debit_amount AS debitAmount,e.credit_amount AS creditAmount,p.partner_name AS partnerName
                FROM voucher_entry e JOIN account_subject s ON s.id=e.subject_id LEFT JOIN business_partner p ON p.id=e.partner_id
                WHERE e.voucher_id=? ORDER BY e.line_no
                """, id));
        return ApiResponse.ok(data);
    }

    @PostMapping("/vouchers")
    @Transactional
    public ApiResponse<Map<String, Object>> createVoucher(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                           @Valid @RequestBody VoucherRequest request, HttpServletRequest servletRequest) {
        AuthService.LoginSession session = writeSession(authorization);
        Long periodId = jdbc.queryForObject("SELECT id FROM accounting_period WHERE enterprise_id=? AND ? BETWEEN start_date AND end_date AND status='OPEN' LIMIT 1", Long.class, session.enterpriseId(), request.voucherDate());
        if (periodId == null) throw new IllegalArgumentException("凭证日期不在可用的开放会计期间内");
        BigDecimal debit = request.entries().stream().map(EntryRequest::debitAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = request.entries().stream().map(EntryRequest::creditAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (debit.compareTo(BigDecimal.ZERO) <= 0 || debit.compareTo(credit) != 0) throw new IllegalArgumentException("凭证借贷金额必须相等且大于零");
        for (EntryRequest entry : request.entries()) {
            if ((entry.debitAmount().signum() > 0) == (entry.creditAmount().signum() > 0)) throw new IllegalArgumentException("每条分录只能填写借方或贷方金额");
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM account_subject WHERE id=? AND enterprise_id=? AND status='ACTIVE'", Integer.class, entry.subjectId(), session.enterpriseId());
            if (count == null || count == 0) throw new IllegalArgumentException("存在无效或已停用会计科目");
        }
        Integer sequence = jdbc.queryForObject("SELECT COUNT(*)+1 FROM voucher WHERE enterprise_id=? AND voucher_date=?", Integer.class, session.enterpriseId(), request.voucherDate());
        String no = "记-" + request.voucherDate().toString().replace("-", "") + "-" + String.format("%03d", sequence);
        jdbc.update("INSERT INTO voucher (enterprise_id,period_id,voucher_no,voucher_date,summary,total_debit,total_credit,status,created_by,updated_by) VALUES (?,?,?,?,?,?,?,'DRAFT',?,?)", session.enterpriseId(), periodId, no, request.voucherDate(), request.summary(), debit, credit, session.userId(), session.userId());
        Long voucherId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        int line = 1;
        for (EntryRequest entry : request.entries()) {
            jdbc.update("INSERT INTO voucher_entry (voucher_id,line_no,subject_id,line_summary,debit_amount,credit_amount,partner_id) VALUES (?,?,?,?,?,?,?)", voucherId, line++, entry.subjectId(), entry.lineSummary(), entry.debitAmount(), entry.creditAmount(), entry.partnerId());
        }
        detectVoucherRisk(session.enterpriseId(), voucherId, no, request.summary(), debit, request.voucherDate());
        auth.writeAudit(session.enterpriseId(), session.userId(), "FINANCE", "CREATE_VOUCHER", "voucher", String.valueOf(voucherId), "SUCCESS", servletRequest.getRemoteAddr(), "{\"voucherNo\":\"" + no + "\"}");
        return ApiResponse.ok(Map.of("id", voucherId, "voucherNo", no, "status", "DRAFT"));
    }

    @PostMapping("/vouchers/{id}/submit")
    public ApiResponse<Void> submitVoucher(@PathVariable long id, @RequestHeader(value = "Authorization", required = false) String authorization, HttpServletRequest request) {
        AuthService.LoginSession session = writeSession(authorization);
        int changed = jdbc.update("UPDATE voucher SET status='SUBMITTED',submitted_by=?,submitted_at=CURRENT_TIMESTAMP(3),updated_by=? WHERE id=? AND enterprise_id=? AND status='DRAFT'", session.userId(), session.userId(), id, session.enterpriseId());
        if (changed == 0) throw new IllegalArgumentException("仅草稿状态凭证可以提交");
        auth.writeAudit(session.enterpriseId(), session.userId(), "FINANCE", "SUBMIT_VOUCHER", "voucher", String.valueOf(id), "SUCCESS", request.getRemoteAddr(), "{}");
        return ApiResponse.ok(null);
    }

    @PostMapping("/vouchers/{id}/approve")
    public ApiResponse<Void> approveVoucher(@PathVariable long id, @RequestHeader(value = "Authorization", required = false) String authorization, HttpServletRequest request) {
        AuthService.LoginSession session = auth.requireSession(authorization);
        auth.requireAnyRole(session, "企业管理员");
        int changed = jdbc.update("UPDATE voucher SET status='APPROVED',approved_by=?,approved_at=CURRENT_TIMESTAMP(3),updated_by=? WHERE id=? AND enterprise_id=? AND status='SUBMITTED'", session.userId(), session.userId(), id, session.enterpriseId());
        if (changed == 0) throw new IllegalArgumentException("仅待审核状态凭证可以审核");
        auth.writeAudit(session.enterpriseId(), session.userId(), "FINANCE", "APPROVE_VOUCHER", "voucher", String.valueOf(id), "SUCCESS", request.getRemoteAddr(), "{}");
        return ApiResponse.ok(null);
    }

    @PostMapping("/vouchers/{id}/void")
    public ApiResponse<Void> voidVoucher(@PathVariable long id, @RequestHeader(value = "Authorization", required = false) String authorization,
                                         @RequestParam(required = false, defaultValue = "") String reason, HttpServletRequest request) {
        AuthService.LoginSession session = auth.requireSession(authorization);
        auth.requireAnyRole(session, "企业管理员");
        int changed = jdbc.update("UPDATE voucher SET status='VOID',updated_by=? WHERE id=? AND enterprise_id=? AND status IN ('DRAFT','SUBMITTED','APPROVED')", session.userId(), id, session.enterpriseId());
        if (changed == 0) throw new IllegalArgumentException("凭证不存在或已作废");
        auth.writeAudit(session.enterpriseId(), session.userId(), "FINANCE", "VOID_VOUCHER", "voucher", String.valueOf(id), "SUCCESS", request.getRemoteAddr(), "{\"reason\":\"" + reason.replace("\"", "'") + "\"}");
        return ApiResponse.ok(null);
    }

    @GetMapping("/reports")
    public ApiResponse<Map<String, Object>> reports(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        return ApiResponse.ok(buildOverview(session.enterpriseId()));
    }

    @GetMapping("/forecast")
    public ApiResponse<Map<String,Object>> forecast(@RequestHeader(value="Authorization",required=false)String authorization) {
        var session=readSession(authorization);return ApiResponse.ok(forecasts.calculate(session.enterpriseId()));
    }

    @GetMapping("/ai-insights")
    public ApiResponse<Map<String, Object>> aiInsights(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        return ApiResponse.ok(aiInsights.finance(session.enterpriseId()));
    }

    @GetMapping("/funding-recommendation")
    public ApiResponse<Map<String, Object>> fundingRecommendation(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        return ApiResponse.ok(fundingRecommendation.calculate(session.enterpriseId()));
    }

    @GetMapping("/anomalies")
    public ApiResponse<List<Map<String, Object>>> anomalies(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        return ApiResponse.ok(jdbc.queryForList("SELECT f.id,f.anomaly_type AS anomalyType,f.risk_level AS riskLevel,f.title,f.detail_text AS detailText,f.status,f.detected_at AS detectedAt,f.handle_comment AS handleComment,f.source_type AS sourceType,f.source_id AS sourceId,c.transaction_no AS transactionNo,v.voucher_no AS voucherNo,r.business_no AS businessNo FROM finance_anomaly f LEFT JOIN cash_transaction c ON f.source_type='CASH_TRANSACTION' AND c.id=f.source_id LEFT JOIN voucher v ON f.source_type='VOUCHER' AND v.id=f.source_id LEFT JOIN receivable_payable r ON f.source_type='RECEIVABLE_PAYABLE' AND r.id=f.source_id WHERE f.enterprise_id=? ORDER BY FIELD(f.risk_level,'HIGH','MEDIUM','LOW'),f.detected_at DESC", session.enterpriseId()));
    }

    @PostMapping("/anomalies/scan")
    @Transactional
    public ApiResponse<Map<String, Object>> scanAnomalies(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                           HttpServletRequest request) {
        AuthService.LoginSession session = adminSession(authorization);
        long enterpriseId = session.enterpriseId();
        int duplicate = 0, largeExpense = 0, overdue = 0, imbalance = 0;

        List<Map<String, Object>> duplicates = jdbc.queryForList("""
                SELECT MIN(id) AS id,transaction_date AS transactionDate,amount,direction,COUNT(*) AS repeatCount
                FROM cash_transaction WHERE enterprise_id=? AND status='CONFIRMED'
                GROUP BY transaction_date,account_id,direction,amount HAVING COUNT(*)>1
                """, enterpriseId);
        for (Map<String, Object> row : duplicates) {
            duplicate += createAnomalyIfAbsent(enterpriseId, "DUPLICATE_TRANSACTION", "CASH_TRANSACTION", number(row.get("id")).longValue(), "MEDIUM",
                    "疑似重复收支流水", row.get("transactionDate") + " 存在 " + row.get("repeatCount") + " 笔金额为 " + number(row.get("amount")) + " 的" + directionText(String.valueOf(row.get("direction"))) + "记录。");
        }

        List<Map<String, Object>> expenses = jdbc.queryForList("""
                SELECT id,transaction_no AS transactionNo,amount,transaction_date AS transactionDate,category_code AS categoryCode
                FROM cash_transaction WHERE enterprise_id=? AND direction='OUT' AND status='CONFIRMED' AND amount>=100000
                """, enterpriseId);
        for (Map<String, Object> row : expenses) {
            largeExpense += createAnomalyIfAbsent(enterpriseId, "LARGE_EXPENSE", "CASH_TRANSACTION", number(row.get("id")).longValue(), "MEDIUM",
                    "大额支出预警", row.get("transactionNo") + " 于 " + row.get("transactionDate") + " 支出 " + number(row.get("amount")) + " 元，达到 100,000 元预警阈值。");
        }

        List<Map<String, Object>> overdueRows = jdbc.queryForList("""
                SELECT id,business_no AS businessNo,business_type AS businessType,due_date AS dueDate,total_amount-settled_amount AS outstanding
                FROM receivable_payable WHERE enterprise_id=? AND due_date<CURDATE() AND status NOT IN ('SETTLED','CANCELLED')
                """, enterpriseId);
        for (Map<String, Object> row : overdueRows) {
            String type = "RECEIVABLE".equals(row.get("businessType")) ? "应收" : "应付";
            overdue += createAnomalyIfAbsent(enterpriseId, "OVERDUE_" + row.get("businessType"), "RECEIVABLE_PAYABLE", number(row.get("id")).longValue(), "HIGH",
                    type + "账款逾期", row.get("businessNo") + " 已于 " + row.get("dueDate") + " 到期，未结金额 " + number(row.get("outstanding")) + " 元。");
        }

        List<Map<String, Object>> unbalanced = jdbc.queryForList("""
                SELECT v.id,v.voucher_no AS voucherNo,v.total_debit AS totalDebit,v.total_credit AS totalCredit
                FROM voucher v WHERE v.enterprise_id=? AND v.status<>'VOID' AND v.total_debit<>v.total_credit
                """, enterpriseId);
        for (Map<String, Object> row : unbalanced) {
            imbalance += createAnomalyIfAbsent(enterpriseId, "VOUCHER_IMBALANCE", "VOUCHER", number(row.get("id")).longValue(), "HIGH",
                    "凭证借贷不平", row.get("voucherNo") + " 借方 " + number(row.get("totalDebit")) + " 元，贷方 " + number(row.get("totalCredit")) + " 元。");
        }

        int total = duplicate + largeExpense + overdue + imbalance;
        auth.writeAudit(enterpriseId, session.userId(), "FINANCE", "SCAN_ANOMALIES", "finance_anomaly", "BATCH", "SUCCESS", request.getRemoteAddr(), "{\"created\":" + total + "}");
        return ApiResponse.ok(Map.of("createdCount", total, "duplicateCount", duplicate, "largeExpenseCount", largeExpense, "overdueCount", overdue, "imbalanceCount", imbalance,
                "message", total == 0 ? "扫描完成，未发现新的异常" : "扫描完成，已生成 " + total + " 条新异常"));
    }

    @PostMapping("/anomalies/{id}/handle")
    public ApiResponse<Void> handleAnomaly(@PathVariable long id, @RequestHeader(value = "Authorization", required = false) String authorization,
                                           @RequestParam String action, @RequestParam(required = false, defaultValue = "") String comment, HttpServletRequest request) {
        AuthService.LoginSession session = adminSession(authorization);
        String status = switch (action) { case "confirm" -> "CONFIRMED"; case "ignore" -> "IGNORED"; default -> throw new IllegalArgumentException("无效的异常处理动作"); };
        int changed = jdbc.update("UPDATE finance_anomaly SET status=?,handled_by=?,handled_at=CURRENT_TIMESTAMP(3),handle_comment=? WHERE id=? AND enterprise_id=? AND status='OPEN'", status, session.userId(), comment, id, session.enterpriseId());
        if (changed == 0) throw new IllegalArgumentException("异常不存在或已处理");
        auth.writeAudit(session.enterpriseId(), session.userId(), "FINANCE", "HANDLE_ANOMALY", "finance_anomaly", String.valueOf(id), "SUCCESS", request.getRemoteAddr(), "{\"action\":\"" + action + "\"}");
        return ApiResponse.ok(null);
    }

    @GetMapping("/import-template")
    public ResponseEntity<String> importTemplate(@RequestHeader(value = "Authorization", required = false) String authorization) {
        readSession(authorization);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=finance-import-template.csv")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body("交易日期,收支方向(IN/OUT),账户ID,金额,分类,备注\n2026-10-31,IN,1,1000.00,SALES,示例收款\n");
    }

    private AuthService.LoginSession readSession(String authorization) {
        AuthService.LoginSession session = auth.requireSession(authorization);
        auth.requireAnyRole(session, "企业管理员", "普通用户");
        return session;
    }
    private AuthService.LoginSession writeSession(String authorization) {
        AuthService.LoginSession session = auth.requireSession(authorization);
        auth.requireAnyRole(session, "企业管理员", "普通用户");
        return session;
    }
    private AuthService.LoginSession adminSession(String authorization) {
        AuthService.LoginSession session = auth.requireSession(authorization);
        auth.requireAnyRole(session, "企业管理员");
        return session;
    }
    private void assertAccount(long enterpriseId, long accountId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM finance_account WHERE id=? AND enterprise_id=? AND status='ACTIVE'", Integer.class, accountId, enterpriseId);
        if (count == null || count == 0) throw new IllegalArgumentException("账户不存在或不可用");
    }
    private int createAnomalyIfAbsent(long enterpriseId, String anomalyType, String sourceType, long sourceId, String riskLevel, String title, String detail) {
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM finance_anomaly WHERE enterprise_id=? AND anomaly_type=? AND source_type=? AND source_id=? AND status IN ('OPEN','CONFIRMED')", Integer.class,
                enterpriseId, anomalyType, sourceType, sourceId);
        if (exists != null && exists > 0) return 0;
        jdbc.update("INSERT INTO finance_anomaly (enterprise_id,anomaly_type,source_type,source_id,risk_level,title,detail_text,status) VALUES (?,?,?,?,?,?,?,'OPEN')",
                enterpriseId, anomalyType, sourceType, sourceId, riskLevel, title, detail);
        return 1;
    }
    /** 新录入时即时预警；全量扫描仍负责发现跨记录的重复、逾期等问题。 */
    private void detectTransactionRisk(long enterpriseId, long transactionId, BigDecimal amount, String direction, LocalDate date, long accountId) {
        if ("OUT".equals(direction) && amount.compareTo(BigDecimal.valueOf(100000)) >= 0) {
            createAnomalyIfAbsent(enterpriseId, "LARGE_EXPENSE", "CASH_TRANSACTION", transactionId, "MEDIUM", "大额支出预警", "新增流水于 " + date + " 支出 " + amount + " 元，达到 100,000 元预警阈值。");
        }
        Integer same = jdbc.queryForObject("SELECT COUNT(*) FROM cash_transaction WHERE enterprise_id=? AND transaction_date=? AND account_id=? AND direction=? AND amount=? AND status='CONFIRMED'", Integer.class, enterpriseId, date, accountId, direction, amount);
        if (same != null && same > 1) {
            createAnomalyIfAbsent(enterpriseId, "DUPLICATE_TRANSACTION", "CASH_TRANSACTION", transactionId, "MEDIUM", "疑似重复收支流水", "同日、同账户、同方向、同金额已存在 " + same + " 笔确认流水，请核对是否重复录入。");
        }
    }
    private void detectVoucherRisk(long enterpriseId, long voucherId, String voucherNo, String summary, BigDecimal amount, LocalDate voucherDate) {
        if (amount.compareTo(BigDecimal.valueOf(500000)) >= 0) {
            createAnomalyIfAbsent(enterpriseId, "LARGE_VOUCHER", "VOUCHER", voucherId, "MEDIUM", "大额凭证复核", voucherNo + " 金额为 " + amount + " 元，达到 500,000 元大额凭证复核阈值。");
        }
        Integer same = jdbc.queryForObject("SELECT COUNT(*) FROM voucher WHERE enterprise_id=? AND voucher_date=? AND summary=? AND status<>'VOID'", Integer.class, enterpriseId, voucherDate, summary);
        if (same != null && same > 1) {
            createAnomalyIfAbsent(enterpriseId, "DUPLICATE_VOUCHER", "VOUCHER", voucherId, "MEDIUM", "疑似重复凭证", voucherNo + " 与同日相同摘要凭证重复，请核对附件和业务单据。");
        }
    }
    private String directionText(String direction) { return "IN".equals(direction) ? "收入" : "支出"; }
    private String csvCell(Object value) {
        if (value == null) return "";
        return "\"" + String.valueOf(value).replace("\"", "\"\"") + "\"";
    }
    private BigDecimal scalar(String sql, long enterpriseId) { BigDecimal value = jdbc.queryForObject(sql, BigDecimal.class, enterpriseId); return value == null ? BigDecimal.ZERO : value; }
    private BigDecimal number(Object value) { return value == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(value)); }
    private String text(Map<String,Object> body,String key){Object value=body.get(key);return value==null?"":String.valueOf(value).trim();}
    private BigDecimal decimal(Map<String,Object> body,String key){String value=text(body,key);return value.isBlank()?BigDecimal.ZERO:new BigDecimal(value);}
    private BigDecimal cashBalance(long enterpriseId) {
        BigDecimal opening = scalar("SELECT COALESCE(SUM(opening_balance),0) FROM finance_account WHERE enterprise_id=? AND status='ACTIVE'", enterpriseId);
        BigDecimal net = scalar("SELECT COALESCE(SUM(CASE WHEN direction='IN' THEN amount ELSE -amount END),0) FROM cash_transaction WHERE enterprise_id=? AND status='CONFIRMED'", enterpriseId);
        return opening.add(net);
    }
    private Map<String, Object> buildOverview(long enterpriseId) {
        BigDecimal income = scalar("SELECT COALESCE(SUM(amount),0) FROM cash_transaction WHERE enterprise_id=? AND direction='IN' AND status='CONFIRMED'", enterpriseId);
        BigDecimal expense = scalar("SELECT COALESCE(SUM(amount),0) FROM cash_transaction WHERE enterprise_id=? AND direction='OUT' AND status='CONFIRMED'", enterpriseId);
        BigDecimal receivable = scalar("SELECT COALESCE(SUM(total_amount-settled_amount),0) FROM receivable_payable WHERE enterprise_id=? AND business_type='RECEIVABLE' AND status NOT IN ('SETTLED','CANCELLED')", enterpriseId);
        BigDecimal payable = scalar("SELECT COALESCE(SUM(total_amount-settled_amount),0) FROM receivable_payable WHERE enterprise_id=? AND business_type='PAYABLE' AND status NOT IN ('SETTLED','CANCELLED')", enterpriseId);
        BigDecimal cash = cashBalance(enterpriseId); BigDecimal assets = cash.add(receivable); BigDecimal profit = income.subtract(expense);
        BigDecimal currentRatio = payable.signum() == 0 ? BigDecimal.ZERO : assets.divide(payable, 2, RoundingMode.HALF_UP);
        BigDecimal debtRatio = assets.add(payable).signum() == 0 ? BigDecimal.ZERO : payable.divide(assets.add(payable), 4, RoundingMode.HALF_UP);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("income", income); data.put("expense", expense); data.put("cashBalance", cash); data.put("receivable", receivable); data.put("payable", payable);
        data.put("assets", assets); data.put("liabilities", payable); data.put("netProfit", profit); data.put("currentRatio", currentRatio); data.put("quickRatio", currentRatio); data.put("debtRatio", debtRatio);
        data.put("grossMargin", income.signum() == 0 ? BigDecimal.ZERO : profit.divide(income, 4, RoundingMode.HALF_UP)); data.put("netMargin", income.signum() == 0 ? BigDecimal.ZERO : profit.divide(income, 4, RoundingMode.HALF_UP));
        return data;
    }

    public record CashRequest(long accountId, @NotBlank String direction, @NotBlank String categoryCode, Long partnerId,
                              @DecimalMin(value = "0.01") BigDecimal amount, LocalDate transactionDate, String remark) { }
    public record ReceivableRequest(@NotBlank String partnerName, @DecimalMin(value = "0.01") BigDecimal amount,
                                    LocalDate occurrenceDate, LocalDate dueDate, String currency, String remark) { }
    public record VoucherRequest(LocalDate voucherDate, @NotBlank String summary, @NotEmpty List<@Valid EntryRequest> entries) { }
    public record EntryRequest(long subjectId, String lineSummary, @DecimalMin(value = "0.00") BigDecimal debitAmount,
                               @DecimalMin(value = "0.00") BigDecimal creditAmount, Long partnerId) { }
}



